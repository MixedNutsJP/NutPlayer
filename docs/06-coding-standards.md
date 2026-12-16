# 06. コーディング規約

本プロジェクトの実装で厳守する規約。逸脱する場合は**理由をコード中のコメントに残す**。

---

## 1. 型の規約

### 1.1 `Any` を使わない

```kotlin
// NG: 何が入るか型から読めず、呼び出し側でキャストが必要になる
fun handle(payload: Map<String, Any>)

// OK: 構造を型で表す
@Serializable
data class AlbumDto(
    val id: String,
    val album: String,
    val albumArtist: String,
    val trackCount: Int,
)
```

例外は設けない。ジェネリクス・`sealed interface`・`data class` のいずれかで表現できる。

### 1.2 `var` を原則使わない

不変を既定とする。状態変化は**新しい値を作る**か、`val` に束ねた
`MutableStateFlow` の中で行う。

```kotlin
// NG
private var albums: List<Album> = emptyList()

// OK: 参照は不変、中身の差し替えは Flow の責務
private val _uiState = MutableStateFlow<AlbumListUiState>(AlbumListUiState.Loading)
val uiState: StateFlow<AlbumListUiState> = _uiState.asStateFlow()
```

#### `var` の例外規定

Android のライフサイクル制約で `val` にできない場合のみ許可し、
**直上のコメントで理由を明記する**。多くは設計で回避できる。

```kotlin
// 回避例: 遅延生成と解放判定を val のまま両立させる
private val sessionDelegate = lazy { createMediaSession() }
private val mediaSession: MediaSession by sessionDelegate

override fun onDestroy() {
    // 一度も再生されずに破棄された場合、生成自体を走らせない
    if (sessionDelegate.isInitialized()) {
        mediaSession.player.release()
        mediaSession.release()
    }
    super.onDestroy()
}
```

#### Compose のローカル状態は例外

`var name by remember { mutableStateOf("") }` は `var` でなければ書けない。
`by` の委譲が `setValue` を要求するため、言語仕様上の制約である。

```kotlin
// OK: Compose の慣用。確定するまで外に意味を持たない値
var creating by remember { mutableStateOf(false) }

// 避ける: .value が散らかり、読みづらくなるだけで不変にはならない
val creating = remember { mutableStateOf(false) }
creating.value = true
```

**条件は「その Composable の中で完結すること」。**
ダイアログの入力途中の文字列、メニューの開閉、ドラッグ中の位置など、
**確定するまで外に意味を持たない値**に限る。

確定した値を保持したくなったら、それは ViewModel の仕事になる。
逆に、入力のたびに UiState を作り直すと一覧まで再コンポーズされるため、
**Composable に閉じる方が正しい**場面がある（`NameInputDialog` がそれ）。

### 1.3 ID はプリミティブで持たない

`Long` や `String` のまま扱うと引数の取り違えがコンパイルを通ってしまう。

```kotlin
@JvmInline value class TrackId(val value: Long)
@JvmInline value class AlbumId(val value: String)
@JvmInline value class ArtistName(val value: String)

// これはコンパイルエラーになる
fun play(track: TrackId)
play(albumId)   // ← 型が違う
```

`value class` なので実行時のオーバーヘッドは無い。

#### 画面遷移の引数は必ず符号化する

route に載る文字列は `ArtistName` の `μ's`、フォルダのパス `ラブライブ/Aqours/AZALEA` のように
アポストロフィ・スラッシュ・日本語を含む。**スラッシュは route のセグメントを割る。**

```kotlin
// NG: 値によって画面が開かない
override val route: String = "artist/${artistName.value}"

// OK
override val route: String = "artist/${RouteArgumentCodec.encode(artistName.value)}"
```

**生値を埋めてよい引数は作らない。** 例外を1つでも残すと、引数を足すたびに
「これは安全か」を判断することになり、判断が要る規則は必ず破られる
（→ [ADR-0010](adr/0010-encode-route-arguments.md)）。

