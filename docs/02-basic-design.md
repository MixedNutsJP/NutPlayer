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

**モジュールが分かれている。** `shared` にあるものは Windows 版でもそのまま動く。

`shared` 側:

- `remote`: Retrofit インターフェース、DTO、`AuthInterceptor`。
  [04. API 設計](04-api-design.md) の契約の実装そのもので、**サーバは共通**
  （→ [ADR-0038](adr/0038-share-the-network-layer.md)）
- `domain/m3u`: M3U の解析と書き出し。**Android に依存しない純粋ロジック**
- `fake`: サーバ完成前の先行開発用（→ [ADR-0007](adr/0007-fake-repository-for-parallel-development.md)）。
  Windows 版の UI 開発でも使える

`androidApp` 側:

- `local`: Room。**DB を2本持つ**（→ [ADR-0016](adr/0016-separate-user-data-database.md)）
  - `local/` … ライブラリのキャッシュ。破棄してよい
  - `local/user/` … プレイリスト。**破棄してはいけない**
- `file`: SAF の読み書き。`android.net.Uri` をここより外へ出さない
- `preference`: 設定（DataStore）と秘匿値（EncryptedSharedPreferences）。
  `SettingsDataStore` が `ServerUrlProvider` を実装し、通信層へ接続先を渡す
- `repository`: リモートとローカルを束ねる実装

`local` と `preference` は**まだ共有していない**。Room は KMP 対応の版上げが要り、
設定の保存先は Windows では別物になるため（→ [ADR-0038](adr/0038-share-the-network-layer.md) 影響）。

### playback

- `PlaybackService`: `MediaSessionService`。プレイヤーの所有者
- `PlaybackConnection`: `MediaController` を保持し、UI へ状態を `StateFlow` で流す
- `MediaItemFactory` / `StreamUrlBuilder` / `PlayerDataSourceFactory`
- `effect`: `AudioProcessor` と設定の受け渡し。**信号処理そのものは持たない。**
  DSP は `shared` の `dsp/` にあり、**media3 も android も import しない純 Kotlin**。
  端末なしでテストでき、そのまま Windows 版でも動く
  （→ [ADR-0037](adr/0037-draw-the-shared-module-boundary.md)）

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

    Library --> FolderBrowser: フォルダ選択
    Library --> ArtistDetail: アーティスト選択
    Library --> AlbumDetail: アルバム選択
    Library --> PlaylistDetail: プレイリスト選択
    FolderBrowser --> FolderBrowser: 一段深く潜る
    FolderBrowser --> Player: 曲を選んで再生
    ArtistDetail --> AlbumDetail: アルバム選択
    PlaylistDetail --> Player: 再生開始
    Library --> Player: ミニプレーヤー展開
    AlbumDetail --> Player: 再生開始
    Player --> AlbumDetail: 戻る
    Library --> Settings: 歯車
    ArtistDetail --> Settings: 歯車
    AlbumDetail --> Settings: 歯車
    PlaylistDetail --> Settings: 歯車
    Player --> Settings: 歯車
    Player --> AudioEffect: Tune
    Settings --> AudioEffect: オーディオ効果
    Settings --> UserGuide: 使い方
    Settings --> ServerSetup: サーバを変更
    ServerSetup --> UserGuide: 使い方
    Login --> UserGuide: 使い方
    Settings --> Login: ログアウト
