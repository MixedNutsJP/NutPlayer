# 01. 概要設計

| 項目 | 内容 |
|---|---|
| プロダクト名 | NutPlayer |
| 版 | 0.1（v1 設計） |
| 最終更新 | 2026-08-11 |
| 対象読者 | クライアント実装者、サーバ実装者 |

---

## 1. 目的

自宅 LAN 上に蓄積した音楽ライブラリ（1,943 曲 / 82 GB）を、外出先を含めて
Android スマートフォンから快適に再生する。市販のサブスクリプションでは配信されない
音源（同人・特典 CD・自作曲）を含むため、自前のライブラリをそのまま再生できることを重視する。

### 解決したい課題

1. 手持ちの音源をスマホで聴くには、都度ファイルを端末へコピーする必要があった
2. 既存のファイル共有システム（NutBox）はブラウザ再生を前提としており、
   ネイティブアプリからの利用を明示的に遮断する設計になっている
3. 汎用の音楽サーバ（Navidrome 等）はタグ駆動のため、本ライブラリの実データでは
   誤った分類が生じる（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）

---

## 2. スコープ

### v1 に含む（再生の縦切り）

- サーバ接続設定（URL）
- **ログイン / ログアウト（会員制）**。未認証では何も見えない
- アーティスト一覧 / アルバム一覧 / アルバム詳細
- 再生（バックグラウンド再生、通知コントロール、Bluetooth 操作、シーク）
- ライブラリのローカルキャッシュ（起動毎の全件取得を避ける）

### v2 で追加（2026-08-01）

| 機能 | 内容 |
|---|---|
| **シリーズ（フォルダ）表示** | 第1階層フォルダ 45 件の一覧とシリーズ詳細（→ [ADR-0011](adr/0011-browse-folders-by-series.md)。**v3 で実ツリーに置き換え**） |
| **アーティスト詳細** | 一覧のタップでそのアーティストのアルバムへ |
| **イコライザ / エフェクト** | 4バンド EQ・Filter・効果量・VEFX 5種を自前 DSP で実装（→ [ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md) / [ADR-0013](adr/0013-model-effects-after-iidx-vefx.md) / [ADR-0014](adr/0014-scale-parameters-instead-of-output-volume.md)、[07. オーディオ DSP](07-audio-dsp.md)） |

v1 では EQ / FX の**差し込み口だけ**を確保していた
（→ [ADR-0009](adr/0009-reserve-audio-effect-seam.md)）。
その見込みのうち何が当たり何が外れたかは ADR-0012 に記録している。

### v3 で追加（2026-08-01）

| 機能 | 内容 |
|---|---|
| **プレイリスト** | 作成・改名・削除・曲の追加/削除・並べ替え・再生。**端末ローカルに保持**（→ [ADR-0015](adr/0015-keep-playlists-on-device.md)） |
| **M3U インポート / エクスポート** | バックアップと端末移行が主用途。照合は5段（→ [ADR-0017](adr/0017-m3u-dialect-and-matching.md)、[08](08-playlist-and-m3u.md)） |
| **フォルダ表示の実ツリー化** | series 軸を NAS の実階層に置き換える。`rel_path` が前提（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)） |

プレイリストはサーバに複製を持たないため、**エクスポートが唯一の退避手段**になる。

### v4 で追加（2026-08-02）

| 機能 | 内容 |
|---|---|
| **シャッフル再生 / リピート再生** | 順再生・全曲リピート・1曲リピート・シャッフル・シャッフル+全曲リピートを**1ボタンの巡回**で切り替える。設定は端末に保存する（→ [ADR-0019](adr/0019-single-playback-mode-enum.md)） |
| **シャッフル再生の開始** | アルバム / プレイリスト / フォルダから、無作為な曲を起点に再生を始める |

サーバの契約（[04. API 設計](04-api-design.md)）と Room のスキーマは**どちらも変わらない**。
クライアント内で完結する。

