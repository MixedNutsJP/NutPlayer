/*
 * nutaudio の実装。設計の意図は nutaudio.h を参照。
 */

/* 使わないものは畳んでビルド時間と DLL の大きさを抑える。デコーダは残す。 */
#define MA_NO_ENCODING
#define MA_NO_GENERATION
#define MA_NO_RESOURCE_MANAGER
#define MA_NO_NODE_GRAPH
#define MA_NO_ENGINE

#define MINIAUDIO_IMPLEMENTATION
#include "miniaudio.h"

#include "nutaudio.h"
#include "nutwasapi.h"

#include <stdlib.h>
#include <string.h>

#if defined(_WIN32)
#include <windows.h>

/*
 * UTF-8 のパスを UTF-16 へ写す。**Windows では必須。**
 *
 * `ma_decoder_init_file` は最終的に `fopen` を呼ぶが、Windows の CRT は
 * char のパスを**現在のコードページ（日本語環境では CP932）**として解釈する。
 * UTF-8 のバイト列を渡すと日本語のファイル名がまず開けない。
 * 本ライブラリはパスの大半が日本語なので、ここは避けて通れない。
 */
static wchar_t* nut_widen(const char* utf8)
{
    int count;
    wchar_t* wide;

    count = MultiByteToWideChar(CP_UTF8, 0, utf8, -1, NULL, 0);
    if (count <= 0) {
        return NULL;
    }
    wide = (wchar_t*)malloc((size_t)count * sizeof(wchar_t));
    if (wide == NULL) {
        return NULL;
    }
    if (MultiByteToWideChar(CP_UTF8, 0, utf8, -1, wide, count) <= 0) {
        free(wide);
        return NULL;
    }
    return wide;
}

/* UTF-16 を UTF-8 へ。デバイスの識別子（WASAPI は wchar_t）を Kotlin へ渡すため。 */
static int nut_narrow(const wchar_t* wide, char* buffer, int bufferSize)
{
    int written;

    if (wide == NULL || buffer == NULL || bufferSize <= 0) {
        return 0;
    }
    written = WideCharToMultiByte(CP_UTF8, 0, wide, -1, buffer, bufferSize, NULL, NULL);
    if (written <= 0) {
        buffer[0] = '\0';
        return 0;
    }
    return written - 1; /* 終端を含めない */
}
#endif

/* ---- デバイスの列挙 --------------------------------------------------- */

/*
 * 列挙のための文脈（docs/adr/0049）。
 *
 * **1つを使い回す。** 数えるたびに作り直すと、そのたびに COM の初期化と
 * 機器の走査が走る。miniaudio が返す一覧の寿命もこの文脈に紐づく。
 */
static ma_context g_context;
static int g_contextReady = 0;
static ma_device_info* g_playbackDevices = NULL;
static ma_uint32 g_playbackCount = 0;

static int nut_ensure_context(void)
{
    if (g_contextReady) {
        return 1;
    }
    if (ma_context_init(NULL, 0, NULL, &g_context) != MA_SUCCESS) {
        return 0;
    }
    g_contextReady = 1;
    return 1;
}

NUT_API int nut_devices_refresh(void)
{
    if (!nut_ensure_context()) {
        return 0;
    }
    if (ma_context_get_devices(&g_context, &g_playbackDevices, &g_playbackCount,
                               NULL, NULL) != MA_SUCCESS) {
        g_playbackDevices = NULL;
        g_playbackCount = 0;
        return 0;
    }
    return (int)g_playbackCount;
}

static ma_device_info* nut_device_at(int index)
{
    if (g_playbackDevices == NULL || index < 0 || (ma_uint32)index >= g_playbackCount) {
        return NULL;
    }
    return &g_playbackDevices[index];
}

NUT_API int nut_device_name(int index, char* buffer, int bufferSize)
{
    ma_device_info* info = nut_device_at(index);
    size_t length;

    if (info == NULL || buffer == NULL || bufferSize <= 0) {
        return 0;
    }
    length = strlen(info->name);
    if (length >= (size_t)bufferSize) {
        length = (size_t)bufferSize - 1;
    }
    memcpy(buffer, info->name, length);
    buffer[length] = '\0';
    return (int)length;
}

NUT_API int nut_device_id(int index, char* buffer, int bufferSize)
{
    ma_device_info* info = nut_device_at(index);

    if (info == NULL || buffer == NULL || bufferSize <= 0) {
        return 0;
    }
#if defined(_WIN32)
    /* WASAPI の識別子はエンドポイントの文字列。**再起動しても変わらない。** */
    return nut_narrow(info->id.wasapi, buffer, bufferSize);
#else
    buffer[0] = '\0';
    return 0;
#endif
}

NUT_API int nut_device_is_default(int index)
{
    ma_device_info* info = nut_device_at(index);
    return (info != NULL && info->isDefault) ? 1 : 0;
}