v3 でフォルダのパスという**スラッシュそのものを含む引数**が出てきたが、
例外を作っていなかったので**追加作業がゼロで済んだ**。この規則が実際に効いた例。

### 1.4 失敗は例外ではなく型で返す

```kotlin
sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    data class Network(val cause: String) : AppError
    data object Unauthorized : AppError
    data class NotFound(val what: String) : AppError
    data class Server(val statusCode: Int) : AppError
    data class Unexpected(val cause: String) : AppError
}
```

`try/catch` は data 層の境界（Retrofit / Room の呼び出し）に限定し、
そこで `AppError` に変換する。domain より上へ例外を漏らさない。

### 1.5 画面状態は `sealed`

`isLoading: Boolean` と `error: String?` を並べると、
「ロード中かつエラー」のような**存在しない状態が表現できてしまう**。

```kotlin
sealed interface AlbumListUiState {
    data object Loading : AlbumListUiState
    data class Ready(val albums: List<Album>) : AlbumListUiState
    data class Failed(val error: AppError) : AlbumListUiState
}
```

### 1.6 その他

- 公開関数・プロパティは**戻り値の型を明示**する（型推論に任せない）
- プラットフォーム型（Java 由来）は nullable として受け、早期に非 null へ変換する
- `!!` を使わない。`requireNotNull` / `checkNotNull` にメッセージを添える
- コレクションは読み取り専用型（`List` / `Map` / `Set`）で公開する

---

## 2. クラス設計

### 2.1 1クラス1責務

| クラス種別 | 責務 | 持ってはいけないもの |
|---|---|---|
| `ViewModel` | UiState の保持と UseCase 呼び出し | Retrofit / Room / Mapper |
| `UseCase` | 1つのユースケース | 画面状態 |
| `Repository` 実装 | リモートとローカルの調停 | UI 都合の分岐 |
| `Mapper` | 表現間の変換のみ | 副作用 |
| `Screen`（Composable） | 描画と入力 | 状態の生成 |

### 2.2 依存はインターフェースへ向ける

`domain/repository` にインターフェース、`data/repository` に実装を置く。
UseCase は実装クラスを知らない。

### 2.3 変換は専用クラスに切る

DTO ↔ Domain ↔ Entity の3表現があるため、変換を拡張関数の寄せ集めにせず
`AlbumDtoMapper` / `AlbumEntityMapper` のようなクラスにする。
これらは副作用を持たないため、往復変換のユニットテストが書ける。

### 2.4 domain は Android に依存しない

`domain` パッケージで `android.*` / `androidx.*` を import しない。
（`kotlinx.coroutines` と `kotlinx.serialization` は可）

#### SAF の `Uri` を境界の外へ出さない

`android.net.Uri` は `data/file/DocumentGateway` の内側に閉じ、
domain には値オブジェクト（`DocumentRef`）で渡す。

```kotlin
// NG: domain が Android を知ることになる
suspend fun import(uri: Uri): AppResult<ImportReport>

// OK
suspend fun import(source: DocumentRef): AppResult<ImportReport>
```

`android.net.Uri` は `src/test` で `Stub!` を投げるため、
**持ち込んだ時点で UseCase がユニットテストできなくなる**
（→ [ADR-0010](adr/0010-encode-route-arguments.md) で `java.util.Base64` を選んだのと同じ理由）。

---

## 3. 命名

| 対象 | 規則 | 例 |
|---|---|---|
| インターフェース | 役割名。`I` 接頭辞は付けない | `LibraryRepository` |
| 実装クラス | `Impl` 接尾辞 | `LibraryRepositoryImpl` |
| UseCase | 動詞 + 目的語 + `UseCase` | `ObserveAlbumsUseCase` |
| UiState | 画面名 + `UiState` | `AlbumListUiState` |
| DTO | 対象 + `Dto` | `AlbumDto` |
| Entity | 対象 + `Entity` | `AlbumEntity` |
| Composable | 名詞（大文字始まり） | `AlbumCard` |
| Flow を返す関数 | `observe` 接頭辞 | `observeAlbums()` |
| 単発取得 | `get` 接頭辞、`suspend` | `getAlbumDetail()` |

