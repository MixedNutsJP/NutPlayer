# 03. 詳細設計

[02. 基本設計](02-basic-design.md) のレイヤ構成を、クラス単位に落としたもの。
本書の記述だけで M1〜M3 のファイルが起こせることを目標とする。
型の書き方は [06. コーディング規約](06-coding-standards.md) に従う。

---

## 1. パッケージ構成

**2つのモジュールに分かれる**（→ [ADR-0037](adr/0037-draw-the-shared-module-boundary.md)）。
`shared` は Windows 版と共有し、**Android を一切参照しない**。

### `shared`（Android / Windows 共通）

```
shared/src/jvmSharedMain/kotlin/com/mixednuts/nutplayer/
├── domain/
│   ├── model/       Ids, Track, Album, Artist, AlbumFilter, Playlist,
│   │                AudioQuality, AudioCodec, PlaybackQueue,
│   │                AppRelease, AppVersion, AppPlatform   ★ 更新の判定（ADR-0031・0054）
│   ├── auth/        Session, User, Credentials, Permission, HandoffCode,
│   │                SessionStore   ★ トークン保管の契約。実装は androidApp
│   ├── audio/       EffectSettings, EqualizerSettings, Vefx,
│   │                GainDb, EffectAmount, FilterPosition, EffectIntensity,
│   │                EffectValues, PlaybackVolume, AudioOutputMode, AudioSourceFactory
│   ├── m3u/         M3uDocument, M3uParser, M3uWriter, M3uCharset
│   ├── playlist/    TrackMatcher, MatchKey, MatchSource, ImportReport
│   ├── folder/      FolderNode, FolderTree      ← build() は純粋関数
│   ├── playback/    QueueGroup, QueueRow  ← キューの並べ方。**両方の画面が使う**（ADR-0067）
│   │                PlaybackOrder         ← 再生順。**両方のエンジンが使う**（ADR-0068）
│   │                PlaybackController, PlaybackState, PlaybackMode,
│   │                RepeatMode, QueueStarter, StreamUrlResolver
│   │                ★ 再生の契約。Media3 も接続先の設定も知らない
│   ├── library/     LibrarySource   ★ オンラインかオフラインか（ADR-0070 決定1）
│   │                LibrarySourceGateway   ★ 出所を読み・選び・反映する契約（ADR-0076 決定7）
│   ├── tag/         TagReader, TrackTags, EmbeddedPicture   ★ 契約と、読み取った生の値
│   │                AudioFileRef   ★ **音源1件。パスではない**（ADR-0076 決定2）
│   ├── file/        DocumentGateway   ★ 契約のみ。実装は androidApp
│   ├── network/     NetworkStateProvider, ServerUrlProvider   ★ 同上
│   │                ServerUrlInput   ★ 接続先の整え方と断り方（ADR-0056 決定5）
│   ├── repository/  LibraryRepository, SettingsRepository, AuthRepository,
│   │                AudioEffectRepository, PlaylistRepository,
│   │                PlaybackModeRepository, AppUpdateRepository
│   ├── usecase/     Observe*/Get*/Sync*/Play*/LogIn/LogOut/ExchangeHandoffCode/
│   │                Create|Rename|Delete|AddTracksTo|Move*Playlist*,
│   │                Import|ExportPlaylist
│   ├── result/      AppResult, AppError
│   ├── text/        TextNormalizer
│   └── time/        Clock
├── dsp/             Biquad*, BiquadDesigner, EqualizerStage, FilterStage, VefxStage,
│                    EffectChain, DelayLine, Lfo, Dynamics,
│                    OutputLimiter, SoftClipper, EffectFormat
├── remote/          api/{NutPlayerApi, AuthApi}, StreamUrls,
│                    dto/{AuthDto, AppReleaseDto, …},
│                    mapper/{UserDtoMapper, TrackDomainMapper},
│                    interceptor/{Auth, ServerUrl, ServerUrlRewriter},
│                    authenticator/TokenAuthenticator, ErrorMapper
│                    ★ docs/04 の契約の実装。Retrofit / OkHttp は JVM なのでそのまま動く
├── tag/             FlacTagReader, Mp3TagReader, WavTagReader,
│                    VorbisComment, Id3v2, RiffChunks, TagText
│                    ★ **自前で読む**（ADR-0070 決定6）。TagText が CP932 を拾い直す（決定7）
├── local/           LocalLibraryScanner, LocalIds, LocalLibraryRepository
│                    ★ 歩いて見つけたものから Track を作る（ADR-0070）。
│                      **永続化しない。起動のたびに歩く**（決定9）
│                    AudioFileWalker, WalkedFile
│                    ★ **歩き方の契約**（ADR-0076 決定3）。platform ごとに1つ
│                    PathAudioFileWalker, PathAudioFileRef
│                    ★ ファイルシステム版。**Android では読めない**（スコープドストレージ）
│                    JsonScanIndexStore   ★ 索引の JSON。置き場だけ外から（ADR-0076 決定9）
│                    SwitchableLibraryRepository
│                    ★ 出所で中身が入れ替わる器（ADR-0070 決定1・ADR-0076 決定7）
├── repository/      ServerLibraryRepository, InMemoryLibrary, AuthRepositoryImpl
│                    ★ **Room を持たない実装**。Windows 版が使う（ADR-0042）
└── fake/            FakeLibraryRepository, FakeAuthRepository, FakePlaylistRepository
                     ★ 試験と、サーバ無しでの UI 開発に使う（ADR-0007）
```

> **木の粒度。** `shared` と `desktopApp` は**1ファイル1行**、
> `androidApp` は**パッケージ単位の要約**にしてある。画面の数が多く、
> 全ファイルを並べると木が本文より長くなるため。
> 迷ったら**その層に何があるかが分かる粒度**を選ぶ。
>
> 実装との差は機械的に洗える。`.kt` のファイル名がこの文書に出てくるかを見る
> （2026-08-13 に 37 件の漏れが見つかり、そのとき埋めた）。

### `androidApp`（Android 専用）

```
androidApp/src/main/java/com/mixednuts/nutplayer/
├── NutPlayerApp.kt
├── MainActivity.kt
├── data/
│   ├── local/       NutPlayerDatabase, entity/, dao/            ← キャッシュ + 同期カーソル
│   │   ├── mapper/  TrackEntityMapper, TrackDtoMapper, Projection*Mapper
│   │   │            ★ Room の Entity を作る・読むものはここに集める
│   │   └── user/    UserDatabase, entity/, dao/, mapper/        ← ユーザーデータ。破棄不可
│   ├── local/       （上の Room とは別）DocumentTreeWalker, DocumentAudioFileRef,
│   │                AndroidScanIndexStore, OfflineLibrarySwitch,
│   │                AndroidLibrarySourceGateway
│   │                ★ **SAF でオフラインを歩く**（ADR-0076 決定1・3・5・7・9）。
│   │                  android.net.Uri をここより外へ出さない
│   ├── file/        AndroidDocumentGateway   ★ android.net.Uri をここより外へ出さない
│   ├── network/     AndroidNetworkStateProvider
│   ├── preference/  SettingsDataStore, EncryptedSessionStore, AudioEffectDataStore,
│   │                PlaybackModeDataStore
│   │                ★ SettingsDataStore が ServerUrlProvider を実装する
│   ├── update/      ApkDownloader, ApkInstaller
│   └── repository/  LibraryRepositoryImpl, SettingsRepositoryImpl,
│                    AuthRepositoryImpl, AudioEffectRepositoryImpl,
│                    PlaylistRepositoryImpl, PlaybackModeRepositoryImpl,
│                    AppUpdateRepositoryImpl
├── deeplink/        HandoffLinkParser, HandoffLinkReceiver, HandoffServerUrl
│                    ★ アプリの入口。HandoffLinkParser は android を import しない
├── playback/        PlaybackService, PlaybackConnection, MediaItemFactory,
│   │                StreamUrlBuilder, PlayerDataSourceFactory, PlaybackModeMapper
│   │                ShuffleOrderKeeper ★ 一周ごとに順を作り直す（ADR-0068）。
│   │                                     **サービスの中で閉じる**
│   └── effect/      NutEffectAudioProcessor, EffectRenderersFactory,
│                    EffectSettingsBus, EffectSettingsApplier, PcmCodec
│                    ★ shared の dsp/ を media3 の器に載せるだけ
├── ui/              theme/, navigation/{Destination, RouteArgument, NavHost},
│                    component/, screen/{root,serversetup,login,library,
│                    artist,album,player,settings,effect,playlist,guide}
│                    ★ **フォルダは画面ではなく library のタブ**（ADR-0018）
│                    screen/player/{PlayerScreen, PlayerQueue, PlayerGestures,
│                                   PlaybackViewModel}
│                    ★ ジャケットを上へ払うとキューが出る（ADR-0067）
└── di/              NetworkModule, DatabaseModule, RepositoryModule,
                     PlaybackModule, AuthModule, AudioEffectModule, ImageModule,
                     Qualifiers
```

### `desktopApp`（Windows 専用）