/* 識別子から一覧の中の実体を引く。見つからなければ NULL（＝既定を開く）。 */
static const ma_device_id* nut_find_device_id(const char* utf8DeviceId)
{
    char buffer[512];
    ma_uint32 i;

    if (utf8DeviceId == NULL || utf8DeviceId[0] == '\0') {
        return NULL;
    }
    if (g_playbackDevices == NULL && nut_devices_refresh() <= 0) {
        return NULL;
    }

    for (i = 0; i < g_playbackCount; ++i) {
        if (nut_device_id((int)i, buffer, (int)sizeof(buffer)) <= 0) {
            continue;
        }
        if (strcmp(buffer, utf8DeviceId) == 0) {
            return &g_playbackDevices[i].id;
        }
    }
    return NULL;
}

struct nut_output {
    ma_device device;
    ma_pcm_rb ring;
    ma_uint32 channels;
    /*
     * コールバックスレッドだけが書き、Kotlin 側は読むだけ。
     * 進捗の目安なので厳密な同期はしない（1フレームずれても意味が変わらない）。
     */
    volatile long long framesPlayed;
    volatile long long underruns;
    /*
     * デバイスを回し始めたか。**最初のデータが入るまで回さない。**
     * 開いた直後から回すと、供給が始まる前の無音がアンダーランとして数えられ、
     * 「供給が追いついているか」という肝心の指標が使い物にならなくなる。
     */
    volatile int started;
    /*
     * 音量（docs/adr/0048）。**目標と現在値を分けて持つ。**
     *
     * 目標は Kotlin 側が書き、現在値はコールバックスレッドだけが触る。
     * いきなり目標へ飛ばすと段差がクリックになるので、1コールバックかけて寄せる。
     */
    volatile float targetVolume;
    float currentVolume;
    /*
     * 自前の WASAPI を通るときだけ非 NULL（docs/adr/0050・0052）。
     *
     * **miniaudio では出せない要求が2つある。**
     * 排他モードは要求レートを見ずに Windows の「既定の形式」で開いてしまい
     * （docs/adr/0049 の実測）、共有モードは `AUDCLNT_STREAMOPTIONS_RAW` を
     * 出せないので APO が乗ったままになる。
     *
     * 素の共有モード（[NUT_SHARE_SHARED]）だけが miniaudio のまま。
     */
    nut_wasapi* wasapi;
    nut_wasapi_format wasapiFormat;
    /*
     * miniaudio 任せの共有モードで、**機器が受け取っている形式**（docs/adr/0052）。
     *
     * miniaudio の `internalSampleRate` は使えない。あれは
     * **miniaudio が書いている形式**であって、機器が受け取る形式ではない
     * （`AUTOCONVERTPCM` でエンジンに変換させているため）。
     * これを取り違えていたせいで、素の共有だけ「レートが一致している」と
     * 嘘の報告をしていた。
     */
    int mixSampleRate;
    int mixBits;
    /*
     * 回し始める前に溜めておくフレーム数。
     *
     * **デバイスの内部バッファ1本分**を基準にする。これより少ない状態で始めると、
     * 最初のコールバックが要求する量に届かず、いきなりアンダーランになる。
     */
    ma_uint32 prerollFrames;
};

/*
 * miniaudio に「ファイル」として見せるための器（docs/adr/0043）。
 * 実体は Kotlin 側の関数2つだけで、ここには何も溜め込まない。
 *
 * **ma_vfs_callbacks を先頭に置くのは約束事。** miniaudio は `ma_vfs*` を
 * そのまま `ma_vfs_callbacks*` として読む。
 */
struct nut_stream {
    ma_vfs_callbacks cb;
    nut_read_proc onRead;
    nut_seek_proc onSeek;
    long long totalBytes;
    /* 読み位置は C 側で数える。Kotlin には絶対位置しか見せない。 */
    long long cursor;
};

struct nut_decoder {
    ma_decoder decoder;
    /* ストリームから開いた場合だけ非 NULL。ファイルから開いたなら NULL。 */
    struct nut_stream* stream;
};

/*
 * 回し始める前に溜める時間。**フレーム数ではなく時間で決める**（レート非依存）。
 * 150ms は再生開始の体感を損なわない範囲で、起動時のアンダーランを消せる値。
 */
#define NUT_PREROLL_MS      150

/* drain の待ち。10ms × 500 = 5 秒あれば、現実的なリング長は必ず捌ける。 */
#define NUT_DRAIN_WAIT_MS   10
#define NUT_DRAIN_MAX_WAITS 500
#define NUT_DRAIN_TAIL_MS   80

/* ---- 出力デバイス ---------------------------------------------------- */

/*
 * 音量を掛ける（docs/adr/0048）。**リアルタイムスレッドから呼ばれる。**
 *
 * 掛け算だけで、割り当てもロックもしない。
 * 1.0 のままなら1度も触らない ＝ ビットパーフェクトの経路は素通りする。
 */
