package com.mixednuts.nutplayer.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.nio.file.Files
import java.nio.file.Path

/**
 * 再生モードの絵柄を画像に焼いて、**目で確かめる**ための入口。
 *
 * ```
 * ./gradlew :desktopApp:probeIcons
 * ```
 *
 * ## なぜ要るか
 *
 * [PlaybackModeIcon] のパスは文字列で持っている。**書き間違えても組み上がる。**
 * 実際、`ShuffleOn` は塗り方の指定が抜けていて**一色の四角**になっていたが、
 * コンパイルもテストも通り、利用者が「緑の四角は何か」と尋ねるまで分からなかった
 * （2026-08-13）。
 *
 * 絵は絵として見るしかない。**画面を開かずに、絵柄だけを取り出して確かめる。**
 * `probePlayback` などと同じ考え方（docs/adr/0040 決定8）。
 */
object IconProbe {

    @OptIn(ExperimentalComposeUiApi::class)
    @JvmStatic
    fun main(args: Array<String>) {
        val directory = Path.of(args.firstOrNull() ?: "build/icons")
        Files.createDirectories(directory)

        PlaybackModeIcon.all.forEach { icon ->
            val scene = ImageComposeScene(
                width = CANVAS,
                height = CANVAS,
                density = Density(SCALE),
            ) {
                // 地は白。**暗い地に暗い絵**だと、抜けているのか塗られているのか分からない。
                Box(modifier = Modifier.size(SIZE.dp).background(Color.White)) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(SIZE.dp),
                    )
                }
            }

            val png = try {
                scene.render().encodeToData()?.bytes
            } finally {
                scene.close()
            } ?: error("${icon.name} を PNG にできなかった")

            val file = directory.resolve("${icon.name}.png")
            Files.write(file, png)
            println("  $file")
        }

        println("${PlaybackModeIcon.all.size} 枚を ${directory.toAbsolutePath()} へ出した")
    }

    /** 24dp の絵をこの倍率で拡大して見る。等倍だと抜けの有無が潰れる。 */
    private const val SCALE = 8f

    private const val SIZE = 24
    private val CANVAS = (SIZE * SCALE).toInt()
}