```
desktopApp/src/main/kotlin/com/mixednuts/nutplayer/desktop/
├── Main.kt          入口。Window と、presenter を紐づける CoroutineScope
├── AppComponent.kt  コンポジションルート。**依存を組み立てる唯一の場所**
├── audio/
│   ├── NutAudioLibrary            nutaudio.dll の FFM 束縛と呼び戻しの生成
│   ├── WasapiAudioOutput          AudioOutput の実装。WASAPI 共有 / 共有BP / 排他
│   ├── OutputTransport            経路と BP の入切の分離（ADR-0052）
│   ├── MiniAudioFileSource        AudioSource の実装。手元のファイルを読む
│   ├── MiniAudioStreamSource      AudioSource の実装。サーバから食わせる（ADR-0043）
│   ├── LocalFileAudioSourceFactory  音源ルートから開く（検証と手元再生用）
│   ├── HttpAudioSourceFactory     ★ 揃っていればファイル、無ければストリーム
│   ├── AudioPump                  デコード → EffectChain → 出力 を**1周ずつ**進める
│   ├── ReadTally                  鳴り終わりが本物かの検算（ADR-0081）。**音源の側だけで数える**
│   ├── DesktopPlayer              ★ PlaybackController の実装（ADR-0040）
│   ├── PlaybackOrder              再生順の組み立て（ADR-0019・0063）。**端末なしで確かめる**
│   ├── PlayerCommand              UI → 再生スレッドへ渡す不変の要求
│   ├── VolumeControl              アプリ内の音量。**desktop 固有**（ADR-0048）
│   ├── OutputControl              出力先と方式（ADR-0049）
│   ├── EffectControl              効果の出し入れ（ADR-0051）
│   ├── AudioDevice                機器1つ。C から受けた識別子と名前
│   ├── AudioProbe                 1曲流してアンダーランを見る   ★ 検証用
│   ├── OutputProbe                機器の列挙と開閉を見る        ★ 検証用（音は鳴らない）
│   └── PlaybackProbe              再生・シーク・曲送りを通しで見る ★ 検証用
├── stream/                        **落としながら鳴らす**ための層（ADR-0043）
│   ├── ByteRanges                 手元にあるバイト区間。**穴の在り処を持つ**
│   ├── PartialFileCache           `.part` への読み書きと、揃ったら本ファイルへ昇格
│   ├── OfflineAudioSourceFactory  手元のファイルを開く（ADR-0070）。**暗号化もキャッシュも要らない**
│   ├── PlayableFormats            **この版が鳴らせる形式**（ADR-0070 決定10）
│   ├── RemoteAudioBytes           HTTP Range の要求と、読み出しの待ち合わせ
│   ├── AudioBytes                 読み出しの受け口。**VFS へ渡すのはこの形**（ADR-0069 決定4）
│   ├── CachedAudioBytes           揃ったキャッシュを復号しながら読む（ADR-0069 決定4）
│   ├── CacheCipher                AES-256-CTR。nonce は先頭16バイト（ADR-0069 決定2・3）
│   └── AudioCache                 置き場と上限。**使っている曲を押さえる**（ADR-0045）
│                                   `discard(id)` で1曲だけ捨てる（ADR-0073 決定2）
├── log/                          **配布物でも残す記録**（ADR-0082）
│   ├── Log                        どこからでも呼べる口。**注入しない**（決定1 の注記）
│   ├── LogWriter                  実際に書く。**組が決まるまで溜める**（決定2）
│   ├── LogDetail                  標準 / 調査用の2択（決定1）
│   ├── LogLevel                   ERROR / WARN / INFO / DEBUG（決定1）
│   ├── Milestone                  **標準でも出す INFO の数え上げ**（決定4）
│   ├── LogEntry                   1行の形。`… | LEVEL    | 本文`（決定2）
│   ├── LogHeader                  先頭の環境。**時刻を付けない**（決定2）
│   ├── LogFiles                   置き場と世代。**1起動1本・直近30日**（ADR-0085 決定1）
│   ├── LogSink                    行き先の契約
│   ├── ConsoleLogSink             標準出力。**配布物では誰も見ていない**
│   ├── FileLogSink                ファイル。**1行ごとに掃き出す**（決定3）
│   └── SecretMask                 伏せる。**値ではなく欄の名前で引っ掛ける**（決定6）
├── data/
│   ├── DesktopStorage             %LOCALAPPDATA%\NutPlayer
│   ├── DataProtection             DPAPI を FFM で呼ぶ（ADR-0069 決定1）
│   ├── CacheKeyStore              キャッシュの鍵。DPAPI で保護して置く（ADR-0069 決定3）
│   ├── LibrarySourceSwitch        出所ごとの部品を差し替える器（ADR-0070 決定1）
│   ├── LibraryParts               その中身（library / audioSources / playlists）
│   ├── DesktopScanIndexStore      scan-index.json。**ルートが違えば捨てる**（ADR-0070 決定9）
│   ├── StoredScanIndex            その JSON 表現。**domain を直列化しない**
│   ├── DirectoryChooser           音源の置き場を選ばせる（ADR-0070 決定5）
│   ├── LocalScanProbe             手元の走査と時間を見る        ★ 検証用（音は鳴らない）
│   ├── DesktopSettingsStore       接続先とキャッシュ上限。ServerUrlProvider の実装
│   ├── EditableSettings           設定の面が読み書きする口（ADR-0046・0056）
│   ├── QueuePaneSettings          キューの面の開閉と高さ（ADR-0062 決定2）
│   ├── WindowSizeSettings         前回の窓の大きさ（ADR-0065）。**位置は持たない**
│   ├── DesktopSessionStore        トークン。SessionStore の実装。**DPAPI で暗号化**（ADR-0069）
│   ├── DesktopNetwork             OkHttp / Retrofit の組み立て（Hilt 無し）
│   ├── StoredEffects              効果設定の JSON 表現（ADR-0051）
│   ├── FileStore                  読み書きの口。DesktopStorage が実装する
│   ├── PlaylistStore              playlists.json の読み書き。壊れていたら退避（ADR-0055）
│   ├── StoredPlaylists            その JSON 表現。version を持つ
│   ├── DesktopPlaylistRepository  PlaylistRepository の実装。**Room を持たない**
│   ├── DesktopDocumentGateway     M3U のファイル入出力。DocumentGateway の実装
│   ├── DesktopStreamUrlResolver   M3U へ書く URL を組む
│   ├── ServerProbe                ログイン → 同期 を通しで見る    ★ 検証用
│   ├── StreamingProbe             Range 再生・シーク・昇格を見る  ★ 検証用
│   ├── PlaylistProbe              M3U の往復を見る               ★ 検証用（音は鳴らない）
│   └── LibraryProbe               絞り込みとフォルダの木を見る    ★ 検証用（音は鳴らない）
├── image/                         ジャケット（ADR-0062 決定6）。**Coil を入れない**
│   ├── CoverLoader                取得と復号。OkHttp（認証付き）+ skiko
│   ├── CoverMemory                覚えておく枠。枚数で上限。**中身の型を決めない**
│   ├── CoverKey                   album_id と大きさの組
│   └── Cover                      取得結果。Loaded / Missing（**404 を覚える**）
├── update/                        オンライン更新（ADR-0054）
│   ├── InstalledVersion           いま動いている版。`-Dnutplayer.version` から読む
│   ├── DesktopAppUpdateRepository AppUpdateRepository の実装。**platform を突き合わせる**
│   ├── InstallerDownload          `.part` で落とし、sha256 と大きさを照合してから昇格
│   ├── InstallerLauncher          インストーラを別プロセスで起こし、自分は退く
│   ├── UpdateState                確認 / 取得 / 準備完了 / 失敗
│   └── UpdatePresenter            押すまで何もしない（起動時に確認しない）
└── ui/
    ├── theme/       NutPlayerTheme   ★ 固定の暗色。Material You は Windows に無い
    ├── AppErrorText  AppError を利用者の言葉にする。**画面へ直に出さない**
    ├── component/   HighResBadge（音源が HR であること。出力の実際とは別）
    │                SelfRemovingClick  ★ 押した当人が消える操作（ADR-0057 決定2）
    │                CoverArt         ジャケット1枚。**無いときも同じ枠を出す**
    │                TrackText        時間と形式の文字列。面ごとに書かない
    ├── queue/       QueuePane        キューの面（ADR-0062）。**下に敷く**
    │                （並べ方の QueueGroup / QueueRow は `shared` にある。ADR-0067）
    ├── root/        RootScreen, RootPresenter, RootUiState（出す画面の選択）
    │                SessionEnder     ★ ログアウトの口（ADR-0056）
    │                SourceSwitcher   ★ 出所を切り替える口（ADR-0070 決定5）
    │                SourceChooserScreen  ★ オンライン／オフラインを選ぶ（ADR-0070 決定5）
    │                OneOffScreen     ★ 外から開かれた1曲だけを鳴らす（ADR-0080）
    │                                   PlayerBar を使い回す。ライブラリもセッションも要らない
    ├── login/       LoginScreen, LoginPresenter（接続先の入力も兼ねる）
    ├── player/      PlayerBar        ★ 常時表示。畳まない（ADR-0040 決定7）
    │                BitPerfectState   BP の点灯（要求と成否を分ける。ADR-0052）
    │                PlaybackModeIcon  再生モードの絵柄。パスを文字列で持つ（ADR-0019 追記）
    │                IconProbe         その絵柄を PNG に焼く        ★ 検証用
    ├── library/     LibraryScreen, LibraryPresenter, LibraryUiState, LibraryAxis
    ├── playlist/    PlaylistPanes, PlaylistPresenter, DragReorder（ADR-0055）
    │                AddToPlaylistButton  一覧からの追加導線
    │                M3uFileDialog        取り込み / 書き出しのファイル選択（AWT）
    ├── settings/    SettingsPane, SettingsPresenter, SettingsUiState, CacheLimitChoices
    │                ServerUrlStatus  ★ 入力欄の状態（ADR-0056）
    └── effect/      EffectPane, EffectPresenter（VEFX・EQ・Filter・効果量）
```

サイドバーで軸を選び、右に**左＝入れ物／右＝曲**の面を並べる
（→ [ADR-0047](adr/0047-browse-by-artist-and-folder-on-the-desktop.md)）。
下に再生バーを敷く。

```
アーティスト   アーティスト｜アルバム｜曲          （3面で固定）
アルバム                  アルバム｜曲          （2面で固定）
フォルダ      すべて｜ラブライブ｜Aqours｜…      （潜った分だけ列が増える）
```

サイドバーの一番下が「設定」で、押すと**右側だけ**が設定に替わる
（→ [ADR-0046](adr/0046-edit-the-cache-limit-from-a-desktop-settings-pane.md)）。

面の見出しには**「再生」「シャッフル」を対で置く**
（→ [ADR-0058](adr/0058-start-playback-from-the-level-above.md)）。

```
アーティスト   [再生] [シャッフル]   ← アルバムを跨いだ全曲
アルバム      [再生] [シャッフル]
フォルダ      [再生] [シャッフル]   ← 配下すべて。「すべて」＝全曲シャッフル
プレイリスト   [再生] [シャッフル]
```

**一番下の階層まで降りなくても鳴らせるようにする。** 曲を1つ押す以外の道が無いと、
シャッフルに至っては始めようが無い。フォルダは**配下の曲数**（孫以下を含む）で
出し分けるので、フォルダしか無い段でも出る。

曲をクリックすると `PlayAlbumUseCase` / `PlayFolderUseCase` → `QueueStarter`
→ `PlaybackController` と、**Android 版とまったく同じ道**を通る。

#### キューの面（v6）

再生バーの「キュー」で開閉する。**横に列を足さず、一覧と再生バーの間に敷く**
（→ [ADR-0062](adr/0062-show-the-playback-queue-below-the-library.md) 決定1）。
列は既に横スクロールしており、4列目を足すと曲を探すのに横へ流すことになる。

```
サイドバー｜フォルダの列（横スクロール）
再生バー
━━━━━━━━ 掴んで高さを変えられる仕切り ━━━━━━━━
ジャケット｜キュー（アルバムごとに区切る）
```

**再生バーより下へ伸ばす。** 上に出すと、開くたびに再生バーが浮き上がって見える。

| | |
|---|---|
| 並び | **キューの順のまま。シャッフルでも並べ替えない**（決定4） |
| 区切り | 連続する同じアルバムでまとめ、見出しにジャケットを1枚（決定3） |
| 行を押す | `PlaybackController.skipTo(index)` で**1クリックで飛ぶ**（決定5） |
| 開閉と高さ | `settings.json` に覚える。**既定は閉じている**（決定2） |
| 開いたとき | **窓の大きさは変えない。** 面のぶん一覧が縮む（→ [ADR-0065](adr/0065-share-the-window-instead-of-growing-it.md) 決定1） |

**窓を伸ばす形は採らなかった。** Compose は古い窓の大きさでレイアウトするため、
開け閉めのたびに1フレームだけ一覧が潰れ、画面がちらついた（ADR-0065 背景に実測）。

代わりに**窓の大きさを覚える**（`WindowSizeSettings`）。狭ければ一度広げてもらえば、
次からはその大きさで開く。**位置は覚えない**（画面構成が変わると見えない場所へ出る）。

**「次に鳴る曲」は出せない。** 再生順（`order`）は `DesktopPlayer` の中にあり、
画面へは並び（`tracks`）しか出していない。並べ替えない代償として受け入れている。

```
native/
├── miniaudio.h    0.11.21 を版固定で同梱（ビルドにネットワークを要らなくする）
├── nutaudio.h/.c  C の薄い層。**リアルタイムスレッドをここに閉じる**
│                  デコードと素の共有モードは miniaudio に委ねる
├── nutwasapi.h/.c **排他と共有 BP の WASAPI を自前で叩く**（ADR-0050 / 0052）
│                  素の共有だけが miniaudio のまま。RAW を出せないため
│                  miniaudio を include しない。COM の宣言が衝突するため
└── build.ps1      MSVC で nutaudio.dll を作る（2ファイル）
```

実サーバのライブラリを出し、**落としながら鳴らす**ところまで動いている
（→ [ADR-0042](adr/0042-show-the-real-library-and-stream-from-the-server.md) /
[ADR-0043](adr/0043-feed-the-decoder-with-http-range.md)）。
Room は入れていない。1,967 曲をメモリに置いても数 MB で足りる。

| Android 版との違い | 理由 |
|---|---|
| Hilt ではなく `AppComponent`（手書き） | Hilt は Android 専用（[ADR-0033](adr/0033-build-windows-with-kmp.md) 決定4） |
| `ViewModel` ではなく `Presenter` | `androidx.lifecycle.ViewModel` を継承していない。名前を借りると `onCleared()` の期待が付く |
| `LibraryTab`（4タブ・横スワイプ）ではなく `LibraryAxis`（サイドバー） | 取りうる値も並べ方も違う。共有すると両方が窮屈になる |
| Media3 ではなく miniaudio + FFM | Media3 は Android 専用（→ [ADR-0034](adr/0034-implement-audio-output-with-miniaudio.md)）。**DSP は同じものをそのまま使う** |

---

`dsp/` を純 Kotlin に保つのは、**端末なしのユニットテストで
DSP を固定できる状態を維持するため**（[06 §7.4](06-coding-standards.md)）。
media3 に触れるのは `NutEffectAudioProcessor` と `EffectRenderersFactory` だけ。

同じ狙いで **`domain/m3u/` `domain/playlist/` `domain/folder/` も Android に依存させない**。
M3U の往復と照合、ツリーの組み立ては**端末なしで固定できる**
（→ [08](08-playlist-and-m3u.md)）。SAF に触れるのは `data/file/AndroidDocumentGateway` だけで、
`android.net.Uri` はここより外へ出さない。