static void nut_apply_volume(nut_output* output, float* frames, ma_uint32 frameCount)
{
    float target = output->targetVolume;
    float current = output->currentVolume;
    ma_uint32 channels = output->channels;
    ma_uint32 i;

    if (current == target) {
        if (current == 1.0f) {
            return; /* 素通り。標本に一切触らない */
        }
        for (i = 0; i < frameCount * channels; ++i) {
            frames[i] *= current;
        }
        return;
    }

    /* 目標へ寄せる。**この1回ぶんかけて渡す**ので段差にならない。 */
    if (frameCount > 0) {
        float step = (target - current) / (float)frameCount;
        ma_uint32 frame;
        ma_uint32 channel;

        for (frame = 0; frame < frameCount; ++frame) {
            current += step;
            for (channel = 0; channel < channels; ++channel) {
                frames[frame * channels + channel] *= current;
            }
        }
    }
    output->currentVolume = target;
}

/*
 * リアルタイムスレッド。**ここで割り当て・ロック・JVM 呼び出しをしない。**
 * リングバッファから吸い出して埋めるだけ。足りなければ無音で埋める。
 */
/*
 * リングバッファから frameCount ぶん埋める。**共有・排他のどちらからも通る。**
 * 足りなければ無音で埋め、アンダーランとして数える。最後に音量を掛ける。
 */
static void nut_fill_frames(nut_output* output, float* pOutput, ma_uint32 frameCount)
{
    float* dst = pOutput;
    ma_uint32 remaining = frameCount;

    while (remaining > 0) {
        ma_uint32 acquired = remaining;
        void* pReadBuffer;

        if (ma_pcm_rb_acquire_read(&output->ring, &acquired, &pReadBuffer) != MA_SUCCESS) {
            break;
        }
        if (acquired == 0) {
            break;
        }

        memcpy(dst, pReadBuffer, (size_t)acquired * output->channels * sizeof(float));
        ma_pcm_rb_commit_read(&output->ring, acquired);

        dst += (size_t)acquired * output->channels;
        remaining -= acquired;
        output->framesPlayed += acquired;
    }

    if (remaining > 0) {
        /* アンダーラン。無音で埋める。前の内容を残すとノイズになる。 */
        memset(dst, 0, (size_t)remaining * output->channels * sizeof(float));
        output->underruns += 1;
    }

    /* 最後に音量。**無音で埋めたぶんも含めて**通す（掛けても無音のままなので害はない）。 */
    nut_apply_volume(output, pOutput, frameCount);
}

/* miniaudio（共有モード）のリアルタイムスレッド。 */
static void nut_data_callback(ma_device* pDevice, void* pOutput, const void* pInput, ma_uint32 frameCount)
{
    (void)pInput;
    nut_fill_frames((nut_output*)pDevice->pUserData, (float*)pOutput, frameCount);
}

/* 自前の WASAPI（nutwasapi）の再生スレッドから呼ばれる。排他と共有 BP の両方。 */
static void nut_wasapi_fill_frames(void* userData, float* interleaved, int frameCount)
{
    nut_fill_frames((nut_output*)userData, interleaved, (ma_uint32)frameCount);
}

NUT_API nut_output* nut_output_open(int sampleRate, int channels, int shareMode, int bufferFrames)
{
    return nut_output_open_device(NULL, sampleRate, channels, shareMode, bufferFrames);
}

