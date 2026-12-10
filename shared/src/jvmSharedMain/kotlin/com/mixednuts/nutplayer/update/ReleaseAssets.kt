package com.mixednuts.nutplayer.update

import com.mixednuts.nutplayer.domain.model.AppPlatform
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.model.AppVersion

/**
 * GitHub のリリースを [AppRelease] に読み替える（docs/adr/0075 決定7・8）。
 *
 * **純粋な関数だけを置く。** 通信は [GitHubAppUpdateRepository] の仕事で、
 * 読み替えの規則はここで JVM のテストから検める。
 *
 * ## 読めないものは **null**
 *
 * 版が読めない、資産が無い、下書きだった — どれも
 * **「更新なし」として畳む**（決定9）。利用者に赤字を出す筋合いが無い。
 */
object ReleaseAssets {

    /**
     * [platform] 向けの配布物として読み替える。**該当が無ければ null。**
     *
     * [checksums] は [UpdateSource.CHECKSUM_ASSET_NAME] の中身。
     * 取れていなければ null を渡す（照合しないだけで、更新は進む）。
     */
    fun toRelease(
        dto: GitHubReleaseDto,
        platform: AppPlatform,
        checksums: String? = null,
    ): AppRelease? {
        // **下書きと事前公開は配らない。** API の既定に寄りかからず自分で見る。
        if (dto.draft || dto.prerelease) return null

        val version = versionOf(dto.tagName) ?: return null
        val name = UpdateSource.assetNameOf(platform, version.name)

        /*
         * **名前が完全に一致する資産だけを取る。**
         *
         * 拡張子だけで選ぶと、同じリリースに置いた別物（古い版の置き直し、
         * 署名ファイル、デバッグ版）を掴む余地が残る。
         * 版まで込みの名前で引けば、**タグと配布物の食い違いもここで落ちる。**
         */
        val asset = dto.assets.firstOrNull { it.name == name } ?: return null

        return AppRelease(
            versionCode = version.code,
            versionName = version.name,
            downloadUrl = asset.browserDownloadUrl,
            notes = dto.body?.trim()?.takeIf { it.isNotEmpty() },
            sha256 = checksums?.let { sha256Of(it, name) },
            sizeBytes = asset.size.takeIf { it > 0L },
        )
    }

    /** 照合値を並べた資産の在りか。**無ければ null**（照合しない）。 */
    fun checksumUrlOf(dto: GitHubReleaseDto): String? =
        dto.assets.firstOrNull { it.name == UpdateSource.CHECKSUM_ASSET_NAME }?.browserDownloadUrl

    /**
     * タグから版を作る。`v1.7.2` → `1.7.2` / 10702。
     *
     * **読めないタグは null。** [AppVersion.of] は規則から外れると例外を投げる
     * （黙って丸めない方針）。ここが受け止めて「更新なし」に畳む。
     *
     * 各桁は 0〜99。100 進の位取りで `versionCode` を導くため。
     */
    fun versionOf(tagName: String): AppVersion? {
        val trimmed = tagName.trim()
        if (!trimmed.startsWith(UpdateSource.TAG_PREFIX)) return null
        val name = trimmed.removePrefix(UpdateSource.TAG_PREFIX)
        return runCatching { AppVersion.of(name) }.getOrNull()
    }

    /**
     * `SHA256SUMS` から [assetName] の行を引く。
     *
     * ```
     * <64桁の16進>  NutPlayer_v1.7.2_setup.exe
     * ```
     *
     * `sha256sum` の出力をそのまま置ける形にしてある
     * （2つの空白、`*` 付きのバイナリ印、どちらも受ける）。
     *
     * **64桁の16進でなければ採らない。** 壊れた行を照合値として使うと、
     * 正しい配布物を「壊れている」と言って弾くことになる。
     */
    fun sha256Of(checksums: String, assetName: String): String? =
        checksums.lineSequence()
            .mapNotNull { line ->
                val parts = line.trim().split(WHITESPACE).filter { it.isNotEmpty() }
                if (parts.size < 2) return@mapNotNull null
                val digest = parts[0].lowercase()
                val name = parts[1].removePrefix("*")
                if (name == assetName && digest.matches(SHA256)) digest else null
            }
            .firstOrNull()

    private val WHITESPACE = Regex("\\s+")

    private val SHA256 = Regex("^[0-9a-f]{64}$")
}