---

## 4. パッケージ配置

[02. 基本設計](02-basic-design.md) のレイヤ構成に従う。
**機能横断（`ui/`, `data/`）ではなく、レイヤ内で機能別に分ける。**

```
domain/model/Album.kt          ← レイヤ > 種別
remote/dto/AlbumDto.kt
ui/screen/album/AlbumScreen.kt ← レイヤ > 画面
```

---

## 5. Media3 固有

- `@UnstableApi` は**必要なクラス・関数に限定して付ける**。
  ファイル全体や module 全体に付けると、将来の破壊的変更を見落とす
- ExoPlayer は OkHttp のインターセプタを通らない。認証ヘッダは
  `DefaultHttpDataSource` / `OkHttpDataSource` の
  `setDefaultRequestProperties` で別途設定する

---

## 5.5 Compose の画面インセットとレイアウト適応

`MainActivity` が `enableEdgeToEdge()` を呼んでいるため、
**描画領域を自分で避けるのは各画面の責務**になる。

### `Scaffold` には必ず `contentWindowInsets = WindowInsets.safeDrawing` を渡す

既定の `ScaffoldDefaults.contentWindowInsets` は `systemBars` で、
**`displayCutout` を含まない**。Flip6 のカバー画面には右下に切り欠きがあり、
既定のままだと中身がその下へ潜り込む（→ [ADR-0020](adr/0020-adapt-to-short-screens.md)）。

```kotlin
Scaffold(
    topBar = { … },
    bottomBar = bottomBar,
    // 既定の systemBars は displayCutout を含まない。
    contentWindowInsets = WindowInsets.safeDrawing,
) { inner -> … }
```

**例外を作らない。** 1つでも残すと、画面を足すたびに
「この画面は切り欠きに掛かるか」を判断することになる（§1.3 と同じ理由）。

### `bottomBar` は自分でインセットを避ける

Material3 の `Scaffold` は **`bottomBar` にインセットを適用しない**。
`NavigationBar` などの標準部品は自前で持っているが、自作の bottomBar には無い。

```kotlin
// ui/component/MiniPlayer.kt
Surface(
    modifier = modifier
        .fillMaxWidth()
        .windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        ),
)
```

### レイアウトの出し分けは純粋関数に切り出す

画面サイズによる分岐は `WindowSizeClass` を使わず、
**`Int`（dp）を受けて enum を返す純粋関数**に切り出して `src/test` で固定する。

本リポジトリには `androidTest` が無く Compose UI テストも書かないため、
**Composable の中に閾値を直書きすると検証手段が無くなる**。

```kotlin
// ui/ScreenHeightClass.kt
enum class ScreenHeightClass { REGULAR, COMPACT;
    companion object {
        const val COMPACT_MAX_HEIGHT_DP: Int = 480
        fun of(heightDp: Int): ScreenHeightClass =
            if (heightDp < COMPACT_MAX_HEIGHT_DP) COMPACT else REGULAR
    }
}
```

`EffectSliderScale` / `LibraryTab` / `moveItem` と同じ置き方（§4）。
**画面ごとに閾値を分けない。** 同じ端末で画面によって扱いが変わると、
どこが「低い画面向け」なのかを画面ごとに覚えることになる。

**テストで固定できるのは境界だけで、配置の正しさは実機で確かめる。**
この線引きを意識的に受け入れている。

---

## 6. 検査

実装中、以下で規約違反を機械的に洗い出す。**リポジトリ直下で実行する。**

> 走査対象は3モジュール。`shared/` は 2026-08-11、`desktopApp/` は 2026-08-12 に足した
> （→ [ADR-0037](adr/0037-draw-the-shared-module-boundary.md) /
> [ADR-0039](adr/0039-build-the-desktop-shell-before-sharing-data.md)）。

