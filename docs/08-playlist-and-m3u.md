# 08. プレイリストと M3U

プレイリストの保持と、M3U の入出力・照合の設計。
方針の選択理由は [ADR-0015](adr/0015-keep-playlists-on-device.md)（端末ローカル）、
[ADR-0016](adr/0016-separate-user-data-database.md)（DB を分ける）、
[ADR-0017](adr/0017-m3u-dialect-and-matching.md)（M3U の方言と照合）。
クラス設計は [03. 詳細設計](03-detailed-design.md)。

本書を独立させているのは `07-audio-dsp.md` と同じ判断で、
`03` が既に 800 行を超えており、書式と照合規則を入れると
「クラス設計の文書」でなくなるため。

---

## 1. データモデルと順序

### 1.1 2つの DB

```
nutplayer.db        tracks               キャッシュ。fallbackToDestructiveMigration()
nutplayer_user.db   playlists            ユーザーデータ。Migration を明示的に書く
                    playlist_entries
```

**プレイリストは `/sync` で復元できない。**
キャッシュと同居させると、次にキャッシュのスキーマを変えた瞬間に消える
（→ [ADR-0016](adr/0016-separate-user-data-database.md)）。

DB をまたぐので**外部キー制約は張れない**。`track_id` は素の `Long`。
これは制約ではなく性質で、**キャッシュを捨ててもプレイリストが生き残る**ことを意味する。

### 1.2 順序の持ち方

`playlist_entries.position` を **0..n-1 の隙間なし**で持つ。

```
並べ替え   1トランザクションで対象範囲の position を書き直す
挿入      末尾に append（position = 現在の件数）
削除      以降の position を1つずつ詰める
```

浮動小数の順序値（`position = 1.5` を挿入して書き換えを避ける手法）は**採らない**。
プレイリストは高々数百行で、全書き直しのコストが問題にならない。
隙間なしの整数のほうが**不変条件が単純で、テストで固定しやすい**。

**並べ替えは `@Transaction` を付けた1メソッドにまとめる。**
分けると途中状態が Flow に流れ、UI が一瞬乱れる。

### 1.3 曲名のスナップショット

`playlist_entries.title_snapshot` に**追加した時点の曲名**を控える。

| 状況 | 表示 |
|---|---|
| `track_id` がキャッシュで解決できる | キャッシュ上の `Track` を使う（常にこちらが優先） |
| 解決できない | `title_snapshot` を使い、再生不可であることを示す |

意図的な非正規化。曲名がサーバ側で改名されると古い値が残るが、
**表に出るのは「解決できないとき」だけ**なので害がない。

行を黙って消さない。**曲が減ったことがユーザーに見える**方がよい。

---

## 2. M3U の書式

### 2.1 書き出す形

```
#EXTM3U
#EXTINF:284,欅坂46 - ひらがなけやき
#NUTPLAYER:id=1,album_id=3f2a1c9e5b7d4a10
欅坂46/真っ白なものは汚したくなる (Complete Edition)/07 ひらがなけやき.flac
#EXTINF:231,μ's - 恋のシグナルRin rin rin!
#NUTPLAYER:id=1257,album_id=4caa2eba7cbdaeda
ラブライブ/μ's/μ's Best Album Best Live! collection [Disc 2]/恋のシグナルRin rin rin!.flac
```

| 行 | 内容 |
|---|---|
| `#EXTM3U` | 先頭に1回 |
| `#EXTINF:<秒>,<artist> - <title>` | 秒は整数に丸める。標準の慣習に合わせる |
| `#NUTPLAYER:id=<id>,album_id=<album_id>` | **本アプリの拡張** |
| URI 行 | `rel_path`。無ければストリーム URL |

`#` で始まる未知の行は**他プレーヤが読み飛ばす**ので、標準の M3U として壊れない。

### 2.2 `#NUTPLAYER:` に `album_id` も書く理由

**`id` は連番で、サーバが全再取り込みすると振り直され得る。**
`album_id` は `md5(album_artist + "\x1f" + album)` の先頭16桁で、
[04-api-design.md](04-api-design.md) が**内容から決まる安定した文字列**と契約している。

バックアップの復元を `id` 1本に賭けない。

### 2.3 URI 行は2通りある

```
rel_path あり   欅坂46/真っ白なものは汚したくなる (Complete Edition)/07 ひらがなけやき.flac
rel_path なし   https://<公開ドメイン>/api/v1/stream/1
```

**どちらも妥当な M3U の URI。** サーバが `rel_path` を公開する前後で書式を変えずに済む。

