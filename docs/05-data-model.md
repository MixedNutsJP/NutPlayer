# 05. データモデル

同一の概念が3つの表現を持つ。責務が違うため統合せず、Mapper で明示的に変換する。

| 表現 | 置き場所 | 目的 | 制約 |
|---|---|---|---|
| **DTO** | `shared` `remote/dto` | API の通信形式 | サーバの都合に従う。`@Serializable` |
| **Domain** | `domain/model` | アプリのビジネスモデル | Android 非依存、不変、型安全 |
| **Entity** | `data/local/entity` | Room の永続化形式 | SQLite が扱える型のみ |

---

## 1. 保持方針

Room の DB は**2本ある**。性質が正反対なので分けている
（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。

| DB | 中身 | 由来 | 失ったら |
|---|---|---|---|
| `nutplayer.db` | `tracks` | サーバ | **`/sync` で再構築できる** |
| `nutplayer_user.db` | `playlists`, `playlist_entries` | ユーザーの操作 | **復元できない** |

前者は `fallbackToDestructiveMigration()` で気軽に捨てる。
後者は `Migration` を明示的に書く。**同居させると、次のスキーマ変更でプレイリストが消える。**

### 1.1 キャッシュ側: トラックを単一の真実とする

`nutplayer.db` に永続化するのは **`TrackEntity` のみ**。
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

フォルダツリーも同じ考え方で、`rel_path` の列から**端末側で組み立てる**。
サーバに階層用のエンドポイントは足さない（→ [08 §7](08-playlist-and-m3u.md)）。

### 1.2 ユーザーデータ側: 曲は ID で参照する

`playlist_entries` は `track_id` を素の `Long` で持つ。
**DB が別なので外部キー制約が張れない。**

これは制約ではなく性質で、**キャッシュを捨ててもプレイリストが生き残る**ことを意味する。
解決できない `track_id` は `title_snapshot` で描く（§2）。

---

## 2. Domain モデル

```kotlin
// domain/model/Ids.kt
@JvmInline value class TrackId(val value: Long)
@JvmInline value class AlbumId(val value: String)
@JvmInline value class ArtistName(val value: String)
@JvmInline value class PlaylistId(val value: Long)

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
    val series: String,          // 第1階層フォルダ名。副題の表示にのみ使う
    val relativePath: String?,   // rel_path。サーバ対応前は null（→ ADR-0018）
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
    val series: String,          // 代表値。複数シリーズに跨る場合は MIN が入る
    val albumCount: Int,
    val trackCount: Int,
)

// domain/model/AlbumFilter.kt
sealed interface AlbumFilter {
    data object All : AlbumFilter
    data class ByArtist(val artist: ArtistName) : AlbumFilter
}

// domain/model/Playlist.kt（v3）
data class Playlist(
    val id: PlaylistId,
    val name: String,
    val entries: List<PlaylistEntry>,
) {
    val trackCount: Int get() = entries.size
    val playableTracks: List<Track> get() = entries.mapNotNull { it.track }
}

data class PlaylistEntry(
    val position: Int,
    val trackId: TrackId,
    /** 追加した時点の曲名。track が解決できないときだけ表に出る。 */
    val titleSnapshot: String,
    val track: Track?,
) {
    val displayTitle: String get() = track?.title ?: titleSnapshot
    val isPlayable: Boolean get() = track != null
}
```

`albumArtist` を `ArtistName` 型にしているのは、`artist`（実演者）との
取り違えをコンパイル時に防ぐため。実測で `artist` は 210 種に散り、
`album_artist` は 71 種。**一覧に使うのは後者**（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）。

**`series` は v3 で素の `String` に戻した。** v2 では `SeriesName` に型付けしていたが、
フォルダ表示を実ツリーにしたことで**識別子としての役割が無くなり**、
一覧の副題（`ラブライブ ・ 1枚 ・ 45曲`）を出すだけの表示用文字列になったため
（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)）。
階層を辿る鍵は `relativePath` が担う。

**絞り込みは nullable 引数を並べず `AlbumFilter` で受ける。**
`observeAlbums(albumArtist: ArtistName?, ...)` のように並べると
「両方指定」という意味のない組み合わせが型として作れてしまう（[06 §1.5](06-coding-standards.md)）。
DAO 側は `(:p IS NULL OR col = :p)` のままで、Repository 実装が `when` で翻訳する。