なお v4 の当初要望には「アルバムアーティストタブの追加」も含まれていたが、
**既存の「アーティスト」タブが `GROUP BY album_artist` で既にその内容だった**
（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）ため、確認のうえ取り下げた。

### v5 で追加（2026-08-02）

| 機能 | 内容 |
|---|---|
| **カバー画面の UI 最適化** | Galaxy Z Flip6 のカバー画面（352 × 339dp）で、切り欠きに隠れていた操作を届かせる。プレイヤー画面は低い画面で横並びにする（→ [ADR-0020](adr/0020-adapt-to-short-screens.md)） |

高さ 339dp はメイン画面（880dp）の 39%。**幅ではなく高さが足りない**のが Flip6 カバーの特徴で、
既存の幅方向の対策（`ScrollableTabRow`、再生モード1ボタン化）とは別の対処が要る。

インセット対応（`safeDrawing`）は**全端末に効く修正**で、Flip6 専用ではない。

### v6 で追加（2026-08-02）

| 機能 | 内容 |
|---|---|
| **招待リンクからの引き継ぎログイン** | ブラウザで登録を終えた人が、username / password を再入力せずにアプリへ入れる。`nutplayer://login?code=…` を受けて `POST /auth/exchange` で通常のセッションに交換する（→ [ADR-0021](adr/0021-hand-off-login-from-browser.md)） |

**アプリに登録画面は作らない。** 登録はブラウザで完結し、
アプリが受け持つのはワンタイムコードの交換1回だけ。
交換後は通常のログインと区別のつかない状態になり、リフレッシュもログアウトも既存経路が効く。

### v7 で追加（2026-08-09）

| 機能 | 内容 |
|---|---|
| **接続種別によるストリーム音質の出し分け** | サーバが用意した事前生成 mp3 を `?quality=` で受け取る。非従量（Wi-Fi 等）は原音、従量（モバイル等）は設定した音質。判定は `NET_CAPABILITY_NOT_METERED`（→ [ADR-0025](adr/0025-choose-stream-quality-by-network.md)） |

原音のままだとモバイルで1時間に数百MB〜1GB を使う。既定は
**Wi-Fi = 原音 / モバイル = mp3 320kbps** で、どちらも設定画面から変えられる。
**手動の切り替えは置かない。** 切り替え忘れがそのまま通信量になるため、
接続種別は端末に判定させる。

### v8 で追加（2026-12-10 Windows / 2026-12-11 Android）

| 機能 | 内容 |
|---|---|
| **オフライン再生** | 手元のフォルダを指し、**サーバ無しで鳴らす**。起動時に「オンライン」「オフライン」を選び、設定からも変えられる（→ [ADR-0070](adr/0070-play-a-local-library-without-the-server.md)） |

**オンラインとオフラインは排他。** 同時に見ることはできない。
同じ構成の音源が両方にあっても、**入れ物が別**なので重複しない（ADR-0070 決定2）。

一覧・再生・キュー・プレイリスト・DSP は**どちらでも同じものを通る**。
違うのは「`Track` をどこから作るか」と「音をどこから取るか」の2点だけで、
前者は `LibraryRepository`、後者は `AudioSourceFactory` が受け持つ。

タグは**自前で読む**（FLAC / MP3 / WAV）。鳴らせない形式も一覧には出し、
押したときに「非対応フォーマットです」と出す（ADR-0070 決定10）。
**Android では AAC も鳴る**（Media3）ので、非対応の判定は platform ごと
（→ [ADR-0076](adr/0076-play-a-local-library-on-android.md) 決定8）。

#### Android も対応した（2026-12-11・→ [ADR-0076](adr/0076-play-a-local-library-on-android.md)）

**音源の読み方だけが違う。** Android はスコープドストレージのため
`java.nio.file` で歩けない（コンパイルは通るが読めない）。
**SAF でフォルダを選んでもらい**、`DocumentsContract` で歩く（決定1・3）。
**権限ダイアログは出さない** — 選んだフォルダ以外は読めない。