`rel_path` が届く前でも往復は `#NUTPLAYER:` で成立するので、
**フォルダ表示以外の全機能はサーバ対応を待たない**（→ §7）。

---

## 3. 文字コード

| 向き | 決定 |
|---|---|
| 書き出し | **UTF-8 BOM 付き、拡張子 `.m3u8`** |
| 読み込み | BOM → UTF-8 → Shift_JIS の順に試す |

### なぜ BOM を付けるか

**FiiO Music は BOM 無しの `.m3u8` を読まない**（実機で確認済み）。
BOM を許容しない読み手はほぼ存在しないので、**付ける側に倒す**。

### 読み込みの手順

```
1. 先頭が EF BB BF          → 剥がして UTF-8 で復号
2. UTF-8 として厳密に復号   → 成功すればそれを採る
3. 失敗したら Shift_JIS      → 古い .m3u が日本語環境で Shift_JIS のことがある
```

**手順2は「厳密に」行う。** 置換文字（U+FFFD）で誤魔化すと、
壊れた文字列のまま照合に進んで全曲が未解決になる。

---

## 4. 照合の段階

上から順に試し、**最初に当たったものを採る**。

| 段 | 鍵 | 当たる場面 |
|---|---|---|
| 1 | `#NUTPLAYER:id` が解決でき、**正規化タイトルも一致** | 本アプリが書いた M3U。通常はここで終わる |
| 2 | `#NUTPLAYER:album_id` + 正規化タイトル | サーバ再取り込みで `id` が振り直された場合 |
| 3 | URI の完全一致（`rel_path` 索引） | `rel_path` 公開後、他アプリが書いた M3U |
| 4 | 親フォルダ名 + ファイル名の正規化一致 | 外部の M3U（FiiO 等） |
| 5 | 正規化タイトルがライブラリ全体で**一意**なら採用 | 曲がコンピに移った場合などの最後の手段 |
| — | 外れたら**未解決として報告** | |

### 段1でタイトルも照合するのが要点

**`id` だけを信じると、振り直された後に「別の曲が入っている」という最悪の壊れ方**をする。
黙って中身がすり替わるより、段2へ落ちて正しく引き直すほうがよい。

### 段5に「一意なら」という条件を付ける理由

別プロジェクト（FiiO のプレイリスト移行）で、
**単体シングルだった曲が後日コンピに集約され、アルバム名が変わって照合できなくなる**
という事象を実際に踏んだ。曲名が一意ならそれは同じ曲と見てよい。

**一意でなければ採らない。** 同名異曲を取り違えるくらいなら未解決にする。

### どの段で当たったかを型で持つ

```kotlin
sealed interface MatchSource {
    data object TrackId : MatchSource
    data object AlbumIdAndTitle : MatchSource
    data object ExactPath : MatchSource
    data object FolderAndFileName : MatchSource
    data object UniqueTitle : MatchSource
}
```

段を増やすとき `when` が漏れを指摘する。報告にも出せる。

---

## 5. 照合用の正規化

検索用の `TextNormalizer`（[05-data-model.md](05-data-model.md) §6）を土台にし、
**照合のときだけ追加の規則を掛ける**。

### 5.1 土台（`TextNormalizer` が既に持っている）

```
1. Unicode NFC
2. 全角英数 → 半角
3. 全角スペース → 半角
4. 全角ハイフン → U+002D
5. チルダの統一
6. 小文字化
```

### 5.2 照合のときだけ追加する

```
- 全角記号 → 半角           ！？（）［］：； など   ※ TextNormalizer は英数字しか変換しない
- 三点リーダの統一          … → ...                ※ NFKC は … を変換しない
- 各種チルダの統一          ～ 〜 ⁓ ∼ → ~          ※ NFKC 非対応の U+301C を含む
- トラック番号の接頭辞除去   ^\s*\d{1,3}\s*[-_.\s]\s*   「07 曲名」「002-曲名」「014_曲名」
- 拡張子の除去              .flac / .mp3 / .m4a …
```

**全角記号がここに入るのが要点。** `TextNormalizer` が半角化するのは
全角の**英数字だけ**で、`！` `？` `（）` は対象外になっている。
FiiO の移行で実際に取りこぼしたのはまさにこの記号だった。

`TextNormalizer` 自体は変えない。あちらは**サーバと同一規則**でなければならず、
片方だけ変えると検索が一致しなくなる。小文字化は `TextNormalizer` が担う。

チルダはここで `~` に寄せると `TextNormalizer` が `～` に統一するので、
2段構えでも結果は1つに定まる。

