package com.mixednuts.nutplayer.di

import javax.inject.Qualifier

/**
 * 認証を付けない OkHttpClient / Retrofit。
 *
 * 認証付きのものでリフレッシュ要求を投げると、その 401 が再び TokenAuthenticator を
 * 起動して無限再帰する（docs/adr/0008）。
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class NoAuth

/** 認証付き（AuthInterceptor + TokenAuthenticator）。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Authenticated

/** プロセス全体で生きるコルーチンスコープ。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