**モジュールを分けたことで、これらは規約ではなく構造で保証されるようになった。**
`shared` には Android の依存が1つも入っていないため、書こうとしてもコンパイルが通らない。

**`local/` と `local/user/` を分けているのは移行方針が正反対だから。**
キャッシュは `fallbackToDestructiveMigration()`、ユーザーデータは明示的な `Migration`
（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。

---

## 2. 全体のクラス関係

```mermaid
classDiagram
    class LibraryRepository {
        <<interface>>
        +observeArtists() Flow~List~Artist~~
        +observeFolderTree() Flow~FolderTree~
        +observeAlbums(AlbumFilter) Flow~List~Album~~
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
    class LibraryViewModel
    ObserveAlbumsUseCase --> LibraryRepository
    LibraryViewModel --> ObserveAlbumsUseCase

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

定義は [05. データモデル](05-data-model.md) §2 を参照。
v2 で `AlbumFilter` を追加し、v3 で `Playlist` を追加した。追加で再生キューを持つ。

**v3 で `Series` / `SeriesName` を削除した。** フォルダ表示を実ツリーにしたため
（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)）。
`Track.series` などのフィールド自体は一覧の副題に使うので残す。

```kotlin
data class PlaybackQueue(
    val tracks: List<Track>,
    val currentIndex: Int,
) {
    val current: Track? get() = tracks.getOrNull(currentIndex)

    init { require(currentIndex >= 0) { "currentIndex must not be negative" } }
}
```

**`hasNext` / `hasPrevious` は持たない**（→ [ADR-0064](adr/0064-enable-the-transport-buttons-whenever-the-queue-is-loaded.md) 決定2）。
`currentIndex` は**並びの中の位置**で、再生順の中の位置ではない。
「次があるか」を並びの末尾かどうかで答えると、**押せば効くのに押せないように見せる。**
必要になったら、再生順を知っている `PlaybackController` 側へ置く。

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

// domain/auth/HandoffCode.kt — 招待リンクのワンタイムコード。同じくログに出さない
@JvmInline value class HandoffCode(val value: String) {
    override fun toString(): String = "HandoffCode(***)"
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
    /** 招待リンクのコードをセッションへ交換する。**再試行しないこと**（→ ADR-0021）。 */
    suspend fun exchangeHandoffCode(code: HandoffCode): AppResult<User>
    suspend fun logOut(): AppResult<Unit>
}
```

UseCase:

| クラス | シグネチャ |
|---|---|
| `ObserveSessionUseCase` | `operator fun invoke(): Flow<Session>` |
| `RestoreSessionUseCase` | `suspend operator fun invoke(): AppResult<Session>` |
| `LogInUseCase` | `suspend operator fun invoke(credentials: Credentials): AppResult<User>` |
| `ExchangeHandoffCodeUseCase` | `suspend operator fun invoke(code: HandoffCode): AppResult<User>` |
| `LogOutUseCase` | `suspend operator fun invoke(): AppResult<Unit>` |

`LogOutUseCase` は revoke 送信に加え、**ライブラリキャッシュと音声キャッシュを破棄**する。
会員でなくなった端末に曲目を残さないため。

#### 招待からの引き継ぎ（v6）

ブラウザで登録を終えた人を、再入力なしでアプリへ入れる（→ [ADR-0021](adr/0021-hand-off-login-from-browser.md)）。

```
受諾ページ  nutplayer://login?code=…
   ↓
AndroidManifest        MainActivity の intent-filter（VIEW / BROWSABLE / scheme=nutplayer）
   ↓
MainActivity           onCreate と onNewIntent の両方で受ける（singleTask のため）
                       HandoffLinkParser.codeFrom(intent.dataString)
                       取り出したら intent.data = null  ★ 消さないと再生成のたびに再送する
   ↓
HandoffLinkReceiver    @Singleton。Channel(CONFLATED) で一度だけ配る
   ↓
RootViewModel          decide() と同じ Mutex で直列化して交換
   ↓
AuthRepository         POST /auth/exchange → persistSession()（logIn と共通）
   ↓
NutPlayerNavHost       成功 → Library へ。失敗 → HandoffDialog に文言を出す
```

**`persistSession()` を `logIn()` と共有するのが要点。**
交換が済んだ後は通常のログインと区別のつかない状態にし、
リフレッシュもログアウトも既存経路をそのまま効かせる。

`HandoffLinkParser` は `java.net.URI` を使う純粋関数。
`android.net.Uri` は `src/test` で `Stub!` を投げるため使わない（ADR-0010 と同じ理由）。

### 3.4 audio（EQ / FX）

構成は beatmania IIDX の VEFX に倣う（→ [ADR-0013](adr/0013-model-effects-after-iidx-vefx.md)）。
係数と信号処理は [07. オーディオ DSP](07-audio-dsp.md)。

```kotlin
// 値域を型で守る。private コンストラクタ + of() でクランプし、
// 範囲外を型として作れなくする（復元時に例外を投げない）。
@JvmInline value class GainDb        private constructor(val decibels: Float)  // ±12
@JvmInline value class EffectAmount  private constructor(val value: Float)     // 0..1
@JvmInline value class FilterPosition private constructor(val value: Float)    // -1..+1、0 がバイパス
@JvmInline value class EffectIntensity private constructor(val value: Float)   // 0..1、既定 1.0

// List ではなく固定4フィールド。バンド構成は設計定数であり、
// List だと「3バンドの設定」「Low が2回」が型として作れてしまう。
data class EqualizerSettings(
    val low: GainDb, val lowMid: GainDb, val hiMid: GainDb, val hi: GainDb,
) {
    val isFlat: Boolean
    companion object { val Flat: EqualizerSettings }
}

sealed interface Vefx {
    data object Off    : Vefx     // VEFX / EQ / Filter をすべてバイパス（A/B 比較用）
    data object EqOnly : Vefx     // VEFX 段だけバイパス

    /** 深さを持つ側の束ね。 */
    sealed interface Modulated : Vefx { val depth: EffectAmount }
    data class Chorus(override val depth: EffectAmount)     : Modulated
    data class Flanger(override val depth: EffectAmount)    : Modulated
    data class Distortion(override val depth: EffectAmount) : Modulated
    data class Compressor(override val depth: EffectAmount) : Modulated
    data class Gargle(override val depth: EffectAmount)     : Modulated
}

data class EffectSettings(
    val vefx: Vefx,
    val equalizer: EqualizerSettings,
    val filter: FilterPosition,
    /** 各パラメータへ掛かる係数。出力音量ではない（→ ADR-0014）。 */
    val intensity: EffectIntensity,
) {
    /**
     * 効果量を各パラメータへ畳んだ実効設定。DSP はこれだけを見る。
     * 畳んだ結果の intensity は Full になるので冪等。
     */
    fun resolved(): EffectSettings

    companion object { val Default: EffectSettings }
}

interface AudioEffectRepository {
    fun observeSettings(): Flow<EffectSettings>
    suspend fun update(settings: EffectSettings)
}
```

設計上の判断:

| 判断 | 理由 |
|---|---|
| **深さを各バリアントの中に持たせる**（`VefxSelection(kind, depth)` にしない） | 「`Off` なのに深さ 70%」という無意味な状態を型として作れなくなる（[06 §1.5](06-coding-standards.md)） |
| `presetName` を持たない | 値とプリセット名が食い違う状態を作れてしまう。**プリセット名は値からの派生**として UI 層で解決する（一致しなければ「カスタム」） |
| ECHO / REVERB を `Vefx` に含めない | 「選べるのに効かない」が型の上で正当な状態になってしまう（→ [ADR-0013](adr/0013-model-effects-after-iidx-vefx.md)） |
| `Off` と `EqOnly` の意味を分ける | `Off` を全段バイパスにすると**加工前との A/B 比較スイッチ**になる |

`Vefx` の一覧を UI に出すための `enum class VefxKind` は **ui 層に置く**。
domain に列挙を持ち込まず、`Vefx ↔ VefxKind` の変換は ui 層の Mapper が持つ。
`when` の網羅性は両方向で効く。

### 3.5 text

```kotlin
/** サーバ (tools/nas_lib.py の normalize_text) と同一規則。NFKC は使わない。 */
object TextNormalizer {
    fun normalize(value: String): String
}
```

### 3.6 playlist / folder（v3）

数式と規則は [08. プレイリストと M3U](08-playlist-and-m3u.md)。ここでは型だけ。

```kotlin
// domain/model/Playlist.kt
@JvmInline value class PlaylistId(val value: Long)

data class Playlist(
    val id: PlaylistId,
    val name: String,
    val entries: List<PlaylistEntry>,
) {
    val trackCount: Int get() = entries.size
    /** キューに載せられる曲だけ。ライブラリに居ない曲は飛ばす。 */
    val playableTracks: List<Track> get() = entries.mapNotNull { it.track }
}

/**
 * [track] が null なのは、キャッシュ DB を捨てた直後や
 * サーバから曲が消えた場合。行は消さず [titleSnapshot] で描く（→ ADR-0016）。
 */
data class PlaylistEntry(
    val position: Int,
    val trackId: TrackId,
    val titleSnapshot: String,
    val track: Track?,
) {
    val displayTitle: String get() = track?.title ?: titleSnapshot
    val isPlayable: Boolean get() = track != null
}
```

```kotlin
// domain/folder/FolderNode.kt
// 同じ階層にフォルダと曲が混在する（実測: 深さ1 に 173 曲）。
sealed interface FolderNode {
    val name: String

    data class Directory(
        override val name: String,
        val path: String,
        val trackCount: Int,
    ) : FolderNode

    data class Song(
        override val name: String,
        val trackId: TrackId,
    ) : FolderNode
}

// domain/folder/FolderTree.kt — build() は純粋関数。端末なしでテストする。
class FolderTree(private val tracks: List<Track>) {
    fun childrenOf(path: String): List<FolderNode>   // フォルダが先、曲が後
    fun tracksUnder(path: String): List<Track>
}
```

```kotlin
// domain/playlist/ImportReport.kt
data class ImportReport(
    val playlistName: String,
    val resolved: List<ResolvedEntry>,
    val unresolved: List<UnresolvedEntry>,
) {
    val addedCount: Int get() = resolved.size
    val missingCount: Int get() = unresolved.size
}

/** どの段で当たったか。段を増やすと when が漏れを指摘する（→ 08 §4）。 */
sealed interface MatchSource {
    data object TrackId : MatchSource
    data object AlbumIdAndTitle : MatchSource
    data object ExactPath : MatchSource
    data object FolderAndFileName : MatchSource
    data object UniqueTitle : MatchSource
}
```

設計上の判断:

| 判断 | 理由 |
|---|---|
| `PlaylistEntry.track` を nullable にする | キャッシュを捨てても行を残す。**曲が減ったことがユーザーに見える**方がよい |
| `FolderNode` を sealed にする | 同じ階層にフォルダと曲が混在するため。`when` で描き分けを強制できる |
| `MatchSource` を sealed にする | 照合の段を増やしたとき、報告の分岐がコンパイルエラーで分かる |
| `ImportReport` に未解決を残す | **黙って捨てない。** 実運用で取りこぼしに気づかず重複を作った経験がある（→ 08 §6） |

### 3.7 repository（契約）