**この5行には実運用の根拠がある。**
別プロジェクトで、全角「！」と半角「!」、`…` と `...` の違いにより
**既存曲を「無い」と誤判定し、NAS から不要な重複ファイルを8曲ぶんコピーした。**
同じライブラリでも、アルバムによって接頭辞の有無や全半角がばらついている。

### 5.3 NFKC は使わない

`μ's` の `μ`、`☆`、`≡`、`♰` が別文字に潰れる。
実データにこれらが含まれる（→ [ADR-0004](adr/0004-avoid-nfkc-normalization.md)）。

**`μ's` が壊れないことを、照合のテストで明示的に固定する。**

### 5.4 照合キーの単位

段4は**親フォルダ名 + ファイル名**で照合する。ファイル名だけでは弱すぎる
（`Interlude.flac` のような曲名は複数アルバムに存在する）。

```
ラブライブ/μ's/μ's Best Album… [Disc 2]/恋のシグナルRin rin rin!.flac
                                ↑ 親フォルダ           ↑ ファイル名
```

---

## 6. インポート結果の報告

```kotlin
data class ImportReport(
    val playlistName: String,
    val resolved: List<ResolvedEntry>,      // どの段で当たったかを含む
    val unresolved: List<UnresolvedEntry>,  // 元の行の情報を残す
)
```

インポート後に**必ずダイアログを出す**。

```
「お気に入り」を取り込みました

  31 行中 28 曲を追加しました
  3 曲が見つかりませんでした

    ・ 両成敗でいいじゃない
    ・ 勤めるリアル
    ・ 心歌舞く
```

**未解決を黙って捨てない。**
同じく FiiO の移行で、**照合の取りこぼしに気づかず「欠落」と誤判定した**ことがある。
見えていれば人間が判断できる。

### 同名プレイリストは上書きしない

名前が衝突したら `(2)` を付けて別に作る。
上書きは取り返しがつかず、ユーザーが期待する挙動でもない。

---

## 7. フォルダツリー

`rel_path` が届いた後、**フォルダ表示を NAS の実ツリーにする**
（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)）。

### 7.1 実測した構造（2,035 曲）

```
深さ1  173件   Pile/チェックメイト.flac
深さ2 1643件   capsule/FLASH BEST/レトロメモリー.flac
深さ3  213件   けいおん/放課後ティータイム/「けいおん!」放課後ティータイム Disc 1/カレーのちライス.flac
深さ4    6件   ラブライブ/Aqours/AZALEA/トリコリコPLEASE!!/ときめき分類学.flac

深さが混在するシリーズ: 4 / 45（AKB48・THE IDOLM@STER・けいおん・ラブライブ）
rel_path のバイト長: 平均 69 / 中央 59 / 最大 269 → 全2,035曲で 137 KB
```

**同じ階層にフォルダと曲が混在する**（深さ1 に 173 曲）。
一覧では**フォルダを先、曲を後**に並べる。

### 7.2 端末側で組み立てる

サーバに階層用のエンドポイントは足さない。
クライアントは全曲を同期しているので、`rel_path` の列を1度読んで木にすれば済む。

```kotlin
sealed interface FolderNode {
    val name: String
    data class Directory(override val name: String, val path: String, val trackCount: Int) : FolderNode
    data class Song(override val name: String, val trackId: TrackId) : FolderNode
}

/** 純粋関数。端末なしでテストできる。 */
object FolderTree {
    fun childrenOf(path: String, tracks: List<Track>): List<FolderNode>
}
```

**137 KB を毎回走査しても問題にならない**が、
画面を潜るたびに全件を舐めるのは無駄なので、Repository 側で1度組んで保持する。

### 7.2b 画面遷移ではなくタブ内で潜る（設計変更）

当初は `Destination.FolderBrowser(path)` として**独立した画面**にする計画だったが、
**ライブラリのタブ内で潜る**形に変えた。

| | 別画面 | タブ内（採用） |
|---|---|---|
| タブバー | 消える | **見えたまま。アルバムへ移って戻れる** |
| 戻るキー | 遷移スタックが処理 | `BackHandler` で1段上がる |
| route の引数 | パスの符号化が要る | **不要** |

フォルダを辿る操作は「ライブラリの中を見て回る」ことなので、
タブから出てしまうと文脈が切れる。戻るキーは `BackHandler` で捕まえ、
**アプリを抜けるより「上のフォルダへ」**を優先する。

現在位置は `LibraryViewModel` が持つ。Composable に閉じると、
アルバムタブを見て戻るたびに最上位へ落ちる。

**副作用として、ADR-0010 の検証にはならなくなった。**
「スラッシュを含む引数で `RouteArgumentCodec` が効く」という見込みは
route を使わない形にしたため確かめられていない。判断としては
`PlaylistId` の符号化で例外を作らなかったことが残る。

