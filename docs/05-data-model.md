# 05. データモデル

同一の概念が3つの表現を持つ。責務が違うため統合せず、Mapper で明示的に変換する。

| 表現 | 置き場所 | 目的 | 制約 |
|---|---|---|---|
| **DTO** | `data/remote/dto` | API の通信形式 | サーバの都合に従う。`@Serializable` |
| **Domain** | `domain/model` | アプリのビジネスモデル | Android 非依存、不変、型安全 |
| **Entity** | `data/local/entity` | Room の永続化形式 | SQLite が扱える型のみ |

---

## 1. 保持方針: トラックを単一の真実とする

Room に永続化するのは **`TrackEntity` のみ**。
アルバムとアーティストは DAO のクエリで**射影として導出**する。

理由:

- アルバムもアーティストもトラックの集約でしかなく、独立して更新されない
- 同期対象が1種類になり、「トラックだけ更新されアルバムが古い」という不整合が起きない
- 2,035 行しかないため、集約クエリの負荷は無視できる

```
サーバ ── GET /api/v1/sync ──▶ TrackDto[]
                                  │ TrackDtoMapper
                                  ▼
                             TrackEntity   ← Room に保存するのはこれだけ
                                  │
              ┌───────────────────┼───────────────────┐
              ▼                   ▼                   ▼
        AlbumProjection     ArtistProjection      TrackEntity
        (GROUP BY album_id) (GROUP BY album_artist)     │
              │                   │                   │
              ▼                   ▼                   ▼
            Album               Artist              Track      ← domain
```

`/api/v1/albums` と `/api/v1/artists` はサーバ側の確認用途で存在するが、
**クライアントは通常使わない**（`/sync` で得たトラックから導出する）。

---

## 2. Domain モデル

```kotlin
// domain/model/Ids.kt
@JvmInline value class TrackId(val value: Long)
@JvmInline value class AlbumId(val value: String)
@JvmInline value class ArtistName(val value: String)

// domain/model/AudioCodec.kt
enum class AudioCodec { FLAC, MP3, UNKNOWN }

// domain/model/AudioQuality.kt
data class AudioQuality(
    val codec: AudioCodec,
    val sampleRateHz: Int,
    val bitDepth: Int?,        // MP3 は null
    val channels: Int,
    val bitrateKbps: Int?,
) {
    /** 48kHz 超、または 24bit 以上をハイレゾとする（→ 01-overview 用語） */
    val isHighResolution: Boolean
        get() = sampleRateHz > 48_000 || (bitDepth ?: 16) >= 24
}

// domain/model/Track.kt
data class Track(
    val id: TrackId,
    val title: String,
    val artist: String,          // 楽曲ごとの実演者（連名を含む）
    val albumId: AlbumId,
    val albumTitle: String,
    val albumArtist: ArtistName, // 集約キー
    val series: String,          // 第1階層フォルダ名
    val discNumber: Int?,
    val trackNumber: Int?,
    val durationSeconds: Double,
    val quality: AudioQuality,
    val hasArtwork: Boolean,
)

// domain/model/Album.kt
data class Album(
    val id: AlbumId,
    val title: String,
    val albumArtist: ArtistName,
    val series: String,
    val year: Int?,
    val trackCount: Int,
    val discCount: Int,
    val hasArtwork: Boolean,
    val isHighResolution: Boolean,   // 収録曲に1曲でも HR があれば true
)

// domain/model/Artist.kt
data class Artist(
    val name: ArtistName,
    val series: String,
    val albumCount: Int,
    val trackCount: Int,
)
```

`albumArtist` を `ArtistName` 型にしているのは、`artist`（実演者）との
取り違えをコンパイル時に防ぐため。実測で `artist` は 210 種に散り、
`album_artist` は 72 種。**一覧に使うのは後者**（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）。

---

## 3. Entity（Room）

```kotlin
@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["album_id"]),
        Index(value = ["album_artist"]),
        Index(value = ["series"]),
    ],
)
data class TrackEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String,
    @ColumnInfo(name = "series") val series: String,
    @ColumnInfo(name = "disc_no") val discNumber: Int?,
    @ColumnInfo(name = "track_no") val trackNumber: Int?,
    @ColumnInfo(name = "year") val year: Int?,
    @ColumnInfo(name = "duration") val durationSeconds: Double,
    @ColumnInfo(name = "codec") val codec: String,
    @ColumnInfo(name = "sample_rate") val sampleRateHz: Int,
    @ColumnInfo(name = "bit_depth") val bitDepth: Int?,
    @ColumnInfo(name = "channels") val channels: Int,
    @ColumnInfo(name = "bitrate") val bitrateKbps: Int?,
    @ColumnInfo(name = "has_art") val hasArtwork: Boolean,
    // 検索用。サーバと同一規則で正規化した値（→ §6）
    @ColumnInfo(name = "title_norm") val titleNormalized: String,
    @ColumnInfo(name = "album_norm") val albumNormalized: String,
    @ColumnInfo(name = "artist_norm") val artistNormalized: String,
)
```

### 射影（DAO の戻り値専用クラス）

```kotlin
data class AlbumProjection(
    val albumId: String,
    val album: String,
    val albumArtist: String,
    val series: String,
    val year: Int?,
    val trackCount: Int,
    val discCount: Int,
    val hasArtwork: Boolean,
    val maxSampleRate: Int,
    val maxBitDepth: Int?,
)

data class ArtistProjection(
    val albumArtist: String,
    val series: String,
    val albumCount: Int,
    val trackCount: Int,
)
```

