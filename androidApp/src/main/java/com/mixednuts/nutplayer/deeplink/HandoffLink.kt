package com.mixednuts.nutplayer.deeplink

import com.mixednuts.nutplayer.domain.auth.HandoffCode

/**
 * 招待リンクから取り出した内容（docs/adr/0028）。
 *
 * [server] はサーバが名乗った接続先。**古いリンクには入っていない**ので任意とする。
 * 値は [HandoffServerUrl] を通したものだけが入る（https のみ、資格情報なし）。
 */
data class HandoffLink(
    val code: HandoffCode,
    val server: HandoffServerUrl?,
)
