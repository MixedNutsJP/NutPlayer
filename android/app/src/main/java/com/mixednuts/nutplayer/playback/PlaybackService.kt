package com.mixednuts.nutplayer.playback

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * プレイヤーの所有者。Activity のライフサイクルから独立させることで再生を継続させる。
 *
 * 通知・Bluetooth・ヘッドセット操作・オーディオフォーカス・Android Auto はすべて
 * MediaSession 由来で得られるため、プレイヤーは ViewModel ではなくここに置く。
 *
 * M2 で OkHttp データソース（Bearer トークン）、SimpleCache、
 * RenderersFactory の注入、AudioEffectController の attach を追加する。
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    // var を使わずに遅延生成と解放判定を両立させる（docs/06-coding-standards.md §1.2）。
    private val sessionDelegate = lazy { createSession() }
    private val mediaSession: MediaSession by sessionDelegate

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // タスクを消しても再生中なら止めない。通知が利用者に残る唯一の操作手段になる。
        val isIdle = !sessionDelegate.isInitialized() ||
            !mediaSession.player.playWhenReady ||
            mediaSession.player.mediaItemCount == 0
        if (isIdle) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        // 一度も再生されずに破棄された場合、セッションの生成自体を走らせない。
        if (sessionDelegate.isInitialized()) {
            mediaSession.player.release()
            mediaSession.release()
        }
        super.onDestroy()
    }

    private fun createSession(): MediaSession {
        val player = ExoPlayer.Builder(this).build()
        return MediaSession.Builder(this, player).build()
    }
}