```kotlin
interface LibraryRepository {
    fun observeArtists(): Flow<List<Artist>>
    /** rel_path から組み立てた木。サーバ対応前は空を返す（→ ADR-0018）。 */
    fun observeFolderTree(): Flow<FolderTree>
    fun observeAlbums(filter: AlbumFilter): Flow<List<Album>>
    fun observeTracks(albumId: AlbumId): Flow<List<Track>>
    suspend fun getTrack(id: TrackId): AppResult<Track>
    /** 差分同期。成功時は反映件数を返す。 */
    suspend fun sync(): AppResult<SyncSummary>
    suspend fun clearCache()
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
再生層は `SessionStore`（`domain/auth`）から直接読む。

`observeAlbums` が **nullable 引数ではなく `AlbumFilter` を取る**のは、
`(albumArtist: ArtistName?, ...)` のように並べると
「両方指定」という意味のない組み合わせが型として作れてしまうため（[06 §1.5](06-coding-standards.md)）。
SQL 側の `(:p IS NULL OR col = :p)` という都合を domain に漏らさない。

```kotlin
interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylist(id: PlaylistId): Flow<Playlist?>
    suspend fun create(name: String): PlaylistId
    suspend fun rename(id: PlaylistId, name: String)
    suspend fun delete(id: PlaylistId)
    suspend fun addTracks(id: PlaylistId, tracks: List<Track>)
    suspend fun removeEntry(id: PlaylistId, position: Int)
    suspend fun move(id: PlaylistId, from: Int, to: Int)
}
```

`PlaylistRepository` を `LibraryRepository` と分けるのは、
**支えている DB が違う**ため（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。
実装は `PlaylistDao`（ユーザー DB）と `TrackDao`（キャッシュ DB）の両方を読み、
**DB をまたぐので JOIN が書けず** Kotlin 側で突き合わせる。

### 3.8 usecase

1ユースケース1クラス。`operator fun invoke` で呼び出す。

| クラス | シグネチャ |
|---|---|
| `ObserveArtistsUseCase` | `operator fun invoke(): Flow<List<Artist>>` |
| `ObserveAlbumsUseCase` | `operator fun invoke(filter: AlbumFilter = AlbumFilter.All): Flow<List<Album>>` |
| `GetAlbumDetailUseCase` | `operator fun invoke(albumId: AlbumId): Flow<List<Track>>` |
| `SyncLibraryUseCase` | `suspend operator fun invoke(): AppResult<SyncSummary>` |
| `PlayAlbumUseCase` | `suspend operator fun invoke(albumId: AlbumId, startAt: TrackId?, shuffled: Boolean): AppResult<Unit>` |
| `PlayArtistUseCase` | `suspend operator fun invoke(artist: ArtistName, shuffled: Boolean): AppResult<Unit>` |
| `ObserveFolderUseCase` | `operator fun invoke(path: String): Flow<List<FolderNode>>` |
| `PlayFolderUseCase` | `suspend operator fun invoke(path: String, startAt: TrackId?, shuffled: Boolean): AppResult<Unit>` |
| `ObservePlaylistsUseCase` | `operator fun invoke(): Flow<List<Playlist>>` |
| `CreatePlaylistUseCase` | `suspend operator fun invoke(name: String): PlaylistId` |
| `RenamePlaylistUseCase` | `suspend operator fun invoke(id: PlaylistId, name: String)` |
| `DeletePlaylistUseCase` | `suspend operator fun invoke(id: PlaylistId)` |
| `AddTracksToPlaylistUseCase` | `suspend operator fun invoke(id: PlaylistId, tracks: List<Track>)` |
| `RemovePlaylistEntryUseCase` | `suspend operator fun invoke(id: PlaylistId, position: Int)` |
| `MovePlaylistEntryUseCase` | `suspend operator fun invoke(id: PlaylistId, from: Int, to: Int)` |
| `PlayPlaylistUseCase` | `suspend operator fun invoke(id: PlaylistId, startAt: Int, shuffled: Boolean): AppResult<Unit>` |
| `ImportPlaylistUseCase` | `suspend operator fun invoke(source: DocumentRef): AppResult<ImportReport>` |
| `ExportPlaylistUseCase` | `suspend operator fun invoke(id: PlaylistId, target: DocumentRef): AppResult<Unit>` |

`CreatePlaylistUseCase` は**名前が衝突したら `(2)` を付ける**。上書きしない。

`PlayFolderUseCase` / `PlayArtistUseCase` / `PlayPlaylistUseCase` は
`PlayAlbumUseCase` と同じ形で `queueStarter.start(tracks, startIndex, shuffled)` に落とす。
**再生の起点はここに一本化する。**

`PlayArtistUseCase` だけ `startAt` を取らない。アーティストは
「ここから始めたい」対象になりにくく、**まとめて聴く**ための入口だから
（→ [ADR-0058](adr/0058-start-playback-from-the-level-above.md)）。
曲を集める順は**画面のアルバム一覧と同じ**にする。

```kotlin
val albums = repository.observeAlbums(AlbumFilter.ByArtist(artist)).first()
val tracks = albums.flatMap { repository.observeTracks(it.id).first() }
```

`observeAllTracks()` を `albumArtist` で絞れば1回で済むが、**並びがリポジトリ任せ**になり
画面と食い違いうる。「上から順に鳴る」は利用者が目で確かめられる約束なので、そちらを優先する。

`shuffled` は既定値 `false` なので、**既存の呼び出しは変更不要**。
シャッフル開始の作法（モードの適用と開始位置の抽選）は 3 つの UseCase に複製せず、
`QueueStarter`（§5.0）に閉じてある。

`DocumentRef` は SAF の `Uri` を包んだ値オブジェクトで、
**`android.net.Uri` を domain に持ち込まない**ための境界（[06](06-coding-standards.md)）。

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
        FROM tracks
        WHERE (:albumArtist IS NULL OR album_artist = :albumArtist)
        GROUP BY album_id
        ORDER BY album_artist COLLATE NOCASE, album COLLATE NOCASE
    """)
    fun observeAlbums(albumArtist: String?): Flow<List<AlbumProjection>>

    @Query("""
        SELECT album_artist AS albumArtist, MIN(series) AS series,
               COUNT(DISTINCT album_id) AS albumCount, COUNT(*) AS trackCount
        FROM tracks GROUP BY album_artist ORDER BY album_artist COLLATE NOCASE
    """)
    fun observeArtists(): Flow<List<ArtistProjection>>

    /** プレイリストの曲を解決する。DB をまたぐので JOIN が書けない（→ ADR-0016）。 */
    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<TrackEntity>

    /** フォルダツリーの材料。rel_path 到着後に使う。 */
    @Query("SELECT * FROM tracks WHERE rel_path IS NOT NULL ORDER BY rel_path COLLATE NOCASE")
    fun observeTracksWithPath(): Flow<List<TrackEntity>>

    @Upsert suspend fun upsertAll(tracks: List<TrackEntity>)
    @Query("DELETE FROM tracks WHERE id IN (:ids)") suspend fun deleteByIds(ids: List<Long>)
}
```

`observeAlbums` の絞り込みが nullable 引数なのは SQL の都合。
domain には `AlbumFilter` で出し、`LibraryRepositoryImpl` の `when` が翻訳する（§3.7）。

**v3 で `rel_path` 列を足す**（サーバ対応後）。キャッシュなので
`fallbackToDestructiveMigration()` に任せ、**マイグレーションは書かない**
（捨てて `/sync` で取り直せば済む）。version を 2 に上げる。

```kotlin
@Database(
    entities = [TrackEntity::class, SyncStateEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class NutPlayerDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun syncStateDao(): SyncStateDao
}
```

**同期カーソルをこの DB に入れているのが要点。**
DataStore に置くと、キャッシュが破棄されてもカーソルだけ生き残り、
空のキャッシュに差分同期を掛けてライブラリが欠ける（→ [05 §3](05-data-model.md)）。
実機で 2,035 曲が 33 曲に減って発覚した。

#### ユーザーデータ DB（v3）

**別ファイルにする**（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。
`fallbackToDestructiveMigration()` を**付けない**。

```kotlin
@Database(
    entities = [PlaylistEntity::class, PlaylistEntryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao

    companion object { const val NAME: String = "nutplayer_user.db" }
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updated_at DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_entries WHERE playlist_id = :id ORDER BY position")
    fun observeEntries(id: Long): Flow<List<PlaylistEntryEntity>>

    /**
     * 並べ替え。**1トランザクションにまとめる。**
     * 分けると途中状態が Flow に流れ、UI が一瞬乱れる（→ 08 §1.2）。
     */
    @Transaction
    suspend fun move(playlistId: Long, from: Int, to: Int)
}
```

`position` は **0..n-1 の隙間なし**で持つ。浮動小数の順序値は採らない。
プレイリストは高々数百行で、全書き直しのコストが問題にならず、
**不変条件が単純なほうがテストで固定しやすい**（→ [08 §1.2](08-playlist-and-m3u.md)）。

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
class PlaylistMapper {
    /** [tracks] はキャッシュ DB から引いた解決済みの曲。居なければ null が入る。 */
    fun toDomain(playlist: PlaylistEntity, entries: List<PlaylistEntryEntity>,
                 tracks: Map<Long, Track>): Playlist
}
```

射影は `String` で受け、`ArtistName` への変換は Mapper が行う
（[05 §5](05-data-model.md) の「境界で変換する」方針）。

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

/**
 * EQ / FX 設定の永続化。JSON 文字列を1キーに格納する（→ 05 §7）。
 * 壊れた値・未知のスキーマは Default に落とし、例外を投げない。
 */
class AudioEffectDataStore(private val dataStore: DataStore<Preferences>, private val json: Json) {
    fun observe(): Flow<EffectSettings>
    suspend fun update(settings: EffectSettings)
}
```

保存形式の前方互換規則（**未知の `vefx` は `OFF` に落とし、EQ / Filter / Volume は保持する**）は
[05 §7](05-data-model.md) を参照。全体を捨てないのは、新しい種別を保存した版から
旧版に戻したときに EQ 設定まで消えないようにするため。

#### 外から開かれた1曲（→ [ADR-0079](adr/0079-play-one-file-opened-from-outside.md)）

音楽ファイルの既定アプリとして開かれたときの経路。
**ライブラリに触らない** — 一覧にも索引にも出所の選択にも出ない（決定1・3）。

```
shared/local/OneOffTrack.kt
  OneOffTrack           Track + 開く手（location）
  OneOffTrackFactory    **走査を通さず** 1ファイルから Track を1つ作る
```

**`Track` は相対パスを持たない。** 持たせると
`OfflineAudioSourceFactory` と `LocalTrackUris` が
**根の下だと思って解決しに行って失敗する**（決定4）。
id は `md5(location)` なので、同じファイルを2回開けば同じ id（決定5）。

##### 受け口

| | |
|---|---|
| Android | `intent-filter`（`ACTION_VIEW` / `audio/*` / **`content://` だけ**）→ `MainActivity` → `OpenFileReceiver` |
| Windows | `main(args)` → `SingleInstance` → `OpenFilePlayer` |

**`file://` は受けない。** 権限の付かない生のパスで、
ストレージ権限を要求しない方針では `EACCES` になる（決定6）。

**Android は再送を2段で防ぐ。** `intent.data = null` と
`savedInstanceState` の判定（招待リンクと同じ。→ [ADR-0021](adr/0021-hand-off-login-from-browser.md)）。
折りたたむたびに Activity が再生成されるので、消さないと鳴り直す。

##### Windows は**単一起動が前提**（決定7）

```
2つ目のプロセス  ロックが取れない → パスを渡して自分は終わる
1つ目のプロセス  500ms ごとに open-request を見張り、単発として鳴らす
```

**関連付けを入れる前にこれが要る。** 入れないと、ダブルクリックのたびに
プロセスが立ち、**排他モードで音声デバイスを開けない。**

ロックは `instance.lock`（`DesktopStorage` の下）。`FileLock` は OS が持つので
**落ちても解放される**（「前回異常終了したら起動できない」にならない）。

##### 開く手の引き方（決定4）

| | |
|---|---|
| Android | `MediaItemFactory` が `OpenFileLocations` を **`LocalTrackUris` より先に**見る |
| Windows | `OpenFilePlayer.wrap(next)` が `AudioSourceFactory` を1枚被せる |

**Android は「抱える」と「鳴らす」を分けてある。** 1つにすると
`MediaItemFactory → OpenFilePlayer → PlaybackController → MediaItemFactory`
で Dagger が循環を検出する。

##### 出所を選ぶ前でも鳴る（決定11・→ [ADR-0080](adr/0080-let-windows-play-an-opened-file-before-the-gate.md)）

**「音楽を開いたのに設定を聞かれる」を起こさない。**
初回起動では出所が未選択なので、何もしないと**必ず選択画面に当たる。**

| | 単発が来たときの画面 |
|---|---|
| Android | `RootViewModel.playOpenedFile` → `Destination.Player()` へ送る |
| Windows | `RootPresenter.playOpenedFile` → `RootUiState.PlayingOneOff` へ送る |

**Windows には再生専用の画面が無かった**ので、ADR-0080 で足した。
`PlayerBar` は `controller` / `volumeControl` / `outputControl` しか要らず、
**ライブラリにもセッションにも依らない**ので、枠だけ作れば済む。

```kotlin
data class PlayingOneOff(val returnTo: RootUiState) : RootUiState
```

**戻り先を持たせる。** 止めたときに、元が選択画面だったのか
ログイン画面だったのかを復元する。推測で決めない。

**受け口は `RootPresenter` を通す。** `Main.kt` が `openFiles` を直に叩くと
画面の状態を変えられない。**振り分け（`decide()`）と同じ鍵で直列化する** —
起動直後は `decide()` が走っている最中なので、
守らないと**鳴らし始めてから選択画面へ飛ばされる。**

