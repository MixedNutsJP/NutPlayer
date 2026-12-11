package com.mixednuts.nutplayer.openfile

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 外から開かれた音源を Activity から ViewModel へ **1回だけ**渡す
 * （docs/adr/0079 決定6）。
 *
 * **`HandoffLinkReceiver` と同じ作り**（docs/adr/0021 決定1）。
 * [Channel] にするのは、受け取った要素が消えることで一回性が型で保証されるため。
 * `StateFlow` だと値が残り続け、**購読し直すたびに鳴り直す。**
 *
 * 容量を [Channel.CONFLATED] にするのは2つの理由から:
 *
 * 1. 起動直後（`onCreate` → `setContent` → ViewModel 生成）の順序でも
 *    **取りこぼさない**。購読が始まる前に届いた分が緩衝される
 * 2. 続けて2つ開かれたら**新しい方だけ**を使う。
 *    キューは差し替えるので（決定2）、古い方を鳴らす意味が無い
 */
@Singleton
class OpenFileReceiver @Inject constructor() {

    private val channel = Channel<String>(Channel.CONFLATED)

    /** `content://…` の文字列。**`android.net.Uri` を外へ出さない**（docs/06 §2.4）。 */
    fun offer(uriString: String) {
        channel.trySend(uriString)
    }

    val requests: Flow<String> = channel.receiveAsFlow()
}
