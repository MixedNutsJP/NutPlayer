package com.mixednuts.nutplayer.desktop.image

import androidx.compose.ui.graphics.toComposeImageBitmap
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize
import com.mixednuts.nutplayer.remote.StreamUrls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image

/**
 * ジャケットを取って `ImageBitmap` にする（docs/adr/0062 決定6）。
 *
 * **Coil を入れない。** 要るのは「URL から `ImageBitmap`」だけで、道具は揃っている。
 *
 * | 要るもの | 使うもの |
 * |---|---|
 * | 認証付きの取得 | `DesktopNetwork.streamingClient`（`/api/v1/cover` は 401 を返す） |
 * | URL の組み立て | [StreamUrls.cover]（`shared`。契約そのものなので共有する） |
 * | 復号 | skiko の [Image.makeFromEncoded]（`compose.desktop` に同梱） |
 *
 * 置き場は**メモリだけ。** ディスクに残すかは実測してから決める（ADR-0062 宿題）。
 *
 * @param scope 取得を載せる寿命。**呼び出し側のコルーチンに載せない。**
 *   一覧をスクロールして composable が消えるたびに、他の待ち手ごと取得が消える。
 */
class CoverLoader(
    private val client: OkHttpClient,
    /** **保存済みの値を都度読む。** 接続先は設定画面から変えられる。 */
    private val serverBaseUrl: () -> String,
    private val scope: CoroutineScope,
    /**
     * オフラインの絵の出どころ（docs/adr/0070 決定8）。
     *
     * **null ならサーバから取る。** 出所を切り替えると差し替わるので、
     * 握らずに都度読む（接続先と同じ扱い）。
     */
    private val localSource: () -> LocalCoverSource? = { null },
    capacity: Int = DEFAULT_CAPACITY,
) {
    private val memory = CoverMemory<Cover>(capacity)

    /**
     * 取得中のもの。**同じ鍵で二度走らせない。**
     *
     * キューの面といま鳴っている曲で同じアルバムを同時に求めることがある。
     */
    private val inFlight = mutableMapOf<CoverKey, Deferred<Cover>>()

    /** [memory] と [inFlight] の両方を守る。どちらも素の地図。 */
    private val guard = Mutex()

    suspend fun load(albumId: AlbumId, size: CoverSize): Cover {
        val key = CoverKey(albumId, size)

        val pending = guard.withLock {
            memory[key]?.let { return it }
            inFlight[key] ?: scope.async(Dispatchers.IO) { fetch(key) }.also { inFlight[key] = it }
        }

        val cover = pending.await()

        guard.withLock {
            memory.put(key, cover)
            inFlight.remove(key)
        }
        return cover
    }

    /**
     * 1枚取る。**失敗も [Cover.Missing] として返す。**
     *
     * 画像を持たないアルバムはサーバが 404 を返す（docs/04-api-design.md §5）。
     * 例外にして呼び出し側へ投げると、一覧の1行が落ちるだけで済まない。
     */
    private suspend fun fetch(key: CoverKey): Cover {
        /*
         * **オフラインなら手元から取る**（docs/adr/0070 決定8）。
         * 埋め込みの絵か、同じフォルダの cover.jpg。サーバには行かない。
         */
        localSource()?.let { local ->
            val bytes = runCatching { local.load(key.albumId) }.getOrNull() ?: return Cover.Missing
            return runCatching { Cover.Loaded(Image.makeFromEncoded(bytes).toComposeImageBitmap()) }
                .getOrDefault(Cover.Missing)
        }

        val base = serverBaseUrl()
        if (base.isEmpty()) return Cover.Missing

        val request = Request.Builder()
            .url(StreamUrls.cover(base, key.albumId, key.size))
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                val bytes = response.takeIf { it.isSuccessful }?.body?.bytes()
                    ?: return@use Cover.Missing
                Cover.Loaded(Image.makeFromEncoded(bytes).toComposeImageBitmap())
            }
        }.getOrDefault(Cover.Missing)
    }

    private companion object {

        /**
         * 覚えておく枚数。
         *
         * キューの面に並ぶまとまりは多くても数十で、そこへいま鳴っている曲の
         * 大きい1枚が加わる。**実測して決めた値ではない**（ADR-0062 宿題）。
         */
        const val DEFAULT_CAPACITY = 120
    }
}
