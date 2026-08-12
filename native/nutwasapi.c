/*
 * nutwasapi の実装。設計の意図は nutwasapi.h を参照（docs/adr/0050）。
 *
 * **miniaudio.h を include しない。** miniaudio は COM の宣言を自前で持っており、
 * 本物の mmdeviceapi.h / audioclient.h と衝突する。
 */

/*
 * **C から COM を呼ぶには COBJMACROS が要る。**
 * これが無いと `IAudioClient_Initialize(...)` が関数呼び出しとして扱われ、
 * リンク時にしか分からない形で落ちる（実際に踏んだ）。
 */
#define COBJMACROS

#include <windows.h>
#include <mmreg.h>
#include <mmdeviceapi.h>
#include <audioclient.h>
#include <endpointvolume.h>
#include <avrt.h>
#include <stdlib.h>
#include <string.h>

#include "nutwasapi.h"

/*
 * GUID は自前で持つ。`initguid.h` は include の順序に敏感で、
 * 取り違えるとリンク時にしか分からない。**値を直接書く方が読みやすい。**
 */
static const CLSID NUT_CLSID_MMDeviceEnumerator =
    {0xBCDE0395, 0xE52F, 0x467C, {0x8E, 0x3D, 0xC4, 0x57, 0x92, 0x91, 0x69, 0x2E}};
static const IID NUT_IID_IMMDeviceEnumerator =
    {0xA95664D2, 0x9614, 0x4F35, {0xA7, 0x46, 0xDE, 0x8D, 0xB6, 0x36, 0x17, 0xE6}};
static const IID NUT_IID_IAudioClient =
    {0x1CB9AD4C, 0xDBFA, 0x4C32, {0xB1, 0x78, 0xC2, 0xF5, 0x68, 0xA7, 0x03, 0xB2}};
static const IID NUT_IID_IAudioRenderClient =
    {0xF294ACFC, 0x3146, 0x4483, {0xA7, 0xBF, 0xAD, 0xDC, 0xA7, 0xC2, 0x60, 0xE2}};

/* 共有モードで RAW を要求するために要る（docs/adr/0052）。 */
static const IID NUT_IID_IAudioClient2 =
    {0x726778CD, 0xF60A, 0x4EDA, {0x82, 0xDE, 0xE4, 0x76, 0x10, 0xCD, 0x78, 0xAA}};

/* 主音量を読むだけに使う。**書かない。** */
static const IID NUT_IID_IAudioEndpointVolume =
    {0x5CDF2C82, 0x841E, 0x4546, {0x97, 0x22, 0x0C, 0xF7, 0x40, 0x78, 0x22, 0x9A}};

static const GUID NUT_SUBTYPE_PCM =
    {0x00000001, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}};
static const GUID NUT_SUBTYPE_IEEE_FLOAT =
    {0x00000003, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}};

static const PROPERTYKEY NUT_PKEY_Device_FriendlyName =
    {{0xA45C254E, 0xDF1C, 0x4EFD, {0x80, 0x20, 0x67, 0xD1, 0x46, 0xA8, 0x50, 0xE0}}, 14};

struct nut_wasapi {
    IMMDevice* device;
    IAudioClient* client;
    IAudioRenderClient* render;
    HANDLE event;
    HANDLE thread;

    nut_wasapi_fill fill;
    void* userData;

    nut_wasapi_format format;
    /* 機器へ渡す入れ物の幅。24bit 詰めなら 24、24-in-32 なら 32。 */
    int containerBits;

    /* [NUT_WASAPI_SHARED] か [NUT_WASAPI_EXCLUSIVE]。再生スレッドの詰め方が変わる。 */
    int shareMode;

    /* f32 で受け取ってから機器の形式へ写すための作業領域。 */
    float* scratch;

    volatile LONG running;

    /*
     * 締切落ちの計測（docs/adr/0050 の追記）。
     * **再生スレッドだけが書き、外からは読むだけ。** 目安なので厳密な同期はしない。
     */
    volatile long long renderEvents;
    volatile long long lateEvents;
    /* イベント間隔の上限（QPC のカウント）。これを超えたら落としたとみなす。 */
    LONGLONG lateThreshold;

    char name[256];
};

/* ---- 形式の候補 ------------------------------------------------------- */

/*
 * 要求レートのまま、**情報が落ちない順**に試す。
 *
 * 32bit float と 32bit 整数が最優先。24bit 音源はどちらでも完全に収まる。
 * 24bit（3バイト詰め）、24-in-32 と続き、**16bit は最後**。
 * 16bit へ落とすとハイレゾの下位 8bit が消えるので、これが選ばれた時点で
 * ビットパーフェクトではない（呼び出し側が bits を見て判断できる）。
 */