NUT_API nut_output* nut_output_open_device(const char* utf8DeviceId,
                                           int sampleRate, int channels,
                                           int shareMode, int bufferFrames)
{
    nut_output* output;
    ma_device_config config;
    const ma_device_id* deviceId;

    if (sampleRate <= 0 || channels <= 0 || bufferFrames <= 0) {
        return NULL;
    }

    /* 見つからなければ NULL のまま＝既定のデバイス。**黙って別の機器を開かない。** */
    deviceId = nut_find_device_id(utf8DeviceId);

    output = (nut_output*)calloc(1, sizeof(nut_output));
    if (output == NULL) {
        return NULL;
    }
    output->channels = (ma_uint32)channels;
    output->targetVolume = 1.0f;
    output->currentVolume = 1.0f;

    if (ma_pcm_rb_init(ma_format_f32, (ma_uint32)channels, (ma_uint32)bufferFrames,
                       NULL, NULL, &output->ring) != MA_SUCCESS) {
        free(output);
        return NULL;
    }

    /*
     * **miniaudio を通さない経路**（docs/adr/0050・0052）。
     *
     * 排他は要求レートを見ずに Windows の「既定の形式」で開いてしまうため、
     * 共有 BP は `AUDCLNT_STREAMOPTIONS_RAW` を出せないため。
     * 素の共有（[NUT_SHARE_SHARED]）だけがこの下の miniaudio へ落ちる。
     */
    if (shareMode == NUT_SHARE_EXCLUSIVE || shareMode == NUT_SHARE_SHARED_BP) {
#if defined(_WIN32)
        wchar_t* wideId = (utf8DeviceId == NULL || utf8DeviceId[0] == 0)
                              ? NULL : nut_widen(utf8DeviceId);
        int wasapiShare = (shareMode == NUT_SHARE_EXCLUSIVE) ? NUT_WASAPI_EXCLUSIVE
                                                             : NUT_WASAPI_SHARED;

        output->wasapi = nut_wasapi_open(wideId, sampleRate, channels, wasapiShare,
                                            nut_wasapi_fill_frames, output,
                                            &output->wasapiFormat);
        free(wideId);

        if (output->wasapi == NULL) {
            /* 要求どおりの形式で開けなかった。**共有へ落とさない。** */
            ma_pcm_rb_uninit(&output->ring);
            free(output);
            return NULL;
        }

        /*
         * 先詰めは**共有モードと同じく時間で決める**（docs/adr/0050 の追記）。
         *
         * 当初はデバイスのバッファ1本ぶん（既定周期＝10ms 前後）にしていたが、
         * **それでは足りず、一定間隔で音が途切れた。** 排他モードの周期は共有より
         * ずっと短く、デコード側が1周（約 23ms）書く間にバッファを撃ち抜く。
         *
         * 時間で決めればレートにも周期にも依存しない。
         */
        output->prerollFrames = ((ma_uint32)sampleRate * NUT_PREROLL_MS) / 1000;
        if (output->prerollFrames < (ma_uint32)output->wasapiFormat.bufferFrames * 2) {
            /* 最低でもデバイスのバッファ2本。1本だと次の周期に間に合わない。 */
            output->prerollFrames = (ma_uint32)output->wasapiFormat.bufferFrames * 2;
        }
        if (output->prerollFrames > (ma_uint32)bufferFrames / 2) {
            output->prerollFrames = (ma_uint32)bufferFrames / 2;
        }
        if (output->prerollFrames == 0) {
            output->prerollFrames = 1;
        }
        return output;
#else
        ma_pcm_rb_uninit(&output->ring);
        free(output);
        return NULL;
#endif
    }

    /*
     * **機器が受け取る形式を先に読む**（docs/adr/0052）。
     * miniaudio の報告では分からないので、エンジンへ直接聞く。
     */
#if defined(_WIN32)
    {
        wchar_t* wideId = (utf8DeviceId == NULL || utf8DeviceId[0] == 0)
                              ? NULL : nut_widen(utf8DeviceId);
        nut_wasapi_mix_format(wideId, &output->mixSampleRate, &output->mixBits);
        free(wideId);
    }
#endif

    config = ma_device_config_init(ma_device_type_playback);
    config.playback.pDeviceID = deviceId;
    config.playback.format    = ma_format_f32;
    config.playback.channels  = (ma_uint32)channels;
    config.playback.shareMode = (shareMode == NUT_SHARE_EXCLUSIVE)
                                    ? ma_share_mode_exclusive
                                    : ma_share_mode_shared;
    config.sampleRate         = (ma_uint32)sampleRate;
    config.dataCallback       = nut_data_callback;
    config.pUserData          = output;

    /* 文脈は列挙と共有する。作り直すと COM の初期化が毎回走る。 */
    if (ma_device_init(nut_ensure_context() ? &g_context : NULL,
                       &config, &output->device) != MA_SUCCESS) {
        ma_pcm_rb_uninit(&output->ring);
        free(output);
        return NULL;
    }

    /*
     * 先詰めの量は**時間で決める**（フレーム数で決めない）。
     *
     * 同じ 4096 フレームでも 44.1kHz では 93ms、96kHz では 43ms にしかならない。
     * ハイレゾとの混在が前提のライブラリなので、レートで挙動が変わる決め方をしない。
     *
     * **周期から計算した値をそのまま使うと足りない。** 共有モードの低遅延経路
     * （IAudioClient3）では internalPeriodSizeInFrames が WASAPI の実バッファ長と
     * 一致せず（miniaudio.h の actualBufferSizeInFramesPlayback のコメント）、
     * 最初のコールバックが計算値より多くを要求する。共有・排他とも
     * 起動時にちょうど1回アンダーランが出ることを実測で確かめた。
     *
     * 鳴り始めが NUT_PREROLL_MS ぶん遅れるが、頭が欠けるよりはよい。
     */
    output->prerollFrames = (output->device.sampleRate * NUT_PREROLL_MS) / 1000;

    {
        ma_uint32 devicePeriod = output->device.playback.internalPeriodSizeInFrames *
                                 output->device.playback.internalPeriods;
        if (output->prerollFrames < devicePeriod) {
            output->prerollFrames = devicePeriod;
        }
    }

    /* リングの半分を超えると、供給が追いついても永遠に始まらなくなる。 */
    if (output->prerollFrames > (ma_uint32)bufferFrames / 2) {
        output->prerollFrames = (ma_uint32)bufferFrames / 2;
    }
    if (output->prerollFrames == 0) {
        output->prerollFrames = 1;
    }

    /* ここでは回し始めない。先詰めが溜まってから nut_output_write が始める。 */
    return output;
}