```bash
# Any の混入
grep -rnE ": Any\b|<Any>|, Any\b" androidApp/src shared/src desktopApp/src --include=*.kt

# var の混入。src/main と shared のみを対象とし、以下を除外する
#   - コメント行と KDoc（「var を使わずに…」という説明文が引っかかるため）
#   - @Inject lateinit var（Hilt のフィールド注入）
#   - var ... by remember（Compose のローカル状態。§1.2 の例外）
grep -rn "\bvar \b" androidApp/src/main shared/src/jvmSharedMain desktopApp/src/main --include=*.kt \
  | grep -vE ':\s*(//|\*|/\*)' | grep -v '@Inject lateinit var' \
  | grep -v 'by remember'

# shared 全体の Android 依存
# domain だけでなくモジュールごと見る。**ここが 0 でなくなると Windows 版が壊れる。**
grep -rn "^import android" shared/src --include=*.kt

# contentWindowInsets を渡していない Scaffold（§5.5）
# 「Scaffold(」だけを探すと `Scaffold { inner -> }`（末尾ラムダのみ）を取り逃す。
# 実際に Login / ServerSetup がこの形で書かれており、一度見落とした。
comm -23 \
  <(grep -rlE "\bScaffold\s*[({]" androidApp/src/main --include=*.kt | sort) \
  <(grep -rl "contentWindowInsets = WindowInsets.safeDrawing" androidApp/src/main --include=*.kt | sort)

# 危険な null 解除
# 素朴に '!!' を探すと曲名「ときめき分類学!!」のような実データに当たる。
# Kotlin の !! は必ず式の直後に来るので、識別子・閉じ括弧に続く場合だけを見る。
grep -rnE '[a-zA-Z0-9_)\]]!!' androidApp/src shared/src desktopApp/src --include=*.kt

# DSP の media3 依存（上の shared 検査で android は見ている）
grep -rn "media3" shared/src/jvmSharedMain/kotlin/com/mixednuts/nutplayer/dsp

# route への生値の展開（ADR-0010）
grep -rn 'route.*\${.*\.value}' androidApp/src/main/java/com/mixednuts/nutplayer/ui/navigation

# 画面の文言に Markdown の強調が混ざっていないか（ADR-0085 決定6）
# Compose の Text は Markdown を解釈しないので、`**…**` はアスタリスクごと画面に出る。
# **`*Probe.kt` は対象外。** あちらは端末に出すもので、強調は意図して書いてある。
grep -rnE '"[^"]*\*\*[^"]*"' androidApp/src/main desktopApp/src/main/kotlin/com/mixednuts/nutplayer/desktop/ui --include=*.kt \
  | grep -vE ':\s*(//|\*|/\*)'

# androidApp 側に共有すべきものが残っていないか（レイヤの逆流）
# domain / dsp / m3u / remote / fake は shared にしか無い状態を保つ（ADR-0037 / ADR-0038）
grep -rn "^package com.mixednuts.nutplayer.\(domain\|dsp\|fake\|remote\)" \
  androidApp/src desktopApp/src --include=*.kt

# SAF の Uri が data/file の外へ漏れていないか（§2.4）
# コメントと、Media3 が Uri を要求する playback 層は除く。
# 「SAF で選ばれたファイルを Uri として解釈するのは data/file だけ」が守りたい規則で、
# Media3 の setArtworkUri(Uri) は避けようがない。
grep -rn "android\.net\.Uri" androidApp/src/main --include=*.kt   | grep -vE ':\s*(//|\*|/\*)'   | grep -vE '/(data/file|playback)/'
```

いずれも**ヒット 0 件**を基本とする。

オーディオスレッド上の割り当てを目視で確認する補助（ヒットが
`init` / `configure` 相当のメソッド内に限られること）:

```bash
grep -rnE "\b(FloatArray|DoubleArray|IntArray|ByteArray)\(" \
  shared/src/jvmSharedMain/kotlin/com/mixednuts/nutplayer/dsp
```

