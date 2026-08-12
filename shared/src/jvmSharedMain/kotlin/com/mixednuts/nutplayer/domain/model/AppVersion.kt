package com.mixednuts.nutplayer.domain.model

/**
 * `x.y.z` 形式の版（docs/09-release.md §5、docs/adr/0054）。
 *
 * **比較のために整数へ畳む。** 文字列で比べると `1.10.0 < 1.9.0` になる。
 * 畳み方は 100 進の位取りひとつだけで、Android の `versionCode` と同じ規則。
 *
 * ```
 * 1.0.0    → 10000
 * 1.2.3    → 10203
 * 12.34.56 → 123456
 * ```
 *
 * Android 側は `androidApp/build.gradle.kts` が**ビルド時に**同じ計算をする
 * （Gradle スクリプトからは自分がビルドするモジュールを参照できないため、
 * そこだけは写しになる）。Windows 側は実行時にここを使う。
 */
data class AppVersion private constructor(
    val name: String,
    val code: Int,
) {
    companion object {

        /** 各桁の取りうる値は 0 以上この未満。 */
        private const val RADIX = 100

        private const val PARTS = 3

        /**
         * `x.y.z` から作る。規則から外れていれば落とす。
         *
         * **黙って丸めない。** 版は配布物の同一性を決めるものなので、
         * 読めない値を「たぶんこれ」で通すと取り違えたまま配ることになる。
         */
        fun of(name: String): AppVersion {
            val parts = name.split(".")
            require(parts.size == PARTS) { "版は x.y.z 形式にすること: $name" }

            // Horner 法。桁数にも基数にも式が依存しない（docs/09-release.md §5）。
            val code = parts.map { part ->
                part.toIntOrNull() ?: throw IllegalArgumentException("版に数字でない桁がある: $name")
            }.fold(0) { accumulated, part ->
                require(part in 0 until RADIX) {
                    "各桁は 0〜${RADIX - 1} にすること（$RADIX 進の位取りのため）: $name"
                }
                accumulated * RADIX + part
            }

            return AppVersion(name = name, code = code)
        }
    }
}
