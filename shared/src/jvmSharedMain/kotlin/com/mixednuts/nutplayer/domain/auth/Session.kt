package com.mixednuts.nutplayer.domain.auth

/**
 * 認証状態。トークンは保持しない。
 *
 * 実際のアクセストークンとリフレッシュトークンは data 層の SessionStore が持ち、
 * 通信層だけが参照する。UI 層はこの型しか見ない。
 */
sealed interface Session {

    data object Unauthenticated : Session

    data class Authenticated(val user: User) : Session
}