static void nut_fill_format(WAVEFORMATEXTENSIBLE* wf, int sampleRate, int channels,
                            int containerBits, int validBits, int isFloat)
{
    memset(wf, 0, sizeof(*wf));
    wf->Format.wFormatTag      = WAVE_FORMAT_EXTENSIBLE;
    wf->Format.nChannels       = (WORD)channels;
    wf->Format.nSamplesPerSec  = (DWORD)sampleRate;
    wf->Format.wBitsPerSample  = (WORD)containerBits;
    wf->Format.nBlockAlign     = (WORD)(channels * containerBits / 8);
    wf->Format.nAvgBytesPerSec = (DWORD)sampleRate * wf->Format.nBlockAlign;
    wf->Format.cbSize          = sizeof(WAVEFORMATEXTENSIBLE) - sizeof(WAVEFORMATEX);

    wf->Samples.wValidBitsPerSample = (WORD)validBits;
    wf->dwChannelMask = (channels == 1) ? SPEAKER_FRONT_CENTER
                                        : (SPEAKER_FRONT_LEFT | SPEAKER_FRONT_RIGHT);
    wf->SubFormat = isFloat ? NUT_SUBTYPE_IEEE_FLOAT : NUT_SUBTYPE_PCM;
}

typedef struct {
    int containerBits;
    int validBits;
    int isFloat;
} nut_format_candidate;

static const nut_format_candidate NUT_CANDIDATES[] = {
    {32, 32, 1}, /* float32。DSP がそのまま渡せる */
    {32, 32, 0}, /* 32bit 整数 */
    {32, 24, 0}, /* 24-in-32 */
    {24, 24, 0}, /* 24bit 詰め */
    {16, 16, 0}, /* ここが選ばれたら BP ではない */
};

#define NUT_CANDIDATE_COUNT (sizeof(NUT_CANDIDATES) / sizeof(NUT_CANDIDATES[0]))

/*
 * 周期の余裕（docs/adr/0050）。既定の何倍を先に試すか。
 * **音楽再生に低遅延は要らない。** 途切れない方が大事。
 */
#define NUT_PERIOD_MULTIPLIER 4

/* 下限 40ms（100ns 単位）。既定周期が極端に短い機器でもここまで広げる。 */
#define NUT_MIN_PERIOD_100NS 400000

/* ---- f32 から機器の形式へ --------------------------------------------- */

/*
 * **2^(n-1) 倍して丸めずに切り出す。**
 *
 * デコーダは整数標本を `x / 2^(n-1)` で f32 にしている（miniaudio の
 * `ma_pcm_s24_to_f32` 等）。同じ係数を掛け戻せば元の整数がそのまま戻る。
 * 別の係数（2^(n-1) - 1）を使うと1未満の誤差が乗り、ビットパーフェクトが崩れる。
 */
static LONG nut_scale(float sample, double scale, LONG minimum, LONG maximum)
{
    double scaled = (double)sample * scale;
    if (scaled >= (double)maximum) {
        return maximum;
    }
    if (scaled <= (double)minimum) {
        return minimum;
    }
    return (LONG)scaled;
}

static void nut_convert(const float* source, BYTE* destination, UINT32 sampleCount,
                        int containerBits, int isFloat)
{
    UINT32 i;

    if (isFloat) {
        memcpy(destination, source, (size_t)sampleCount * sizeof(float));
        return;
    }

    if (containerBits == 32) {
        LONG* out = (LONG*)destination;
        for (i = 0; i < sampleCount; ++i) {
            out[i] = nut_scale(source[i], 2147483648.0, -2147483647L - 1, 2147483647L);
        }
        return;
    }

    if (containerBits == 24) {
        for (i = 0; i < sampleCount; ++i) {
            LONG value = nut_scale(source[i], 8388608.0, -8388608L, 8388607L);
            destination[i * 3 + 0] = (BYTE)(value & 0xFF);
            destination[i * 3 + 1] = (BYTE)((value >> 8) & 0xFF);
            destination[i * 3 + 2] = (BYTE)((value >> 16) & 0xFF);
        }
        return;
    }

    {
        short* out = (short*)destination;
        for (i = 0; i < sampleCount; ++i) {
            out[i] = (short)nut_scale(source[i], 32768.0, -32768L, 32767L);
        }
    }
}

/* ---- 再生スレッド ----------------------------------------------------- */

/*
 * **ここがリアルタイムスレッド。** 割り当てもロックも JVM 呼び出しもしない。
 * 取りに行くのは呼び出し側のリングバッファだけ（nutaudio.c）。
 */
