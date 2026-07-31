# 03. 詳細設計

[02. 基本設計](02-basic-design.md) のレイヤ構成を、クラス単位に落としたもの。
本書の記述だけで M1〜M3 のファイルが起こせることを目標とする。
型の書き方は [06. コーディング規約](06-coding-standards.md) に従う。

---

## 1. パッケージ構成

```
android/app/src/main/java/com/mixednuts/nutplayer/
├── NutPlayerApp.kt
├── MainActivity.kt
├── domain/
│   ├── model/       Ids, Track, Album, Artist, AudioQuality, AudioCodec, PlaybackQueue
│   ├── auth/        Session, User, Credentials, Permission
│   ├── audio/       AudioEffectConfig, EqualizerSettings, EqualizerBand   ← 箱
│   ├── repository/  LibraryRepository, SettingsRepository, AuthRepository,
│   │                AudioEffectRepository
│   ├── usecase/     Observe*/Get*/Sync*/Play*/LogIn/LogOut
│   ├── result/      AppResult, AppError
│   └── text/        TextNormalizer
├── data/
│   ├── remote/      api/, dto/, mapper/, interceptor/, authenticator/
│   ├── local/       NutPlayerDatabase, entity/, dao/, mapper/
│   ├── preference/  SettingsDataStore, SessionStore, AudioEffectDataStore
│   ├── repository/  LibraryRepositoryImpl, SettingsRepositoryImpl,
│   │                AuthRepositoryImpl, AudioEffectRepositoryImpl
│   └── fake/        FakeLibraryRepository, FakeAuthRepository
├── playback/        PlaybackService, PlaybackConnection, MediaItemFactory,
│   │                StreamUrlBuilder, PlayerDataSourceFactory, PlaybackState
│   └── effect/      AudioEffectController, NoOpAudioEffectController        ← 箱
├── ui/              theme/, navigation/, component/,
│                    screen/{splash,serversetup,login,library,album,player,settings}
└── di/              NetworkModule, DatabaseModule, RepositoryModule,
                     PlaybackModule, AuthModule, AudioEffectModule
```

---

## 2. 全体のクラス関係

```mermaid
classDiagram
    class LibraryRepository {
        <<interface>>
        +observeArtists() Flow~List~Artist~~
        +observeAlbums(ArtistName?) Flow~List~Album~~
        +observeTracks(AlbumId) Flow~List~Track~~
        +getTrack(TrackId) AppResult~Track~
        +sync() AppResult~SyncSummary~
    }
    class LibraryRepositoryImpl
    class FakeLibraryRepository
    class NutPlayerApi {
        <<interface>>
    }
    class TrackDao {
        <<interface>>
    }
    class TrackDtoMapper
    class TrackEntityMapper

    LibraryRepository <|.. LibraryRepositoryImpl
    LibraryRepository <|.. FakeLibraryRepository
    LibraryRepositoryImpl --> NutPlayerApi
    LibraryRepositoryImpl --> TrackDao
    LibraryRepositoryImpl --> TrackDtoMapper
    LibraryRepositoryImpl --> TrackEntityMapper

    class ObserveAlbumsUseCase
    class AlbumListViewModel
    ObserveAlbumsUseCase --> LibraryRepository
    AlbumListViewModel --> ObserveAlbumsUseCase

    class PlaybackConnection
    class PlaybackService
    class PlayAlbumUseCase
    PlayAlbumUseCase --> LibraryRepository
    PlayAlbumUseCase --> PlaybackConnection
    PlaybackConnection ..> PlaybackService : MediaController
```

---

## 3. domain 層

### 3.1 result

```kotlin
sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    data class Network(val cause: String) : AppError
    data object Unauthorized : AppError
    data class Forbidden(val reason: ForbiddenReason) : AppError
    data class NotFound(val what: String) : AppError
    data object RateLimited : AppError
    data class Server(val statusCode: Int) : AppError
    data class Unexpected(val cause: String) : AppError
}

enum class ForbiddenReason { ACCOUNT_DISABLED, NO_PERMISSION, UNKNOWN }

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R>
inline fun <T> AppResult<T>.getOrNull(): T?
```

### 3.2 model

