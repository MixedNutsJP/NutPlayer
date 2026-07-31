# 02. 基本設計

対象: Android クライアント。前提は [01. 概要設計](01-overview.md)。

---

## 1. アーキテクチャ方針

レイヤードアーキテクチャ（Clean Architecture の簡略版）を採る。
**依存は常に内側（domain）へ向かい、逆流させない。**

```mermaid
graph TD
    UI["ui/<br/>Compose Screen / ViewModel / UiState"]
    PB["playback/<br/>MediaSessionService / PlaybackConnection"]
    DM["domain/<br/>model・repository interface・usecase<br/><b>Android 非依存</b>"]
    DA["data/<br/>remote・local・preference・repository impl"]
    DI["di/<br/>Hilt Module"]

    UI --> DM
    PB --> DM
    DA -->|implements| DM
    DI -.->|注入| UI
    DI -.->|注入| PB
    DI -.->|注入| DA
```

| レイヤ | 責務 | してはいけないこと |
|---|---|---|
| `domain` | ビジネスルール、値オブジェクト、リポジトリの**契約** | Android SDK・Retrofit・Room への依存 |
| `data` | 契約の実装。通信・永続化・設定・**3表現間の変換** | UI 状態を持つ、画面都合の判断 |
| `playback` | Media3 による再生と OS 連携 | ライブラリ取得ロジック、画面状態 |
| `ui` | 画面表示と入力。ViewModel は UseCase を呼ぶだけ | 通信、DB アクセス、マッピング |
| `di` | 依存の組み立て | ロジック |

`domain` を Android 非依存にするのは、**ユニットテストを端末なしで回すため**。
Mapper と UseCase の検証が JVM 上で完結する。

---

## 2. モジュール責務

### domain

- `model`: 不変（`val` のみ）の値オブジェクト。ID は `value class` で型付け
- `repository`: インターフェース定義のみ。実装を知らない
- `usecase`: 1ユースケース1クラス。ViewModel から呼ばれる唯一の入口
- `result`: `AppResult<T>` / `AppError`。例外を投げずに失敗を型で返す

### data

- `remote`: Retrofit インターフェース、DTO、`AuthInterceptor`
- `local`: Room（Database / Entity / DAO）
- `preference`: 設定（DataStore）と秘匿値（EncryptedSharedPreferences）
- `repository`: リモートとローカルを束ねる実装
- `fake`: サーバ完成前の先行開発用（→ [ADR-0007](adr/0007-fake-repository-for-parallel-development.md)）

### playback

- `PlaybackService`: `MediaSessionService`。プレイヤーの所有者
- `PlaybackConnection`: `MediaController` を保持し、UI へ状態を `StateFlow` で流す
- `MediaItemFactory` / `StreamUrlBuilder` / `PlayerDataSourceFactory`

**プレイヤーを ViewModel ではなく Service に置く**のは、通知・Bluetooth・
オーディオフォーカス・Android Auto がすべて `MediaSession` 由来で得られるため。
Activity のライフサイクルから独立させる必要がある。

---

## 3. 画面遷移

会員制のため、**セッションが無い状態ではライブラリに到達できない**。
起動時に `RootViewModel` がセッションを判定し、入口を振り分ける。

```mermaid
stateDiagram-v2
    [*] --> Splash
    Splash --> ServerSetup: サーバURL未設定
    Splash --> Login: 未ログイン / セッション失効
    Splash --> Library: セッション有効

    ServerSetup --> Login: URL 疎通確認 OK
    Login --> Library: 認証成功
    Login --> ServerSetup: サーバを変更

    Library --> AlbumDetail: アルバム選択
    Library --> Player: ミニプレーヤー展開
    AlbumDetail --> Player: 再生開始
    Player --> AlbumDetail: 戻る
    Library --> Settings: 設定を開く
    Settings --> Login: ログアウト
```

