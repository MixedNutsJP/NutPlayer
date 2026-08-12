package com.mixednuts.nutplayer.domain.auth

/**
 * 招待リンクで渡されるワンタイムコード（docs/04-api-design.md §2.6）。
 *
 * **発行から5分・1回限り。** 交換に失敗しても再試行してはならない
 * （2回目は必ず 401 になる。docs/adr/0021）。
 *
 * [toString] を伏せるのは [Credentials] と同じ理由で、
 * 例外メッセージやログに紛れ込ませないため。
 */
@JvmInline
value class HandoffCode(val value: String) {
    override fun toString(): String = "HandoffCode(***)"
}