定義は [05. データモデル](05-data-model.md) §2 を参照。追加で再生キューを持つ。

```kotlin
data class PlaybackQueue(
    val tracks: List<Track>,
    val currentIndex: Int,
) {
    val current: Track? get() = tracks.getOrNull(currentIndex)

    init { require(currentIndex >= 0) { "currentIndex must not be negative" } }
}
```

### 3.3 auth（会員制）

```kotlin
// domain/auth/User.kt
@JvmInline value class UserId(val value: Long)

data class User(
    val id: UserId,
    val username: String,
    val displayName: String,
    val permissions: Set<Permission>,
)

enum class Permission { MUSIC_READ, UNKNOWN }

// domain/auth/Credentials.kt — ログイン入力。ログに出さないため toString を潰す
data class Credentials(val username: String, val password: String) {
    override fun toString(): String = "Credentials(username=$username, password=***)"
}

// domain/auth/Session.kt
sealed interface Session {
    data object Unauthenticated : Session
    data class Authenticated(val user: User) : Session
}
```

トークン文字列は `Session` に載せない。**UI 層へ秘匿値を流さないため**で、
実際のトークンは `SessionStore` が保持し、通信層だけが参照する。

```kotlin
interface AuthRepository {
    fun observeSession(): Flow<Session>
    /** サーバに問い合わせて現在のセッションを確定する。起動時に呼ぶ。 */
    suspend fun restoreSession(): AppResult<Session>
    suspend fun logIn(credentials: Credentials, deviceName: String): AppResult<User>
    suspend fun logOut(): AppResult<Unit>
}
```

UseCase:

| クラス | シグネチャ |
|---|---|
| `ObserveSessionUseCase` | `operator fun invoke(): Flow<Session>` |
| `RestoreSessionUseCase` | `suspend operator fun invoke(): AppResult<Session>` |
| `LogInUseCase` | `suspend operator fun invoke(credentials: Credentials): AppResult<User>` |
| `LogOutUseCase` | `suspend operator fun invoke(): AppResult<Unit>` |

`LogOutUseCase` は revoke 送信に加え、**ライブラリキャッシュと音声キャッシュを破棄**する。
会員でなくなった端末に曲目を残さないため。

### 3.4 audio（EQ / FX の箱）

v1 では値を保持するだけで再生には反映しない。→ [ADR-0009](adr/0009-reserve-audio-effect-seam.md)

```kotlin
// domain/audio/EqualizerSettings.kt
data class EqualizerBand(
    val centerFrequencyHz: Int,
    val gainMillibel: Int,          // 単位はミリベル。AudioEffect の慣例に合わせる
)

data class EqualizerSettings(
    val enabled: Boolean,
    val bands: List<EqualizerBand>,
    val presetName: String?,
)

sealed interface AudioEffect {
    data class Equalizer(val settings: EqualizerSettings) : AudioEffect
    data class BassBoost(val strengthPermille: Int) : AudioEffect     // 0..1000
    data class Reverb(val preset: ReverbPreset) : AudioEffect
}

enum class ReverbPreset { NONE, SMALL_ROOM, MEDIUM_ROOM, LARGE_ROOM, MEDIUM_HALL, LARGE_HALL, PLATE }

data class AudioEffectConfig(val effects: List<AudioEffect>) {
    companion object { val Disabled: AudioEffectConfig = AudioEffectConfig(emptyList()) }
}

interface AudioEffectRepository {
    fun observeConfig(): Flow<AudioEffectConfig>
    suspend fun update(config: AudioEffectConfig)
}
```

### 3.5 text

```kotlin
/** サーバ (tools/nas_lib.py の normalize_text) と同一規則。NFKC は使わない。 */
object TextNormalizer {
    fun normalize(value: String): String
}
```

### 3.6 repository（契約）