##### 画面を出してから鳴らす（→ [ADR-0084](adr/0084-show-the-window-before-the-opened-file-sounds.md)）

**順序が3段ある。守らないと「起動しています…」のまま音が出る。**

```
1. 窓の1枚目を描き終える     Main.kt が withFrameNanos を2回待つ
2. 整える                    ファイルの確認・デコーダ・setQueue（まだ鳴らない）
3. 画面を単発の面へ送る
4. 鳴らす                    controller().play()
```

**`withFrameNanos` は2回待つ。** コールバックは**そのフレームを描く前**に呼ばれるので、
1回で抜けても1枚目はまだ出ていない。2回目で「1枚目が出た後」になる。

**固定時間（`delay(500)`）では待たない。** 速い機械では理由なく遅れ、
遅い機械では足りない。**描き終わったという事実そのものを待つ。**

**待つのは起動の引数で来たぶんだけ。** 起動中に外から開かれたぶん
（`SingleInstance.consumeRequest`）は、窓がとっくに出ているので待たない。

**整える側が失敗したら画面を送らない。** ファイルが無い・非対応のときに送ると、
**中身の無い単発の面に通知だけが出る。**

**待つのは1枚目の絵だけ。** ライブラリの取り込みもログインも待たない（決定11）。

**一覧（`Ready`）まで来ているときは画面を変えない。** キューが差し替わり、
`PlayerBar` がその曲を映す（決定2）。

鳴らせないときの知らせ（決定9）は**この画面でも出す。**
一覧でしか描いていないと、選択画面から開いたときに**無言で何も起きない。**

##### 確かめ方

```bash
./gradlew :desktopApp:probeOpenFile -Pfile=<音源>            # 音は鳴らない
./gradlew :desktopApp:probeOpenFile -Pfile=<音源> -Phold=20  # ロックを握って留まる
```

**二重起動の検算を `gradlew` 2回でやらない。** プロジェクトロックで直列化され、
1つ目が解放した後に2つ目が走るので**「取れない」ことを確かめられない。**
`dumpRuntimeClasspath` でクラスパスを出し、**Gradle を介さず 2 プロセスを重ねる。**

#### Android のオフライン再生（→ [ADR-0076](adr/0076-play-a-local-library-on-android.md)）

**音源の読み方だけが Windows と違う。** タグ読みと `Track` の組み立ては共有。

```
LibrarySourceGateway          出所を読み・選び・反映する（決定7）
  └ AndroidLibrarySourceGateway
      ├ SettingsDataStore          保存
      ├ takePersistableUriPermission  **許可。これを飛ばすと次回読めない**
      ├ OfflineLibrarySwitch       ライブラリを差し替える（決定5）
      └ LocalTrackUris             再生の宛先を揃える（決定6）
```

**この順番を守る。** 許可の前に保存すると「選んだのに次回読めない」状態になる。
呼ぶ側が順番を間違えられないよう、**1つの口にまとめてある。**

##### 歩き方（決定3）

`DocumentTreeWalker` が `DocumentsContract` で歩く。
**1ディレクトリ1クエリ**にまとめ、名前・大きさ・更新時刻・種別・id を1度のカーソルで取る。
ファイルごとに問い合わせると URI の数だけ IPC が走る。

**拡張子は `AudioFileRef.fileName` から取る。** 相対パスから取ると
点を含むフォルダ名（`μ's Complete BEST BOX Chapter.07`）で取り違える。

##### 再生の宛先（決定6）

`MediaItemFactory` が出所で URI を分け、**`PlayerDataSourceFactory` が
スキームで開き方を分ける。**

```
DefaultMediaSourceFactory( DefaultDataSource( Cache( OkHttp ) ) )
                            ↑ content:// は ContentDataSource へ
                                          ↑ キャッシュは HTTP の下だけ
```

**手元のファイルをキャッシュで包まない。** 包むと音源が
ExoPlayer のキャッシュへ丸ごと複製される（題材のアルバムは 1.6 GB）。

**`DefaultDataSource` を挟まないと `Malformed URL` で落ちる**
（2026-12-11 に実機で踏んだ。`OkHttpDataSource` は `content://` を開けない）。

##### オフラインで隠すもの（決定7）

接続先・音声キャッシュ上限・ストリーム音質・アカウント・ログアウト。
**どれもサーバから受け取ることが前提**で、出しておくと嘘になる。

#### ライセンス表記（→ [ADR-0074](adr/0074-make-the-repository-publishable.md) 決定8）

文言は **`shared` に1つだけ**置く（[`about/LicenseNotice.kt`](../shared/src/jvmSharedMain/kotlin/com/mixednuts/nutplayer/about/LicenseNotice.kt)）。
**Android と Windows で同じものを出す。** 片方だけ直すと食い違う。

| | 出し方 |
|---|---|
| Android | 設定の「使い方」の隣に行を足し、[`ui/screen/about/LicenseScreen.kt`](../androidApp/src/main/java/com/mixednuts/nutplayer/ui/screen/about/LicenseScreen.kt) へ入る |
| Windows | 設定の一番下に「このアプリについて」節（`SettingsPane.AboutSection`）。**版の表示もここで初めて入った** |

**版は画面側が渡す。** 情報源は1つずつ（Android は `BuildConfig.VERSION_NAME`、
Windows は `InstalledVersion.current`）。`LicenseNotice` には**書き写さない**。

**同梱 JRE は Windows だけに出す。** あれは installer にしか入らず、
ライセンスも GPL 系で性質が違うので、一覧とは分けて最後に置く
（`LicenseNotice.works` には含めない。試験で縛ってある）。

状態を持たないので ViewModel は置かない（docs/06 §2。`UserGuideScreen` と同じ）。
中身は純粋なデータなので **JVM のテストで検める**（`LicenseNoticeTest`）。

#### 壊れたキャッシュに気づいて落とし直す（→ [ADR-0073](adr/0073-detect-a-bad-audio-cache-and-refetch.md)）

デコーダが途中で尽きるのと、曲が鳴り終わるのは、`AudioPump` から見ると
**どちらも `Step.EndOfSource`。** 区別しないと、中身の壊れたキャッシュを掴んだ曲が
**黙って次へ飛ぶ**（2026-12-11 に実際に起きた）。

`DesktopPlayer.onSourceFinished` で**音源から読めた長さを期待と比べる。**
判定は `ReadTally` が持つ（純粋なデータなので **JVM のテストで検める**）。

```
読めたフレーム < （総フレーム − 読み始めたフレーム）× SHORT_RATIO（= 0.5）  → 異常
```

**3つとも音源の側で数える**（→ [ADR-0081](adr/0081-count-the-end-of-a-track-on-the-source-side.md)）。

| 数 | 出どころ |
|---|---|
| 読めたフレーム | `AudioPump.framesRead`（`source.read()` の戻り値の累計） |
| 総フレーム | `AudioSource.totalFrames` |
| 読み始めたフレーム | `Engine.readOrigin`（シークの行き先。曲の頭なら 0） |

**デバイスが鳴らしたフレーム（`AudioOutput.framesPlayed`）は使わない。**
`Step.EndOfSource` は音源を読み切った瞬間に返るのに、デバイスはまだ
リングバッファ（`RING_MILLIS` = 500ms）を鳴らしている。混ぜると
**1 秒未満の音源が必ず異常になる**（2026-12-16 に 0.6 秒で再現した）。
単位も違う（デバイスのレート / 音源のレート）。

| 判定 | すること |
|---|---|
| 期待どおり読めた | 次の曲へ（従来どおり）。知らせを消す |
| 短すぎた。**捨てるものがあった** | 音源を閉じ → `discard(id)` → **同じ並び位置へ入り直す** |
| 短すぎた。**捨てるものが無かった** | **鳴らし直さず**次の曲へ。「最後まで読み取れませんでした」 |
| 短すぎた。**2度目** | 落とし直しても直らないので次の曲へ。画面に残す |

**捨てるものが無ければ鳴らし直さない**（ADR-0081 決定2）。
`discardCache` は HTTP キャッシュ用の口で、**手元のファイルには対象が無く常に false**。
鳴らし直しても同じ結果になるだけで、**短い音源が 2 回鳴る**ことになっていた。

**閉じる順番を守る。** Windows は開いたままのファイルを消せないので、
`releaseSource` を通してから `discard` を呼ぶ。逆だと消えず、同じものを読み直す。

落とし直した曲は `AtomicReference<TrackId?>` に1件だけ覚える。
**同じ曲で何度も通信しない**（ADR-0073 決定2）。

知らせは `playbackNotice` で流す。**`outputStatus` の失敗とは別の口**
（あちらは機器が開けなかったとき）。`LibraryScreen` が同期失敗の行と並べて出す。

#### 配布物でも記録を残す（→ [ADR-0082](adr/0082-keep-a-log-file-in-the-shipped-build.md)）

配布した Windows 版からは**何も取れなかった**。jpackage のランチャは
GUI サブシステムなので標準出力は捨てられ、同梱 JRE には `java.exe` が無いので
起動し直すこともできない。

##### 行の形

```
yyyy/MM/dd HH:mm:ss.SSS | LEVEL    | 本文
```

- **ミリ秒まで書く。** [ADR-0081](adr/0081-count-the-end-of-a-track-on-the-source-side.md) は
  0.5 秒のずれが原因だったので、秒までだと前後関係が潰れる
- レベルは**左詰め8桁**（`LogLevel.COLUMN_WIDTH`）。本文の開始位置を揃える
- 環境や状態は **`KEY [値, 値]`** の形。通信は `[Send Request]` / `[Receive Response]`
- **スタックトレースは次の行から続ける。** 1行に畳まない

先頭には**時刻を付けない環境**を置く。1行目から「どの版のどの機械か」が読める。

```
SYSTEM [Windows 11, 10.0, amd64]
PRODUCT [NutPlayer 1.9.2, C:\…\Programs\NutPlayer\NutPlayer.exe]
RUNTIME [22.0.2, Eclipse Adoptium, heap max 16160MB]
USER [tukas]
記録を開始しました。
```

##### 2つの組

段は4つ持つが、**利用者が選ぶのは2つ**（`LogDetail`）。

| 組 | 出るもの |
|---|---|
| **標準**（既定） | `ERROR` / `WARN` と、**`Milestone` が付いた `INFO` だけ** |
| **調査用** | **全部**（`DEBUG` まで） |

「一部の INFO」を実装のその場その場で決めないために、
標準で出すものは `Milestone` に**数え上げてある**。

| 節目 | 行 |
|---|---|
| `STARTUP` / `SHUTDOWN` | `起動しました。` / `終了しました。SESSION [uptime=…分]` |
| `LIBRARY` | `LIBRARY [source=offline, root=…]` |
| `AUDIO` | `AUDIO [機器名, 96000Hz, 2ch, Shared, 960 frames（10.0ms）, 機器=48000Hz/32bit, 変換=あり]` |
| `UPDATE` | `UPDATE [latest=…, current=…, action=none\|available]` |

**`AUDIO` には機器が受け取っている形式も書く**（ADR-0083 決定3）。
不具合の連絡を受けたときに最初に知りたい情報で、ここに無いと切り分けが始められない。

**変換が挟まっていること自体は `WARN` にしない。** Windows の「既定の形式」が
音源と違うだけで、サウンド設定を揃えれば消える。**毎回出る警告は読み飛ばされる。**

`WARN` を出すのは、**ビットパーフェクトを要求したのに成立していないとき**だけ
（`ExclusiveBitPerfect` / `SharedBitPerfect`）。邪魔しているものを並べる。

```
AUDIO [… , 機器=48000Hz/32bit, 変換=あり]  !! BP 不成立: RATE_MISMATCH, ENGINE_CONVERTING
```

**判定は `OutputStatus` に任せる**（決定2）。**物差しを2本持たない** —
かつて「要求レート」どうしを比べる検査を2か所に書いてしまい、
`nut_output_sample_rate` が常に要求値を返すために**一生発火しなかった**。

##### 組が決まるまで溜める

起動直後は**まだトグルの値が読めない**（設定ファイルを開くのは `AppComponent`）。
`Main` が書いた行は `LogWriter` が溜めておき、`Log.decide()` が呼ばれた時点で
**その組の目で**流す。**ここを素通りさせると、標準の筆頭に挙げた
「起動と版」がいちばん出ないことになる。**

