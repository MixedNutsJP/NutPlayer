package com.mixednuts.nutplayer.desktop.ui.playlist

import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/**
 * M3U を選ぶ・保存先を決める（docs/adr/0055）。
 *
 * Android は SAF、Windows は**素のファイル選択**。
 * `java.awt.FileDialog` を使うのは、Windows では OS の見た目のまま出るため
 * （`JFileChooser` は Swing の見た目になる）。
 *
 * **合成クリックで検証しない**（CLAUDE.md）。ここは人が押す前提の層で、
 * 検証は開いた後の経路（`PlaylistPresenter`）を直接叩いて行う。
 */
object M3uFileDialog {

    /** 取り込む M3U を選ぶ。選ばなければ null。 */
    fun open(): String? = show(FileDialog.LOAD, title = "M3U を取り込む", fileName = null)

    /** 書き出し先を決める。選ばなければ null。 */
    fun save(suggestedFileName: String): String? =
        show(FileDialog.SAVE, title = "M3U に書き出す", fileName = suggestedFileName)

    private fun show(mode: Int, title: String, fileName: String?): String? {
        val dialog = FileDialog(null as Frame?, title, mode)
        fileName?.let { dialog.file = it }

        /*
         * **拡張子で絞るが、絞り込みを頼りにしない。**
         * Windows の `FileDialog` は `setFilenameFilter` を無視するので、
         * 掛からなくても困らない形にしておく（読めなければ読めないと言う）。
         */
        dialog.setFilenameFilter { _, name ->
            name.endsWith(".m3u", ignoreCase = true) || name.endsWith(".m3u8", ignoreCase = true)
        }

        dialog.isVisible = true

        val directory = dialog.directory ?: return null
        val selected = dialog.file ?: return null
        return File(directory, selected).absolutePath
    }
}