| 画面 | 役割 |
|---|---|
| Splash | セッション判定のみ。表示は一瞬 |
| ServerSetup | サーバ URL の入力と疎通確認 |
| **Login** | ユーザ名・パスワード入力。会員のみが通過できる |
| Library | アーティスト一覧 / アルバム一覧（タブ切替） |
| AlbumDetail | ディスク・トラック順の曲一覧、アルバム再生 |
| Player | 再生中の曲、シークバー、キュー |
| Settings | ログアウト、キャッシュ管理、**将来のエフェクト設定の置き場** |

Library / AlbumDetail の下端には常に **ミニプレーヤー**を表示する。

### セッションの扱い

| 事象 | 挙動 |
|---|---|
| アクセストークン期限切れ | OkHttp の `Authenticator` が**自動でリフレッシュ**し、元のリクエストを再試行 |
| リフレッシュ失敗（401） | セッションを破棄し Login へ遷移。**再生は停止する** |
| ログアウト | サーバへ revoke を送り、トークンとライブラリキャッシュを削除 |
| 403（権限なし / 停止中） | 理由を表示してログアウト |

ログアウト時にライブラリキャッシュも消すのは、**会員でなくなった端末に
曲目情報を残さないため**。音声キャッシュ（`SimpleCache`）も併せて破棄する。

---

## 4. データフロー

### 4.1 ライブラリ表示（キャッシュ優先）

```mermaid
sequenceDiagram
    participant VM as ViewModel
    participant UC as ObserveAlbumsUseCase
    participant R as LibraryRepository
    participant DB as Room
    participant API as NutPlayerApi

    VM->>UC: invoke()
    UC->>R: observeAlbums(): Flow<List<Album>>
    R->>DB: Flow で購読
    DB-->>VM: 即座にキャッシュを表示
    Note over R,API: 以降は裏で差分同期
    R->>API: GET /sync?since=<lastSyncedAt>
    API-->>R: 差分 + deleted_ids
    R->>DB: upsert / delete
    DB-->>VM: Flow が再発火し画面更新
```

**ネットワーク往復を待たずに画面を出す。** 2,035 曲の全件取得を起動毎に行わない。

### 4.2 再生開始

```mermaid
sequenceDiagram
    participant UI as AlbumDetailScreen
    participant VM as AlbumDetailViewModel
    participant UC as PlayAlbumUseCase
    participant PC as PlaybackConnection
    participant SV as PlaybackService

    UI->>VM: onTrackClick(trackId)
    VM->>UC: invoke(albumId, startAt)
    UC->>PC: setQueue(tracks, startIndex)
    PC->>SV: MediaController 経由で setMediaItems / play
    SV-->>PC: Player.Listener の状態変化
    PC-->>VM: StateFlow<PlaybackState>
```

---

## 5. 同期方式

| 項目 | 方式 |
|---|---|
| 初回 | `GET /api/v1/sync`（`since` 省略 = 全件）をページングで取得し Room へ格納 |
| 2回目以降 | `since=<前回の server_time>` で差分のみ取得 |
| 削除 | 応答の `deleted_ids` を Room から削除 |
| 起動時 | キャッシュを即表示し、同期は非同期で実行 |
| 手動 | Library 画面の Pull-to-Refresh |

`server_time` はサーバが返した値をそのまま保存する（端末時計を信用しない）。

---

## 6. キャッシュ戦略

| 対象 | 保存先 | 破棄条件 |
|---|---|---|
| ライブラリのメタデータ | Room | 明示的なリセット時のみ |
| ジャケット画像 | Coil のディスクキャッシュ | LRU（既定） |
| 音声データ | Media3 `SimpleCache` | LRU（上限は設定可能。既定 2GB） |
| 認証トークン | EncryptedSharedPreferences | ログアウト時 |

音声キャッシュにより、一度再生した曲の再取得が発生しない。
`album_id` は内容から決まる安定値のため、ジャケットは長期キャッシュしてよい。

---

## 7. エラー処理方針

例外を UI まで伝播させず、`AppResult` / `AppError` で型として扱う。