**`PlaylistEntry.track` を nullable にしているのが要点。**
キャッシュ DB を捨てた直後やサーバから曲が消えた場合に解決できなくなるが、
**行は消さず `titleSnapshot` で描く**。曲が減ったことがユーザーに見える方がよい
（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。

---

## 3. Entity（Room）

```kotlin
@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["album_id"]),
        Index(value = ["album_artist"]),
        Index(value = ["series"]),
        // v3。ツリー組み立てと M3U の照合で引く
        Index(value = ["rel_path"]),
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
    // v3。サーバが未対応の間は null（→ ADR-0018）
    @ColumnInfo(name = "rel_path") val relativePath: String?,
    // 検索用。サーバと同一規則で正規化した値（→ §6）
    @ColumnInfo(name = "title_norm") val titleNormalized: String,
    @ColumnInfo(name = "album_norm") val albumNormalized: String,
    @ColumnInfo(name = "artist_norm") val artistNormalized: String,
)
```

### 同期カーソル（v3）

**キャッシュ DB の中に置く。** DataStore に置いてはいけない。

```kotlin
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    /** 1行しか持たない。 */
    @PrimaryKey @ColumnInfo(name = "id") val id: Int = SINGLETON_ID,
    /** サーバが返した server_time。端末時計は使わない。 */
    @ColumnInfo(name = "last_synced_at") val lastSyncedAt: String?,
)
```

#### なぜ DataStore ではいけないか（2026-08-01 に実機で判明）

`rel_path` 列を足して version を上げたところ、**ライブラリが 2,035 曲から 33 曲に減った。**

```
1. スキーマ変更で fallbackToDestructiveMigration() が tracks を空にする
2. カーソルは DataStore に残るので、次の同期が since=<前回値> で走る
3. 差分の33曲しか返らず、残り 2,002 曲が永久に戻らない
```

**カーソルは「どこまでキャッシュに取り込んだか」を表す値**なので、
キャッシュと同じ寿命でなければ意味を持たない。
同じ DB に置けば、キャッシュが消えるときに必ず一緒に消えて全件同期に戻る。
**不変条件を構造で担保する。**

[ADR-0016](adr/0016-separate-user-data-database.md) と対になる判断である。

| データ | キャッシュとの関係 | 置き場所 |
|---|---|---|
| プレイリスト | 寿命を共有**してはいけない** | `nutplayer_user.db` |
| 同期カーソル | 寿命を共有**しなければならない** | `nutplayer.db` |

どちらも「どのデータがどのデータと一緒に死ぬべきか」という同じ問いへの答え。

`AppSettings` から `lastSyncedAt` は削除した。UI で使われておらず、
残すと常に `null` を返す誤解を招く項目になるため。

### ユーザーデータ側（v3）

**別 DB。外部キーは同じ DB 内なので張れる**（`playlists` ↔ `playlist_entries`）。
`track_id` だけが DB をまたぐので制約なし。

```kotlin
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "playlist_entries",
    primaryKeys = ["playlist_id", "position"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlist_id"), Index("track_id")],
)
data class PlaylistEntryEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    /** 0..n-1 の隙間なし。並べ替えは1トランザクションで全行を書き直す（→ 08 §1.2）。 */
    @ColumnInfo(name = "position") val position: Int,
    /** キャッシュ DB の tracks.id。**DB をまたぐので外部キーは張れない。** */
    @ColumnInfo(name = "track_id") val trackId: Long,
    /** 追加した時点の曲名。キャッシュを捨てても行を描ける（→ ADR-0016）。 */
    @ColumnInfo(name = "title_snapshot") val titleSnapshot: String,
)
```

`position` を主キーに含めるのは、**同じ位置に2行入る状態を DB が拒む**ようにするため。
並べ替えの実装を間違えても、不整合がその場で例外になる。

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