```kotlin
interface LibraryRepository {
    fun observeArtists(): Flow<List<Artist>>
    fun observeAlbums(albumArtist: ArtistName?): Flow<List<Album>>
    fun observeTracks(albumId: AlbumId): Flow<List<Track>>
    suspend fun getTrack(id: TrackId): AppResult<Track>
    /** 差分同期。成功時は反映件数を返す。 */
    suspend fun sync(): AppResult<SyncSummary>
}

data class SyncSummary(val updatedCount: Int, val deletedCount: Int)

interface SettingsRepository {
    fun observeSettings(): Flow<AppSettings>
    suspend fun updateServerBaseUrl(url: String)
    suspend fun updateAuthToken(token: String)
    suspend fun clearCredentials()
}

data class AppSettings(
    val serverBaseUrl: String,
    val hasAuthToken: Boolean,        // トークン本体は公開しない
    val audioCacheLimitBytes: Long,
    val cellularStreamingEnabled: Boolean,
    val lastSyncedAt: String?,
)
```

`AppSettings` にトークン本体を載せないのは、UI 層へ秘匿値を流さないため。
再生層は `TokenStore` から直接読む。

### 3.7 usecase

1ユースケース1クラス。`operator fun invoke` で呼び出す。

| クラス | シグネチャ |
|---|---|
| `ObserveArtistsUseCase` | `operator fun invoke(): Flow<List<Artist>>` |
| `ObserveAlbumsUseCase` | `operator fun invoke(albumArtist: ArtistName?): Flow<List<Album>>` |
| `GetAlbumDetailUseCase` | `operator fun invoke(albumId: AlbumId): Flow<List<Track>>` |
| `SyncLibraryUseCase` | `suspend operator fun invoke(): AppResult<SyncSummary>` |
| `PlayAlbumUseCase` | `suspend operator fun invoke(albumId: AlbumId, startAt: TrackId?): AppResult<Unit>` |

`PlayAlbumUseCase` は `LibraryRepository` からトラック一覧を取り、
`PlaybackConnection` にキューを渡す。**再生の起点はここに一本化する**
（ViewModel から直接 `PlaybackConnection` を触らない）。

---

## 4. data 層

### 4.1 remote

```kotlin
interface NutPlayerApi {
    @GET("api/v1/sync")
    suspend fun sync(
        @Query("since") since: String?,
        @Query("limit") limit: Int,
    ): SyncResponseDto

    @GET("api/v1/tracks/{id}")
    suspend fun getTrack(@Path("id") id: Long): TrackDto
}

/** 認証系は独立させる。Authenticator から呼ぶため、AuthInterceptor を通さない。 */
interface AuthApi {
    @POST("api/v1/auth/login")
    suspend fun logIn(@Body request: LoginRequestDto): LoginResponseDto

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequestDto): RefreshResponseDto

    @POST("api/v1/auth/logout")
    suspend fun logOut(@Body request: RefreshRequestDto)

    @GET("api/v1/auth/me")
    suspend fun me(): UserDto
}
```

`AuthApi` を別インターフェースにし、**認証を付けない OkHttpClient** で組み立てる。
同じクライアントを使うと、リフレッシュ要求自体が 401 を起こして
`Authenticator` が無限再帰する。

```kotlin
/** 全リクエストに Bearer を付ける。ストリーミングも同じ経路を通す（§5.4）。 */
class AuthInterceptor(private val sessionStore: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response
}

/**
 * 接続先を設定値へ差し替える。Retrofit のベース URL は固定の仮値に置く。
 * シングルトンの Retrofit を作り直さずにサーバ変更を反映させるため。
 */
class ServerUrlInterceptor(
    private val settings: SettingsDataStore,
    private val rewriter: ServerUrlRewriter,
) : Interceptor

/** 書き換えの純粋関数部分。副作用が無いので単体で試験する。 */
class ServerUrlRewriter {
    fun rewrite(request: Request, baseUrl: String): Request
}

/**
 * 401 を受けたら1回だけリフレッシュして元のリクエストを再試行する。
 * 失敗した場合はセッションを破棄し、UI は Login へ遷移する。
 */
class TokenAuthenticator(
    private val sessionStore: SessionStore,
    private val authApi: Provider<AuthApi>,   // 循環依存を避けるため遅延解決
    private val onSessionLost: () -> Unit,
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request?
}
```

`Authenticator.authenticate` が `null` を返すと OkHttp は再試行を諦める。
**再試行回数は `response.priorResponse` を辿って判定し、2回目以降は `null` を返す**
（無限ループ防止）。