`LogHeader` だけは溜めない。組に関係なく必ず書く。

##### 置き場と残す期間

```
%LOCALAPPDATA%\NutPlayer\logs\20261216_215217.log   ← 1起動1本。直近30日ぶん
```

**名前に時刻を入れる。** `.1.log` → `.2.log` と繰り下げる方式は採らない。
起動のたびに全部を改名することになり、1本でも掴まれていると途中で失敗して穴が空く。
時刻の名前なら**辞書順が時刻順**なので、古いものを消すだけで済む。

**サイズでは切らない。** 1つの起動が複数ファイルに割れると、
「この症状が出た起動」を切り出せなくなる。

**残す基準は本数ではなく日数**（ADR-0085 決定1）。**今日を含めて 30 日。**
本数で切ると、残る期間が使い方に左右される（1日に何度も起動する日は半日も残らない）。
不具合の連絡は「先週こうなった」という形で来るので、**期間で切る。**

| 消すか | 相手 |
|---|---|
| 消す | 名前の `yyyyMMdd` が 30 日より前の `.log` |
| **消さない** | 名前を日付として読めないもの。利用者が置いたメモかもしれない |

**日付はファイル名から取る。更新時刻は見ない**（決定3）。置き場ごとコピーしたり
zip にして送り返すと更新時刻は変わるが、**名前に入っているのは起動した時刻そのもの**。

消すのは**新しい1本を作った直後**。終了時にやると**落ちたときに走らない。**

設定の面から**置き場を開ける**（ADR-0082 決定7）。`%LOCALAPPDATA%` は普通に辿れない場所にある。

##### 伏せるもの

`SecretMask` が**書く直前の1箇所**で掛ける。呼ぶ側に気をつけさせない。

| 伏せる | そのまま出す |
|---|---|
| トークン・パスワード・引き継ぎコード（`*****`） | **曲名・アルバム名・演者** |
| **サーバのユーザ名**（`u***a`） | **ファイルパス・フォルダ名** |
| `Authorization` ヘッダ | サーバのホスト名・版・機器名 |

**値ではなく欄の名前で引っ掛ける。** サーバのユーザ名が `tukas` のときに
値で消すと `C:\Users\tukas\…` というパスまで壊れる。
つまり**伏せたい値は `user=…` や `token: …` の形で書くこと。**
裸で書いた値は伏せられない。

**OS のユーザ名は伏せない。** パスに出るので、ヘッダだけ伏せても意味が無い。

##### Android は触らない

`logcat` があり、実機は `adb` で繋がっている。**取れないのは Windows だけ。**

#### Windows 側の秘匿値（→ [ADR-0069](adr/0069-encrypt-what-the-app-leaves-on-the-device.md)）

`EncryptedSharedPreferences` は Android の仕組みなので、Windows には持って来られない。
代わりに **DPAPI（`CryptProtectData`）を FFM で呼び、利用者に紐づけて暗号化する。**

| | Android | Windows |
|---|---|---|
| トークン | `EncryptedSharedPreferences` | `session.json` を DPAPI で暗号化 |
| 音声キャッシュ | Media3 の `AesCipherDataSink`（予定） | AES-256-CTR。鍵は `cache.key` に DPAPI で保護して置く |

スコープは**利用者**で、`CRYPTPROTECT_LOCAL_MACHINE` は使わない。
マシンスコープにすると同じ PC の別利用者が復号でき、守ろうとしている相手がまさにそれになる。

**守れる範囲を偽らないこと。** 鍵を持つのはアプリなので、
**アプリを動かせる本人からは守れない**（ADR-0069 決定5）。
防げるのは別アカウント・別権限のプログラム・バックアップソフト・手放したときの PC であって、
本人が書いたスクリプトではない。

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
    /** シャッフルとリピートの組。**player 側を正とする**（→ ADR-0019 決定3）。 */
    val mode: StateFlow<PlaybackMode>

    suspend fun setQueue(tracks: List<Track>, startIndex: Int)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipToNext()
    fun skipToPrevious()
    /**
     * キューの [index] 曲目へ飛ぶ（→ ADR-0062 決定5）。
     * **並びの添字**で、再生順の添字ではない。範囲外は黙って無視する。
     */
    fun skipTo(index: Int)
    fun setMode(mode: PlaybackMode)
    /** ログアウト時に再生停止とキュー破棄を行う。 */
    suspend fun stopAndClear()
}
```

`PlaybackState` も domain（`domain/playback/`）に置く。`Track` を参照するため。

#### 再生モード（v4）

シャッフルとリピートを `Boolean` + `enum` で並べず、**6値の列挙1つ**で持つ
（→ [ADR-0019](adr/0019-single-playback-mode-enum.md)）。

```kotlin
// domain/playback/RepeatMode.kt
enum class RepeatMode { OFF, ALL, ONE }

// domain/playback/PlaybackMode.kt
enum class PlaybackMode(val label: String, val shuffleEnabled: Boolean, val repeat: RepeatMode) {
    SEQUENTIAL("順再生", false, RepeatMode.OFF),
    REPEAT_ALL("全曲リピート", false, RepeatMode.ALL),
    REPEAT_ONE("1曲リピート", false, RepeatMode.ONE),
    SHUFFLE("シャッフル", true, RepeatMode.OFF),
    SHUFFLE_REPEAT_ALL("シャッフル + 全曲リピート", true, RepeatMode.ALL),
    /** 巡回には現れない。通知・Bluetooth・Android Auto から来たときだけ到達する。 */
    SHUFFLE_REPEAT_ONE("シャッフル + 1曲リピート", true, RepeatMode.ONE);

    /** 巡回は5状態。**`ordinal` に依存させない**（6番目が巡回に入ってしまう）。 */
    fun next(): PlaybackMode

    /** リピートの段を保ったままシャッフルだけを切り替える。「シャッフル再生」で使う。 */
    fun withShuffle(enabled: Boolean): PlaybackMode

    companion object {
        /** 6値あるので**全域**。読み替えも既定値へのフォールバックも要らない。 */
        fun of(shuffleEnabled: Boolean, repeat: RepeatMode): PlaybackMode
    }
}
```

`Player.REPEAT_MODE_*` は `androidx.media3.common` の Int 定数なので domain に置けない。
写像は playback 層の `PlaybackModeMapper` が持つ（§5.7）。

#### キューの載せ方（v4）

「シャッフル再生」は ①シャッフルを ON にし ②**開始曲も無作為に選ぶ** の2つが要る。
3つの `Play*UseCase` に複製せず、1クラスに閉じる。

```kotlin
// domain/playback/QueueStarter.kt
class QueueStarter(private val controller: PlaybackController, private val random: Random) {
    suspend fun start(tracks: List<Track>, startIndex: Int, shuffled: Boolean)
}
```

`Random` は注入する。**テストで種を固定して開始位置を検証できるようにするため。**

#### 再生順の作り直し（v6・Windows のみ）

`QueueStarter` が決めるのは**始め方**で、そこから先の順は `DesktopPlayer` が
`PlaybackOrder` に作らせる。**並び（`tracks`）は動かさず、添字の列（`order`）だけを持つ。**

| いつ | どうする |
|---|---|
| キューを載せた / シャッフルを入切した / キューの行を押した | 選んだ曲を先頭に組み直す |
| **最後の曲へ移った**（シャッフル＋リピート ALL） | **次の周の順を決めて持つ**（`nextOrder`） |
| 一周した | 持っていた順へ差し替える。**開き直さない** |

一周した瞬間ではなく**最後の曲へ移った時点**で決めるのは、先読み（→ [ADR-0044](adr/0044-prefetch-the-next-track-and-keep-the-tail.md)）と
食い違わせないため。食い違うと**周の切れ目だけ曲間が空く**
（→ [ADR-0063](adr/0063-reshuffle-at-the-end-of-each-pass.md) 決定2）。

新しい周の先頭には**直前に鳴った曲を置かない**（決定3）。

**Android も同じ規則で組み直す**（→ [ADR-0068](adr/0068-reshuffle-on-android-inside-the-service.md)）。
`setShuffleOrder` は `ExoPlayer` のもので `MediaController` には無いため、
**`PlaybackService` の中に `ShuffleOrderKeeper` を置いて閉じる。** 画面にも契約にも口を足さない。
`PlaybackOrder` は `shared` にあり、**両方のエンジンが同じ列を使う。**

### 5.1 状態遷移

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Buffering: setQueue + play
    Buffering --> Playing: 準備完了
    Playing --> Paused: 一時停止 / フォーカス喪失
    Paused --> Playing: 再開
    Playing --> Buffering: シーク / 次の曲
    Playing --> Idle: キュー終端（リピート OFF のとき）
    Playing --> Buffering: キュー終端（リピート ALL は先頭へ / ONE は同じ曲へ）
    note right of Playing
        シャッフル + ALL は
        順を組み直して次の周へ
        （Windows のみ。ADR-0063）
    end note
    Buffering --> Failed: 通信失敗
    Failed --> Buffering: 再試行
```

**終端の遷移だけが再生モードで変わる。** それ以外の遷移は影響を受けない。
モード自体は `PlaybackState` に載せず、独立した `StateFlow<PlaybackMode>` で流す
（`Idle` を含む全状態に付いて回る値であり、`sealed` の各枝に足すのは筋が悪い）。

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
    private val modeRepository: PlaybackModeRepository,
    private val modeMapper: PlaybackModeMapper,
) {
    val state: StateFlow<PlaybackState>
    val queue: StateFlow<PlaybackQueue?>
    val mode: StateFlow<PlaybackMode>

    suspend fun setQueue(tracks: List<Track>, startIndex: Int)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipToNext()
    fun skipToPrevious()
    /** `seekTo(index, 0)`。**画面はまだ無い**（キューの一覧は Windows だけ。→ ADR-0062 決定7） */
    fun skipTo(index: Int)
    fun setMode(mode: PlaybackMode)
}
```

#### 再生モードの往復（v4）

`MediaController` は非同期生成で、`PlaybackService` が動くまで存在しない。
一方でモードボタンは**再生していないときも表示される**ので、
接続前と接続後で値の出どころが変わる。

| 時点 | `mode` の出どころ |
|---|---|
| 初期化直後 | `modeRepository` の保存値（`init` で1度読む） |
| 接続時 | 保存値を **player へ流し込む**（`controllerDeferred` を完了させる前） |
| 接続後 | `publish()` が読む **player の実値** |

**接続後は player を唯一の正とする**ことで、通知・Bluetooth・Android Auto からの
外部変更が同じ経路で拾える（→ [ADR-0019](adr/0019-single-playback-mode-enum.md) 決定3）。
`onShuffleModeEnabledChanged` / `onRepeatModeChanged` は実装しない。
`onEvents` の一括再計算で足りる。

保存は**値が変わったときだけ**行う。`onEvents` は再生位置の更新でも来るため、
毎回 DataStore を叩かない。直下の `currentIndex` の更新が既に同じ形をしている。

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
    suspend fun stream(trackId: TrackId, quality: StreamQuality): String
    suspend fun cover(albumId: AlbumId, size: CoverSize): String // {base}/api/v1/cover/{id}?size=
    fun observeCoverBase(): Flow<String>                         // サーバ変更に追随させる

    internal companion object {
        // 純粋部分。設定を読まないので試験はここを直接叩く。
        fun streamUrl(base: String, trackId: TrackId, quality: StreamQuality): String
    }
}

class MediaItemFactory(
    private val urlBuilder: StreamUrlBuilder,
    private val qualityResolver: StreamQualityResolver,
) {
    suspend fun create(track: Track): MediaItem          // MediaMetadata に曲名・ジャケURL を載せる
    suspend fun create(tracks: List<Track>): List<MediaItem>  // 音質はキュー全体で1回だけ解決
}
```

`MediaMetadata` を埋めることで、通知とロック画面と Android Auto の表示が揃う。

ジャケットのサイズは `CoverSize`（`128` / `512` / `original`）で受ける。
サーバはこの3値以外を 422 で弾くため、`Int` で持つと不正な値がコンパイルを通ってしまう。

#### ストリーム音質（v7）

```
{base}/api/v1/stream/{id}                   origin（クエリを付けない）
{base}/api/v1/stream/{id}?quality=middle    mp3 320k
{base}/api/v1/stream/{id}?quality=low       mp3 256k
```

音質は接続種別で自動的に決まる（→ [ADR-0025](adr/0025-choose-stream-quality-by-network.md)）。