/* 回っていなければ回す。すでに回っていれば何もしない。 */
static void nut_start_if_needed(nut_output* output)
{
    if (output->started) {
        return;
    }
    if (output->wasapi != NULL) {
        if (nut_wasapi_start(output->wasapi)) {
            output->started = 1;
        }
        return;
    }
    if (ma_device_start(&output->device) == MA_SUCCESS) {
        output->started = 1;
    }
}

NUT_API int nut_output_write(nut_output* output, const float* interleaved, int frameCount)
{
    int written = 0;

    if (output == NULL || interleaved == NULL || frameCount <= 0) {
        return 0;
    }

    while (written < frameCount) {
        ma_uint32 acquired = (ma_uint32)(frameCount - written);
        void* pWriteBuffer;

        if (ma_pcm_rb_acquire_write(&output->ring, &acquired, &pWriteBuffer) != MA_SUCCESS) {
            break;
        }
        if (acquired == 0) {
            break;
        }

        memcpy(pWriteBuffer,
               interleaved + (size_t)written * output->channels,
               (size_t)acquired * output->channels * sizeof(float));
        ma_pcm_rb_commit_write(&output->ring, acquired);

        written += (int)acquired;
    }

    if (!output->started && ma_pcm_rb_available_read(&output->ring) >= output->prerollFrames) {
        nut_start_if_needed(output);
    }

    return written;
}

NUT_API int nut_output_writable(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    return (int)ma_pcm_rb_available_write(&output->ring);
}

NUT_API int nut_output_pending(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    return (int)ma_pcm_rb_available_read(&output->ring);
}

NUT_API int nut_output_sample_rate(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    return (output->wasapi != NULL) ? output->wasapiFormat.sampleRate
                                       : (int)output->device.sampleRate;
}

NUT_API int nut_output_channels(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    return (output->wasapi != NULL) ? output->wasapiFormat.channels
                                       : (int)output->device.playback.channels;
}

NUT_API int nut_output_device_name(nut_output* output, char* buffer, int bufferSize)
{
    size_t length;

    if (output == NULL || buffer == NULL || bufferSize <= 0) {
        return 0;
    }

    if (output->wasapi != NULL) {
        return nut_wasapi_device_name(output->wasapi, buffer, bufferSize);
    }

    length = strlen(output->device.playback.name);
    if (length >= (size_t)bufferSize) {
        length = (size_t)bufferSize - 1;
    }
    memcpy(buffer, output->device.playback.name, length);
    buffer[length] = '\0';
    return (int)length;
}

NUT_API void nut_output_set_volume(nut_output* output, float volume)
{
    if (output == NULL) {
        return;
    }
    if (volume < 0.0f) {
        volume = 0.0f;
    }
    if (volume > 1.0f) {
        volume = 1.0f;
    }
    /* 目標を置くだけ。実際に寄せるのはコールバック側（nut_apply_volume）。 */
    output->targetVolume = volume;
}

NUT_API float nut_output_volume(nut_output* output)
{
    return (output == NULL) ? 0.0f : output->targetVolume;
}

NUT_API int nut_output_native_sample_rate(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    /*
     * **こちらが書いている形式ではなく、機器が受け取っている形式**（docs/adr/0052）。
     * 排他は要求どおりでしか開いていないので同じ値になるが、
     * 共有 BP は混合形式を合わせられないことがあり、そのとき食い違う。
     */
    if (output->wasapi != NULL) {
        return output->wasapiFormat.deviceSampleRate;
    }
    /*
     * **miniaudio の internalSampleRate を答にしない。**
     * あれは miniaudio が書いている形式で、機器が受け取る形式ではない。
     * 読めていればエンジンへ聞いた値を返す。
     */
    return (output->mixSampleRate > 0) ? output->mixSampleRate
                                       : (int)output->device.playback.internalSampleRate;
}

NUT_API int nut_output_native_bits(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    if (output->wasapi != NULL) {
        return output->wasapiFormat.deviceBits;
    }
    if (output->mixBits > 0) {
        return output->mixBits;
    }
    return (int)ma_get_bytes_per_sample(output->device.playback.internalFormat) * 8;
}

NUT_API int nut_output_is_exclusive(nut_output* output)
{
    /*
     * **nutwasapi を通っていることと排他であることは別**（docs/adr/0052）。
     * 共有 BP も同じ層を通る。開き方そのものを見る。
     */
    return (output != NULL && output->wasapi != NULL && output->wasapiFormat.isExclusive) ? 1 : 0;
}

