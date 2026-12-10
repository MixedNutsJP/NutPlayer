package com.mixednuts.nutplayer.data.local

import android.content.Context
import com.mixednuts.nutplayer.local.JsonScanIndexStore
import com.mixednuts.nutplayer.local.ScanIndexStore
import com.mixednuts.nutplayer.local.ScannedTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * スキャンの索引を `filesDir/scan-index.json` に持つ（docs/adr/0076 決定9）。
 *
 * **中身の読み書きは `shared` の [JsonScanIndexStore]。** Windows 版と同じ形で、
 * ここは置き場を差すだけ。
 *
 * ## DataStore を使わない
 *
 * **1ファイルを丸ごと読み書きするだけ**で、キーごとの更新も型付きの移行も要らない。
 * 1,946 曲で約 1MB の JSON を Preferences へ入れるのは筋が違う。
 *
 * ## `cacheDir` ではなく `filesDir`
 *
 * **OS に消されると走査が全部やり直しになる。** 索引は捨ててよいものだが
 * （読み直せば同じ結果になる）、捨てられる前提の置き場に入れると
 * **毎回「初回の走査」になり、早道の意味が無くなる。**
 */
@Singleton
class AndroidScanIndexStore @Inject constructor(
    @ApplicationContext context: Context,
) : ScanIndexStore {

    private val file = File(context.filesDir, FILE_NAME)

    private val delegate = JsonScanIndexStore(
        readRaw = { runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull() },
        // **原子的に置き換える。** 途中で落ちた半端な JSON を残すと、
        // 次回の読み取りで捨てられて走査がやり直しになる。
        writeRaw = { content ->
            val temporary = File(file.parentFile, "$FILE_NAME.part")
            temporary.writeText(content)
            if (!temporary.renameTo(file)) {
                file.writeText(content)
                temporary.delete()
            }
        },
    )

    override fun read(root: String): List<ScannedTrack> = delegate.read(root)

    override fun write(root: String, tracks: List<ScannedTrack>) = delegate.write(root, tracks)

    private companion object {
        const val FILE_NAME = "scan-index.json"
    }
}