```
StreamQualityResolver
  ├─ SettingsDataStore     → StreamQualityPreference（非従量用 / 従量用）
  └─ NetworkStateProvider  → isMetered()
                              ↓
                     preference.resolve(metered)   ← 純粋関数。JVM で検証する
```

`NetworkStateProvider` は domain のインターフェースで、実装 `AndroidNetworkStateProvider`
（`data/network`）が `NET_CAPABILITY_NOT_METERED` を見る。`DocumentGateway` と同じ形で、
**domain に `android` を持ち込まない**ためにここを切っている。

要点3つ:

- **`origin` はクエリを付けない。** `CacheDataSource` の鍵が URL 文字列そのものなので、
  付けると既存の音声キャッシュが一斉に無効になる
- **`setMimeType()` を呼ばない。** サーバは variant 未生成の曲で原音へフォールバックする。
  Content-Type と中身に判別させる
- **音質はキュー投入時に1回だけ解決する。** 曲ごとだと投入中の回線切り替えで
  原音と mp3 が1つのキューに混ざる

### 5.6 オーディオエフェクト処理系

方式は Media3 の `AudioProcessor` による自前 DSP
（→ [ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md)）。
**係数と信号処理の詳細は [07. オーディオ DSP](07-audio-dsp.md)**。本節はクラス設計に絞る。

#### クラス構成

| クラス | 責務 |
|---|---|
| `EffectRenderersFactory` | `DefaultRenderersFactory` を継承し `buildAudioSink()` を override。`DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(processor))` を返す |
| `NutEffectAudioProcessor` | `BaseAudioProcessor` を継承。**media3 に触れる唯一のクラス**。`PcmCodec` で `ByteBuffer` を剥がし、`EffectChain` に渡す |
| `PcmCodec` | `ByteBuffer` ↔ `FloatArray`（int16 LE / float32）。`java.nio` のみ依存でテスト可能 |
| `EffectSettingsBus` | **唯一のスレッド境界**。内部は `val ref = AtomicReference<EffectSettings>`。`publish` と `current` だけ |
| `EffectSettingsApplier` | `AudioEffectRepository.observeSettings()` を collect して `bus.publish` する。`start()` のみ公開 |
| `dsp/EffectChain` ほか | 純 Kotlin の DSP。**media3 も android も import しない** |

`EffectSettingsBus` にインターフェースを切らないのは、実装が1つでテストでは実物を
そのまま使えるため。**1メソッドの委譲しかしない抽象は持たない**（§2.1）。

#### `AudioEffectController` は削除した

v1 に置いていた `AudioEffectController` / `NoOpAudioEffectController` は削除する。

- `attach(audioSessionId)` は方式 A 専用。方式 B では `audioSessionId` を使わない
- `release()` も不要。処理器のライフサイクルは `DefaultAudioSink` が握り、
  `player.release()` が `AudioProcessor.reset()` まで届く
- 残る `apply(config)` は `AtomicReference.set` の委譲でしかない
- 抽象の目的（A か B かを隠す）は方式が決まった時点で消滅した

結果として `PlaybackService` から `audioEffectController` の注入・`onDestroy` の1行・
`onAudioSessionIdChanged` の `Player.Listener` ブロックが消え、
**サービスがエフェクトを一切知らなくなる**。
方式 B における正しい姿で、音の加工はレンダラの内側の話であってサービスの関心事ではない。

外れた見込みの記録は [ADR-0009 その後](adr/0009-reserve-audio-effect-seam.md) と
[ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md)。

#### 設定が届く経路

```
AudioEffectViewModel → AudioEffectRepository（DataStore）
                             ↓ observeSettings
                       EffectSettingsApplier      ← NutPlayerApp.onCreate() から start
                             ↓ publish
                       EffectSettingsBus（AtomicReference）
                             ↓ current()          ← オーディオスレッドが1バッファ1回だけ読む
                       NutEffectAudioProcessor
```

`EffectSettingsApplier` を `PlaybackService` ではなく Application から起動するのは、
**サービスが動いていない間の設定変更を取り逃さない**ため。
方式 B ではサービスがエフェクトを知る必要がない。

#### 実装上の落とし穴

| 項目 | 内容 |
|---|---|
| **`isActive()` は常に `true`** | media3 は `configure()` 直後に評価し、false ならそのストリームの間ずっと処理器を外す。**再生中に EQ を有効にしても効かなくなる**。バイパスは内部の高速パスで表現する |
| 非対応形式 | `AudioFormat.NOT_SET` を返す。`UnhandledAudioFormatException` を投げると**再生自体が失敗する** |
| スレッド | オーディオスレッドで**ロックを取らない・割り当てをしない・I/O を呼ばない**（§8） |

### 5.7 PlaybackModeMapper（v4）

domain の `RepeatMode` と Media3 の `Player.REPEAT_MODE_*` を写す。

```kotlin
@UnstableApi
class PlaybackModeMapper {
    fun toMedia3(repeat: RepeatMode): Int
    /** 未知の `repeatMode` は OFF に落とす。 */
    fun toDomain(shuffleEnabled: Boolean, repeatMode: Int): PlaybackMode
}
```

**`Player.REPEAT_MODE_*` はコンパイル時の Int 定数**なので、
このクラスは Robolectric なしの JVM テストで検証できる
（`RouteArgumentCodec` に `android.net.Uri` ではなく `java.util.Base64` を選んだのと同じ理由。
→ [ADR-0010](adr/0010-encode-route-arguments.md)）。

写像を `PlaybackConnection` に直接書かないのは、
そこがテスト不能な領域（`MediaController` を要する）だからである。
**判定と変換を、テストできる場所へ寄せる。**

---

## 6. ui 層

各画面は `Screen` / `ViewModel` / `UiState` の3点セット。

```kotlin
sealed interface Destination {
    val route: String

    data object Splash : Destination
    data object ServerSetup : Destination
    data object Login : Destination
    data object Library : Destination
    data class FolderBrowser(val path: String) : Destination
    data class ArtistDetail(val artistName: ArtistName) : Destination
    data class AlbumDetail(val albumId: AlbumId) : Destination
    data object Player : Destination
    data class PlaylistDetail(val playlistId: PlaylistId) : Destination
    data object Settings : Destination
    data object AudioEffect : Destination
}
```

**route に載る可変引数はすべて `RouteArgumentCodec` を通す。**
`ArtistName` の `μ's`、`FolderBrowser` の `ラブライブ/Aqours/AZALEA` のように
スラッシュや記号を含む値があり、生で埋めるとセグメントが割れて画面が開かない。
`AlbumId` も `PlaylistId` も例外にしない（→ [ADR-0010](adr/0010-encode-route-arguments.md)）。

**フォルダのパスがこの判断の正しさを裏づけた。** v2 で「例外を1つでも残すと
毎回判断することになる」として全引数を通す決定をしてあり、
v3 でスラッシュ入りの引数が出てきても**追加作業がゼロ**で済んだ。

```kotlin
// ui/navigation/RouteArgument.kt — android.* を import しない（テスト可能に保つ）
object RouteArgumentCodec {
    fun encode(value: String): String   // java.util.Base64 URL-safe / パディング無し
    fun decode(encoded: String): String
}
```

引数は `NavBackStackEntry` から手で読まず、**ViewModel の `SavedStateHandle` 経由**で取る
（`requireNotNull(savedStateHandle.get<String>(ARG)) { "..." }`。`!!` を使わない）。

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
| Library | `Loading` / `Ready(artists, albums, folders, playlists)` / `Failed` | `ObserveArtistsUseCase`, `ObserveAlbumsUseCase`, `ObserveFolderUseCase`, `ObservePlaylistsUseCase`, `SyncLibraryUseCase` |
| フォルダ（Library のタブ） | `LibraryUiState.Ready(folders)` + `folderPathState` | `ObserveFolderUseCase`, `PlayFolderUseCase` |
| **PlaylistDetail** | `Loading` / `Ready(playlist)` / `NotFound` | `PlaylistRepository`, `PlayPlaylistUseCase`, `Move/RemovePlaylistEntryUseCase`, `ExportPlaylistUseCase` |
| **ArtistDetail** | `Loading` / `Ready(albums)` | `ObserveAlbumsUseCase(ByArtist)`, `PlayArtistUseCase` |
| AlbumDetail | `Loading` / `Ready(album, tracks)` / `Failed` | `GetAlbumDetailUseCase`, `PlayAlbumUseCase` |
| Player | `PlaybackState` と `PlaybackMode` をそのまま利用 | `PlaybackConnection` |
| Settings | `Ready(user, settings, effectSummary)` | `ObserveSessionUseCase`, `LogOutUseCase`, `SettingsRepository`, `AudioEffectRepository` |
| **AudioEffect** | `Ready(settings, lastDepth, presetLabel)` | `AudioEffectRepository`, `EffectSettingsBus` |

#### Library のタブ

```kotlin
enum class LibraryTab(val label: String) {
    ARTISTS("アーティスト"), ALBUMS("アルバム"), FOLDERS("フォルダ"), PLAYLISTS("プレイリスト")
}
```

ラベルを enum に持たせるのは、`ScrollableTabRow(selectedTabIndex = tab.ordinal)` で
**宣言順が表示順を決めている**ため。表示順とラベルを同じ場所に置く方が壊れにくく、
タブ追加時はコンストラクタ引数が必須なのでコンパイラが漏れを検出する。

**「アーティスト」は `ALBUMARTIST` で集約している**（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）。
ラベルは短さを優先しているが、中身はアルバムアーティストであってトラックの実演者ではない。

4つを等分割の `TabRow` に置くと「アーティスト」「プレイリスト」が2行に折り返す
（実機の外側ディスプレイで確認）ため、`ScrollableTabRow` を使う。

`Ready` が4リストを持ち `combine` が4本になるが、**実データは 45 / 71 / 2,035 / 数件**で
Room の集約は数ミリ秒。`flatMapLatest(selectedTab)` で遅延購読すると
タブ切替のたびに `Loading` が挟まるか直前タブが1フレーム残るため採らない。
アルバムが1万行規模になったら切り替える。

#### フォルダの状態

**独立した画面にも状態にもしていない。** ライブラリのタブの1つなので、
`LibraryUiState.Ready` が木を丸ごと持ち、いま居るパスだけを別に持つ。

```kotlin
// ui/screen/library/LibraryViewModel.kt
data class Ready(
    val artists: List<Artist>,
    val albums: List<Album>,
    val folders: FolderTree,      // 木そのもの。childrenOf(path) で引く
    val playlists: List<Playlist>,
) : LibraryUiState

private val folderPathState = MutableStateFlow("")   // ルートは空文字
```

**パンくずは状態に持たない。** `path` を `/` で割れば導けるので、
`FolderList` の中で組み立てる（→ [ADR-0059](adr/0059-play-a-folder-from-the-android-breadcrumb-row.md)）。
持つと `path` との同期を自分で守ることになる。

**同じ画面で潜る。** 階層が1〜4と一定でないため、画面種別を階層ごとに分けられない。
`Destination.FolderBrowser(path)` を積み重ね、戻るで1段上がる。

**フォルダを先、曲を後に並べる。** 同じ階層に両方が混在する（実測: 深さ1 に 173 曲）。
並び順は `FolderTree.childrenOf()` が決め、**Composable は並べ替えをしない**
（§2.1「Composable は状態を生成しない」）。

曲をタップしたら**そのフォルダの曲をキューに載せて**、選んだ曲から再生する。
1曲だけ再生すると次が続かず、ファイルブラウザとしての期待に反する。

#### PlaylistDetail

```kotlin
sealed interface PlaylistDetailUiState {
    data object Loading : PlaylistDetailUiState
    data object NotFound : PlaylistDetailUiState
    data class Ready(val playlist: Playlist, val editing: Boolean) : PlaylistDetailUiState {
        val missingCount: Int = playlist.entries.count { !it.isPlayable }
    }
}
```

**ライブラリに居ない曲も行として残す**（`titleSnapshot` で描き、再生不可を示す）。
黙って消えるより、**減ったことが見える**ほうがよい（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。

並べ替えはドラッグ&ドロップ。**添字の計算は `moveItem(list, from, to)` として
純粋関数に切り出し、ユニットテストで固定する**。
上下ボタン方式は 100 曲のプレイリストで実用にならないため採らない。

`NotFound` を持たせるのは、**削除した直後に戻るで再訪される**経路があるため。

#### 画面の高さへの適応（v5）

