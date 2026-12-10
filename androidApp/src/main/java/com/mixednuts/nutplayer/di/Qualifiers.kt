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

/**
 * **アプリの更新だけに使う、素の OkHttpClient**（docs/adr/0075 決定6）。
 *
 * 更新は GitHub Releases を見るので、[NoAuth] も [Authenticated] も使えない。
 * **どちらにも `ServerUrlInterceptor` が載っており、宛先が利用者のサーバへ
 * 書き換わる。** [Authenticated] は加えて NutStream のトークンを GitHub へ送る。
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ForUpdate

/** プロセス全体で生きるコルーチンスコープ。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