Mapper:

```kotlin
class TrackDtoMapper {
    fun toEntity(dto: TrackDto): TrackEntity
}
```

DTO → Entity の直行にしているのは、同期経路で domain を経由する必要がないため。
domain への変換は Entity 側の Mapper が担う。

### 4.2 local

```kotlin
@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE album_id = :albumId ORDER BY disc_no, track_no")
    fun observeByAlbum(albumId: String): Flow<List<TrackEntity>>

    @Query("""
        SELECT album_id AS albumId, album, album_artist AS albumArtist, series,
               MAX(year) AS year, COUNT(*) AS trackCount,
               COUNT(DISTINCT COALESCE(disc_no, 1)) AS discCount,
               MAX(has_art) AS hasArtwork,
               MAX(sample_rate) AS maxSampleRate, MAX(bit_depth) AS maxBitDepth
        FROM tracks GROUP BY album_id ORDER BY album_artist, album
    """)
    fun observeAlbums(): Flow<List<AlbumProjection>>

    @Query("""
        SELECT album_artist AS albumArtist, MIN(series) AS series,
               COUNT(DISTINCT album_id) AS albumCount, COUNT(*) AS trackCount
        FROM tracks GROUP BY album_artist ORDER BY album_artist
    """)
    fun observeArtists(): Flow<List<ArtistProjection>>

    @Upsert suspend fun upsertAll(tracks: List<TrackEntity>)
    @Query("DELETE FROM tracks WHERE id IN (:ids)") suspend fun deleteByIds(ids: List<Long>)
}
```

```kotlin
@Database(entities = [TrackEntity::class], version = 1, exportSchema = true)
abstract class NutPlayerDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
}
```

Mapper:

```kotlin
class TrackEntityMapper {
    fun toDomain(entity: TrackEntity): Track
}
class AlbumProjectionMapper {
    fun toDomain(projection: AlbumProjection): Album
}
class ArtistProjectionMapper {
    fun toDomain(projection: ArtistProjection): Artist
}
```

### 4.3 preference

```kotlin
class SettingsDataStore(private val dataStore: DataStore<Preferences>) {
    fun observe(): Flow<AppSettings>
    suspend fun setServerBaseUrl(url: String)
    suspend fun setLastSyncedAt(value: String)
}

/**
 * EncryptedSharedPreferences。再生層・通信層の両方から参照するため独立させる。
 * トークンは UI 層へ渡さない。
 */
class SessionStore(context: Context) {
    fun readAccessToken(): String?
    fun readRefreshToken(): String?
    fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long)
    fun isAccessTokenExpired(nowEpochMs: Long): Boolean
    fun clear()
}

/** EQ / FX 設定の永続化。v1 は保存と読み出しのみで再生には影響しない。 */
class AudioEffectDataStore(private val dataStore: DataStore<Preferences>) {
    fun observe(): Flow<AudioEffectConfig>
    suspend fun update(config: AudioEffectConfig)
}
```

### 4.4 repository 実装

```kotlin
class LibraryRepositoryImpl(
    private val api: NutPlayerApi,
    private val trackDao: TrackDao,
    private val dtoMapper: TrackDtoMapper,
    private val entityMapper: TrackEntityMapper,
    private val albumMapper: AlbumProjectionMapper,
    private val artistMapper: ArtistProjectionMapper,
    private val settings: SettingsDataStore,
) : LibraryRepository
```

`sync()` の流れ:

1. `settings.observe().first().lastSyncedAt` を取得
2. `api.sync(since, limit)` を `has_more` が false になるまで反復
3. `dtoMapper.toEntity` で変換し `trackDao.upsertAll`
4. `deleted_ids` を `trackDao.deleteByIds`
5. 応答の `server_time` を `settings.setLastSyncedAt`
6. 例外は捕捉して `AppError` へ変換（**domain より上に例外を出さない**）

---

## 5. playback 層

### 5.0 domain 側のポート

`PlayAlbumUseCase` は domain に属するため、Android 依存の `PlaybackConnection` を
直接参照できない。**再生操作の契約を domain 側に置き、playback 層が実装する。**

