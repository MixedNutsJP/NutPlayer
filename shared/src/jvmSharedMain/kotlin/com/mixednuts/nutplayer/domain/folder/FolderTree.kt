package com.mixednuts.nutplayer.domain.folder

import com.mixednuts.nutplayer.domain.model.Track

/**
 * `rel_path` の列から組み立てた木（docs/adr/0018、docs/08 §7）。
 *
 * **サーバに階層用のエンドポイントは足さない。** クライアントは全曲を同期して
 * いるので、2,035 本のパス（137 KB）を1度読んで木にすれば済む。
 *
 * **Android に依存しない**ので、深さ1〜4と混在を端末なしでテストできる。
 *
 * 索引は構築時に1度だけ作る。画面を潜るたびに全件を舐めると、
 * 4階層で 8,000 回の走査になる。
 */
class FolderTree(tracks: List<Track>) {

    /** 親パス → その直下の項目。パスの無い曲は木に載せない。 */
    private val childrenByParent: Map<String, List<FolderNode>>

    /** フォルダパス → 配下の曲。孫以下も含む。 */
    private val tracksByPrefix: Map<String, List<Track>>

    init {
        val withPath = tracks.mapNotNull { track ->
            track.relativePath?.takeIf { it.isNotBlank() }?.let { it to track }
        }

        // 各フォルダの配下曲数。`a/b/c.flac` なら "" と "a" と "a/b" に数える。
        val underPrefix = mutableMapOf<String, MutableList<Track>>()
        withPath.forEach { (path, track) ->
            ancestorsOf(path).forEach { prefix ->
                underPrefix.getOrPut(prefix) { mutableListOf() }.add(track)
            }
        }
        tracksByPrefix = underPrefix

        // 直下の項目。曲はそのまま、フォルダは1階層ぶんだけ切り出して重複を潰す。
        val songs = withPath.groupBy(
            keySelector = { (path, _) -> parentOf(path) },
            valueTransform = { (path, track) ->
                FolderNode.Song(name = path.substringAfterLast('/'), track = track)
            },
        )
        val directories = withPath
            .flatMap { (path, _) -> directoryStepsOf(path) }
            .distinct()
            .groupBy(
                keySelector = { childPath -> parentOf(childPath) },
                valueTransform = { childPath ->
                    FolderNode.Directory(
                        name = childPath.substringAfterLast('/'),
                        path = childPath,
                        trackCount = underPrefix[childPath]?.size ?: 0,
                    )
                },
            )

        childrenByParent = (songs.keys + directories.keys).associateWith { parent ->
            // **フォルダが先、曲が後。** 混在する階層で並びが安定する。
            directories[parent].orEmpty().sortedBy { it.name.lowercase() } +
                songs[parent].orEmpty().sortedBy { it.name.lowercase() }
        }
    }

    /** [path] の直下。ルートは空文字で表す。 */
    fun childrenOf(path: String): List<FolderNode> = childrenByParent[path].orEmpty()

    /** [path] 配下の全曲（孫以下を含む）。フォルダ単位の再生に使う。 */
    fun tracksUnder(path: String): List<Track> = tracksByPrefix[path].orEmpty()

    val isEmpty: Boolean get() = childrenByParent.isEmpty()

    private companion object {

        /** `a/b/c.flac` → `a/b`。階層が無ければ空文字（ルート直下）。 */
        fun parentOf(path: String): String =
            path.substringBeforeLast('/', missingDelimiterValue = "")

        /** `a/b/c.flac` → ["", "a", "a/b"]。曲を数える先。 */
        fun ancestorsOf(path: String): List<String> {
            val segments = path.split('/').dropLast(1)
            return segments.indices.fold(listOf("")) { acc, index ->
                acc + segments.take(index + 1).joinToString("/")
            }
        }

        /** `a/b/c.flac` → ["a", "a/b"]。存在するフォルダのパス。 */
        fun directoryStepsOf(path: String): List<String> {
            val segments = path.split('/').dropLast(1)
            return segments.indices.map { index -> segments.take(index + 1).joinToString("/") }
        }
    }
}
