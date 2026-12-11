package com.mixednuts.nutplayer.update

import com.mixednuts.nutplayer.domain.model.AppPlatform

/**
 * 更新をどこから取るか（docs/adr/0075 決定5・10）。
 *
 * **配布物と自動更新は GitHub Releases に一本化してある。**
 * 自前サーバの `/api/v1/app/{latest,download}` はもう呼ばない。
 *
 * ## [REPOSITORY] を焼き込むのは、[ADR-0022] と矛盾しない
 *
 * ADR-0022「接続先サーバをアプリに焼き込まない」は**音楽ライブラリの接続先**の話で、
 * あれは利用者ごとに違う。こちらは**「この配布物がどこから来たか」**で、
 * ビルドごとに1つに決まる。利用者が選ぶものではない。
 *
 * **fork して自分で配る人は、ここだけ書き換えれば済む。**
 */
object UpdateSource {

    /**
     * `owner/repo`。**fork したらここを自分のものに変える。**
     *
     * **改名したら必ず直すこと。** GitHub は旧名から 301 で転送するので
     * 当座は動いてしまうが、**転送に頼った更新経路は静かに壊れる**
     * （2026-12-11 に `MixedNuts-Dev/NutPlayer` を焼いたまま push し、
     * リモートの「このリポジトリは移動しました」で気づいた）。
     */
    const val REPOSITORY: String = "MixedNutsJP/NutPlayer"

    /** GitHub API の入口。Retrofit のベース URL に使う。末尾の `/` は必須。 */
    const val API_BASE_URL: String = "https://api.github.com/"

    /**
     * 資産の名前から版を読む（docs/adr/0078 決定1）。**読めなければ null。**
     *
     * ```
     * NutPlayer_v1.7.0.apk         → "1.7.0"
     * NutPlayer_v1.7.2_setup.exe   → "1.7.2"
     * NutPlayer_v1.7.0-debug.apk   → null（形が合わない）
     * ```
     *
     * ## **版の出どころはここだけ**
     *
     * 以前はタグの版から資産名を組み立てて引いていた（docs/adr/0075 決定7）。
     * **タグは1つしかないので、版が1つしか名乗れなかった。**
     * Android と Windows の版は独立しているので（docs/adr/0036 決定4）、
     * **片方が必ず食い違い、その更新が黙って届かなくなる。**
     *
     * 名前から読む形にすると、**1つの Release に版の違う2つが同居できる。**
     *
     * ## プラットフォームは拡張子で名乗る
     *
     * サーバに `?platform=` を尋ねていた頃は「黙って無視されて別物が返る」
     * 余地があった（docs/adr/0054 決定5）。
     * ファイル名で選べば**構造的にその取り違えが起きない。**
     */
    fun versionInAssetName(platform: AppPlatform, assetName: String): String? {
        val pattern = when (platform) {
            AppPlatform.WINDOWS -> WINDOWS_ASSET
            AppPlatform.ANDROID -> ANDROID_ASSET
        }
        return pattern.matchEntire(assetName.trim())?.groupValues?.getOrNull(1)
    }

    /**
     * 資産名の書式（docs/adr/0078 決定2）。
     *
     * **ここが仕様。** タグの書式は縛らないが、**こちらを外すと更新が届かない。**
     * `matchEntire` で見るので、前後に何か付いているものは採らない
     * （`NutPlayer_v1.7.0-debug.apk` や `NutPlayer_v1.7.0.apk.sig`）。
     */
    private val ANDROID_ASSET = Regex("""^NutPlayer_v(\d+\.\d+\.\d+)\.apk$""")

    private val WINDOWS_ASSET = Regex("""^NutPlayer_v(\d+\.\d+\.\d+)_setup\.exe$""")

    /**
     * 照合値を並べた資産の名前（docs/adr/0075 決定8）。
     *
     * GitHub は資産の照合値を返さないので、**こちらで一緒に上げる。**
     * 無ければ照合しない（[AppRelease.sha256] は null 許容のまま）。
     */
    const val CHECKSUM_ASSET_NAME: String = "SHA256SUMS"

    /*
     * **タグからは版を読まない**（docs/adr/0078 決定2）。
     * タグはただの札で、書式も縛らない。版の出どころは資産名だけ。
     */
}
