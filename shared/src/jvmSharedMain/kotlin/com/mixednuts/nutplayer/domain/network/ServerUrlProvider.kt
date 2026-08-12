package com.mixednuts.nutplayer.domain.network

/**
 * 接続先サーバのベース URL を答える。
 *
 * 保存先はプラットフォームごとに違う（Android は DataStore）ので、
 * 通信層はこの契約だけを見る。
 * [NetworkStateProvider] / [com.mixednuts.nutplayer.domain.file.DocumentGateway] と同じ形。
 *
 * **接続先はアプリに焼き込まない**（→ docs/adr/0022）。実装が未設定を返す状態は
 * 正常であり、その場合の宛先は呼び出し側が決める。
 */
interface ServerUrlProvider {

    /** 末尾のスラッシュは付いていても付いていなくてもよい。使う側で整える。 */
    suspend fun readServerBaseUrl(): String
}
