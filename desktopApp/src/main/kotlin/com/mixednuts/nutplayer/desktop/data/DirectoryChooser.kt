package com.mixednuts.nutplayer.desktop.data

import javax.swing.JFileChooser
import javax.swing.UIManager

/**
 * 音源の置き場を選んでもらう（docs/adr/0070 決定5）。
 *
 * **`java.awt.FileDialog` は使えない。** あれは Windows では
 * フォルダを選べない（ファイルしか返さない）。`JFileChooser` を使う。
 *
 * Compose は Skia で描いていて Swing の部品を使わないので、
 * **外見（Look & Feel）を変えてもアプリの見た目には影響しない。**
 * ここで Windows のものに揃えておかないと、1990 年代の見た目の窓が出る。
 *
 * ## 呼ぶスレッド
 *
 * **画面のスレッド（EDT）から呼ぶ。** Compose Desktop の `Dispatchers.Main` は
 * EDT に乗っているので、`onClick` からそのまま呼んでよい。
 * 選び終わるまで戻らないが、選んでいる間に進めたいことは無い。
 */
object DirectoryChooser {

    /** 選ばれたフォルダ。**取り消されたら null。** */
    fun choose(title: String, initial: String = ""): String? {
        // 触れた時点で1度だけ当たる。
        systemLookAndFeel

        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            // 「すべてのファイル」を出さない。選ぶのはフォルダだけ。
            isAcceptAllFileFilterUsed = false
            initial.takeIf { it.isNotBlank() }
                ?.let { runCatching { currentDirectory = java.io.File(it) } }
        }

        val answer = chooser.showOpenDialog(null)
        if (answer != JFileChooser.APPROVE_OPTION) return null

        return chooser.selectedFile?.absolutePath
    }

    /**
     * **1度だけ当てる。** 失敗しても進む（見た目が古くなるだけで、選べはする）。
     *
     * `lazy` にしてあるのは、`var` のフラグを持たないため（docs/06 §1.1）。
     * 触れた時点で初期化され、2度目以降は何もしない。
     */
    private val systemLookAndFeel: Unit by lazy {
        runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
        Unit
    }
}
