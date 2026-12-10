package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.local.JsonScanIndexStore
import com.mixednuts.nutplayer.local.ScanIndexStore
import com.mixednuts.nutplayer.local.ScannedTrack

/**
 * スキャンの索引を `%LOCALAPPDATA%\NutPlayer\scan-index.json` に持つ（docs/adr/0070 決定9）。
 *
 * **中身の読み書きは `shared` の [JsonScanIndexStore]**（docs/adr/0076 決定9）。
 * ここは置き場を差すだけ。Android 版も同じ形を使う。
 */
class DesktopScanIndexStore(storage: FileStore = DesktopStorage) : ScanIndexStore {

    private val delegate = JsonScanIndexStore(
        readRaw = { storage.read(FILE_NAME) },
        writeRaw = { storage.write(FILE_NAME, it) },
    )

    override fun read(root: String): List<ScannedTrack> = delegate.read(root)

    override fun write(root: String, tracks: List<ScannedTrack>) = delegate.write(root, tracks)

    private companion object {
        const val FILE_NAME = "scan-index.json"
    }
}
