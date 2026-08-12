/*
 * nutaudio — NutPlayer の Windows 版が使う音声の薄い層。
 *
 * miniaudio の API をそのまま FFM で束縛すると量が多く、構造体のレイアウトにも
 * 依存することになる。ここで **必要な操作だけを平たい関数に畳んで**、
 * Kotlin 側からはポインタ1つと数個の関数だけを見れば済むようにする
 * （docs/adr/0034）。
 *
 * ## スレッドの約束
 *
 *   Kotlin のデコードスレッド        C のリアルタイムスレッド
 *     nut_output_write() ──▶ リングバッファ ──▶ data_callback ──▶ WASAPI
 *
 * **コールバックから JVM を呼び戻さない。** GC のポーズがそのまま音飛びになるため
 * （docs/07-audio-dsp.md §9 の「オーディオスレッドで割り当てをしない」を
 * プロセス境界の外まで延ばした形）。
 *
 * 標本は常に **32bit float のインターリーブ**。EffectChain がその形で扱うため。
 */
#ifndef NUTAUDIO_H
#define NUTAUDIO_H

#ifdef __cplusplus
extern "C" {
#endif

#if defined(_WIN32)
#define NUT_API __declspec(dllexport)
#else
#define NUT_API
#endif

/* nut_output_open の共有方式。docs/adr/0035 の出力モードに対応する。 */
#define NUT_SHARE_SHARED    0
#define NUT_SHARE_EXCLUSIVE 1

/*
 * 共有のまま加工を外す（docs/adr/0052）。
 *
 * [NUT_SHARE_SHARED] と経路が違う。**miniaudio ではなく nutwasapi を通す。**
 * miniaudio は `AUDCLNT_STREAMOPTIONS_RAW` を出さないので、共有で開くと
 * Windows の APO が乗ったままになる。
 */
#define NUT_SHARE_SHARED_BP 2

typedef struct nut_output  nut_output;
typedef struct nut_decoder nut_decoder;

/* ---- デバイスの列挙 --------------------------------------------------- */

/*
 * 再生デバイスを数え直す。数を返す（docs/adr/0049）。
 *
 * **これを呼ばないと以降の照会は空を返す。** 機器の抜き差しで変わるので、
 * 一覧を出すたびに呼ぶ。
 */
NUT_API int nut_devices_refresh(void);

/* 表示名を UTF-8 で書き込む。書いた長さ（終端を含まない）を返す。 */
NUT_API int nut_device_name(int index, char* buffer, int bufferSize);

/*
 * 識別子を UTF-8 で書き込む。**設定に保存して次の起動で引き当てるためのもの。**
 *
 * 並び順は機器の抜き差しで変わるので、添字を保存しても意味を成さない。
 */
NUT_API int nut_device_id(int index, char* buffer, int bufferSize);

/* 既定のデバイスなら 1。 */
NUT_API int nut_device_is_default(int index);

/* ---- 出力デバイス ---------------------------------------------------- */

/*
 * 識別子を指定して開く（docs/adr/0049）。
 * utf8DeviceId が NULL・空・見つからない場合は**既定のデバイス**を開く。
 */
NUT_API nut_output* nut_output_open_device(const char* utf8DeviceId,
                                           int sampleRate, int channels,
                                           int shareMode, int bufferFrames);

/*
 * 再生デバイスを開いて回し始める。失敗したら NULL。
 *
 * bufferFrames はリングバッファの大きさ。デコード側が書き込める余裕であって、
 * WASAPI の周期とは別物。
 *
 * **排他モードは要求どおりの形式を機器が扱えなければ失敗する**（docs/adr/0035 決定4）。
 * 呼び出し側はその場合に共有モードへ落とすかどうかを自分で決める。
 */
NUT_API nut_output* nut_output_open(int sampleRate, int channels, int shareMode, int bufferFrames);

/* 書けたフレーム数を返す。空きが足りなければ frameCount より少なくなる。 */
NUT_API int nut_output_write(nut_output* output, const float* interleaved, int frameCount);

/* いま書き込めるフレーム数。 */
NUT_API int nut_output_writable(nut_output* output);

/*
 * まだ鳴っていないフレーム数（リングバッファに溜まっているぶん）。
 *
 * **曲を繋ぐときに要る。** 溜まりを捨てずに次の曲を書き足すと、
 * 新しい曲が実際に鳴り出すのはこのフレーム数だけ後になる（docs/adr/0044）。
 */
NUT_API int nut_output_pending(nut_output* output);

/* 実際に開かれた形式。要求と一致するとは限らない（共有モードでは特に）。 */
NUT_API int nut_output_sample_rate(nut_output* output);
NUT_API int nut_output_channels(nut_output* output);

/* デバイス名を UTF-8 で書き込む。書いた長さ（終端を含まない）を返す。 */
NUT_API int nut_output_device_name(nut_output* output, char* buffer, int bufferSize);

/*
 * **機器が実際に受け取っている形式**（docs/adr/0049）。
 *
 * 共有モードでは Windows のミキサーが決めるので、要求した値とは限らない。
 * ビットパーフェクトを謳うなら、ここが音源と一致していることが根拠になる。
 */
NUT_API int nut_output_native_sample_rate(nut_output* output);
NUT_API int nut_output_native_bits(nut_output* output);

/* 排他モードで開けたなら 1。要求どおりに開けたかを確かめる。 */
NUT_API int nut_output_is_exclusive(nut_output* output);

/*
 * 共有モードで APO（Windows の音の効果）を迂回できたなら 1（docs/adr/0052）。
 *
 * 排他モードはエンジンを通らないので常に 1。
 * **0 のまま「ビットパーフェクト」と言わないこと。**
 */
NUT_API int nut_output_is_raw(nut_output* output);

/*
 * エンジンに変換させているなら 1（docs/adr/0052）。
 *
 * 共有モードで音源のレートを混合形式が受け入れなかったときに立つ。
 * **1 ならビットパーフェクトではない。**
 */
NUT_API int nut_output_is_converted(nut_output* output);

/*
 * 機器の主音量（0.0〜1.0）。取れなければ負（docs/adr/0052）。
 *
 * **共有モードでは 1.0 でなければビットパーフェクトにならない。**
 * エンジンが標本へ音量を掛けてから機器へ渡すため。
 * アプリ内の音量（nut_output_volume）とは別物。
 */
NUT_API float nut_output_endpoint_volume(nut_output* output);

/*
 * **再生スレッドが締切に間に合わなかった回数**（docs/adr/0050 の追記）。
 *
 * `nut_output_underruns` とは別物。あちらはリングバッファが枯れた回数で、
 * **リングが潤沢でも機器側で音が途切れることがある。**
 * 自前の WASAPI を通る経路（排他と共有 BP）でのみ数える。
 * miniaudio 任せの共有モードは常に 0。
 */
NUT_API long long nut_output_late_events(nut_output* output);

/* 機器へ渡している1回ぶんのフレーム数。周期の実測値。 */
NUT_API int nut_output_buffer_frames(nut_output* output);

/*
 * 音量を 0.0〜1.0 で指定する（docs/adr/0048）。
 *
 * **掛けるのはリングバッファから吸い出した直後**で、書き込む側では掛けない。
 * 書き込む側で掛けると、すでに溜まっているぶん（最大 500ms）には効かず、
 * つまみを動かしてから音が変わるまで遅れる。
 *
 * **1.0 のときは何も掛けない。** ビットパーフェクトはそれで成立する
 * （docs/adr/0035 決定2。呼び出し側が BP のときは 1.0 を渡す責任を持つ）。
 *
 * 段差はクリックになるので、1コールバックかけて滑らかに移す。
 */
NUT_API void nut_output_set_volume(nut_output* output, float volume);
NUT_API float nut_output_volume(nut_output* output);

/* 再生済みフレーム数。進捗の目安であり、厳密な同期はしていない。 */
NUT_API long long nut_output_frames_played(nut_output* output);

/*
 * アンダーラン（コールバックが要求した量をリングバッファが返せなかった）回数。
 * **0 でないなら音が途切れている。** 検証の要になるので数えておく。
 */
NUT_API long long nut_output_underruns(nut_output* output);

/*
 * 書き込みを終えたことを伝え、**溜まっているぶんを鳴らし切る**まで待つ。
 *
 * 先詰め（プリロール）に届かないまま音源が尽きた場合、これを呼ばないと
 * デバイスが回り始めないまま終わる。短い音源で実際に起きる。
 */
NUT_API void nut_output_drain(nut_output* output);

/*
 * 溜まっているものを捨てる。**シークと停止で使う。**
 *
 * 捨てないと、シーク直後にシーク前の音が数百 ms 流れる。
 * デバイスは回したままにする（止めて回し直すと先詰めからやり直しになる）。
 */
NUT_API void nut_output_flush(nut_output* output);

NUT_API void nut_output_close(nut_output* output);

/* ---- デコーダ -------------------------------------------------------- */

/*
 * ファイルを開く。FLAC / MP3 / WAV に対応する（miniaudio 同梱の dr_* による）。
 * 出力は常に f32。元がどうであれ Kotlin 側の DSP は f32 だけを見る。
 *
 * パスは **UTF-8**。日本語のファイル名が普通にあるため、呼び出し側は
 * プラットフォームの既定エンコーディングに頼らないこと。
 */
NUT_API nut_decoder* nut_decoder_open(const char* utf8Path);

/*
 * 読み出しを Kotlin 側に任せて開く。**サーバから少しずつ食わせるため**（docs/adr/0043）。
 *
 * 渡す2つの関数は **Kotlin のデコードスレッドから呼び戻される。**
 * リアルタイムスレッドからは呼ばれないので、中で待っても音は途切れない
 * （すでにリングバッファへ書いたぶんが鳴っている）。
 * nutaudio.h 冒頭の「コールバックから JVM を呼び戻さない」は
 * **リアルタイムのコールバック**についての約束であり、ここには掛からない。
 *
 * onRead  … buffer へ最大 bytesToRead バイト読む。読めた数を返す。0 は終端、負は異常
 * onSeek  … 先頭からの絶対位置へ移る。成功なら 1
 *
 * totalBytes は音源全体の大きさ。miniaudio が末尾を見に行くために要る。
 * utf8Hint は形式の当たりを付けるためのファイル名（**拡張子しか見ない**）。
 * NULL なら総当たりになるだけで、開けなくなるわけではない。
 */
typedef int (*nut_read_proc)(void* buffer, int bytesToRead);
typedef int (*nut_seek_proc)(long long absoluteOffset);

NUT_API nut_decoder* nut_decoder_open_stream(nut_read_proc onRead,
                                             nut_seek_proc onSeek,
                                             long long totalBytes,
                                             const char* utf8Hint);

NUT_API int nut_decoder_sample_rate(nut_decoder* decoder);
NUT_API int nut_decoder_channels(nut_decoder* decoder);
NUT_API long long nut_decoder_total_frames(nut_decoder* decoder);

/* 読めたフレーム数を返す。0 なら終端。 */
NUT_API int nut_decoder_read(nut_decoder* decoder, float* interleaved, int frameCount);

/* 指定フレームへ移動する。成功なら 1。長さの分からない音源では失敗しうる。 */
NUT_API int nut_decoder_seek(nut_decoder* decoder, long long frame);

NUT_API void nut_decoder_close(nut_decoder* decoder);

/* ---- 版 -------------------------------------------------------------- */

/* 束縛している miniaudio の版。DLL と Kotlin 側の食い違いを早期に見つける。 */
NUT_API const char* nut_version(void);

#ifdef __cplusplus
}
#endif

#endif /* NUTAUDIO_H */
