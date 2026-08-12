package com.mixednuts.nutplayer.ui.component

import androidx.compose.runtime.Composable
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.ForbiddenReason

/**
 * AppError を利用者向けの文言にする。
 *
 * ログイン失敗の文言を「ユーザ名またはパスワードが違います」に統一しているのは、
 * どちらが誤りかを示さないため（docs/04-api-design.md §2.2）。
 * サーバ側も応答を区別しない。
 */
@Composable
fun AppError.toMessage(): String = when (this) {
    is AppError.Network -> "サーバに接続できません。通信状況を確認してください。"
    AppError.Unauthorized -> "ユーザー名またはパスワードが違います。"
    is AppError.Forbidden -> when (reason) {
        ForbiddenReason.ACCOUNT_DISABLED -> "このアカウントは利用停止中です。"
        ForbiddenReason.NO_PERMISSION -> "音楽ライブラリの利用権がありません。"
        ForbiddenReason.UNKNOWN -> "この操作は許可されていません。"
    }
    is AppError.NotFound -> "見つかりませんでした。"
    AppError.RateLimited -> "試行回数が多すぎます。しばらく待ってからお試しください。"
    is AppError.Server -> "サーバでエラーが発生しました（$statusCode）。"
    is AppError.Unexpected -> "予期しないエラーが発生しました。"
}