```kotlin
// domain/playback/PlaybackController.kt
interface PlaybackController {
    val state: StateFlow<PlaybackState>
    val queue: StateFlow<PlaybackQueue>

    suspend fun setQueue(tracks: List<Track>, startIndex: Int)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipToNext()
    fun skipToPrevious()
    /** ログアウト時に再生停止とキュー破棄を行う。 */
    suspend fun stopAndClear()
}
```

`PlaybackState` も domain（`domain/playback/`）に置く。`Track` を参照するため。

### 5.1 状態遷移

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Buffering: setQueue + play
    Buffering --> Playing: 準備完了
    Playing --> Paused: 一時停止 / フォーカス喪失
    Paused --> Playing: 再開
    Playing --> Buffering: シーク / 次の曲
    Playing --> Idle: キュー終端
    Buffering --> Failed: 通信失敗
    Failed --> Buffering: 再試行
```

```kotlin
sealed interface PlaybackState {
    data object Idle : PlaybackState
    data class Buffering(val track: Track) : PlaybackState
    data class Playing(val track: Track, val positionMs: Long) : PlaybackState
    data class Paused(val track: Track, val positionMs: Long) : PlaybackState
    data class Failed(val track: Track?, val error: AppError) : PlaybackState
}
```

### 5.2 PlaybackService

`MediaSessionService` を継承。プレイヤーの所有者であり、
通知・Bluetooth・オーディオフォーカス・Android Auto はここから供給される。

```kotlin
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject lateinit var dataSourceFactory: PlayerDataSourceFactory

    private val sessionDelegate = lazy { createSession() }
    private val session: MediaSession by sessionDelegate

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession
    override fun onTaskRemoved(rootIntent: Intent?)
    override fun onDestroy()
}
```

`var` を使わずに済ませるため `lazy` デリゲートを保持し、
`onDestroy` では `sessionDelegate.isInitialized()` で解放要否を判定する。

> `@Inject lateinit var` は Hilt のフィールド注入で不可避のため、
> [06 §1.2](06-coding-standards.md) の例外として許容する。

`onTaskRemoved`: 再生中なら停止しない。タスクを消しても通知が唯一の操作手段として残る。

### 5.3 PlaybackConnection

UI と Service の橋渡し。`MediaController` を保持し `StateFlow` を公開する。

```kotlin
@Singleton
class PlaybackConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    private val mediaItemFactory: MediaItemFactory,
) {
    val state: StateFlow<PlaybackState>
    val queue: StateFlow<PlaybackQueue?>

    suspend fun setQueue(tracks: List<Track>, startIndex: Int)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipToNext()
    fun skipToPrevious()
}
```

### 5.4 PlayerDataSourceFactory（重要）

**ExoPlayer は Retrofit を経由しない**ため、認証を別途通す必要がある。
ただし `media3-datasource-okhttp` を使い、**data 層と同じ認証付き OkHttpClient を渡す**ことで、
`AuthInterceptor` と `TokenAuthenticator` がそのまま適用される。

```kotlin
class PlayerDataSourceFactory(
    private val okHttpClient: OkHttpClient,   // @Authenticated
    private val cache: SimpleCache,
) {
    fun create(): DataSource.Factory   // OkHttpDataSource + CacheDataSource
}
```

`setDefaultRequestProperties` で固定ヘッダを埋め込む方法は**採らない**。
トークンはリフレッシュで更新されるため、生成時に焼き込むと更新後に 401 が続く。
インターセプタ経由なら毎リクエストで最新のトークンが載り、
401 のときは `TokenAuthenticator` が再生中でも自動更新する。

- `OkHttpDataSource.Factory(okHttpClient)` を `CacheDataSource.Factory` で包む
- `SimpleCache` は `PlaybackModule` で `@Singleton` として1つだけ生成する
  （同一ディレクトリに複数生成すると実行時に例外になる）
- 通知のジャケット取得も同じ DataSource を使う（`MediaSession.setBitmapLoader`）。
  ジャケットも認証が要るため、既定の BitmapLoader では 401 になる

### 5.5 StreamUrlBuilder / MediaItemFactory

```kotlin
class StreamUrlBuilder(private val settings: SettingsDataStore) {
    suspend fun stream(trackId: TrackId): String                 // {base}/api/v1/stream/{id}
    suspend fun cover(albumId: AlbumId, size: CoverSize): String // {base}/api/v1/cover/{id}?size=
    fun observeCoverBase(): Flow<String>                         // サーバ変更に追随させる
}