NUT_API int nut_output_is_raw(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    /* miniaudio 任せの共有モードは APO が乗ったまま。**通ったことにしない。** */
    return (output->wasapi != NULL) ? output->wasapiFormat.isRaw : 0;
}

NUT_API int nut_output_is_converted(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    if (output->wasapi != NULL) {
        return output->wasapiFormat.isConverted;
    }
    /*
     * miniaudio 任せの共有モードは、**書いている形式と機器の形式が違えば
     * どこかで変換されている**（miniaudio かエンジンかは問わない。結果は同じ）。
     */
    if (output->mixSampleRate <= 0) {
        return 0;
    }
    return (output->mixSampleRate != (int)output->device.sampleRate) ? 1 : 0;
}

NUT_API float nut_output_endpoint_volume(nut_output* output)
{
    if (output == NULL || output->wasapi == NULL) {
        return -1.0f;
    }
    return nut_wasapi_endpoint_volume(output->wasapi);
}

NUT_API long long nut_output_late_events(nut_output* output)
{
    if (output == NULL || output->wasapi == NULL) {
        return 0;
    }
    return nut_wasapi_late_events(output->wasapi);
}

NUT_API int nut_output_buffer_frames(nut_output* output)
{
    if (output == NULL) {
        return 0;
    }
    if (output->wasapi != NULL) {
        return output->wasapiFormat.bufferFrames;
    }
    return (int)output->device.playback.internalPeriodSizeInFrames;
}

NUT_API long long nut_output_frames_played(nut_output* output)
{
    return (output == NULL) ? 0 : output->framesPlayed;
}

NUT_API long long nut_output_underruns(nut_output* output)
{
    return (output == NULL) ? 0 : output->underruns;
}

NUT_API void nut_output_drain(nut_output* output)
{
    int guard;

    if (output == NULL) {
        return;
    }

    /*
     * **終端の端数を無音で埋める。**
     *
     * 最後のコールバックが要求より少ない量しか受け取れないと、それがアンダーランとして
     * 数えられる。音源の総フレーム数がデバイスの周期の倍数になる保証は無いので、
     * 埋めないと「供給が追いついていたか」の指標に必ず 1 が乗る。
     * 半端なバッファはそれ自体プチッと鳴る元でもある。
     */
    {
        ma_uint32 period = (output->wasapi != NULL)
                               ? (ma_uint32)output->wasapiFormat.bufferFrames
                               : output->device.playback.internalPeriodSizeInFrames;
        ma_uint32 available = ma_pcm_rb_available_read(&output->ring);

        if (period > 0 && (available % period) != 0) {
            ma_uint32 padding = period - (available % period);

            while (padding > 0) {
                ma_uint32 acquired = padding;
                void* pWriteBuffer;

                if (ma_pcm_rb_acquire_write(&output->ring, &acquired, &pWriteBuffer) != MA_SUCCESS) {
                    break;
                }
                if (acquired == 0) {
                    break;
                }
                memset(pWriteBuffer, 0, (size_t)acquired * output->channels * sizeof(float));
                ma_pcm_rb_commit_write(&output->ring, acquired);
                padding -= acquired;
            }
        }
    }

    /* 先詰めに届かないまま終わった音源のために、ここで必ず回す。 */
    nut_start_if_needed(output);

    /*
     * 空になるまで待つ。**上限を置く**のは、デバイスが止まっている状況で
     * 永久に待たないため（機器の切断・排他モードの取り合いなど）。
     */
    for (guard = 0; guard < NUT_DRAIN_MAX_WAITS; ++guard) {
        if (ma_pcm_rb_available_read(&output->ring) == 0) {
            break;
        }
        ma_sleep(NUT_DRAIN_WAIT_MS);
    }

    /* リングが空でも、デバイス内部のバッファにはまだ残っている。 */
    ma_sleep(NUT_DRAIN_TAIL_MS);
}

NUT_API void nut_output_flush(nut_output* output)
{
    if (output == NULL) {
        return;
    }
    /*
     * ma_pcm_rb_reset は読み書き位置を戻すだけで、デバイスは触らない。
     * **回したままにするのが要点。** 止めて回し直すと先詰めからやり直しになり、
     * シークのたびに 150ms 無音になる。
     */
    ma_pcm_rb_reset(&output->ring);
}

NUT_API void nut_output_close(nut_output* output)
{
    if (output == NULL) {
        return;
    }
    /* 畳むのがコールバックの終了を待つので、先にリングを壊さないこと。 */
    if (output->wasapi != NULL) {
        nut_wasapi_close(output->wasapi);
    } else {
        ma_device_uninit(&output->device);
    }
    ma_pcm_rb_uninit(&output->ring);
    free(output);
}

/* ---- デコーダ -------------------------------------------------------- */

