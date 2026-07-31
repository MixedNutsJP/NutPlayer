package com.mixednuts.nutplayer.playback

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.MoreExecutors
import com.mixednuts.nutplayer.playback.effect.AudioEffectController
import dagger.hilt.android.AndroidEntryPoint
import java.util.concurrent.Executors
import javax.inject.Inject

/**
 * プレイヤーの所有者。Activity のライフサイクルから独立させて再生を継続させる。
 *
 * 通知・Bluetooth・ヘッドセット操作・オーディオフォーカス・Android Auto はすべて
 * MediaSession 由来で得られるため、プレイヤーは ViewModel ではなくここに置く。
 */
@UnstableApi
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    // Hilt のフィールド注入は lateinit var が不可避。docs/06 §1.2 の明示的な例外。
    @Inject lateinit var dataSourceFactory: PlayerDataSourceFactory

    /** 将来 AudioProcessor チェーンを挟むための差し込み口（docs/adr/0009）。 */
    @Inject lateinit var renderersFactory: RenderersFactory

    @Inject lateinit var audioEffectController: AudioEffectController

    // var を使わずに遅延生成と解放判定を両立させる（docs/06-coding-standards.md §1.2）。
    private val sessionDelegate = lazy { createSession() }
    private val mediaSession: MediaSession by sessionDelegate

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build())
    }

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
            audioEffectController.release()
            mediaSession.player.release()
            mediaSession.release()
        }
        super.onDestroy()
    }

    private fun createSession(): MediaSession {
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory.create()))
            .setAudioAttributes(musicAttributes(), /* handleAudioFocus = */ true)
            // ヘッドフォンが抜かれたら止める。無音で流し続けない。
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(
            object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    // v1 の実装は No-Op。EQ を入れるときはここが起点になる。
                    audioEffectController.attach(audioSessionId)
                }
            },
        )

        return MediaSession.Builder(this, player)
            // ジャケットにも認証が要る。既定の BitmapLoader は素の HTTP 接続を使うため
            // 401 になる。再生と同じ認証付き DataSource を渡す。
            .setBitmapLoader(
                DataSourceBitmapLoader(
                    MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor()),
                    dataSourceFactory.create(),
                ),
            )
            .build()
    }

    private fun musicAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()
}
