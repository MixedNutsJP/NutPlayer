package com.mixednuts.nutplayer.domain.file

/**
 * SAF で選ばれたファイルの参照。
 *
 * **`android.net.Uri` を domain へ持ち込まないための境界**（docs/06 §2.4）。
 * 中身は `Uri.toString()` の結果だが、domain 側はそれを解釈しない。
 *
 * `android.net.Uri` は `src/test` で `Stub!` を投げるため、持ち込んだ時点で
 * UseCase がユニットテストできなくなる。ADR-0010 で `java.util.Base64` を
 * 選んだのと同じ理由。
 */
@JvmInline
value class DocumentRef(val value: String)
