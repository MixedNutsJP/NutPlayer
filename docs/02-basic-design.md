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
- `audio`: エフェクト設定のモデル（IIDX 準拠）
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
- `effect`: `AudioProcessor` と設定の受け渡し。
  配下の `effect/dsp` は **media3 も android も import しない純 Kotlin**にして、
  端末なしでテストできる状態を保つ（domain が Android に依存しないのと同じ発想）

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

    Library --> SeriesDetail: シリーズ選択
    Library --> ArtistDetail: アーティスト選択
    Library --> AlbumDetail: アルバム選択
    SeriesDetail --> ArtistDetail: アーティストのチップ
    SeriesDetail --> AlbumDetail: アルバム選択
    ArtistDetail --> AlbumDetail: アルバム選択
    Library --> Player: ミニプレーヤー展開
    AlbumDetail --> Player: 再生開始
    Player --> AlbumDetail: 戻る
    Library --> Settings: 設定を開く
    Settings --> AudioEffect: オーディオ効果
    Settings --> Login: ログアウト
```

| 画面 | 役割 |
|---|---|
| Splash | セッション判定のみ。表示は一瞬 |
| ServerSetup | サーバ URL の入力と疎通確認 |
| **Login** | ユーザ名・パスワード入力。会員のみが通過できる |
| Library | シリーズ / アーティスト / アルバムの一覧（タブ切替） |
| **SeriesDetail** | シリーズ配下のアルバム一覧。**複数アーティストのときだけ**上部にアーティストのチップ行 |
| **ArtistDetail** | そのアルバムアーティストのアルバム一覧 |
| AlbumDetail | ディスク・トラック順の曲一覧、アルバム再生 |
| Player | 再生中の曲、シークバー、キュー |
| Settings | ログアウト、キャッシュ管理、オーディオ効果への導線 |
| **AudioEffect** | 4バンド EQ・Filter・効果量・VEFX の設定 |

一覧系（Library / SeriesDetail / ArtistDetail）と AlbumDetail の下端には
常に **ミニプレーヤー**を表示する。

**シリーズ詳細で単一アーティストのとき中間階層を挟まない**理由は
[ADR-0011](adr/0011-browse-folders-by-series.md)。45 中 38 が単一アーティストのため、
素直に3階層にすると「1行しかない一覧」を毎回経由することになる。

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
| `effectSettings` | `EffectSettings` | フラット / VEFX OFF | DataStore（JSON 1キー） |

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

---

## 10. オーディオエフェクト

v2 で実装した。方式は **Media3 の `AudioProcessor` による自前 DSP**
（→ [ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md)）。
構成は beatmania IIDX の VEFX に倣う
（→ [ADR-0013](adr/0013-model-effects-after-iidx-vefx.md)）。

### 再生パイプライン上の位置

```mermaid
graph LR
    S[PlaybackService] --> E[ExoPlayer]
    RF[EffectRenderersFactory] -->|buildAudioSink| AS[DefaultAudioSink]
    E --> AS
    AS -->|setAudioProcessors| AP[NutEffectAudioProcessor]
    AP --> AT[AudioTrack]
```

音の加工は**レンダラの内側**で完結する。`PlaybackService` はエフェクトを一切知らない。

### 設定の流れ

```mermaid
graph LR
    VM[AudioEffectViewModel] -->|update| RP[AudioEffectRepository]
    RP -->|DataStore| RP
    RP -->|observeSettings| AP2[EffectSettingsApplier]
    AP2 -->|publish| BUS["EffectSettingsBus<br/>AtomicReference"]
    BUS -.->|1バッファ1回だけ読む| PROC[NutEffectAudioProcessor]
```

`EffectSettingsApplier` は `NutPlayerApp` から起動する。`PlaybackService` に持たせると
**サービスが動いていない間の設定変更を取り逃す**（[07 §9](07-audio-dsp.md)）。

`AtomicReference` 1本だけをスレッド境界にするのは、
**オーディオスレッドでロックを取ると音飛びになる**ため。

### 信号連鎖

```
効果量（各パラメータへ掛かる係数。信号段ではない）
VEFX（1種類だけ） → EQ（4バンド） → Filter → リミッター → 波形整形
```

係数の式・定数・順序の根拠は [07. オーディオ DSP](07-audio-dsp.md)。
**出力音量は持たない**（→ [ADR-0014](adr/0014-scale-parameters-instead-of-output-volume.md)）。
端末の音量ボタンと役割が重複し、「音が小さい」ときにどちらを疑うか分からなくなるため。