### `var` の適用範囲と例外

| 対象 | 扱い |
|---|---|
| `src/main` | **0 件を維持する。** Compose の入力状態も `by mutableStateOf` ではなく `StateFlow` + `data class` で持つ（`by mutableStateOf` は構文上 `var` を要求するため） |
| `@Inject lateinit var` | Hilt のフィールド注入で不可避。Service など Composable でない受け手に限る（[ADR-0006](adr/0006-use-hilt-for-di.md)） |
| `src/test` | 対象外。呼び出しを記録するフェイクは可変状態を持つのが自然で、production ではない |

`src/main` を StateFlow に統一しているのは規約遵守のためだけではない。
画面状態とフォーム入力が同じ仕組みに乗り、
`data class` の `copy` で「存在しない状態」を作れなくなる利点がある。

---

## 7. オーディオスレッドと DSP

`shared` の `dsp/` は他と条件が違うため、ここに限定した規則を設ける。

### 7.1 可変状態の持ち方

DSP はフィルタの遅延素子・LFO 位相・エンベロープ値など、**本質的に可変状態の塊**。
それでも `var` は使わない。

```kotlin
// NG
private var phase: Double = 0.0

// OK: val 参照の中身を差し替える（§1.2 の考え方そのもの）
// 遅延素子はサンプル毎に更新される。オーディオスレッド専有のため同期は不要。
private val phase = DoubleArray(1)
```

**1要素のプリミティブ配列の要素書き換えは `var` ではない**（§6 の検査にも掛からない）。
ただし濫用を防ぐため、以下を条件とする。

| 条件 | 内容 |
|---|---|
| 場所 | `shared/.../dsp/` 配下のみ |
| 理由 | 宣言の直上にコメントで明記する |
| 命名 | 裸の添字を避け、**状態ごとに小さなクラスを切る**（`BiquadState` / `DelayLine` / `Lfo` / `EnvelopeFollower` / `OutputLimiter`） |

### 7.2 割り当てをしない

**オーディオスレッドで配列やオブジェクトを作らない。GC のポーズがそのまま音飛びになる。**

バッファは**最大構成（`MAX_CHANNELS = 8`、`MAX_SAMPLE_RATE = 192_000`）で
構築時に1度だけ確保**し、サンプリングレートやチャンネル数が変わっても作り直さない。
係数の再計算も確保済みの配列に書き込む。

この方針の副産物として、処理器のフィールドがすべて `val` になり `lateinit` も不要になる。

### 7.3 ロックを取らない

オーディオスレッドで `Mutex` / `synchronized` を取ると、
優先度の低いスレッドに待たされてバッファアンダーラン（音飛び）になる。

設定の受け渡しは `AtomicReference` 1本だけを境界にする。
`@Volatile var` は §1.2 に反するが、`val ref = AtomicReference<T>` なら
**`val` のまま安全な公開**が得られる。

### 7.4 Android に依存しない

`dsp/` では `android.*` も `androidx.media3.*` も import しない。
**そもそも `shared` モジュールにはどちらの依存も無い**ので、書こうとしてもコンパイルが通らない
（→ [ADR-0037](adr/0037-draw-the-shared-module-boundary.md)）。規約から構造へ格上げした形。
`domain` が Android に依存しない（§2.4）のと同じ理由で、
**端末なしのユニットテストで DSP を固定できる状態**を保つため。

media3 に触れるのは `NutEffectAudioProcessor` と `EffectRenderersFactory` だけにする。

詳細は [07. オーディオ DSP §9](07-audio-dsp.md)。

**同じ規則を `domain/m3u/` `domain/playlist/` `domain/folder/` にも適用する。**
いずれも `shared` にあるので、これも構造で保証されている。
M3U の解析・書き出し・照合と、フォルダツリーの組み立ては純粋 Kotlin にする。
往復の恒等性と照合の段階を**端末なしで固定できる**
（→ [08. プレイリストと M3U](08-playlist-and-m3u.md)）。
