package com.mixednuts.nutplayer.domain.auth

/**
 * ログイン入力。
 *
 * data class の既定の toString はパスワードをそのまま出すため、
 * ログやクラッシュレポートに載らないよう明示的に潰している。
 */
data class Credentials(
    val username: String,
    val password: String,
) {
    override fun toString(): String = "Credentials(username=$username, password=***)"
}
