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
} nut_wasapi_format;

/*
 * 排他モードで開く。**要求どおりの形式で開けなければ NULL。**
 *
 * utf16DeviceId が NULL なら既定の再生デバイス。
 * 開いた時点では回さない。[nut_wasapi_start] を呼ぶまで無音。
 */
nut_wasapi* nut_wasapi_open(const wchar_t* utf16DeviceId,
                            int sampleRate, int channels,
                            nut_wasapi_fill fill, void* userData,
                            nut_wasapi_format* outFormat);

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
