package com.mixednuts.nutplayer.desktop.ui

import com.mixednuts.nutplayer.domain.result.AppError

/**
 * 失敗を利用者の言葉にする。
 *
 * **`AppError` をそのまま画面へ出さない。** データクラスの文字列化がそのまま出て、
 * `Unexpected(cause=読込み不可)` のように型名が混じる。
 * 実際に「取り込めませんでした: Unexpected(cause=読込み不可)」と出ていた。
 *
 * **`else` を置かない。** 種別が増えたときにここが赤くなって漏れに気づける
 * （docs/06 §1.5）。
 */
object AppErrorText {

    fun of(error: AppError): String = when (error) {
        /*
         * ログイン画面だけは意味が違う（資格情報の誤り）。
         * それ以外の場面では**セッションが切れた**ことを指す。
         */
        AppError.Unauthorized -> "ログインの有効期限が切れました。入り直してください"
        AppError.RateLimited -> "試行が多すぎます。少し待ってからやり直してください"
        is AppError.Forbidden -> "許可されていません（${error.reason}）"
        is AppError.Network -> "サーバに繋がりません（${error.cause}）"
        is AppError.NotFound -> "見つかりません（${error.what}）"
        is AppError.Server -> "サーバがエラーを返しました（${error.statusCode}）"
        // 中身は呼び出し元が入れた説明そのもの。包み直さない。
        is AppError.Unexpected -> error.cause
    }
}
