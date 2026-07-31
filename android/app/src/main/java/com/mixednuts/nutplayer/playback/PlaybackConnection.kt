package com.mixednuts.nutplayer.playback

import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.result.AppError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI と PlaybackService の橋渡し。MediaController を保持し状態を StateFlow で流す。
 *
 * MediaController の生成と操作は**メインスレッド必須**。呼び出し側に強制させず、
 * このクラスが内部で保証する。
 */
@UnstableApi
@Singleton
class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemFactory: MediaItemFactory,
    @ApplicationScope private val scope: CoroutineScope,
) : PlaybackController {

    private val playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val state: StateFlow<PlaybackState> = playbackState.asStateFlow()

    private val playbackQueue = MutableStateFlow(PlaybackQueue.Empty)
    override val queue: StateFlow<PlaybackQueue> = playbackQueue.asStateFlow()

    /** MediaController は非同期生成のため、初回アクセスで待ち合わせる。 */
    private val controllerDeferred = CompletableDeferred<MediaController>()
    private val connectMutex = Mutex()

    private suspend fun controller(): MediaController {
        if (!controllerDeferred.isCompleted) {
            connectMutex.withLock {
                if (!controllerDeferred.isCompleted) connect()
            }
        }
        return controllerDeferred.await()
    }

    private suspend fun connect() = withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                val controller = future.get()
                controller.addListener(PlayerObserver(controller))
                controllerDeferred.complete(controller)
            },
            MoreExecutors.directExecutor(),
        )
    }

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        val items = mediaItemFactory.create(tracks)
        val controller = controller()
        withContext(Dispatchers.Main) {
            controller.setMediaItems(items, startIndex, /* startPositionMs = */ 0L)
            controller.prepare()
            controller.play()
        }
        playbackQueue.value = PlaybackQueue(tracks, startIndex)
    }

    override fun play() = onMain { it.play() }

    override fun pause() = onMain { it.pause() }

    override fun seekTo(positionMs: Long) = onMain { it.seekTo(positionMs) }

    override fun skipToNext() = onMain { it.seekToNextMediaItem() }

    override fun skipToPrevious() = onMain { it.seekToPreviousMediaItem() }

    override suspend fun stopAndClear() {
        val controller = controller()
        withContext(Dispatchers.Main) {
            controller.stop()
            controller.clearMediaItems()
        }
        playbackQueue.value = PlaybackQueue.Empty
        playbackState.value = PlaybackState.Idle
    }

    private fun onMain(action: (MediaController) -> Unit) {
        scope.launch { withContext(Dispatchers.Main) { action(controller()) } }
    }

    /** キューは domain の Track を保持しているので、MediaItem から引き当てる。 */
    private fun trackOf(item: MediaItem?): Track? {
        val id = item?.mediaId?.toLongOrNull() ?: return null
        return playbackQueue.value.tracks.firstOrNull { it.id.value == id }
    }

    private inner class PlayerObserver(
        private val controller: MediaController,
    ) : Player.Listener {

        override fun onEvents(player: Player, events: Player.Events) {
            publish()
        }

        override fun onPlayerError(error: PlaybackException) {
            playbackState.value = PlaybackState.Failed(
                track = trackOf(controller.currentMediaItem),
                error = AppError.Network(error.errorCodeName),
            )
        }

        private fun publish() {
            val track = trackOf(controller.currentMediaItem)
            val position = controller.currentPosition
            playbackState.value = when {
                track == null -> PlaybackState.Idle
                controller.playbackState == Player.STATE_BUFFERING ->
                    PlaybackState.Buffering(track)
                controller.isPlaying -> PlaybackState.Playing(track, position)
                controller.playbackState == Player.STATE_ENDED -> PlaybackState.Idle
                else -> PlaybackState.Paused(track, position)
            }
            val index = controller.currentMediaItemIndex
            val current = playbackQueue.value
            if (current.tracks.isNotEmpty() && index != current.currentIndex) {
                playbackQueue.value = current.copy(currentIndex = index)
            }
        }
    }
}
