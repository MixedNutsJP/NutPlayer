package com.mixednuts.nutplayer.domain.result

/**
 * 失敗の分類。例外を UI まで伝播させず、型として扱うためのもの。
 *
 * 変換は data 層の境界（Retrofit / Room の呼び出し）で行い、domain より上へ
 * 例外を漏らさない。対応する HTTP ステータスは docs/04-api-design.md §3 を参照。
 */
sealed interface AppError {

    /** 接続不能・タイムアウト。キャッシュがあれば表示を維持する。 */
    data class Network(val cause: String) : AppError

    /** 401。リフレッシュを1回試行し、失敗ならログイン画面へ戻す。 */
    data object Unauthorized : AppError

    /** 403。会員ではあるが利用できない状態。 */
    data class Forbidden(val reason: ForbiddenReason) : AppError

    /** 404。 */
    data class NotFound(val what: String) : AppError

    /** 429。ログイン試行回数の超過を含む。 */
    data object RateLimited : AppError

    /** 5xx。 */
    data class Server(val statusCode: Int) : AppError

    /** 上記に当てはまらないもの。ログに残して汎用メッセージを出す。 */
    data class Unexpected(val cause: String) : AppError
}

enum class ForbiddenReason {
    /** アカウントが停止されている。 */
    ACCOUNT_DISABLED,

    /** 音楽ライブラリの利用権 (music.read) を持たない。 */
    NO_PERMISSION,

    UNKNOWN,
}
