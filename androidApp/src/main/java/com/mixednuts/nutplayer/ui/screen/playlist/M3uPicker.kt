package com.mixednuts.nutplayer.ui.screen.playlist

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mixednuts.nutplayer.domain.file.DocumentRef

/**
 * SAF のピッカー。**`android.net.Uri` をここで [DocumentRef] に変える**
 * （docs/06 §2.4）。呼び出し側は Uri を知らない。
 *
 * 権限は増やさない。SAF はユーザーが選んだファイルにしか触らない。
 */
class M3uPickers(
    val openFile: () -> Unit,
    val createFile: (fileName: String) -> Unit,
)

@Composable
fun rememberM3uPickers(
    onOpen: (DocumentRef) -> Unit,
    onCreate: (DocumentRef) -> Unit,
): M3uPickers {
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { onOpen(DocumentRef(it.toString())) } }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(M3U_MIME_TYPE),
    ) { uri -> uri?.let { onCreate(DocumentRef(it.toString())) } }

    return remember(openLauncher, createLauncher) {
        M3uPickers(
            // MIME を絞りすぎると M3U が灰色になる端末がある。
            // 拡張子で登録されていないファイルもあるので `*/*` を併記する。
            openFile = { openLauncher.launch(arrayOf(M3U_MIME_TYPE, "audio/*", "*/*")) },
            createFile = { fileName -> createLauncher.launch(fileName) },
        )
    }
}

/** M3U の慣用的な MIME。`.m3u8` もこれで扱われる。 */
private const val M3U_MIME_TYPE = "audio/x-mpegurl"
