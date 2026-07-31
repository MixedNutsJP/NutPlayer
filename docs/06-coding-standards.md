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
data/remote/dto/AlbumDto.kt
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

## 6. 検査

実装中、以下で規約違反を機械的に洗い出す。

```bash
cd android

# Any の混入
grep -rnE ": Any\b|<Any>|, Any\b" app/src --include=*.kt

# var の混入。src/main のみを対象とし、以下を除外する
#   - コメント行と KDoc（「var を使わずに…」という説明文が引っかかるため）
#   - @Inject lateinit var（Hilt のフィールド注入）
grep -rn "\bvar \b" app/src/main --include=*.kt \
  | grep -vE ':\s*(//|\*|/\*)' | grep -v '@Inject lateinit var'

# domain の Android 依存
grep -rn "^import android" app/src/main/java/com/mixednuts/nutplayer/domain

# 危険な null 解除
grep -rn '!!' app/src --include=*.kt
```

いずれも**ヒット 0 件**を基本とする。

### `var` の適用範囲と例外

| 対象 | 扱い |
|---|---|
| `src/main` | **0 件を維持する。** Compose の入力状態も `by mutableStateOf` ではなく `StateFlow` + `data class` で持つ（`by mutableStateOf` は構文上 `var` を要求するため） |
| `@Inject lateinit var` | Hilt のフィールド注入で不可避。Service など Composable でない受け手に限る（[ADR-0006](adr/0006-use-hilt-for-di.md)） |
| `src/test` | 対象外。呼び出しを記録するフェイクは可変状態を持つのが自然で、production ではない |

`src/main` を StateFlow に統一しているのは規約遵守のためだけではない。
画面状態とフォーム入力が同じ仕組みに乗り、
`data class` の `copy` で「存在しない状態」を作れなくなる利点がある。