static DWORD WINAPI nut_render_thread(LPVOID parameter)
{
    nut_wasapi* wasapi = (nut_wasapi*)parameter;
    DWORD taskIndex = 0;
    HANDLE task;
    LARGE_INTEGER previous;

    CoInitializeEx(NULL, COINIT_MULTITHREADED);
    previous.QuadPart = 0;

    /*
     * 音声用の優先度をもらう（docs/adr/0050 の追記）。
     *
     * **`AvSetMmThreadCharacteristics` だけでは足りなかった。**
     * これは MMCSS の枠に入れるだけで、枠の中の優先度は既定（NORMAL）のまま。
     * 実測で 2 秒に1回ほど 40ms の締切に落ちていた。
     *
     * `AVRT_PRIORITY_CRITICAL` まで上げ、取れなければ素の優先度も上げておく。
     * どちらも失敗しても鳴ることは鳴る（落ちる回数が増えるだけ）。
     */
    task = AvSetMmThreadCharacteristicsW(L"Pro Audio", &taskIndex);
    if (task != NULL) {
        AvSetMmThreadPriority(task, AVRT_PRIORITY_CRITICAL);
    } else {
        SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_TIME_CRITICAL);
    }

    while (InterlockedCompareExchange(&wasapi->running, 1, 1) == 1) {
        BYTE* buffer = NULL;
        UINT32 frames = (UINT32)wasapi->format.bufferFrames;

        if (WaitForSingleObject(wasapi->event, 2000) != WAIT_OBJECT_0) {
            continue;
        }
        if (InterlockedCompareExchange(&wasapi->running, 1, 1) != 1) {
            break;
        }

        /*
         * **共有モードは空いた分だけしか書けない**（docs/adr/0052）。
         *
         * 排他モードはイベントが来た時点でバッファが空なので全部書けるが、
         * 共有はエンジンが読み出した分だけが空く。全長を要求すると
         * `AUDCLNT_E_BUFFER_TOO_LARGE` で毎回失敗し、**無音になる。**
         */
        if (wasapi->shareMode == NUT_WASAPI_SHARED) {
            UINT32 padding = 0;
            if (FAILED(IAudioClient_GetCurrentPadding(wasapi->client, &padding))) {
                continue;
            }
            if (padding >= frames) {
                continue;
            }
            frames -= padding;
        }

        if (FAILED(IAudioRenderClient_GetBuffer(wasapi->render, frames, &buffer))) {
            /* 取れないのも締切落ちと同じ結果になる（機器は前の中身を鳴らす）。 */
            wasapi->lateEvents += 1;
            continue;
        }

        /* **間隔を見る。** 周期の 1.5 倍を超えていたら1回ぶん落としている。 */
        {
            LARGE_INTEGER now;
            QueryPerformanceCounter(&now);
            if (previous.QuadPart != 0 &&
                (now.QuadPart - previous.QuadPart) > wasapi->lateThreshold) {
                wasapi->lateEvents += 1;
            }
            previous = now;
        }
        wasapi->renderEvents += 1;

        wasapi->fill(wasapi->userData, wasapi->scratch, (int)frames);
        nut_convert(wasapi->scratch, buffer,
                    frames * (UINT32)wasapi->format.channels,
                    wasapi->containerBits, wasapi->format.isFloat);

        IAudioRenderClient_ReleaseBuffer(wasapi->render, frames, 0);
    }

    if (task != NULL) {
        AvRevertMmThreadCharacteristics(task);
    }
    CoUninitialize();
    return 0;
}

/* ---- 開く ------------------------------------------------------------- */

static void nut_read_name(nut_wasapi* wasapi)
{
    IPropertyStore* store = NULL;
    PROPVARIANT value;

    wasapi->name[0] = '\0';
    if (FAILED(IMMDevice_OpenPropertyStore(wasapi->device, STGM_READ, &store))) {
        return;
    }

    PropVariantInit(&value);
    if (SUCCEEDED(IPropertyStore_GetValue(store, &NUT_PKEY_Device_FriendlyName, &value)) &&
        value.vt == VT_LPWSTR) {
        WideCharToMultiByte(CP_UTF8, 0, value.pwszVal, -1,
                            wasapi->name, (int)sizeof(wasapi->name), NULL, NULL);
    }
    PropVariantClear(&value);
    IPropertyStore_Release(store);
}

/*
 * 要求レートのまま扱える形式を探す。見つからなければ 0。
 *
 * **問い合わせ先は開くモードと同じでなければ意味が無い。** 排他で開くのに
 * 共有で聞いても通ってしまう。
 *
 * 共有モードで `S_OK` が返るのは**エンジンの混合形式と一致したときだけ**。
 * つまりここが通れば、音源のレートが Windows の「既定の形式」と揃っている。
 */
