package com.mixednuts.nutplayer.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GitHub の `releases/latest` の応答（docs/adr/0075 決定5）。
 *
 * **要る項目だけを書く。** `kotlinx.serialization` は既定で未知のキーを拒むが、
 * `Json { ignoreUnknownKeys = true }` で読む。GitHub の応答は項目が多く、
 * 増えるたびに壊れる形にはしない。
 */
@Serializable
data class GitHubReleaseDto(
    /**
     * `v1.9.0`。**版はここから読まない**（docs/adr/0078）。
     *
     * Android と Windows の版は独立しているので、**1つのタグでは両方を表せない。**
     * 版の出どころは**資産名**（`NutPlayer_v1.9.0_setup.exe`）。
     * ここは記録と表示のためだけに持つ。
     */
    @SerialName("tag_name") val tagName: String,
    /** リリース本文。更新内容としてそのまま出す。 */
    @SerialName("body") val body: String? = null,
    /** 下書きは公開されていないものとして扱う。 */
    @SerialName("draft") val draft: Boolean = false,
    /** 事前公開も「まだ配らない」ものとして扱う。 */
    @SerialName("prerelease") val prerelease: Boolean = false,
    @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList(),
)

/** リリースに付いた1つの資産。 */
@Serializable
data class GitHubAssetDto(
    @SerialName("name") val name: String,
    /**
     * 落とし先。**`objects.githubusercontent.com` へ 302 する**ので、
     * 叩く側はリダイレクトを追う必要がある（docs/adr/0075 決定6）。
     */
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    @SerialName("size") val size: Long = 0L,
)