Room の射影は `Any` を使わず専用クラスで受ける。

---

## 4. DTO

サーバ応答の形。詳細は [04. API 設計](04-api-design.md)。

```kotlin
@Serializable
data class TrackDto(
    @SerialName("id") val id: Long,
    @SerialName("title") val title: String,
    @SerialName("artist") val artist: String? = null,
    @SerialName("album_id") val albumId: String,
    @SerialName("album") val album: String,
    @SerialName("album_artist") val albumArtist: String,
    @SerialName("series") val series: String,
    @SerialName("disc_no") val discNumber: Int? = null,
    @SerialName("track_no") val trackNumber: Int? = null,
    @SerialName("year") val year: Int? = null,
    @SerialName("duration") val durationSeconds: Double,
    @SerialName("codec") val codec: String,
    @SerialName("sample_rate") val sampleRateHz: Int,
    @SerialName("bit_depth") val bitDepth: Int? = null,
    @SerialName("channels") val channels: Int,
    @SerialName("bitrate") val bitrateKbps: Int? = null,
    @SerialName("has_art") val hasArtwork: Boolean,
)
```

nullable なフィールドには**既定値を与える**。サーバが将来フィールドを増やしても
クライアントが落ちないよう、`Json { ignoreUnknownKeys = true }` を設定する。

### 認証系 DTO

```kotlin
@Serializable
data class LoginRequestDto(
    @SerialName("username") val username: String,
    @SerialName("password") val password: String,
    @SerialName("device_name") val deviceName: String,
)

@Serializable
data class LoginResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long,
    @SerialName("user") val user: UserDto,
)

@Serializable
data class RefreshRequestDto(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class RefreshResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long,
)

@Serializable
data class UserDto(
    @SerialName("id") val id: Long,
    @SerialName("username") val username: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("permissions") val permissions: List<String> = emptyList(),
)
```

`LoginRequestDto` はログ出力の対象にしない。OkHttp の `HttpLoggingInterceptor` は
**`/auth/` 配下を除外する**か、`Level.BASIC` に留める。

`permissions` は未知の値を落とさず `Permission.UNKNOWN` に写す。
サーバ側で権限が増えてもクライアントが例外にならないようにするため。

---

## 5. 対応表

| Domain | Entity | DTO | 備考 |
|---|---|---|---|
| `TrackId(Long)` | `id: Long` | `id: Long` | value class は Mapper で剥がす |
| `AlbumId(String)` | `album_id: String` | `album_id` | 内容依存の安定 ID |
| `ArtistName(String)` | `album_artist: String` | `album_artist` | |
| `AudioQuality`（複合） | `codec` / `sample_rate` / `bit_depth` / `channels` / `bitrate` | 同左 | Entity では平坦化 |
| `Album`（導出） | `AlbumProjection` | `AlbumDto` | クライアントは射影を使う |
| `Artist`（導出） | `ArtistProjection` | `ArtistDto` | 同上 |
| `Track.durationSeconds` | `duration: Double` | `duration` | 秒。UI 側で整形 |
| `isHighResolution`（算出） | 保持しない | 保持しない | `AudioQuality` が計算する |

`isHighResolution` を永続化しないのは、判定規則が変わったときに
**再同期なしで挙動を変えられる**ようにするため。

---

## 6. 文字列正規化

検索とソートで使う。**サーバと完全に同じ規則を実装する。**

```
1. Unicode NFC
2. 全角英数 → 半角      U+FF10-19, U+FF21-3A, U+FF41-5A
3. 全角スペース U+3000 → 半角スペース
4. 全角ハイフン U+FF0D → U+002D
5. チルダ ~ (U+007E) / 〜 (U+301C) → 〜 (U+FF5E) に統一
6. 小文字化
```

**NFKC を使ってはならない。** `μ's` の μ、`☆`、`≡`、`♰` が別文字に潰れる。
実測ライブラリにこれらが含まれる（→ [ADR-0004](adr/0004-avoid-nfkc-normalization.md)）。

参照実装は `tools/nas_lib.py` の `normalize_text()`。
クライアント側は `domain/text/TextNormalizer.kt` として同じ規則を実装し、
**ユニットテストで両者の一致を確認する**（代表的な文字列を固定値で検証）。

---

## 7. 永続化しないもの

| データ | 保存先 | 理由 |
|---|---|---|
| アクセストークン / リフレッシュトークン | EncryptedSharedPreferences | Room に置かない。バックアップ対象外（`allowBackup=false`） |
| `User` | 保持しない | 起動時に `GET /auth/me` で取り直す。古い権限で動かないため |
| `AudioEffectConfig` | DataStore | v1 では保存と読み出しのみ。再生には反映しない |

`AudioEffectConfig` は JSON 文字列として1キーに格納する。
バンド数が可変で、将来エフェクトの種類が増えるため、
Preferences のキーを効果ごとに切らない。

```
key: "audio_effect_config"
value: {"effects":[{"type":"equalizer","enabled":false,"bands":[...]}]}
```

---

## 8. Room マイグレーション方針

- スキーマを `app/schemas` に出力する（`ksp { arg("room.schemaLocation", ...) }` は設定済み）
- v1 の間は破壊的変更を許容し、`fallbackToDestructiveMigration()` を使う。
  キャッシュに過ぎず、失っても `/sync` で再取得できるため
- v1 リリース後は `Migration` を明示的に書く