```

**設定へは5画面のアプリバーから直接行ける**（→ [ADR-0026](adr/0026-reach-settings-from-every-screen.md)）。
以前はライブラリの歯車だけだったため、プレイヤーからは一番上まで戻る必要があった。
AudioEffect は設定の子画面なので歯車を置かない（輪になる）。

| 画面 | 役割 |
|---|---|
| Splash | セッション判定のみ。表示は一瞬 |
| ServerSetup | サーバ URL の入力と疎通確認 |
| **Login** | ユーザ名・パスワード入力。会員のみが通過できる |
| Library | アーティスト / アルバム / フォルダ / プレイリストの一覧（タブ切替。**左右スワイプでも移動できる**。→ [ADR-0032](adr/0032-swipe-between-library-tabs.md)） |
| フォルダ（Library のタブ） | NAS の実フォルダ階層。**画面を分けず**同じ画面で潜る。上部にパンくず（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)） |
| **ArtistDetail** | そのアルバムアーティストのアルバム一覧 |
| **PlaylistDetail** | プレイリストの曲一覧。並べ替え・削除・エクスポート |
| AlbumDetail | ディスク・トラック順の曲一覧、アルバム再生 |
| Player | 再生中の曲、シークバー、**キュー**（→ [ADR-0067](adr/0067-swipe-the-artwork-up-to-see-the-queue.md)）。ジャケットを上へ払うと、その場所にキューが出る。下へ引くとミニプレイヤーまで畳む |
| Settings | ログアウト、**サーバ変更**、**キャッシュ上限の変更**、音質、オーディオ効果と使い方への導線、版と著作権表示 |
| **AudioEffect** | 4バンド EQ・Filter・効果量・VEFX の設定 |
| **UserGuide** | 使い方。**ログイン前からも読める**（→ [ADR-0027](adr/0027-make-the-guide-readable-before-login.md)）。状態を持たないので ViewModel を置かない |

一覧系（Library / FolderBrowser / ArtistDetail / PlaylistDetail）と AlbumDetail の下端には
常に **ミニプレーヤー**を表示する。

### カバー画面での扱い（v5）

Flip6 のカバー画面は **352 × 339dp** で、高さがメイン画面の 39% しかない。
**用途は再生操作が中心**と定め、画面ごとに手当てを分ける
（→ [ADR-0020](adr/0020-adapt-to-short-screens.md)）。

| 扱い | 画面 |
|---|---|
| **配置まで最適化する** | Player、ミニプレーヤー、Library、AlbumDetail |
| **見切れを無くすだけ** | Settings、Login、ServerSetup、PlaylistDetail、AudioEffect |

「見切れを無くす」は、`verticalScroll` を足して**到達不能な操作を無くす**こと。
設定・EQ はメイン画面で使う前提とする。

**フォルダは同じ画面で潜る。** 階層が1〜4と一定でないため、
画面種別を階層ごとに分けられない。パンくずで現在位置を示す
（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)、[08 §7](08-playlist-and-m3u.md)）。

v2 の SeriesDetail は廃止した。**実ツリーが series 軸を包含する**ため
（ツリーの第1階層がシリーズ45件そのもの）。経緯は ADR-0018。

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
    participant QS as QueueStarter
    participant PC as PlaybackConnection
    participant SV as PlaybackService

    UI->>VM: onTrackClick(trackId)
    VM->>UC: invoke(albumId, startAt, shuffled)
    UC->>QS: start(tracks, startIndex, shuffled)
    QS->>PC: setMode(シャッフル ON)  ※shuffled のときだけ
    QS->>PC: setQueue(tracks, startIndex)
    PC->>SV: MediaController 経由で setMediaItems / play
    SV-->>PC: Player.Listener の状態変化
    PC-->>VM: StateFlow<PlaybackState> / StateFlow<PlaybackMode>
```

`shuffled` のときは [QueueStarter] が**開始位置も無作為に選ぶ**。
「シャッフル再生」は曲順を混ぜるだけでなく、**1曲目以外から始まる**ことが期待されるため
（→ [ADR-0019](adr/0019-single-playback-mode-enum.md)）。

リピートの段は変えない。1曲リピート中にシャッフル再生を押せば
1曲リピートのままシャッフルが載る。利用者が明示的に選んだ設定を勝手に外さない。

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
| ライブラリのメタデータ | Room `nutplayer.db` | 明示的なリセット時、**およびスキーマ変更時**（破棄してよい） |
| **プレイリスト** | Room `nutplayer_user.db` | **破棄しない。** `Migration` を明示的に書く |
| ジャケット画像 | Coil のディスクキャッシュ | LRU（既定） |
| 音声データ | Media3 `SimpleCache` | LRU（上限は設定可能。既定 2GB） |
| 認証トークン | EncryptedSharedPreferences | ログアウト時 |

音声キャッシュにより、一度再生した曲の再取得が発生しない。
`album_id` は内容から決まる安定値のため、ジャケットは長期キャッシュしてよい。

**DB を2本に分けているのが要点。** ライブラリのキャッシュは `/sync` で必ず再構築できるので
`fallbackToDestructiveMigration()` で気軽に捨てられる。
プレイリストはサーバに複製が無く、**一度消えたら復元できない**ので同居させられない
（→ [ADR-0015](adr/0015-keep-playlists-on-device.md) / [ADR-0016](adr/0016-separate-user-data-database.md)）。