Flip6 のカバー画面は **352 × 339dp**。幅はメイン画面（360dp）とほぼ同じで、
**高さだけが 39%** しかない（→ [ADR-0020](adr/0020-adapt-to-short-screens.md)）。

```kotlin
// ui/ScreenHeightClass.kt
enum class ScreenHeightClass {
    /** 通常。既存の配置をそのまま使う。 */
    REGULAR,
    /** 低い。ジャケットを小さくし、縦に積むものを減らす。 */
    COMPACT;

    companion object {
        /** Material の compact height の境界。 */
        const val COMPACT_MAX_HEIGHT_DP: Int = 480
        fun of(heightDp: Int): ScreenHeightClass
    }
}
```

**画面ごとに別々の閾値を持たせない。** プレイヤー・アルバム詳細・追加シートで
同じ判断を使うため `ui/` 直下に置いてある。

高さは `BoxWithConstraints` の `maxHeight` から取る。
`LocalConfiguration` は**ウィンドウではなくディスプレイの値**を返すため、
カバー画面やマルチウィンドウで実際の描画領域とずれる。

| 画面 | 扱い |
|---|---|
| Player | `COMPACT` で横並びに切り替える。上部バーも 48dp に薄くする。**操作行まで1画面に収める** |
| AlbumDetail | ジャケットを 200dp → 96dp に。**曲を最低1行は見せる** |
| Settings / Login / ServerSetup | `verticalScroll` を足し、**到達不能な操作を無くす**だけに留める |
| AudioEffect | 既に `verticalScroll` がある。インセットのみ |

**メイン画面の見た目は変えない。** `REGULAR` は既存コードの切り出しに留める。

インセットは全 `Scaffold` に `contentWindowInsets = WindowInsets.safeDrawing` を渡し、
`MiniPlayer` は自分で `windowInsetsPadding` する
（[06 §5.5](06-coding-standards.md)。`Scaffold` は `bottomBar` にインセットを適用しない）。

#### ライブラリを取り込み直す導線

**起動時にしか同期しない**ので、開いたままではサーバの再スキャンを取り込めない
（→ [ADR-0061](adr/0061-resync-the-library-on-demand.md)）。手で叩く口を置く。

| | 置き場 | 呼ぶもの |
|---|---|---|
| Android | ライブラリ画面の上部バー（設定の歯車の隣） | `SyncLibraryUseCase` |
| Windows | 設定の面の「ライブラリ」の節 | 同上 |

**置き場を揃えない。** Android には画面上部のバーがあり、Windows には無い。
Windows の設定の面は右側だけ差し替わるので、**聴きながら取り込み直せる。**

**成功しても黙らない。** 件数を出す。出さないと「押したが何も起きない」と区別が付かない。

**自動では取りに行かない**（周期実行も、窓が前面に戻ったときも）。

#### まとめて再生する導線

**「再生」と「シャッフル」は必ず対で置く**（→ [ADR-0058](adr/0058-start-playback-from-the-level-above.md)）。
片方だけだと、同じものを見ているのに出来ることが変わる。

| 画面 | 置き場所 |
|---|---|
| アルバム詳細 | ヘッダに `Button`「再生」＋ `OutlinedButton`「シャッフル再生」 |
| アーティスト詳細 | アルバム一覧の上に同じ並びで置く（→ [ADR-0058](adr/0058-start-playback-from-the-level-above.md)） |
| プレイリスト詳細 | 一覧の上に「再生」「シャッフル再生」の行を置く。**行のタップは「その曲から」なので別の口が要る** |
| フォルダ | パンくず行の右端に `IconButton` を2つ（▶ / 🔀）。**最上位でもパンくず行を出す**（→ [ADR-0059](adr/0059-play-a-folder-from-the-android-breadcrumb-row.md)） |

フォルダの対象は**いま居るフォルダの配下すべて**（孫以下を含む）。
2つのボタンで対象を変えない。最上位は `path = ""`＝全曲で、
**ここが全曲シャッフルの唯一の入口**になる。

**行ごとの再生ボタンは置かない。** 行が操作で埋まり、
押し間違いで意図しない曲が鳴る方が困る（ADR-0058 / 0059 の却下案）。

再生モードの巡回ボタンは**プレイヤー画面だけ**に置く。
ミニプレイヤーは幅が足りず、再生 / 次への2つで十分。

Login 画面の要件:

- パスワードは `PasswordVisualTransformation` で伏せ、`Credentials.toString()` も伏せる
- 失敗理由は「ユーザ名またはパスワードが違います」に統一し、
  **どちらが誤りかを示さない**（サーバ側の応答も区別しない）
- 429 を受けたら試行回数超過として待機を促す
- 入力中はボタンを無効化し、二重送信を防ぐ

#### AudioEffect

Settings の「オーディオ効果」から遷移する。IIDX の意匠は借りず、Material3 の縦1画面。

```
VEFX の種類（FilterChip）→ 深さスライダー（OFF / EQ ONLY では無効）
イコライザ 4本（−12 … 0 … +12 dB、中央スナップ）
Filter（LPF ← バイパス → HPF、中央スナップ。現在値を「LPF 1.2 kHz」等で表示）
効果量（EQ・Filter・VEFX の設定値すべてに掛かる倍率。最上段に置く）
プリセット（横スクロールのチップ）
「FX を既定値に戻す」／「イコライザをフラットに戻す」
```

- **VEFX の OFF が実質のマスタースイッチ**なので、別の ON/OFF スイッチは置かない
  （`Off` の定義がそのまま A/B 比較になる。§3.4）
- **トーンを触ったら `EQ ONLY` へ自動で引き上げる。**
  `Off` は EQ と Filter もバイパスする定義なので、既定状態のままスライダーを動かすと
  **何も起きない死んだ操作**になる（実機で確認した）。つまみを動かす＝効かせたい、と解釈する。
  素の音に戻すときは OFF を明示的に選び直す。切り替わったことはチップの選択状態で見える
- **縦スライダーにしない。** Material3 に縦 `Slider` が無く、`graphicsLayer` で回転させると
  当たり判定とアクセシビリティが壊れる
- **保存は確定時、音への反映は即時。** `onValueChange` で UiState 更新と
  `EffectSettingsBus.publish`、`onValueChangeFinished` で DataStore へ書く。
  ドラッグ中に毎フレーム DataStore へ書かない
- **プリセット名は保存しない。** 現在値をプリセット表と照合してラベルを出し、
  一致しなければ「カスタム」（§3.4）
- 種別を切り替えても深さを保つ挙動は `lastDepth` が担う。
  **UI の記憶であって保存すべき設定ではない**
- **効果量は最上段に置く。** EQ・Filter・VEFX すべてに掛かる係数なので、
  下に置くと「出力音量」に見える（→ [ADR-0014](adr/0014-scale-parameters-instead-of-output-volume.md)）。
  何に掛かるかを1行のキャプションで明示する
- **スライダーの左右に追加の余白を取る。** 実機（SM-F956Q）で
  **画面端のスワイプが戻るジェスチャーとして拾われ、操作が誤爆する**という指摘を受けた。
  `Modifier.systemGestureExclusion()` は**採らない**。
  OS が1辺あたり合計 200 dp までしか除外を受け付けず、
  本画面は7本のスライダー（約 340 dp 相当）を積むので**どれが効くかが端末とスクロール位置に依存する**。
  余白なら決定的に効く
- **リセットは FX 用と EQ 用の2つに分ける。** EQ を作り込んだ状態で VEFX だけ戻したいことがある
- **FX リセットで `Off` に落とすのは EQ がフラットなときだけ。**
  `Off` は EQ と Filter もバイパスする定義なので、EQ が効いている状態で `Off` にすると
  **「EQ は保持する」と言いながら EQ が黙る**。フラットでなければ `EqOnly` に落とす

共通コンポーネント: `MiniPlayer`, `albumItems`, `TrackRow`, `HighResBadge`, `ErrorBanner`,
`AddToPlaylistSheet`, `ReorderableColumn`。

`albumItems` は `LazyListScope` の拡張として `ui/component/` に置き、
Library / ArtistDetail の2画面で共有する。
**各画面が自分の `LazyColumn` を持てる**ので、ヘッダを差し込める。

`AddToPlaylistSheet` は既存プレイリストの一覧と「新規作成」を出すボトムシート。
**追加の導線は4か所**（アルバム詳細のトラック行 / アルバム全曲 / プレイヤー / フォルダ全曲）
あるので、シートを共有して**追加のたびに同じ操作感**にする。

`ReorderableColumn` はドラッグ&ドロップの並べ替え。**ライブラリを追加せず自前で実装する**
（`detectDragGesturesAfterLongPress` + `LazyListState`）。
添字の計算は純粋関数に切り出してテストする。

`HighResBadge` は `AudioQuality.isHighResolution` を見て表示する。
**「音源が HR であること」と「端末が HR で出力していること」は別**なので、
Player 画面では音源スペック（96kHz/24bit）を表示し、出力の実際は謳わない。

---

## 7. di 層

| モジュール | 提供するもの |
|---|---|
| `NetworkModule` | `Json`, `Retrofit`, `NutPlayerApi`。**認証付き**の `OkHttpClient`（`ServerUrlInterceptor` + `AuthInterceptor` + `TokenAuthenticator`） |
| `AuthModule` | `SessionStore`, `AuthApi`。**認証を付けない** `OkHttpClient`（`@Named("noAuth")`） |
| `DatabaseModule` | `NutPlayerDatabase`, `TrackDao`, **`UserDatabase`, `PlaylistDao`**。ユーザー DB には `fallbackToDestructiveMigration()` を**付けない**（→ [ADR-0016](adr/0016-separate-user-data-database.md)） |
| `RepositoryModule` | `@Binds` で実装をインターフェースへ束ねる |
| `PlaybackModule` | `SimpleCache`（`@Singleton`）, `PlayerDataSourceFactory`, `PlaybackConnection` |
| `AudioEffectModule` | `RenderersFactory` を `EffectRenderersFactory` として供給 |
| `ImageModule` | `ImageLoader`（認証付き `OkHttpClient` を Coil へ渡す） |

`RenderersFactory` は v1 では `PlaybackModule` にあったが、v2 で
**エフェクト専用の関心事**になった（`EffectRenderersFactory` が処理器を注入して組み立てる）。
再生一般のモジュールに置くと `PlaybackModule` が `playback/effect/` の中身を知ることになるため、
`AudioEffectModule` へ移す。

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
| **オーディオスレッド**（`AudioProcessor.queueInput`） | **割り当て・ロック・I/O を禁止**。設定は `AtomicReference` 1本で受ける |

オーディオスレッドで `Mutex` / `synchronized` を取ると、優先度の低いスレッドに
待たされてバッファアンダーラン（音飛び）になる。
配列やオブジェクトを作れば GC のポーズがそのまま音飛びになる。
詳細と対処は [07 §9](07-audio-dsp.md)、規約は [06 §7](06-coding-standards.md)。

---

## 9. まだ作らないもの

検索・プレイリスト・オフライン DL・トランスコード・会員登録。
ただし `TrackEntity` に正規化列を持たせてあるため、検索は DAO のクエリ追加だけで実装できる。

エフェクトのうち **ECHO / REVERB / REVERB EX** は v2 で見送った。
遅延線が MB 級になり、品質を耳で追い込む工程が要るため
（→ [ADR-0013](adr/0013-model-effects-after-iidx-vefx.md)）。
追加時の手順は [07 §10](07-audio-dsp.md) に書いてある。

### v1 の「箱」がどう役立ったか（記録）

v1 では EQ / FX の差し込み口だけを置いた（→ [ADR-0009](adr/0009-reserve-audio-effect-seam.md)）。
v2 で実装した結果を残す。**先回りの抽象が常に報われるとは限らない**という記録として。

| v1 で置いたもの | 結果 |
|---|---|
| `RenderersFactory` の DI 供給 | **効いた。** `ExoPlayer.Builder(context, renderersFactory)` の1引数を先に払っていたため、サービスの組み立てを書き換えずに済んだ |
| `AudioEffectController`（No-Op） | **効かなかった。** `attach(audioSessionId)` が方式 A 専用の形で、削除することになった |
| `domain/audio` のモデル | **効かなかった。** ミリベル・permille という単位が `audiofx` に寄っており、作り直した |
| Settings の無効項目 | 効いた。導線の位置は変えずに済んだ |

**抽象は「形」（どこに何を挿すか）には効き、「値」（単位や値域）には効かない。**
