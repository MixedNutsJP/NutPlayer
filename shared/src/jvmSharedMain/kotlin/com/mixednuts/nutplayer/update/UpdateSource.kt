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
     * 資産の名前（docs/adr/0075 決定7）。
     *
     * **プラットフォームは拡張子で名乗る。** サーバに `?platform=` を
     * 尋ねていた頃は「黙って無視されて別物が返る」余地があった（ADR-0054 決定5）。
     * ファイル名で選べば**構造的にその取り違えが起きない。**
     */
    fun assetNameOf(platform: AppPlatform, versionName: String): String = when (platform) {
        AppPlatform.WINDOWS -> "NutPlayer_v${versionName}_setup.exe"
        AppPlatform.ANDROID -> "NutPlayer_v$versionName.apk"
    }

    /**
     * 照合値を並べた資産の名前（docs/adr/0075 決定8）。
     *
     * GitHub は資産の照合値を返さないので、**こちらで一緒に上げる。**
     * 無ければ照合しない（[AppRelease.sha256] は null 許容のまま）。
     */
    const val CHECKSUM_ASSET_NAME: String = "SHA256SUMS"

    /** タグの頭に付く印。`v1.7.2` の `v`。 */
    const val TAG_PREFIX: String = "v"
}
