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

        /*
         * **版は資産の名前から読む**（docs/adr/0078 決定1）。
         *
         * タグからは読まない。**タグは1つしかないので、版が1つしか名乗れない。**
         * Android と Windows の版は独立しているので（docs/adr/0036 決定4）、
         * タグに合わせると片方が必ず食い違い、**その更新が黙って届かなくなる。**
         *
         * 形で絞ってから版で選ぶので、デバッグ版や署名ファイルは拾わない
         * （`UpdateSource` の正規表現が `matchEntire` で見る）。
         */
        val (version, asset) = newestAssetOf(dto, platform) ?: return null

        return AppRelease(
            versionCode = version.code,
            versionName = version.name,
            downloadUrl = asset.browserDownloadUrl,
            notes = dto.body?.trim()?.takeIf { it.isNotEmpty() },
            sha256 = checksums?.let { sha256Of(it, asset.name) },
            sizeBytes = asset.size.takeIf { it > 0L },
        )
    }

    /**
     * [platform] 向けの資産のうち、**版が一番大きいもの**（docs/adr/0078 決定3）。
     *
     * 置き直しや差し戻しで古い資産が残ることがある。
     *
     * ```
     * NutPlayer_v1.7.0.apk
     * NutPlayer_v1.6.1.apk   ← 残っていた
     * ```
     *
     * **古いほうを掴むと「更新なし」と言うことになる。**
     */
    private fun newestAssetOf(
        dto: GitHubReleaseDto,
        platform: AppPlatform,
    ): Pair<AppVersion, GitHubAssetDto>? =
        dto.assets
            .mapNotNull { asset ->
                UpdateSource.versionInAssetName(platform, asset.name)
                    // **読めない版は捨てる。** AppVersion.of は規則外で投げる
                    // （黙って丸めない方針）。桁が 100 以上のものもここで落ちる。
                    ?.let { name -> runCatching { AppVersion.of(name) }.getOrNull() }
                    ?.let { version -> version to asset }
            }
            .maxByOrNull { (version, _) -> version.code }

    /** 照合値を並べた資産の在りか。**無ければ null**（照合しない）。 */
    fun checksumUrlOf(dto: GitHubReleaseDto): String? =
        dto.assets.firstOrNull { it.name == UpdateSource.CHECKSUM_ASSET_NAME }?.browserDownloadUrl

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