class MediaItemFactory(private val urlBuilder: StreamUrlBuilder) {
    suspend fun create(track: Track): MediaItem   // MediaMetadata に曲名・ジャケURL を載せる
}
```

`MediaMetadata` を埋めることで、通知とロック画面と Android Auto の表示が揃う。

ジャケットのサイズは `CoverSize`（`128` / `512` / `original`）で受ける。
サーバはこの3値以外を 422 で弾くため、`Int` で持つと不正な値がコンパイルを通ってしまう。

### 5.6 AudioEffectController（EQ / FX の箱）

**v1 では No-Op 実装のみを置き、再生パイプラインには何も挟まない。**
将来の実装で `PlaybackService` と DI 以外を書き換えずに済ませるための差し込み口。

```kotlin
interface AudioEffectController {
    /** ExoPlayer の audioSessionId を受け取る。0 は無効値。 */
    fun attach(audioSessionId: Int)
    fun apply(config: AudioEffectConfig)
    fun release()
}

/** v1 の実装。何もしない。 */
class NoOpAudioEffectController : AudioEffectController {
    override fun attach(audioSessionId: Int) = Unit
    override fun apply(config: AudioEffectConfig) = Unit
    override fun release() = Unit
}
```

`PlaybackService` は `Player.Listener.onAudioSessionIdChanged` で
`attach` を呼ぶだけにしておく。実装が No-Op なら何も起きない。

将来の選択肢は2つあり、**どちらを採ってもこのインターフェースの内側で収まる**。

| 実装方式 | 内容 | 長所 / 短所 |
|---|---|---|
| A. `android.media.audiofx` | `Equalizer` / `BassBoost` / `PresetReverb` を `audioSessionId` に接続 | 実装が軽い / バンド数・効きが端末依存 |
| B. Media3 `AudioProcessor` | `RenderersFactory` を差し替え、自前 DSP をチェーンに挟む | 端末非依存で完全制御 / DSP を自前実装 |

B に備え、`RenderersFactory` も DI で供給する形にしておく。

```kotlin
// PlaybackModule
@Provides fun provideRenderersFactory(@ApplicationContext context: Context): RenderersFactory =
    DefaultRenderersFactory(context)   // 将来ここを差し替えて AudioProcessor を挿入する