NUT_API nut_decoder* nut_decoder_open(const char* utf8Path)
{
    nut_decoder* decoder;
    ma_decoder_config config;

    if (utf8Path == NULL) {
        return NULL;
    }

    decoder = (nut_decoder*)calloc(1, sizeof(nut_decoder));
    if (decoder == NULL) {
        return NULL;
    }

    /*
     * 出力は f32 に固定する。レートとチャンネル数は 0 を渡して**元のまま**にする。
     * ここで勝手にリサンプルすると、ハイレゾをそのまま出すという狙い
     * （docs/adr/0035）が入口で崩れる。
     */
    config = ma_decoder_config_init(ma_format_f32, 0, 0);

#if defined(_WIN32)
    {
        wchar_t* wide = nut_widen(utf8Path);
        ma_result result;

        if (wide == NULL) {
            free(decoder);
            return NULL;
        }
        result = ma_decoder_init_file_w(wide, &config, &decoder->decoder);
        free(wide);

        if (result != MA_SUCCESS) {
            free(decoder);
            return NULL;
        }
    }
#else
    if (ma_decoder_init_file(utf8Path, &config, &decoder->decoder) != MA_SUCCESS) {
        free(decoder);
        return NULL;
    }
#endif

    return decoder;
}

/* ---- ストリーム（Kotlin 側から食わせる） ------------------------------ */

/* 1回の読み出しの上限。int に収めるためだけの制限。 */
#define NUT_STREAM_MAX_READ 0x40000000

static ma_result nut_stream_on_open(ma_vfs* pVFS, const char* pFilePath, ma_uint32 openMode, ma_vfs_file* pFile)
{
    (void)pFilePath;
    if ((openMode & MA_OPEN_MODE_WRITE) != 0) {
        return MA_INVALID_OPERATION;
    }
    /* 器そのものを「開いたファイル」として返す。1器＝1音源。 */
    *pFile = (ma_vfs_file)pVFS;
    return MA_SUCCESS;
}

static ma_result nut_stream_on_open_w(ma_vfs* pVFS, const wchar_t* pFilePath, ma_uint32 openMode, ma_vfs_file* pFile)
{
    (void)pFilePath;
    if ((openMode & MA_OPEN_MODE_WRITE) != 0) {
        return MA_INVALID_OPERATION;
    }
    *pFile = (ma_vfs_file)pVFS;
    return MA_SUCCESS;
}

static ma_result nut_stream_on_close(ma_vfs* pVFS, ma_vfs_file file)
{
    (void)pVFS;
    (void)file;
    /* 器の解放は nut_decoder_close が持つ。ここで free すると二重解放になる。 */
    return MA_SUCCESS;
}

static ma_result nut_stream_on_read(ma_vfs* pVFS, ma_vfs_file file, void* pDst, size_t sizeInBytes, size_t* pBytesRead)
{
    struct nut_stream* stream = (struct nut_stream*)file;
    int read;

    (void)pVFS;

    if (pBytesRead != NULL) {
        *pBytesRead = 0;
    }
    if (stream == NULL || pDst == NULL) {
        return MA_INVALID_ARGS;
    }
    if (sizeInBytes == 0) {
        return MA_SUCCESS;
    }
    if (sizeInBytes > (size_t)NUT_STREAM_MAX_READ) {
        sizeInBytes = (size_t)NUT_STREAM_MAX_READ;
    }

    read = stream->onRead(pDst, (int)sizeInBytes);
    if (read < 0) {
        return MA_IO_ERROR;
    }

    stream->cursor += read;
    if (pBytesRead != NULL) {
        *pBytesRead = (size_t)read;
    }
    return (read == 0) ? MA_AT_END : MA_SUCCESS;
}

static ma_result nut_stream_on_write(ma_vfs* pVFS, ma_vfs_file file, const void* pSrc, size_t sizeInBytes, size_t* pBytesWritten)
{
    (void)pVFS;
    (void)file;
    (void)pSrc;
    (void)sizeInBytes;
    if (pBytesWritten != NULL) {
        *pBytesWritten = 0;
    }
    return MA_NOT_IMPLEMENTED; /* 読み出し専用 */
}

static ma_result nut_stream_on_seek(ma_vfs* pVFS, ma_vfs_file file, ma_int64 offset, ma_seek_origin origin)
{
    struct nut_stream* stream = (struct nut_stream*)file;
    long long target;

    (void)pVFS;

    if (stream == NULL) {
        return MA_INVALID_ARGS;
    }

    /* **相対と末尾基準はここで絶対位置へ畳む。** Kotlin 側には絶対位置しか渡さない。 */
    if (origin == ma_seek_origin_current) {
        target = stream->cursor + offset;
    } else if (origin == ma_seek_origin_end) {
        target = stream->totalBytes + offset;
    } else {
        target = offset;
    }

    if (target < 0) {
        return MA_INVALID_ARGS;
    }
    if (!stream->onSeek(target)) {
        return MA_IO_ERROR;
    }

    stream->cursor = target;
    return MA_SUCCESS;
}