static int nut_choose_format(IAudioClient* client, int sampleRate, int channels, int shareMode,
                             WAVEFORMATEXTENSIBLE* chosen, nut_format_candidate* used)
{
    AUDCLNT_SHAREMODE share = (shareMode == NUT_WASAPI_EXCLUSIVE)
                                  ? AUDCLNT_SHAREMODE_EXCLUSIVE
                                  : AUDCLNT_SHAREMODE_SHARED;
    size_t i;

    for (i = 0; i < NUT_CANDIDATE_COUNT; ++i) {
        WAVEFORMATEXTENSIBLE wf;
        WAVEFORMATEX* closest = NULL;
        HRESULT hr;

        nut_fill_format(&wf, sampleRate, channels,
                        NUT_CANDIDATES[i].containerBits,
                        NUT_CANDIDATES[i].validBits,
                        NUT_CANDIDATES[i].isFloat);

        hr = IAudioClient_IsFormatSupported(client, share, (const WAVEFORMATEX*)&wf, &closest);

        /* **共有モードは「近い形式」を確保して返してくる。** 使わなくても解放する。 */
        if (closest != NULL) {
            CoTaskMemFree(closest);
        }
        if (hr == S_OK) {
            *chosen = wf;
            *used = NUT_CANDIDATES[i];
            return 1;
        }
    }
    return 0;
}

/*
 * 共有モードで**エンジンの加工（APO）を外す**（docs/adr/0052 決定2）。
 *
 * **`AUDCLNT_STREAMOPTIONS_MATCH_FORMAT` は使わない。**
 * あれを立てるとエンジンの混合形式が音源のレートへ寄り、確かに機器へは
 * 音源のレートが届く。**が、実測すると他のアプリが鳴らせなくなった。**
 * 名前が共有でも中身が占有になる。占有したいなら排他モードがあるので、
 * ここでそれをやる理由が無い（決定2 の却下理由）。
 *
 * この関数がやるのは APO の迂回だけ。**エンジンの形式には触らない。**
 * 音源のレートが混合形式と一致していればビットパーフェクトが成立し、
 * していなければ変換が挟まる。どちらなのかは呼び出し側が申告する。
 *
 * 返すのは RAW が通ったかどうか。**Initialize より前に呼ぶこと。**
 */
static int nut_request_raw(IAudioClient* client)
{
    IAudioClient2* client2 = NULL;
    AudioClientProperties properties;
    int granted = 0;

    if (FAILED(IAudioClient_QueryInterface(client, &NUT_IID_IAudioClient2, (void**)&client2))) {
        return 0;
    }

    memset(&properties, 0, sizeof(properties));
    properties.cbSize = sizeof(properties);
    properties.bIsOffload = FALSE;
    properties.eCategory = AudioCategory_Media;
    properties.Options = AUDCLNT_STREAMOPTIONS_RAW;

    if (SUCCEEDED(IAudioClient2_SetClientProperties(client2, &properties))) {
        granted = 1;
    }

    IAudioClient2_Release(client2);
    return granted;
}

/*
 * 初期化する。**バッファ長が合わないと言われたら、言われた長さで開き直す。**
 * `AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED` は排他モードでよく出る。
 */
static HRESULT nut_initialize(nut_wasapi* wasapi, IMMDevice* device,
                              const WAVEFORMATEXTENSIBLE* format,
                              REFERENCE_TIME period)
{
    HRESULT hr;

    /*
     * **共有モードは周期を指定できない。** `hnsPeriodicity` は 0 でなければ
     * `AUDCLNT_E_INVALID_DEVICE_PERIOD` になる。バッファ長だけを渡す。
     * バッファ長の端数調整（`BUFFER_SIZE_NOT_ALIGNED`）も排他だけの話。
     */
    if (wasapi->shareMode == NUT_WASAPI_SHARED) {
        return IAudioClient_Initialize(wasapi->client, AUDCLNT_SHAREMODE_SHARED,
                                       AUDCLNT_STREAMFLAGS_EVENTCALLBACK,
                                       period, 0,
                                       (const WAVEFORMATEX*)format, NULL);
    }

    hr = IAudioClient_Initialize(wasapi->client, AUDCLNT_SHAREMODE_EXCLUSIVE,
                                 AUDCLNT_STREAMFLAGS_EVENTCALLBACK,
                                 period, period,
                                 (const WAVEFORMATEX*)format, NULL);
    if (hr != AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED) {
        return hr;
    }

    {
        UINT32 aligned = 0;
        REFERENCE_TIME adjusted;

        if (FAILED(IAudioClient_GetBufferSize(wasapi->client, &aligned)) || aligned == 0) {
            return hr;
        }
        adjusted = (REFERENCE_TIME)((10000.0 * 1000 / format->Format.nSamplesPerSec * aligned) + 0.5);

        /* 一度捨てて作り直す。同じ client は初期化し直せない。 */
        IAudioClient_Release(wasapi->client);
        wasapi->client = NULL;
        if (FAILED(IMMDevice_Activate(device, &NUT_IID_IAudioClient, CLSCTX_ALL, NULL,
                                      (void**)&wasapi->client))) {
            return hr;
        }
        return IAudioClient_Initialize(wasapi->client, AUDCLNT_SHAREMODE_EXCLUSIVE,
                                       AUDCLNT_STREAMFLAGS_EVENTCALLBACK,
                                       adjusted, adjusted,
                                       (const WAVEFORMATEX*)format, NULL);
    }
}