```

`ExoPlayer.Builder(context, renderersFactory)` で受け取ること。
**v1 でここを `ExoPlayer.Builder(context)` にすると、後から挿入する際に
サービスの組み立てを書き換える必要が生じる。**

---

## 6. ui 層

各画面は `Screen` / `ViewModel` / `UiState` の3点セット。

```kotlin
sealed interface Destination {
    data object Splash : Destination
    data object ServerSetup : Destination
    data object Login : Destination
    data object Library : Destination
    data class AlbumDetail(val albumId: AlbumId) : Destination
    data object Player : Destination
    data object Settings : Destination
}
```

起動時の振り分けは `RootViewModel` が担う。**画面側でセッション判定をしない。**

```kotlin
sealed interface RootUiState {
    data object Deciding : RootUiState
    data class Routed(val start: Destination) : RootUiState
}
```

| 画面 | UiState | ViewModel の依存 |
|---|---|---|
| Splash | `RootUiState` | `RestoreSessionUseCase`, `SettingsRepository` |
| ServerSetup | `Editing(url)` / `Verifying` / `Failed(error)` | `SettingsRepository` |
| **Login** | `Idle` / `Submitting` / `Failed(error)` | `LogInUseCase` |
| Library | `Loading` / `Ready(artists, albums)` / `Failed` | `ObserveArtistsUseCase`, `ObserveAlbumsUseCase`, `SyncLibraryUseCase` |
| AlbumDetail | `Loading` / `Ready(album, tracks)` / `Failed` | `GetAlbumDetailUseCase`, `PlayAlbumUseCase` |
| Player | `PlaybackState` をそのまま利用 | `PlaybackConnection` |
| Settings | `Ready(user, settings)` | `ObserveSessionUseCase`, `LogOutUseCase`, `SettingsRepository` |

Login 画面の要件:

- パスワードは `PasswordVisualTransformation` で伏せ、`Credentials.toString()` も伏せる
- 失敗理由は「ユーザ名またはパスワードが違います」に統一し、
  **どちらが誤りかを示さない**（サーバ側の応答も区別しない）
- 429 を受けたら試行回数超過として待機を促す
- 入力中はボタンを無効化し、二重送信を防ぐ

Settings 画面には、将来のエフェクト設定の置き場として
「オーディオ効果（準備中）」の項目を**無効状態で**置く。導線を先に決めておくことで、
実装時に画面構成を変えずに済む。

共通コンポーネント: `MiniPlayer`, `AlbumCard`, `TrackRow`, `HighResBadge`, `ErrorBanner`。

`HighResBadge` は `AudioQuality.isHighResolution` を見て表示する。
**「音源が HR であること」と「端末が HR で出力していること」は別**なので、
Player 画面では音源スペック（96kHz/24bit）を表示し、出力の実際は謳わない。

---

## 7. di 層

| モジュール | 提供するもの |
|---|---|
| `NetworkModule` | `Json`, `Retrofit`, `NutPlayerApi`。**認証付き**の `OkHttpClient`（`ServerUrlInterceptor` + `AuthInterceptor` + `TokenAuthenticator`） |
| `AuthModule` | `SessionStore`, `AuthApi`。**認証を付けない** `OkHttpClient`（`@Named("noAuth")`） |
| `DatabaseModule` | `NutPlayerDatabase`, `TrackDao` |
| `RepositoryModule` | `@Binds` で実装をインターフェースへ束ねる |
| `PlaybackModule` | `SimpleCache`（`@Singleton`）, `RenderersFactory`, `PlayerDataSourceFactory`, `PlaybackConnection` |
| `AudioEffectModule` | `AudioEffectController` を `NoOpAudioEffectController` に bind |

OkHttpClient を2種類に分ける理由は §4.1 のとおり。
リフレッシュ要求自体に `Authenticator` が効くと無限再帰する。

`RepositoryModule` は M3 まで `src/debug` と `src/release` に分けて配置し、
debug ではフェイクを bind していた（→ [ADR-0007](adr/0007-fake-repository-for-parallel-development.md)）。
M4 で実 API が稼働したため `src/main` に一本化し、ビルド種別による差異を無くした。
「デバッグでは動くがリリースで落ちる」経路を残さないため。
フェイクは削除せず、端末もサーバも要らない `src/test` のユースケース試験で使う。

Retrofit のベース URL は生成時に固定される。サーバ変更を再起動なしで反映させるため、
ベース URL には仮値を入れ、実際の宛先は `ServerUrlInterceptor` が毎リクエスト解決する（§4.1）。

---

## 8. スレッド方針

| 処理 | ディスパッチャ |
|---|---|
| Room / Retrofit | ライブラリ側で IO に切り替わるため指定しない |
| Mapper のループ | `Dispatchers.Default`（2,035 件の変換） |
| `MediaController` 操作 | **メインスレッド必須**。`PlaybackConnection` が保証する |
| UseCase | 呼び出し元のコンテキストを尊重し、内部で切り替えない |

---

## 9. v1 で作らないもの

検索・プレイリスト・オフライン DL・トランスコード・会員登録。
ただし `TrackEntity` に正規化列を持たせてあるため、検索は DAO のクエリ追加だけで実装できる。

### 箱だけ用意するもの

| 対象 | v1 で置くもの | 将来の追加範囲 |
|---|---|---|
| EQ / FX | `domain/audio` のモデル、`AudioEffectRepository`、`AudioEffectController`（No-Op）、`RenderersFactory` の DI 供給、Settings の無効項目 | 実装クラスを1つ書いて `AudioEffectModule` の bind を差し替える。**他レイヤは変更不要** |

この配置により、EQ 実装時に触るのは
`playback/effect/` の新規クラスと `AudioEffectModule` の1行、
そして Settings 画面の項目を有効化する箇所だけになる。