data class SeriesProjection(
    val series: String,
    val representativeArtist: String,   // MIN(album_artist)
    val artistCount: Int,               // COUNT(DISTINCT album_artist)
    val albumCount: Int,                // COUNT(DISTINCT album_id)
    val trackCount: Int,
)
```

Room の射影は `Any` を使わず専用クラスで受ける。
**射影の中では `series` も `albumArtist` も生の `String`** のままにし、
`value class` への変換は Mapper が行う（§5 の方針どおり、境界で変換する）。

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

/** 招待からの引き継ぎ（v6）。応答は LoginResponseDto と同一形状（→ ADR-0021）。 */
@Serializable
data class ExchangeRequestDto(@SerialName("code") val code: String)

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

`LoginRequestDto` と `ExchangeRequestDto` はログ出力の対象にしない。
OkHttp の `HttpLoggingInterceptor` は**`/auth/` 配下を除外する**か、`Level.BASIC` に留める。

**引き継ぎコードをクエリ文字列ではなくボディで受ける契約になっているのが効いている。**
BASIC は URL を出すため、クエリに載せる契約だったら debug ログに残っていた。
`HandoffCode` は `Credentials` と同じく `toString()` を伏せる。

`permissions` は未知の値を落とさず `Permission.UNKNOWN` に写す。
サーバ側で権限が増えてもクライアントが例外にならないようにするため。

---

## 5. 対応表

| Domain | Entity | DTO | 備考 |
|---|---|---|---|
| `TrackId(Long)` | `id: Long` | `id: Long` | value class は Mapper で剥がす |
| `AlbumId(String)` | `album_id: String` | `album_id` | 内容依存の安定 ID |
| `ArtistName(String)` | `album_artist: String` | `album_artist` | |
| `SeriesName(String)` | `series: String` | `series` | **Entity と DTO は `String` 据え置き**。境界で変換する |
| `AudioQuality`（複合） | `codec` / `sample_rate` / `bit_depth` / `channels` / `bitrate` | 同左 | Entity では平坦化 |
| `Album`（導出） | `AlbumProjection` | `AlbumDto` | クライアントは射影を使う |
| `Artist`（導出） | `ArtistProjection` | `ArtistDto` | 同上 |
| `Series`（導出） | `SeriesProjection` | **対応なし** | 端末側の集約のみ。サーバに問い合わせない |
| `AlbumFilter`（sealed） | DAO の nullable 引数2つ | — | Repository 実装が `when` で翻訳 |
| `Track.durationSeconds` | `duration: Double` | `duration` | 秒。UI 側で整形 |
| `isHighResolution`（算出） | 保持しない | 保持しない | `AudioQuality` が計算する |

`isHighResolution` を永続化しないのは、判定規則が変わったときに
**再同期なしで挙動を変えられる**ようにするため。

### 5.1 オフラインの ID（→ [ADR-0070](adr/0070-play-a-local-library-without-the-server.md)）

オフラインでは**サーバが id をくれない**ので、こちらで作る。

| | 作り方 |
|---|---|
| `TrackId` | `md5(相対パス)` の**先頭 8 バイトを符号付き Long** として読む |
| `AlbumId` | `md5(album_artist + "\x1f" + album)` の**先頭 16 桁**（**サーバと同じ規則**） |

**連番にしない。** 連番だと再スキャンのたびに id が変わり、
プレイリスト（素の `Long` を持つ。§1.2）が**別の曲を指す。**
黙って違う曲が鳴るので、気づけない。

`AlbumId` をサーバと同じ規則にしてあるのは、M3U をまたいだ行き来で
照合の段2（`album_id` 一致）を効かせるため（[ADR-0017](adr/0017-m3u-dialect-and-matching.md)）。

> **オンラインの id と衝突しないのか。** する可能性はあるが、**問題にならない。**
> 両者は[入れ物ごと分かれている](adr/0070-play-a-local-library-without-the-server.md)ので、
> 同じ数が同じ表に並ぶことが無い。

**相対パスは音源ルートからの相対。** ルートを変えると id が全部変わる。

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
| アクセストークン / リフレッシュトークン | Android: EncryptedSharedPreferences<br>Windows: `session.json`（**DPAPI で暗号化**。→ [ADR-0069](adr/0069-encrypt-what-the-app-leaves-on-the-device.md)） | Room に置かない。バックアップ対象外（`allowBackup=false`） |
| 落とした音源（音声キャッシュ） | Windows: `%LOCALAPPDATA%\NutPlayer\audio\<trackId>`（**AES-256-CTR で暗号化**） | 捨ててよいもの。鍵（`cache.key`）を失ったら丸ごと捨てて落とし直す。**nonce は各ファイルの先頭16バイト**（ADR-0069 決定3） |
| `User` | 保持しない | 起動時に `GET /auth/me` で取り直す。古い権限で動かないため |
| `EffectSettings` | DataStore | 端末ごとの好み。サーバと同期しない |
| `PlaybackMode` | DataStore | 同上。**Room には置かない**（再生キューと違い、1つの列挙値で足りる） |
| `PlaybackQueue` | 保持しない | Media3 の `MediaController` が持つ。アプリ再起動で消えるのは許容する |

`PlaybackMode` は**列挙名を1キーに格納**する（`playback_mode` = `"SHUFFLE_REPEAT_ALL"` など）。
序数だと宣言順を変えたときに黙って別のモードになるため使わない。
未知の名前（新しい版で保存した値を古い版が読む場合）は `SEQUENTIAL` に落とす。

`EffectSettings` は JSON 文字列として1キーに格納する。
効果ごとに Preferences のキーを切ると、種類が増えるたびにキーが増えて
「どれが有効か」の判断が散らばるため。

```
key: "audio_effect_config"
value: {
  "schema": 3,
  "vefx": "CHORUS", "vefx_depth": 0.6,
  "eq_low_db": 3.0, "eq_low_mid_db": 0.0, "eq_hi_mid_db": 2.0, "eq_hi_db": 3.0,
  "filter": 0.0, "intensity": 1.0
}
```

`schema` の変遷:

| 版 | 内容 |
|---|---|
| 1 | `audiofx` 前提のミリベル形式（実データなし） |
| 2 | IIDX 準拠へ全面置換（`volume` = 出力音量） |
| **3** | `volume` → `intensity`（効果量）。→ [ADR-0014](adr/0014-scale-parameters-instead-of-output-volume.md) |

`schema` に**既定値を持たせない**のが要点。
kotlinx.serialization は既定値と同じ値のフィールドを書き出さないため、
`= SCHEMA_VERSION` にすると schema が常に省略され、
**どんな古いデータでも現行スキーマとして通ってしまう**（実機の保存内容で発覚した）。
必須にすれば、欠けているデータは復号に失敗して既定へ落ちる。

**キーは v1 から据え置く。** v1 は UI が無効で `update()` を呼ぶ経路が存在せず、
**実データが1件も書かれていない**ため移行対象がない。
新キーを切ると使われない孤児キーが残るだけになる。

読み出しの規則（[ADR-0013](adr/0013-model-effects-after-iidx-vefx.md)）:

| 状況 | 挙動 |
|---|---|
| `schema` が一致しない | `EffectSettings.Default` を返す |
| JSON が壊れている | 同上（`runCatching {}.getOrElse {}` で受ける。例外を投げない） |
| **`vefx` が未知の文字列** | **その項目だけ `OFF` に落とし、EQ / Filter / 効果量は保持する** |
| 値が範囲外 | `value class` の `of()` ファクトリがクランプする |

未知の `vefx` で全体を捨てないのは、将来 `"ECHO"` を保存した版から旧版に戻したときに
**EQ 設定まで消えないようにする**ため（前方互換）。これはテストで固定する。

---

## 8. Room マイグレーション方針

**DB ごとに方針が正反対**（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。

| DB | version | 方針 |
|---|---|---|
| `nutplayer.db`（キャッシュ） | 3 | `fallbackToDestructiveMigration()`。**`Migration` を書かない** |
| `nutplayer_user.db`（ユーザーデータ） | 1 | **破壊的移行を使わない。** `Migration` を明示的に書く |

どちらもスキーマを `app/schemas` に出力する
（`ksp { arg("room.schemaLocation", ...) }` は設定済み）。

### キャッシュ側に `Migration` を書かない理由

失っても `/sync` で再取得できるため、**移行コードを書く手間に見合わない**。
「捨てられること」はキャッシュの性質であり、守るべき設計上の資産と考える。

**v2 の series 対応ではスキーマを変えていない。**
`TrackEntity` には既に `Index(["series"])` があり、集約クエリを1本足すだけで済んだ。

**v3 で version を 3 に上げた。**

| version | 変更 |
|---|---|
| 2 | `rel_path` 列と索引を追加 |
| 3 | 同期カーソルを `sync_state` として取り込み |

既存端末のキャッシュは破棄され、次回の `/sync` で作り直される。
**カーソルも一緒に消えるので全件同期になる**（§3「同期カーソル」）。
実害は初回同期のやり直し（2,035 曲・数秒）だけ。

### ユーザーデータ側に `Migration` を書く理由

サーバに複製が無く、**一度消えたら復元できない**
（→ [ADR-0015](adr/0015-keep-playlists-on-device.md)）。
`fallbackToDestructiveMigration()` を付けないことを `DatabaseModule` にコメントで明示する。

将来スキーマを変えるときは、`Migration(1, 2)` を書き、
**移行前後でプレイリストが保たれることをテストで確認してから**リリースする。
