/*
 * nutwasapi — 排他モードの WASAPI を自前で叩く層（docs/adr/0050）。
 *
 * **miniaudio を使わない。** miniaudio の排他モードは Windows のサウンド設定の
 * 「既定の形式」を無条件に使い、要求したレートを見ない（miniaudio.h:22102
 * "In exclusive mode on desktop we always use the backend's native format."）。
 * 結果として、要求と違うレートで開いて内部でリサンプルする。
 * これではビットパーフェクトにならない（docs/adr/0049 の実測）。
 *
 * ここは**要求した形式でしか開かない。** 機器が扱えなければ失敗を返す。
 * 黙って別の形式で開くことをしないのが、この層の存在理由。
 *
 * **miniaudio.h を include しない翻訳単位に置くこと。**
 * miniaudio は COM の宣言を自前で持っており、本物のヘッダと衝突する。
 */
#ifndef NUTWASAPI_H
#define NUTWASAPI_H

#ifdef __cplusplus
extern "C" {
#endif

typedef struct nut_wasapi nut_wasapi;

/*
 * 開き方（docs/adr/0052）。
 *
 * 共有は Windows のエンジンを通るが、`AUDCLNT_STREAMOPTIONS_RAW` で
 * APO（音の効果）を迂回する。**エンジンの形式には触らない**ので、
 * 他のアプリと同居できる。
 *
 * 音源のレートが Windows の「既定の形式」と一致し、かつ主音量が 1.0 なら、
 * 共有のままビットパーフェクトになる。一致しなければエンジンが変換する。
 */
#define NUT_WASAPI_SHARED    0
#define NUT_WASAPI_EXCLUSIVE 1

/*
 * 鳴らす標本を取りに行く呼び出し。**排他モードの再生スレッドから呼ばれる。**
 *
 * 32bit float のインターリーブを frameCount ぶん埋めること。
 * 足りなければ無音で埋める責任は呼ばれた側にある。
 */
typedef void (*nut_wasapi_fill)(void* userData, float* interleaved, int frameCount);

/* 開けた形式。**要求と一致していることが呼び出し側の関心事。** */
typedef struct {
    int sampleRate;
    int channels;
    /* 機器へ渡している量子化ビット数。24 なら 24bit のまま届いている。 */
    int bits;
    /* 32bit float で渡しているなら 1。 */
    int isFloat;
    /* デバイスのバッファ長（フレーム）。先詰めの目安に使う。 */
    int bufferFrames;

    /* 排他で開けたなら 1。共有（RAW）なら 0。 */
    int isExclusive;

    /*
     * APO を迂回できたなら 1（docs/adr/0052）。
     * 排他モードはそもそもエンジンを通らないので常に 1。
     * **0 なら Windows の音の効果が乗っている**＝ビットパーフェクトではない。
     */
    int isRaw;

    /*
     * エンジンに変換させているなら 1（`AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM`）。
     * **1 ならビットパーフェクトではない。** 音源のレートを混合形式が
     * 受け入れなかったときに、鳴らないより鳴らす方を選んだ印。
     */
    int isConverted;

    /*
     * **機器（エンジン）が実際に受け取っている形式。**
     *
     * 共有モードでは [sampleRate] と違うことがある。こちらが音源と一致して
     * いることが、ビットパーフェクトを謳える根拠になる（docs/adr/0049）。
     * 排他モードでは [sampleRate] / [bits] と同じ。
     */
    int deviceSampleRate;
    int deviceBits;
} nut_wasapi_format;

/*
 * 開く。**shareMode が [NUT_WASAPI_EXCLUSIVE] なら要求どおりの形式で
 * 開けなければ NULL。** 共有は開けるところまで粘り、
 * 何を諦めたかを [nut_wasapi_format] に残す。
 *
 * utf16DeviceId が NULL なら既定の再生デバイス。
 * 開いた時点では回さない。[nut_wasapi_start] を呼ぶまで無音。
 */
nut_wasapi* nut_wasapi_open(const wchar_t* utf16DeviceId,
                            int sampleRate, int channels, int shareMode,
                            nut_wasapi_fill fill, void* userData,
                            nut_wasapi_format* outFormat);

/*
 * 機器（エンジン）の混合形式を読む。成功なら 1（docs/adr/0052）。
 *
 * **開かずに読める。** 共有モードではエンジンがすべてをこの形式へ揃えてから
 * 機器へ渡すので、これが「機器が受け取っている形式」になる。
 *
 * miniaudio 任せの共有モードでも要る。あちらが報告する `internalSampleRate` は
 * **miniaudio が書いている形式**であって、機器が受け取る形式ではない
 * （`AUTOCONVERTPCM` でエンジンに変換させているため）。
 *
 * utf16DeviceId が NULL なら既定の再生デバイス。
 */
int nut_wasapi_mix_format(const wchar_t* utf16DeviceId, int* outSampleRate, int* outBits);

/*
 * 機器の主音量（0.0〜1.0）。取れなければ負（docs/adr/0052）。
 *
 * **共有モードでは 1.0 でなければビットパーフェクトにならない。**
 * エンジンが標本へ音量を掛けてから機器へ渡すため。
 * 排他モードはエンジンを通らないので関係しない。
 */
float nut_wasapi_endpoint_volume(nut_wasapi* wasapi);

/* 回し始める。先詰めが溜まってから呼ぶ。 */
int nut_wasapi_start(nut_wasapi* wasapi);

/* デバイス名を UTF-8 で書き込む。書いた長さ（終端を含まない）を返す。 */
int nut_wasapi_device_name(nut_wasapi* wasapi, char* buffer, int bufferSize);

/*
 * **締切に間に合わなかった回数**（docs/adr/0050 の追記）。
 *
 * リングバッファの枯渇（アンダーラン）とは別物。リングが潤沢でも、
 * 再生スレッドが周期内に `ReleaseBuffer` を返せなければ機器は前の中身を鳴らす。
 * **こちらは Kotlin 側の underruns では見えない。**
 *
 * 判定はイベント間隔が周期の 1.5 倍を超えたかどうか。
 */
long long nut_wasapi_late_events(nut_wasapi* wasapi);

/* 実際に渡されたイベント数。上と併せて割合を出す。 */
long long nut_wasapi_render_events(nut_wasapi* wasapi);

void nut_wasapi_close(nut_wasapi* wasapi);

#ifdef __cplusplus
}
#endif

#endif /* NUTWASAPI_H */