/*
 * 混合形式に合わせられなかったときの逃げ道（docs/adr/0052）。
 *
 * `AUTOCONVERTPCM` を立てるとエンジンが変換してくれるので、こちらは
 * 音源のレートのまま書ける。**ビットパーフェクトではない**が、
 * 鳴らないよりは鳴らす。呼び出し側へは `isConverted` で伝える。
 */
static HRESULT nut_initialize_converted(nut_wasapi* wasapi,
                                        const WAVEFORMATEXTENSIBLE* format,
                                        REFERENCE_TIME buffer)
{
    return IAudioClient_Initialize(
        wasapi->client, AUDCLNT_SHAREMODE_SHARED,
        AUDCLNT_STREAMFLAGS_EVENTCALLBACK |
            AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM |
            AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY,
        buffer, 0, (const WAVEFORMATEX*)format, NULL);
}

/*
 * client を作り直す。**Initialize 済みの client は初期化し直せない。**
 *
 * 作り直すと `SetClientProperties` も消えるので、RAW の要求を付け直す。
 * ここを忘れると**再試行の経路だけ APO が乗る**という、鳴りはするが
 * 気づきにくい不具合になる。
 */
static int nut_reactivate(nut_wasapi* wasapi)
{
    if (wasapi->client != NULL) {
        IAudioClient_Release(wasapi->client);
        wasapi->client = NULL;
    }
    if (FAILED(IMMDevice_Activate(wasapi->device, &NUT_IID_IAudioClient, CLSCTX_ALL, NULL,
                                  (void**)&wasapi->client))) {
        return 0;
    }
    if (wasapi->shareMode == NUT_WASAPI_SHARED) {
        wasapi->format.isRaw = nut_request_raw(wasapi->client);
    }
    return 1;
}

/* 混合形式の構造体から、レートと有効ビット数を取り出す。 */
static void nut_take_mix_format(const WAVEFORMATEX* mix, int* outSampleRate, int* outBits)
{
    *outSampleRate = (int)mix->nSamplesPerSec;
    *outBits = (int)mix->wBitsPerSample;

    if (mix->wFormatTag == WAVE_FORMAT_EXTENSIBLE &&
        mix->cbSize >= sizeof(WAVEFORMATEXTENSIBLE) - sizeof(WAVEFORMATEX)) {
        WORD valid = ((const WAVEFORMATEXTENSIBLE*)mix)->Samples.wValidBitsPerSample;
        if (valid > 0) {
            *outBits = (int)valid;
        }
    }
}

/*
 * 機器が受け取っている形式を決める（docs/adr/0052）。
 *
 * 共有モードでは**エンジンの混合形式がそれ**。エンジンがすべてをその形式へ
 * 揃えてから機器へ渡すので、こちらが何を書いていようと機器はこれを受け取る。
 *
 * `MATCH_FORMAT` を使っていた頃はこれが答にならなかった
 * （`GetMixFormat` はサウンド設定の「既定の形式」を返し続け、合わせてもらった
 * 後も古い値のままだった）。**いまは形式に触らないので、素直に読める。**
 */
static void nut_read_device_format(nut_wasapi* wasapi)
{
    WAVEFORMATEX* mix = NULL;

    if (wasapi->shareMode == NUT_WASAPI_EXCLUSIVE) {
        wasapi->format.deviceSampleRate = wasapi->format.sampleRate;
        wasapi->format.deviceBits = wasapi->format.bits;
        return;
    }

    if (FAILED(IAudioClient_GetMixFormat(wasapi->client, &mix)) || mix == NULL) {
        /* 読めないなら**分からないと言う。** 一致していることにしない。 */
        wasapi->format.deviceSampleRate = 0;
        wasapi->format.deviceBits = 0;
        return;
    }

    nut_take_mix_format(mix, &wasapi->format.deviceSampleRate, &wasapi->format.deviceBits);
    CoTaskMemFree(mix);
}