static ma_result nut_stream_on_tell(ma_vfs* pVFS, ma_vfs_file file, ma_int64* pCursor)
{
    struct nut_stream* stream = (struct nut_stream*)file;

    (void)pVFS;

    if (stream == NULL || pCursor == NULL) {
        return MA_INVALID_ARGS;
    }
    *pCursor = stream->cursor;
    return MA_SUCCESS;
}

static ma_result nut_stream_on_info(ma_vfs* pVFS, ma_vfs_file file, ma_file_info* pInfo)
{
    struct nut_stream* stream = (struct nut_stream*)file;

    (void)pVFS;

    if (stream == NULL || pInfo == NULL) {
        return MA_INVALID_ARGS;
    }
    pInfo->sizeInBytes = (ma_uint64)stream->totalBytes;
    return MA_SUCCESS;
}

NUT_API nut_decoder* nut_decoder_open_stream(nut_read_proc onRead,
                                             nut_seek_proc onSeek,
                                             long long totalBytes,
                                             const char* utf8Hint)
{
    nut_decoder* decoder;
    struct nut_stream* stream;
    ma_decoder_config config;
    const char* hint;

    if (onRead == NULL || onSeek == NULL || totalBytes <= 0) {
        return NULL;
    }

    /*
     * **空のパスは受け付けられない**（ma_decoder__preinit_vfs が MA_INVALID_ARGS を返す）。
     * 拡張子が分からないときは総当たりに任せる。
     */
    hint = (utf8Hint == NULL || utf8Hint[0] == '\0') ? "stream" : utf8Hint;

    decoder = (nut_decoder*)calloc(1, sizeof(nut_decoder));
    if (decoder == NULL) {
        return NULL;
    }

    stream = (struct nut_stream*)calloc(1, sizeof(struct nut_stream));
    if (stream == NULL) {
        free(decoder);
        return NULL;
    }

    stream->cb.onOpen  = nut_stream_on_open;
    stream->cb.onOpenW = nut_stream_on_open_w;
    stream->cb.onClose = nut_stream_on_close;
    stream->cb.onRead  = nut_stream_on_read;
    stream->cb.onWrite = nut_stream_on_write;
    stream->cb.onSeek  = nut_stream_on_seek;
    stream->cb.onTell  = nut_stream_on_tell;
    stream->cb.onInfo  = nut_stream_on_info;
    stream->onRead     = onRead;
    stream->onSeek     = onSeek;
    stream->totalBytes = totalBytes;
    stream->cursor     = 0;

    /* ファイルから開くときと同じ。f32 固定・レートとチャンネル数は元のまま。 */
    config = ma_decoder_config_init(ma_format_f32, 0, 0);

    if (ma_decoder_init_vfs((ma_vfs*)stream, hint, &config, &decoder->decoder) != MA_SUCCESS) {
        free(stream);
        free(decoder);
        return NULL;
    }

    decoder->stream = stream;
    return decoder;
}

NUT_API int nut_decoder_sample_rate(nut_decoder* decoder)
{
    return (decoder == NULL) ? 0 : (int)decoder->decoder.outputSampleRate;
}

NUT_API int nut_decoder_channels(nut_decoder* decoder)
{
    return (decoder == NULL) ? 0 : (int)decoder->decoder.outputChannels;
}

NUT_API long long nut_decoder_total_frames(nut_decoder* decoder)
{
    ma_uint64 length = 0;

    if (decoder == NULL) {
        return 0;
    }
    if (ma_decoder_get_length_in_pcm_frames(&decoder->decoder, &length) != MA_SUCCESS) {
        return 0; /* 長さの分からない音源はある。致命的ではない。 */
    }
    return (long long)length;
}

NUT_API int nut_decoder_read(nut_decoder* decoder, float* interleaved, int frameCount)
{
    ma_uint64 read = 0;

    if (decoder == NULL || interleaved == NULL || frameCount <= 0) {
        return 0;
    }

    if (ma_decoder_read_pcm_frames(&decoder->decoder, interleaved,
                                   (ma_uint64)frameCount, &read) != MA_SUCCESS) {
        return (int)read; /* 途中まで読めていることがある */
    }
    return (int)read;
}

NUT_API int nut_decoder_seek(nut_decoder* decoder, long long frame)
{
    if (decoder == NULL || frame < 0) {
        return 0;
    }
    return ma_decoder_seek_to_pcm_frame(&decoder->decoder, (ma_uint64)frame) == MA_SUCCESS;
}

NUT_API void nut_decoder_close(nut_decoder* decoder)
{
    if (decoder == NULL) {
        return;
    }
    /* uninit の中から onClose / onSeek が呼ばれる。器を先に free しないこと。 */
    ma_decoder_uninit(&decoder->decoder);
    free(decoder->stream);
    free(decoder);
}

/* ---- 版 -------------------------------------------------------------- */

NUT_API const char* nut_version(void)
{
    return "nutaudio/1 miniaudio/" MA_VERSION_STRING;
}