| | Windows | Android |
|---|---|---|
| 歩き方 | `Files.walkFileTree` | `DocumentsContract`（1ディレクトリ1クエリ） |
| 音源を開く | `Files.newInputStream` | `contentResolver.openInputStream` |
| 再生 | miniaudio | Media3（`content://` を `ContentDataSource` で開く） |
| 索引 | `%LOCALAPPDATA%` の JSON | `filesDir` の JSON |

**タグ読みと `Track` の組み立ては共有。** `TagReader` が受けるのを
パスから「音源1件」の抽象（`AudioFileRef`）へ変えて、
`shared/tag/` の3つは中身を変えずに両方で動く（決定2）。

**ID も共有の規則。** 選んだ根からの相対パスの md5 なので、
同じ音源を両方に入れれば**同じ ID になり M3U が相互に読める**（決定4）。

実測（Flip6 / 内部ストレージ / 13 曲）: **初回 717 ms / 2回目 64 ms**。
**1,900 曲での初回は未測定。**

### Windows 版（2026-08-11 着手・未完成）

Android 版とは別のアプリだが、**同じリポジトリで、同じ domain と DSP を共有する**。

| 項目 | 内容 |
|---|---|
| **技術スタック** | Kotlin Multiplatform + Compose Multiplatform（→ [ADR-0033](adr/0033-build-windows-with-kmp.md)） |
| **音声出力** | miniaudio を FFM 経由で呼ぶ。Media3 は Android 専用のため（→ [ADR-0034](adr/0034-implement-audio-output-with-miniaudio.md)） |
| **ビットパーフェクト** | 共有 / 排他の両モードに対応。BP 中は EQ を強制 OFF（→ [ADR-0035](adr/0035-output-modes-and-bit-perfect.md)） |

**存在理由はハイレゾをそのまま出せること。** Android では音源が
16bit に落ちてから DSP へ届くことを実測している（[07 §2](07-audio-dsp.md)）。
ハイレゾは 330 曲（16%）あり、Windows では WASAPI でこれを避けられる。

以前から要望はあったが着手していなかっただけで、**保留の理由は技術的な障害ではない。**

#### 進捗（2026-08-12）