int nut_wasapi_mix_format(const wchar_t* utf16DeviceId, int* outSampleRate, int* outBits)
{
    IMMDeviceEnumerator* enumerator = NULL;
    IMMDevice* device = NULL;
    IAudioClient* client = NULL;
    WAVEFORMATEX* mix = NULL;
    HRESULT hr;

    if (outSampleRate == NULL || outBits == NULL) {
        return 0;
    }
    *outSampleRate = 0;
    *outBits = 0;

    CoInitializeEx(NULL, COINIT_MULTITHREADED);

    if (FAILED(CoCreateInstance(&NUT_CLSID_MMDeviceEnumerator, NULL, CLSCTX_ALL,
                                &NUT_IID_IMMDeviceEnumerator, (void**)&enumerator))) {
        return 0;
    }

    hr = (utf16DeviceId != NULL && utf16DeviceId[0] != L'\0')
             ? IMMDeviceEnumerator_GetDevice(enumerator, utf16DeviceId, &device)
             : IMMDeviceEnumerator_GetDefaultAudioEndpoint(enumerator, eRender, eConsole, &device);
    IMMDeviceEnumerator_Release(enumerator);
    if (FAILED(hr)) {
        return 0;
    }

    hr = IMMDevice_Activate(device, &NUT_IID_IAudioClient, CLSCTX_ALL, NULL, (void**)&client);
    if (SUCCEEDED(hr)) {
        if (SUCCEEDED(IAudioClient_GetMixFormat(client, &mix)) && mix != NULL) {
            nut_take_mix_format(mix, outSampleRate, outBits);
            CoTaskMemFree(mix);
        }
        IAudioClient_Release(client);
    }
    IMMDevice_Release(device);

    return (*outSampleRate > 0) ? 1 : 0;
}

