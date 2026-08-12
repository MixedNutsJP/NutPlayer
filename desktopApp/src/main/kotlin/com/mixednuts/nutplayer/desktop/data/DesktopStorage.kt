package com.mixednuts.nutplayer.desktop.data

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories

/**
 * デスクトップ版の保存先（docs/adr/0041）。
 *
 * Android は DataStore と EncryptedSharedPreferences を使うが、
 * **どちらも Android の仕組み**なのでそのままは持って来られない。
 * ここでは素直にファイルへ置く。
 *
 * 置き場は `%LOCALAPPDATA%\NutPlayer`。ローミングしない領域を選ぶのは、
 * **接続先もトークンも端末に紐づくもの**で、他の PC へ持ち回る意味がないため。
 */
object DesktopStorage : FileStore {

    val directory: Path by lazy {
        val base = System.getenv(LOCAL_APP_DATA)?.let(Path::of)
            ?: Path.of(System.getProperty("user.home"))
        base.resolve(APP_DIRECTORY).also { it.createDirectories() }
    }

    override fun read(fileName: String): String? {
        val path = directory.resolve(fileName)
        return if (Files.exists(path)) Files.readString(path) else null
    }

    /**
     * 書き込みは**一時ファイルへ書いてから置き換える**。
     * 途中で落ちたときに、半端な内容のファイルが残らないようにする。
     */
    override fun write(fileName: String, content: String) {
        val path = directory.resolve(fileName)
        val temporary = directory.resolve("$fileName.tmp")
        Files.writeString(temporary, content)
        Files.move(
            temporary,
            path,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
        )
    }

    override fun delete(fileName: String) {
        Files.deleteIfExists(directory.resolve(fileName))
    }

    private const val LOCAL_APP_DATA = "LOCALAPPDATA"
    private const val APP_DIRECTORY = "NutPlayer"
}