| `AppError` | 発生源 | UI の扱い |
|---|---|---|
| `Network` | 接続不能・タイムアウト | キャッシュを表示し、再試行を促すバナー |
| `Unauthorized` | 401 | リフレッシュを1回試行。失敗なら Login へ遷移 |
| `Forbidden` | 403 | 理由（権限なし / 停止中）を表示しログアウト |
| `NotFound` | 404 | 該当項目のみエラー表示 |
| `RateLimited` | 429 | 待機を促す。ログイン画面では試行回数超過として表示 |
| `Server` | 5xx | 再試行を促す |
| `Unexpected` | 上記以外 | ログ出力の上、汎用メッセージ |

**キャッシュがある限り、通信失敗で画面を空にしない。**

---

## 8. 設定項目

| キー | 型 | 既定 | 保存先 |
|---|---|---|---|
| `serverBaseUrl` | `String` | 空 | DataStore |
| `accessToken` | `String` | 空 | EncryptedSharedPreferences |
| `refreshToken` | `String` | 空 | EncryptedSharedPreferences |
| `accessTokenExpiresAt` | `Long` | 0 | EncryptedSharedPreferences |
| `audioCacheLimitBytes` | `Long` | 2 GiB | DataStore |
| `cellularStreamingEnabled` | `Boolean` | `true` | DataStore |
| `lastSyncedAt` | `String?` | `null` | DataStore |
| `audioEffectConfig` | `AudioEffectConfig` | 無効 | DataStore（v1 は読み書きのみで未使用） |

---

## 10. オーディオエフェクトの差し込み口

v1 では EQ / FX を実装しないが、**後から構造を壊さずに入れられる位置を確保する**。

```mermaid
graph LR
    R["LibraryRepository<br/>(曲データ)"] --> P[PlaybackConnection]
    P --> S[PlaybackService]
    S --> E[ExoPlayer]
    EC["AudioEffectController<br/><b>v1: No-Op</b>"] -.->|attach audioSessionId| E
    RF["RenderersFactory<br/><b>v1: Default</b>"] -.->|将来 AudioProcessor 挿入| E
```

確保する2箇所:

1. **`AudioEffectController`** — `ExoPlayer` の `audioSessionId` を受け取り、
   OS の `android.media.audiofx`（Equalizer / BassBoost / PresetReverb）を適用する口
2. **`RenderersFactory`** — Media3 の `AudioProcessor` チェーンで自前 DSP を挟む口

どちらを採るかは実装時に決められる。v1 は前者を No-Op、後者を `DefaultRenderersFactory`
にしておく。詳細は [ADR-0009](adr/0009-reserve-audio-effect-seam.md)。

---

## 9. 先行開発の切り替え

`LibraryRepository` の実装を DI で差し替える。UI と再生層はインターフェースしか
知らないため、実 API 完成後の変更は Hilt モジュールの bind 1 行に収まる。

```
domain/repository/LibraryRepository        ← 契約
  ├─ data/repository/LibraryRepositoryImpl  本番（Retrofit + Room）
  └─ data/fake/FakeLibraryRepository        開発（インメモリ）

domain/repository/AuthRepository           ← 契約
  ├─ data/repository/AuthRepositoryImpl     本番（AuthApi + SessionStore）
  └─ data/fake/FakeAuthRepository           開発（固定の会員1名で常に成功）
```

M3 までは `debug` ソースセットの `RepositoryModule` でフェイクを bind していた。
`FakeAuthRepository` は**認証失敗と 403 も再現できるようにしてある**。
ログイン画面のエラー表示は正常系より壊れやすく、実 API を待たずに詰めておきたかったため。

**M4（2026-08-01）でサーバが稼働したため、`RepositoryModule` を `src/main` に一本化した。**
debug / release とも実装を bind する。フェイクは `src/test` から使い続ける
（→ [ADR-0007](adr/0007-fake-repository-for-parallel-development.md) 「その後」）。