nut_wasapi* nut_wasapi_open(const wchar_t* utf16DeviceId,
                            int sampleRate, int channels, int shareMode,
                            nut_wasapi_fill fill, void* userData,
                            nut_wasapi_format* outFormat)
{
    nut_wasapi* wasapi;
    IMMDeviceEnumerator* enumerator = NULL;
    WAVEFORMATEXTENSIBLE format;
    nut_format_candidate candidate;
    REFERENCE_TIME defaultPeriod = 0;
    REFERENCE_TIME minimumPeriod = 0;
    REFERENCE_TIME period = 0;
    UINT32 bufferFrames = 0;
    HRESULT hr;

    if (fill == NULL || sampleRate <= 0 || channels <= 0) {
        return NULL;
    }

    CoInitializeEx(NULL, COINIT_MULTITHREADED);

    wasapi = (nut_wasapi*)calloc(1, sizeof(nut_wasapi));
    if (wasapi == NULL) {
        return NULL;
    }
    wasapi->fill = fill;
    wasapi->userData = userData;
    wasapi->shareMode = (shareMode == NUT_WASAPI_EXCLUSIVE) ? NUT_WASAPI_EXCLUSIVE
                                                            : NUT_WASAPI_SHARED;

    if (FAILED(CoCreateInstance(&NUT_CLSID_MMDeviceEnumerator, NULL, CLSCTX_ALL,
                                &NUT_IID_IMMDeviceEnumerator, (void**)&enumerator))) {
        free(wasapi);
        return NULL;
    }

    hr = (utf16DeviceId != NULL && utf16DeviceId[0] != L'\0')
             ? IMMDeviceEnumerator_GetDevice(enumerator, utf16DeviceId, &wasapi->device)
             : IMMDeviceEnumerator_GetDefaultAudioEndpoint(enumerator, eRender, eConsole,
                                                           &wasapi->device);
    IMMDeviceEnumerator_Release(enumerator);
    if (FAILED(hr)) {
        nut_wasapi_close(wasapi);
        return NULL;
    }

    if (FAILED(IMMDevice_Activate(wasapi->device, &NUT_IID_IAudioClient, CLSCTX_ALL, NULL,
                                  (void**)&wasapi->client))) {
        nut_wasapi_close(wasapi);
        return NULL;
    }

    /* **共有モードは Initialize より前に RAW を要求する**（docs/adr/0052）。 */
    wasapi->format.isRaw = (wasapi->shareMode == NUT_WASAPI_EXCLUSIVE)
                               ? 1
                               : nut_request_raw(wasapi->client);

    /*
     * **要求レートのまま扱える形式を探す。**
     *
     * 排他は見つからなければここで諦める（黙って別の形式で開かないのが
     * この層の存在理由）。共有は見つからなくてもエンジンに変換させて鳴らし、
     * ビットパーフェクトでないことを `isConverted` で申告する。
     */
    if (!nut_choose_format(wasapi->client, sampleRate, channels, wasapi->shareMode,
                           &format, &candidate)) {
        if (wasapi->shareMode == NUT_WASAPI_EXCLUSIVE) {
            nut_wasapi_close(wasapi);
            return NULL;
        }
        /* 変換させるなら、こちらが渡す形は無損失の float32 でよい。 */
        candidate = NUT_CANDIDATES[0];
        nut_fill_format(&format, sampleRate, channels,
                        candidate.containerBits, candidate.validBits, candidate.isFloat);
        wasapi->format.isConverted = 1;
    }

    IAudioClient_GetDevicePeriod(wasapi->client, &defaultPeriod, &minimumPeriod);

    /*
     * **既定の周期そのままでは短すぎる**（docs/adr/0050 の追記）。
     *
     * 排他モードの既定周期は 10ms 前後で、しかも
     * `hnsBufferDuration == hnsPeriodicity` が要求されるため、
     * バッファもその長さになる。ローカル再生では持つが、
     * **ストリーミングと先読みを同時に回すと取りこぼして一定間隔で途切れた。**
     *
     * 音楽再生に低遅延は要らない。余裕のある周期を先に試し、
     * 断られたら既定へ戻す。
     */
    {
        REFERENCE_TIME comfortable = defaultPeriod * NUT_PERIOD_MULTIPLIER;
        int converted = wasapi->format.isConverted;
        HRESULT init;

        if (comfortable < NUT_MIN_PERIOD_100NS) {
            comfortable = NUT_MIN_PERIOD_100NS;
        }

        period = comfortable;
        init = converted ? nut_initialize_converted(wasapi, &format, comfortable)
                         : nut_initialize(wasapi, wasapi->device, &format, comfortable);

        if (FAILED(init)) {
            /*
             * **client を作り直してから再試行する。**
             * 一度 Initialize を呼んだ client を使い回すのは筋が悪く、
             * 断られた理由によっては次も同じ結果になる。
             */
            if (!nut_reactivate(wasapi)) {
                nut_wasapi_close(wasapi);
                return NULL;
            }
            period = defaultPeriod;
            init = converted ? nut_initialize_converted(wasapi, &format, defaultPeriod)
                             : nut_initialize(wasapi, wasapi->device, &format, defaultPeriod);
        }

        /*
         * 形式は通ったのに開けなかった。**共有ならエンジンに変換させて鳴らす。**
         * 排他はここで諦める（黙って別の形式で開かない）。
         */
        if (FAILED(init) && !converted && wasapi->shareMode == NUT_WASAPI_SHARED) {
            if (!nut_reactivate(wasapi)) {
                nut_wasapi_close(wasapi);
                return NULL;
            }
            candidate = NUT_CANDIDATES[0];
            nut_fill_format(&format, sampleRate, channels,
                            candidate.containerBits, candidate.validBits, candidate.isFloat);
            period = comfortable;
            init = nut_initialize_converted(wasapi, &format, comfortable);
            if (SUCCEEDED(init)) {
                wasapi->format.isConverted = 1;
            }
        }

        if (FAILED(init)) {
            nut_wasapi_close(wasapi);
            return NULL;
        }
    }

    if (FAILED(IAudioClient_GetBufferSize(wasapi->client, &bufferFrames)) || bufferFrames == 0) {
        nut_wasapi_close(wasapi);
        return NULL;
    }

    wasapi->event = CreateEventW(NULL, FALSE, FALSE, NULL);
    if (wasapi->event == NULL ||
        FAILED(IAudioClient_SetEventHandle(wasapi->client, wasapi->event)) ||
        FAILED(IAudioClient_GetService(wasapi->client, &NUT_IID_IAudioRenderClient,
                                       (void**)&wasapi->render))) {
        nut_wasapi_close(wasapi);
        return NULL;
    }

    wasapi->format.sampleRate   = sampleRate;
    wasapi->format.channels     = channels;
    wasapi->format.bits         = candidate.validBits;
    wasapi->format.isFloat      = candidate.isFloat;
    wasapi->format.bufferFrames = (int)bufferFrames;
    wasapi->format.isExclusive  = (wasapi->shareMode == NUT_WASAPI_EXCLUSIVE) ? 1 : 0;
    wasapi->containerBits       = candidate.containerBits;

    nut_read_device_format(wasapi);

    /*
     * 締切の物差しは**イベントが来る間隔**で決める。その 1.5 倍を超えたら落とした扱い。
     *
     * **排他と共有で間隔が違う。** 排他はこちらが渡した周期ごとに来るが、
     * 共有はバッファ長に関わらずエンジンの既定周期（10ms 前後）ごとに来る。
     * バッファ長で測ると共有だけ物差しが4倍甘くなり、**落ちても 0 と出る。**
     */
    {
        LARGE_INTEGER frequency;
        REFERENCE_TIME eventPeriod =
            (wasapi->shareMode == NUT_WASAPI_EXCLUSIVE) ? period : defaultPeriod;

        QueryPerformanceFrequency(&frequency);
        wasapi->lateThreshold =
            (LONGLONG)((double)frequency.QuadPart * eventPeriod * 1.5 / 10000000.0);
    }

    wasapi->scratch = (float*)malloc((size_t)bufferFrames * channels * sizeof(float));
    if (wasapi->scratch == NULL) {
        nut_wasapi_close(wasapi);
        return NULL;
    }

    nut_read_name(wasapi);

    if (outFormat != NULL) {
        *outFormat = wasapi->format;
    }
    return wasapi;
}

