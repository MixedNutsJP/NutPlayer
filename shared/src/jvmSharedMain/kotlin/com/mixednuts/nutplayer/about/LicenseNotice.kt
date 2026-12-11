package com.mixednuts.nutplayer.about

/**
 * 利用している成果物の1件。
 *
 * 画面と文言を分けておくと、**中身だけを試験で検査できる**
 * （`UserGuide` と同じ作り）。
 */
data class LicensedWork(
    /** 成果物の名前。複数まとめるときは「A / B」のように並べる。 */
    val name: String,
    /** ライセンスの呼び名。全文は [LicenseNotice.whereToRead] が案内する。 */
    val license: String,
)

/**
 * アプリの中に出すライセンス表記（docs/adr/0074 決定8）。
 *
 * **Android と Windows で同じものを出す。** 片方だけ直すと食い違うので、
 * 文言は `shared` に1つだけ置く。
 *
 * ## なぜアプリの中に要るのか
 *
 * Apache-2.0 §4 は、**配布物の中で**帰属を果たすことを求めている。
 * リポジトリの `THIRD-PARTY-NOTICES.md` だけでは、
 * **インストーラから入れた人には届かない**（README を見ない）。
 *
 * ## 版はここに持たない
 *
 * 版の情報源は1つ（Android は `BuildConfig.VERSION_NAME`、
 * Windows は `-Dnutplayer.version`）。**ここへ書き写すと必ず古くなる**
 * ので、画面側が渡す（docs/09-release.md §5）。
 */
object LicenseNotice {

    /**
     * 自作部分のライセンス（docs/adr/0077 決定1・5）。
     *
     * **MIT から差し替えた。** あちらは `sell` を明文で許しており、
     * 「商用は個別相談」という意向と両立しなかった。
     */
    const val APP_LICENSE: String = "PolyForm Noncommercial License 1.0.0"

    /**
     * 商用利用の案内（docs/adr/0077 決定2）。
     *
     * **「相談してください」だけでは相談できない。** 宛先まで出す。
     * 配布物だけ受け取る人は README を読まない（docs/adr/0074 決定8 と同じ理由）。
     */
    const val COMMERCIAL_USE: String =
        "個人・学習・研究・非営利の利用は無償です。商用利用は個別にライセンスを設定しますので、" +
            "X (Twitter) の DM までご相談ください。"

    const val COMMERCIAL_CONTACT: String = "https://x.com/tukasa_27"

    /** 著作権表示。`AppInfoFooter` と installer の `AppCopyright` と揃える。 */
    const val COPYRIGHT: String = "© 2026 MixedNuts"

    /** 見出し。 */
    const val HEADING: String = "ライセンス"

    /** 第三者成果物の一覧へ入る前の一文。 */
    const val LEAD: String = "このアプリは、以下の成果物を利用しています。"

    /**
     * 利用している成果物。
     *
     * **直接依存だけを挙げる。** 推移的依存は列挙しない
     * （docs/adr/0074 決定2。網羅を装うより、確かめた範囲を正確に書く）。
     *
     * 並びは「どこで使われているか」が分かる順。
     * 配布物に入らないもの（JUnit / Turbine）は**挙げない**。
     */
    val works: List<LicensedWork> = listOf(
        LicensedWork("Kotlin / kotlinx.coroutines / kotlinx.serialization", "Apache-2.0"),
        LicensedWork("Jetpack Compose / Compose Multiplatform", "Apache-2.0"),
        LicensedWork("AndroidX（Media3 / Room / DataStore / Navigation ほか）", "Apache-2.0"),
        LicensedWork("OkHttp / Retrofit", "Apache-2.0"),
        LicensedWork("Coil", "Apache-2.0"),
        LicensedWork("Dagger Hilt", "Apache-2.0"),
        LicensedWork("miniaudio", "パブリックドメイン / MIT-0"),
    )

    /**
     * 同梱の Java 実行環境について（Windows だけ）。
     *
     * **GPLv2 + Classpath Exception。** 例外があるのでアプリ本体は GPL にならないが、
     * **条項に従った配布が要る。** ライセンス文は jpackage が `runtime/legal/` へ置き、
     * インストーラがまるごと取り込んでいる（docs/adr/0074 決定3）。
     */
    val bundledRuntime: LicensedWork = LicensedWork(
        name = "Eclipse Temurin（同梱の Java 実行環境）",
        license = "GPLv2 + Classpath Exception",
    )

    /** 全文の在りか。Windows は同梱、Android はリポジトリを指す。 */
    const val WHERE_TO_READ_WINDOWS: String =
        "全文はインストール先の LICENSE.txt と THIRD-PARTY-NOTICES.md、" +
            "同梱 Java の告知は runtime/legal/ 以下にあります。"

    const val WHERE_TO_READ_ANDROID: String =
        "全文は配布元の LICENSE と THIRD-PARTY-NOTICES.md にあります。"
}