### 7.3 パスは必ず符号化する

フォルダのパスは `ラブライブ/Aqours/AZALEA` のように**スラッシュを含む**。
生値を route に埋めるとセグメントが割れる。

`RouteArgumentCodec` を通す（→ [ADR-0010](adr/0010-encode-route-arguments.md)）。
「例外を作らない」と決めてあるので、追加の判断は要らない。

### 7.3b 解決できない曲も書き出す

`track` が null の行も M3U に出す。**落とすと退避したファイルから曲が黙って減る。**

```
#EXTINF:-1,消えた曲
#NUTPLAYER:id=1
nutplayer:unresolved/1
```

URI に実在しないスキームを使うのは、相対パスを書くと
**他アプリが存在しないファイルを探して警告を出す**ため。
`id` を残しておけば、ライブラリが復旧した後に読み直すと段1で戻ってくる。

### 7.4 サーバ対応前の見え方

`rel_path` が `null` の間は**フォルダタブを出さない**。
中途半端に空のツリーを見せるより、機能ごと現れないほうが分かりやすい。

**`rel_path` が実際にどの形で返るかは、実 API で確認してから組み立てを決める。**
先頭に `/` が付くか、`<配信ルート>/Music` からの絶対パスかで扱いが変わる。

---

## 8. 関連

- [ADR-0015: プレイリストを端末ローカルに持つ](adr/0015-keep-playlists-on-device.md)
- [ADR-0016: ユーザーデータをキャッシュとは別の DB に分ける](adr/0016-separate-user-data-database.md)
- [ADR-0017: M3U に独自コメント行を足し、照合を多段にする](adr/0017-m3u-dialect-and-matching.md)
- [ADR-0018: フォルダ表示を NAS の実ツリーにする](adr/0018-browse-real-folder-tree.md)
- [03. 詳細設計 §3, §4, §6](03-detailed-design.md)
- [05. データモデル §6, §8](05-data-model.md)

---

## 8. Windows 版の保持

Android は Room（§1.1）だが、**Windows は JSON**
（→ [ADR-0055](adr/0055-keep-desktop-playlists-in-json.md)）。

```
%LOCALAPPDATA%\NutPlayer\playlists.json          プレイリスト本体
%LOCALAPPDATA%\NutPlayer\playlists.json.broken   読めなかったものの退避
```

**§1.1 の「2つの DB」はそのまま移せない。** Windows にはキャッシュ DB が無く
（ライブラリは起動ごとに同期してメモリに持つ）、分ける相手が居ないため。
移したのは性質のほう。

| Room の性質 | Windows での実現 |
|---|---|
| キャッシュを捨てても残る | 別ファイルに置く |
| スキーマ変更で消えない | `version` を持ち、**読めない版は捨てず退避** |
| 書き込みが中断しても壊れない | tmp + move（原子的） |
| 順序が 0..n-1 で隙間なし | 読み書きのたびに振り直す（§1.2 と同じ） |

**保存するのは曲の id と曲名の控えだけ**（§1.3 と同じ）。
`Track` の実体はライブラリ側から作るので、同期し直すと解決し直る。

### 8.1 Android との共有

**書式は元から共有できる形になっている。** §2 の方言が曲を
**サーバ側の識別子**で指しており、端末固有のパスが1つも入っていないため。

```
#NUTPLAYER:id=653,album_id=1375a0518aa449f3     ← 両方の版で同じ値
```

同じ NutStream から同じライブラリを同期している限り、
**片方が書いた M3U をもう片方がそのまま解決できる。**
照合（§4）もユースケースも `shared` のものを両方が使う。

運び方は**手**（USB・共有フォルダ）。サーバ同期は保留
（→ [ADR-0055](adr/0055-keep-desktop-playlists-in-json.md) 決定5）。

### 8.2 往復の確認

```bash
./gradlew :desktopApp:probePlaylist
```

作る → 書き出す → 読み直す、を通しで確かめる。**音は鳴らない。**

見るのは**どの段で当たったか**。自分が書いた M3U なら全曲が段1
（`#NUTPLAYER:id`）で解決するはずで、そこに段2以降が混ざるなら
書式か照合のどちらかが壊れている。

実測（2026-08-13、1,967 曲のライブラリ）:

```
作成      15 曲 / 解決できない 0 曲
書き出し  47 行 / 3,670 バイト
取り込み  解決 15 曲 / 未解決 0 曲   TrackId: 15 曲
```

**Android 版が書いた M3U での確認は未実施**（宿題）。