int nut_wasapi_start(nut_wasapi* wasapi)
{
    if (wasapi == NULL || wasapi->thread != NULL) {
        return 0;
    }

    /*
     * **最初の1回は Start の前に埋める**（docs/adr/0050 の追記）。
     *
     * イベント駆動の排他モードは、開始時点でバッファが埋まっていることを前提にしている。
     * 空のまま Start すると、最初の周期ぶんが未定義の中身のまま鳴り、
     * 以降のイベントも1つずれたまま回りうる。
     */
    {
        BYTE* buffer = NULL;
        UINT32 frames = (UINT32)wasapi->format.bufferFrames;

        if (SUCCEEDED(IAudioRenderClient_GetBuffer(wasapi->render, frames, &buffer))) {
            wasapi->fill(wasapi->userData, wasapi->scratch, (int)frames);
            nut_convert(wasapi->scratch, buffer,
                        frames * (UINT32)wasapi->format.channels,
                        wasapi->containerBits, wasapi->format.isFloat);
            IAudioRenderClient_ReleaseBuffer(wasapi->render, frames, 0);
        }
    }

    InterlockedExchange(&wasapi->running, 1);
    wasapi->thread = CreateThread(NULL, 0, nut_render_thread, wasapi, 0, NULL);
    if (wasapi->thread == NULL) {
        InterlockedExchange(&wasapi->running, 0);
        return 0;
    }

    if (FAILED(IAudioClient_Start(wasapi->client))) {
        InterlockedExchange(&wasapi->running, 0);
        SetEvent(wasapi->event);
        WaitForSingleObject(wasapi->thread, 2000);
        CloseHandle(wasapi->thread);
        wasapi->thread = NULL;
        return 0;
    }
    return 1;
}

int nut_wasapi_device_name(nut_wasapi* wasapi, char* buffer, int bufferSize)
{
    size_t length;

    if (wasapi == NULL || buffer == NULL || bufferSize <= 0) {
        return 0;
    }
    length = strlen(wasapi->name);
    if (length >= (size_t)bufferSize) {
        length = (size_t)bufferSize - 1;
    }
    memcpy(buffer, wasapi->name, length);
    buffer[length] = '\0';
    return (int)length;
}

float nut_wasapi_endpoint_volume(nut_wasapi* wasapi)
{
    IAudioEndpointVolume* endpoint = NULL;
    float level = -1.0f;

    if (wasapi == NULL || wasapi->device == NULL) {
        return -1.0f;
    }

    /*
     * **開いたままにしない。** 主音量はユーザーがいつでも動かすので、
     * 開いたときの値を持ち回っても嘘になる。呼ばれるたびに読む。
     */
    if (FAILED(IMMDevice_Activate(wasapi->device, &NUT_IID_IAudioEndpointVolume, CLSCTX_ALL, NULL,
                                  (void**)&endpoint))) {
        return -1.0f;
    }
    if (FAILED(IAudioEndpointVolume_GetMasterVolumeLevelScalar(endpoint, &level))) {
        level = -1.0f;
    }
    IAudioEndpointVolume_Release(endpoint);
    return level;
}

long long nut_wasapi_late_events(nut_wasapi* wasapi)
{
    return (wasapi == NULL) ? 0 : wasapi->lateEvents;
}

long long nut_wasapi_render_events(nut_wasapi* wasapi)
{
    return (wasapi == NULL) ? 0 : wasapi->renderEvents;
}

void nut_wasapi_close(nut_wasapi* wasapi)
{
    if (wasapi == NULL) {
        return;
    }

    if (wasapi->thread != NULL) {
        /* **先にスレッドを畳む。** 回っているうちに解放すると触りに行く。 */
        InterlockedExchange(&wasapi->running, 0);
        SetEvent(wasapi->event);
        WaitForSingleObject(wasapi->thread, 2000);
        CloseHandle(wasapi->thread);
        wasapi->thread = NULL;
    }
    if (wasapi->client != NULL) {
        IAudioClient_Stop(wasapi->client);
    }
    if (wasapi->render != NULL) {
        IAudioRenderClient_Release(wasapi->render);
    }
    if (wasapi->client != NULL) {
        IAudioClient_Release(wasapi->client);
    }
    if (wasapi->device != NULL) {
        IMMDevice_Release(wasapi->device);
    }
    if (wasapi->event != NULL) {
        CloseHandle(wasapi->event);
    }
    free(wasapi->scratch);
    free(wasapi);
}