| | 状態 |
|---|---|
| リポジトリ構成（Gradle ルートを直下へ） | **完了**（→ [ADR-0036](adr/0036-keep-one-repository.md)） |
| `shared` の切り出し（domain・DSP・M3U・フェイク） | **完了**（→ [ADR-0037](adr/0037-draw-the-shared-module-boundary.md)） |
| 通信層の共有 | **完了**（→ [ADR-0038](adr/0038-share-the-network-layer.md)） |
| `desktopApp` の骨組み（フェイクで一覧表示） | **完了**（→ [ADR-0039](adr/0039-build-the-desktop-shell-before-sharing-data.md)） |
| **音声出力（miniaudio + FFM）** | **完了**（→ [ADR-0034](adr/0034-implement-audio-output-with-miniaudio.md)）。96kHz/24bit を落とさずに出せることを実測 |
| **出力モード（共有 / 共有 BP / 排他 BP）** | **完了**（→ [ADR-0050](adr/0050-write-the-exclusive-wasapi-output-ourselves.md) / [ADR-0052](adr/0052-make-shared-mode-bit-perfect-with-raw.md)）。排他は WASAPI を自前で書き、**44.1k/48k/96k とも BP 成立**。共有 BP は `RAW` で APO を外し、**他の音と同居できる**（Windows のリサンプルは許容） |
| **実サーバとの疎通**（認証・同期） | **完了**（→ [ADR-0041](adr/0041-connect-desktop-to-the-real-server.md)）。1967 件を取得 |
| **ライブラリを UI に出す（実データ）** | **完了**（→ [ADR-0042](adr/0042-show-the-real-library-and-stream-from-the-server.md)）。1967 曲 / 207 アルバム |
| **ログイン画面** | **完了**（接続先の入力も兼ねる） |
| **サーバからの再生** | **完了**（→ [ADR-0043](adr/0043-feed-the-decoder-with-http-range.md)）。HTTP Range で食わせ、**鳴り出すまで 328ms** / アンダーラン 0 |
| **次の曲の先読み** | **完了**（→ [ADR-0044](adr/0044-prefetch-the-next-track-and-keep-the-tail.md)）。曲送り **20ms** |
| **音声キャッシュの上限** | **完了**（→ [ADR-0045](adr/0045-bound-the-audio-cache-and-switch-the-title-when-the-sound-does.md)）。既定 8GB |
| **設定の画面** | **完了**（→ [ADR-0046](adr/0046-edit-the-cache-limit-from-a-desktop-settings-pane.md)）。キャッシュ上限と接続先とログアウトは設定の面（→ [ADR-0056](adr/0056-sign-out-and-switch-servers-from-the-desktop-settings-pane.md)）、出力デバイスと方式は再生バー（→ [ADR-0049](adr/0049-choose-the-output-device-and-tell-the-truth-about-bit-perfect.md)）、効果は EQ/VFX の面（→ [ADR-0051](adr/0051-edit-effects-from-a-desktop-pane.md)） |
| **アーティスト軸・フォルダ軸** | **完了**（→ [ADR-0047](adr/0047-browse-by-artist-and-folder-on-the-desktop.md)）。`rel_path` は 1,967 件すべて揃っている |
| **音量調整** | **完了**（→ [ADR-0048](adr/0048-adjust-volume-after-the-ring-buffer.md)）。**BP では原音そのまま**（[ADR-0035](adr/0035-output-modes-and-bit-perfect.md) 決定2） |
| **出力先と方式の選択** | **完了**（→ [ADR-0049](adr/0049-choose-the-output-device-and-tell-the-truth-about-bit-perfect.md)）。ここで**排他 BP が成立していないことが判明**し、[ADR-0050](adr/0050-write-the-exclusive-wasapi-output-ourselves.md) で直した |
| `data/local`（Room）・`data/preference` の共有 | 未着手 |
| **再生の UI への接続**（キュー・シーク・一時停止・曲送り） | **完了**（→ [ADR-0040](adr/0040-drive-desktop-playback-through-the-shared-controller.md)） |
| **効果（EQ / VEFX）の設定** | **完了**（→ [ADR-0051](adr/0051-edit-effects-from-a-desktop-pane.md)）。**鳴らしたまま反映**。BP 中は掛からない |
| **プレイリスト** | **完了**（→ [ADR-0055](adr/0055-keep-desktop-playlists-in-json.md)）。保持は JSON（Room 相当の性質を持たせた）。**M3U の往復を実測**。照合もユースケースも `shared` のまま使うので Android 版と同じ |
| **配布（インストーラ）** | **完了**（→ [ADR-0053](adr/0053-ship-windows-as-an-inno-setup-installer.md)）。JRE 同梱の Inno Setup 製 exe。50.3 MB / 展開後 128 MB。手順は [09 §6](09-release.md#6-windows-版の配布) |
| **オンライン更新** | **完了**（→ [ADR-0054](adr/0054-update-windows-from-the-server.md)）。インストーラを別プロセスとして起こし、自分は退く。**2026-08-13 に実際の更新が通った** |
| **ログアウトと接続先の変更** | **完了**（→ [ADR-0056](adr/0056-sign-out-and-switch-servers-from-the-desktop-settings-pane.md)）。接続先は「保存」で切り替わり、そのときだけログアウトして落とした音源も捨てる |
| **キューの面とジャケット** | **完了**（→ [ADR-0062](adr/0062-show-the-playback-queue-below-the-library.md)）。一覧の下に敷き、行を押すとその曲へ飛ぶ。**ジャケットはここが Windows 版で初めて**（Coil は入れず OkHttp + skiko） |
| ガイド画面 | 未着手 |
| ギャップレス再生 | **同じ形式どうしは繋がる**（→ [ADR-0044](adr/0044-prefetch-the-next-track-and-keep-the-tail.md)）。レートが変わる継ぎ目は開き直すので間が空く |

### v1〜v7 に含まない（将来）

| 機能 | 見送り理由 |
|---|---|
| 検索 | 縦切りを最優先。データ層は検索を見越した設計にしておく |
| プレイリストのサーバ同期 | 端末は1台で、持ち運びは M3U で足りる（→ [ADR-0015](adr/0015-keep-playlists-on-device.md)） |
| オフラインダウンロード | Media3 のキャッシュで初回以降の通信は削減できるため、優先度は次点 |
| **動的**トランスコード | 既定は今も FLAC 直配信（→ [ADR-0002](adr/0002-serve-flac-without-transcoding.md)）。v7 で足した軽量版は**サーバ側が事前生成した実体ファイル**であり、オンザフライ変換は入れていない |
| アプリ内での会員登録・パスワード再設定 | アカウント管理は NutStream サーバ側の責務。登録はブラウザで行い、アプリは引き継ぎだけを受ける（→ [ADR-0021](adr/0021-hand-off-login-from-browser.md)） |
| iOS 対応 | 現時点で需要なし |

---

## 3. 体制と責任分界

クライアントとサーバはリポジトリを分ける。

```
┌──────────────────────────────┐        ┌──────────────────────────────┐
│ MixedNutsJP/NutPlayer       │  HTTP  │ MixedNuts-Dev/NutStream       │
│   クライアント（本リポジトリ）   │◄──────►│   サーバ（別担当）             │
│   androidApp/  Kotlin         │        │   nutstream API サーバ        │
│   desktopApp/  Kotlin（着手中） │        │                              │
│   shared/      共有 domain/DSP │        │                              │
└──────────────────────────────┘        └──────────────────────────────┘
              └───── 契約: 本リポジトリの docs/04-api-design.md ─────┘
```

- 本リポジトリがクライアント実装。**Android 版と Windows 版が同居する**
  （→ [ADR-0036](adr/0036-keep-one-repository.md)）
- サーバ実装は別担当。**本リポジトリからサーバを操作しない**
- 両者の唯一の取り決めは `docs/04-api-design.md`。
  **契約はクライアント側リポジトリで管理する**（実装より先に確定しているため）

### 公開エンドポイント

**具体の値はこの文書に書かない**（→ [ADR-0074](adr/0074-make-the-repository-publishable.md) 決定4）。
接続先は利用者がそれぞれ持つもので、**アプリに焼き込まない**
（→ [ADR-0022](adr/0022-do-not-bake-in-the-server-url.md)）。

| 項目 | 状態 |
|---|---|
| ドメイン | 利用者が用意する。`AppSettings.SUGGESTED_SERVER_BASE_URL` は**空** |
| TLS 証明書 | Let's Encrypt。**HTTPS が前提** |
| 到達経路 | Cloudflare Tunnel（2026-08-11 以降。§8 を参照） |

**リリースビルドは HTTPS でのみ接続する。**
debug ビルドだけ `localhost` と `10.0.2.2`（エミュレータからホストを指す既定アドレス）へ
cleartext を許可してある。**サーバ直結での疎通確認とローカルのスタブ用。**
自分の LAN のサーバを足すときは
[`network_security_config.xml`](../androidApp/src/debug/res/xml/network_security_config.xml) に書く。

---

## 4. 全体構成

**実アドレスとドメインは書かない**（[ADR-0074](adr/0074-make-the-repository-publishable.md) 決定4）。
`<...>` は各自の環境で埋まる値。

```
   [NAS（SMB 共有）]                      ← 正本。タグ整備済み
     <ライブラリのルート>
              │ 同期済み（1,943ファイル完全一致）
              ▼
   [Linux Server]
     <配信ルート>/Music  ────────────┬─── nutbox_backend    アップロード/管理UI
                                      │
                                      └─── nutplayer-api
                                             ├ scanner (mutagen) → PostgreSQL
                                             ├ /api/v1/*            ライブラリ・認証
                                             └ /api/v1/stream/{id}  → nginx X-Accel-Redirect
                                      ▲
                              nginx-proxy (HTTPS / Let's Encrypt)
                                      ▲
                              Cloudflare Tunnel
                                      ▲
                              <公開ドメイン>
                                      ▲
   [Android / Windows]  NutPlayer ── Bearer token ──┘
```

VPN は必須ではない。サーバが公開 HTTPS を持つため、外出先からそのまま利用できる。

**サーバは必須でもない。** 手元の音源だけで鳴らせる
（→ [ADR-0070](adr/0070-play-a-local-library-without-the-server.md)）。
上の図はオンラインの出所を選んだときの経路。

---

## 5. ライブラリの実測特性

設計判断の根拠となる数値。すべて実測値。

```
総数       1,943 ファイル / 82 GB
形式       FLAC 約1,670 / MP3 約270
平均       47.9 MB/曲、平均ビットレート 約1.4 Mbps（約 640MB/時）
ハイレゾ   330 曲 (16%)   96/24: 230、48/24: 67、44.1/24: 32、88.2/24: 1
集約       series 45 / album_artist 71 / album_id 204
ジャケット 埋め込み PICTURE（最大 2MB 程度）。画像ファイルは実質存在しない
```

### 2026-08-12 の再計測

Windows 版から `GET /api/v1/sync` で全件取得した値
（→ [ADR-0042](adr/0042-show-the-real-library-and-stream-from-the-server.md)）。

```
総数       1,967 曲          （+24）
ハイレゾ   332 曲            （+2）
集約       album_artist 73 / album_id 207
```

**何を足したかは分かっていない。** 上の 2026-08-02 の値は当時の実測として残す。
判断の根拠に使うときは日付を確かめること。

集約の数値は **2026-08-01 にサーバ API から全件取得して再計測したもの**。
タグ整備前の NAS 側スキャンでは「階層 44 / album_artist 72 / album 199」だった。

総数は **2026-08-02 に 2,035 から 1,943 へ減った**。`THE IDOLM@STER` の二重置き 92 件を
整理したため（→ [ライブラリの整備記録](library-dedupe-idolmaster.md)）。
**それ以前の文書に出てくる 2,035 という数値は、当時の実測としてそのまま残している。**
差分はタグ整備でアルバム名を補完・統一した結果であり、
`album_id` は内容から導出される（[04 §4](04-api-design.md)）ため、
アルバム名が変われば ID の粒度も変わる。

**`artist` が 210 種に散る**のは、楽曲ごとの実演者が
「星井美希 (長谷川明子), 高槻やよい (仁後真耶子), …」のような連名で入るため。
アーティスト一覧は `album_artist` で構成する（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）。

### series の分布（フォルダ表示の設計根拠）

```
複数の album_artist を含む series は 45 中 7 つだけ
  ラブライブ 10 / ボカロ系 12 / THE IDOLM@STER 3
  AKB48・BEMANI・欅坂46・Various 各2
残り 38 は album_artist と1対1
```

この偏りが「シリーズ詳細を1画面にまとめる」判断の根拠になっていた
（→ [ADR-0011](adr/0011-browse-folders-by-series.md)）。
**v3 で実ツリーに置き換えたため、この数値は判断の根拠ではなくなった**が、
ライブラリの性質を示す値として残す（→ [ADR-0018](adr/0018-browse-real-folder-tree.md)）。

### フォルダ階層の分布（実ツリー表示の設計根拠）

NAS を直接走査して実測（2026-08-01）。

```
深さ1  173件   Pile/チェックメイト.flac
深さ2 1643件   capsule/FLASH BEST/レトロメモリー.flac
深さ3  213件   けいおん/放課後ティータイム/「けいおん!」放課後ティータイム Disc 1/カレーのちライス.flac
深さ4    6件   ラブライブ/Aqours/AZALEA/トリコリコPLEASE!!/ときめき分類学.flac

深さが混在するシリーズ: 4 / 45（AKB48・THE IDOLM@STER・けいおん・ラブライブ）
rel_path のバイト長: 平均 69 / 中央 59 / 最大 269 → 全2,035曲で 137 KB
```

**深さは1〜4に収まり、混在も4シリーズだけ。** ツリー表示に無理がない。
同じ階層にフォルダと曲が混在する（深さ1 の 173 件）ため、一覧はフォルダを先に並べる。

同期ペイロードと Room への増分は 137 KB で、**階層用のエンドポイントは要らない**。

---

## 6. 非機能要件

| 項目 | 目標 | 根拠・備考 |
|---|---|---|
| 音質 | 可逆（FLAC）をそのまま再生 | 劣化を伴う変換は行わない |
| シーク | 任意位置へ即座に移動できる | HTTP Range による。サーバが 206 を返すことが前提 |
| バックグラウンド再生 | アプリを閉じても継続 | MediaSessionService |
| 通信量 | 同一曲の再取得をしない | Media3 `CacheDataSource` |
| 起動時間 | ライブラリ表示までネットワーク往復を待たない | Room キャッシュを先に表示し、差分同期は裏で行う |
| 対応 OS | Android 8.0 (API 26) 以上 / **Windows 10 以上**（着手中） | `AUDCLNT_STREAMOPTIONS_MATCH_FORMAT` が Windows 10 以降のため（→ [ADR-0035](adr/0035-output-modes-and-bit-perfect.md)） |
| 対象端末 | 下表の3画面すべてで操作が届く | 折りたたみ端末2台で実機確認する（→ [ADR-0020](adr/0020-adapt-to-short-screens.md)） |
| 同時利用者 | 1〜数名 | 家庭内利用 |

### 対象端末の画面（実測）

| 端末 / 画面 | dp | 備考 |
|---|---|---|
| Galaxy Z Fold6 (SM-F956Q) カバー | 352 × 864 | 開発の主端末 |
| Galaxy Z Flip6 (SM-F741Q) カバー | **352 × 339** | **右下に切り欠き**（bottom inset 31dp）、角丸 23dp |
| Galaxy Z Flip6 メイン | 360 × 880 | |

**幅は3つともほぼ同じで、Flip6 カバーだけ高さが 39%。**
`dumpsys window displays` / `dumpsys display` で採寸した値。

---

## 7. 用語

| 用語 | 定義 |
|---|---|
| シリーズ (series) | 第1階層フォルダ名。「ラブライブ」「THE IDOLM@STER」等のフランチャイズ軸 |
| アルバムアーティスト (album_artist) | アルバムの帰属。「μ's」「Aqours」等のユニット名。**一覧の集約キー** |
| アーティスト (artist) | 楽曲ごとの実演者。声優連名などを含む |
| ハイレゾ (HR) | サンプリング周波数 48kHz 超 または 量子化ビット数 24bit 以上 |
| 正本 | NAS 側のファイル。サーバはその複製 |

---

## 8. 関連文書

- [02. 基本設計](02-basic-design.md)
- [03. 詳細設計](03-detailed-design.md)
- [04. API 設計](04-api-design.md)
- [05. データモデル](05-data-model.md)
- [06. コーディング規約](06-coding-standards.md)
- [07. オーディオ DSP](07-audio-dsp.md)
- [08. プレイリストと M3U](08-playlist-and-m3u.md)
- [ADR 一覧](adr/)
