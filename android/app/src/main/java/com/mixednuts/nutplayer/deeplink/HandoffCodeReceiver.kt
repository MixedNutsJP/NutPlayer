package com.mixednuts.nutplayer.deeplink

import com.mixednuts.nutplayer.domain.auth.HandoffCode
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * deep link で受け取ったコードを Activity から ViewModel へ **1回だけ**渡す
 * （docs/adr/0021 決定1）。
 *
 * [Channel] にするのは、受け取った要素が消えることで一回性が型で保証されるため。
 * `StateFlow` だと値が残り続け、購読し直すたびに再交換してしまう。
 *
 * 容量を [Channel.CONFLATED] にするのは2つの理由から:
 *
 * 1. 起動直後（`onCreate` → `setContent` → `RootViewModel` 生成）の順序でも
 *    **取りこぼさない**。購読が始まる前に届いた分が緩衝される
 * 2. 交換中に別のリンクが来たら**新しい方だけ**を使う。
 *    古いコードは寿命5分なので取っておく意味が無い
 */
@Singleton
class HandoffCodeReceiver @Inject constructor() {

    private val channel = Channel<HandoffCode>(Channel.CONFLATED)

    /** 値はログに出さない。[HandoffCode] は `toString()` を伏せてある。 */
    fun offer(code: HandoffCode) {
        channel.trySend(code)
    }

    val codes: Flow<HandoffCode> = channel.receiveAsFlow()
}