外部キー制約が張れなくなるが、**それによってキャッシュを捨ててもプレイリストが生き残る**。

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
| `cellularStreamingEnabled` | `Boolean` | `true` | DataStore（**未使用**。設定画面にも再生経路にも出口が無い） |
| `streamQualityOnUnmetered` | `StreamQuality` | `ORIGIN`（原音） | DataStore（列挙名を1キー） |
| `streamQualityOnMetered` | `StreamQuality` | `MIDDLE`（mp3 320k） | DataStore（列挙名を1キー） |
| `lastSyncedAt` | `String?` | `null` | **キャッシュ DB の `sync_state`**（v3 で DataStore から移した。→ [05 §3](05-data-model.md)） |
| `effectSettings` | `EffectSettings` | フラット / VEFX OFF | DataStore（JSON 1キー） |
| `playbackMode` | `PlaybackMode` | `SEQUENTIAL`（順再生） | DataStore（列挙名を1キー） |

`streamQuality*` の2つは `AppSettings` では `StreamQualityPreference` 1つにまとめて持つ。
**接続種別で出し分けるという規則ごと1つの型にする**ため
（→ [ADR-0025](adr/0025-choose-stream-quality-by-network.md)）。

`playbackMode` は「アプリ設定」ではなく**再生の状態**なので、`AppSettings` には入れない。
設定画面が購読する Flow が、再生モードを変えるたびに再発火するのを避ける
（→ [ADR-0019](adr/0019-single-playback-mode-enum.md)）。

---

## 9. 先行開発の切り替え

`LibraryRepository` の実装を DI で差し替える。UI と再生層はインターフェースしか
知らないため、実 API 完成後の変更は Hilt モジュールの bind 1 行に収まる。

```
shared     domain/repository/LibraryRepository   ← 契約
shared     fake/FakeLibraryRepository             開発（インメモリ）
androidApp data/repository/LibraryRepositoryImpl  本番（Retrofit + Room）

shared     domain/repository/AuthRepository      ← 契約
shared     fake/FakeAuthRepository                開発（固定の会員1名で常に成功）
androidApp data/repository/AuthRepositoryImpl     本番（AuthApi + SessionStore）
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

---

## 11. プレイリストと M3U

詳細は [08. プレイリストと M3U](08-playlist-and-m3u.md)。ここでは全体の流れだけ示す。

### 保持と持ち運び

```
プレイリスト  Room nutplayer_user.db     端末ローカルのみ。サーバと同期しない
持ち運び      M3U のエクスポート/インポート
```

サーバに複製が無いため、**エクスポートが唯一の退避手段**になる
（→ [ADR-0015](adr/0015-keep-playlists-on-device.md)）。
「あると便利な機能」ではなく必須機能として扱い、導線を目立つ位置に置く。

### インポートの流れ

```mermaid
flowchart LR
    SAF[SAF でファイル選択] --> DEC[文字コード判定<br/>BOM → UTF-8 → Shift_JIS]
    DEC --> PARSE[M3uParser]
    PARSE --> MATCH[TrackMatcher<br/>5段で照合]
    MATCH --> OK[解決 → プレイリストへ追加]
    MATCH --> NG[未解決 → 報告に残す]
    OK --> REPORT[結果ダイアログ]
    NG --> REPORT
```

**未解決を黙って捨てない。** 「31行中 28曲を追加。3曲が見つかりませんでした」と
曲名付きで出す。黙って減るのが最も危険で、見えていれば人間が判断できる。

### 照合が多段である理由

`#NUTPLAYER:` コメントで `id` と `album_id` の両方を書き出しておき、
`id` が振り直されても `album_id` + 曲名で追跡できるようにする。
外部の M3U はパスから照合する（→ [ADR-0017](adr/0017-m3u-dialect-and-matching.md)）。

### レイヤの置き方

| 層 | 置くもの | 理由 |
|---|---|---|
| `shared` `domain/m3u/` | 解析・書き出し・文字コード判定 | **Android に依存させない。** 端末なしでテストでき、Windows 版でもそのまま動く |
| `shared` `domain/playlist/` | 照合の段階、正規化キー、報告 | ドメインモデルを扱うため |
| `androidApp` `data/file/` | SAF の読み書き | `android.net.Uri` をここより外へ出さない |

EQ / FX で純粋 Kotlin の DSP を端末なしで検証できたのと同じ狙い
（→ [ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md)）。
**往復の恒等性はユニットテストで固定する。**
