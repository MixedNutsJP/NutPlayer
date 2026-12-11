# NutPlayer

**手元の音楽を、気持ちよく鳴らすためのプレイヤーです。** Windows と Android で動きます。

**サーバは要りません。** 音源の入ったフォルダを選べば、それだけで鳴ります。
自分でサーバ（[NutStream](#サーバを建てて使う任意) — 別リポジトリ）を建てれば、
同じライブラリを外出先から聴くこともできます。

```
音源のフォルダを選ぶ  →  鳴る
```

## できること

| | |
|---|---|
| **ハイレゾをそのまま出す** | Windows は WASAPI を直接叩き、**96kHz / 24bit を落とさずに**出します。排他モードにも対応 |
| **並べ方は4通り** | アーティスト / アルバム / フォルダ（実際の階層）/ プレイリスト |
| **8種のエフェクト** | ECHO・REVERB・COMPRESSOR・REVERB EX・CHORUS・FLANGER・GARGLE・DISTORTION が**同時に掛かります**。深さはつまみごとに決められます |
| **イコライザ** | 4バンド EQ とフィルタ。自前の DSP なので Windows と Android で同じ音になります |
| **再生モード** | 順再生 / 全曲リピート / 1曲リピート / シャッフル / シャッフル+リピート を1ボタンで巡回 |
| **プレイリスト** | 作成・並べ替え・M3U の読み書き |
| **キュー** | 次に鳴るものを一覧で見て、好きな曲から始められます |
| **オフライン再生** | 手元のフォルダを指すだけ。**サーバもログインも要りません** |
| **1曲だけ開く** | 落としてきた音楽ファイルの既定アプリにできます。**ライブラリには入りません** |
| **ギャップレス再生** | 曲間で切れません |

Android ではバックグラウンド再生・通知からの操作・Bluetooth 操作・折りたたみ端末
（Galaxy Z Fold6 / Flip6 のカバー画面）に対応しています。

対応している音声形式は **FLAC / MP3 / WAV** です。

## 入れ方

### Windows

[Releases](../../releases) からインストーラ（`NutPlayer_v<版>_setup.exe`）を落として実行します。

- **Java は要りません。** 実行環境を同梱しています
- ユーザー単位でインストールするので、管理者権限は要りません
- **署名していないので、初回に SmartScreen の警告が出ます。**
  「詳細情報」→「実行」で進めてください

### Android

[Releases](../../releases) から APK を落として入れます（Android 8.0 / API 26 以上）。

## 使い方

初回に**オンラインとオフラインのどちらで使うか**を選びます。あとから設定で変えられます。

### オフライン（手元の音源だけで鳴らす）

音源の入ったフォルダを選ぶと、タグを読んで一覧を作ります。
**1,900 曲ほどで数秒**です（2回目以降は索引が効いて、もっと速くなります）。

フォルダ構成に決まりはありません。タグ（ARTIST / ALBUM / TITLE / TRACKNUMBER）を
読んで並べるので、**フォルダを作り替える必要はありません。**

**Windows と Android の両方で使えます。** Android は端末の
フォルダ選択でフォルダを指すだけで、**権限の許可を求めません**
（選んだフォルダ以外は読めません）。

音源は自分で端末へ入れてください。アプリに転送機能はありません。

### サーバを建てて使う（任意）

自分で **NutStream**（別リポジトリ）を建てると、NAS 上のライブラリを
HTTPS 経由で配信できます。クライアントは設定画面で接続先を入れるだけです。

**接続先はアプリに焼き込んでいません。** 自分のサーバのアドレスを入れてください。

受け取った音源は端末に貯めて2回目から使い回します。
貯めたものは**端末ごとの鍵で暗号化**されるので、ファイルを取り出しても再生できません。

## 開発に参加する

PR を歓迎します。進め方と貢献したコードの扱いは
[CONTRIBUTING.md](CONTRIBUTING.md) にまとめてあります。

### ビルド

リポジトリ直下で実行します。

```bash
# Windows 版
powershell native/build.ps1                  # nutaudio.dll（音声に必要）
./gradlew :desktopApp:run -Pmusic=<音源のフォルダ>

# Android 版
./gradlew :androidApp:assembleDebug
```

**Windows 版は JDK 22 以上が必要です**（音声出力に FFM を使います）。
手元に無ければ Gradle が調達します。

リリースビルドには署名設定が要ります。`keystore.properties.example` を
`keystore.properties` にコピーして値を埋めてください（**このファイルはコミットしません**）。

### テスト

すべて JVM 上で完結します（`androidTest` と Robolectric は使っていません）。

```bash
./gradlew :shared:jvmTest                  # domain / DSP / M3U / タグ / 通信層
./gradlew :androidApp:testDebugUnitTest    # data / playback / ui
./gradlew :desktopApp:test                 # Windows 版の純粋ロジック
```

音を鳴らさずに動きを確かめる `probe*` タスクがあります
（`probePlayback` / `probeLibrary` / `probeDevices` / `probePlaylist` など）。
**画面の検証を合成クリックでやらない**ための仕組みです。

### 構成

```
shared/      domain・DSP・M3U・タグ読み・通信層（Android を一切 import しない）
androidApp/  Android アプリ
desktopApp/  Windows アプリ（Compose Desktop）
native/      nutaudio（miniaudio 同梱）。WASAPI 共有 / 排他
docs/        設計文書。**仕様の source of truth**
tools/       NAS 上のライブラリを整備する Python スクリプト（アプリのビルドには不要）
```

### PR を出す前に

[CONTRIBUTING.md](CONTRIBUTING.md) を読んでください。設計文書とコーディング規約への導線、
**貢献したコードの扱い**（商用ライセンスを設定するために再許諾の権利をいただきます）を
まとめてあります。

### fork して自分で配るとき

アプリ内の更新は GitHub Releases を見ます。配布元は1か所の定数なので、
**そこだけ自分のリポジトリに書き換えてください**（`UpdateSource`）。

## ライセンス

本体は **[PolyForm Noncommercial License 1.0.0](LICENSE)** です。
**ソースは公開していますが、OSI の定義によるオープンソースではありません**
（利用分野で条件が分かれるため）。

| | |
|---|---|
| 個人の利用・学習・研究・趣味 | **無償** |
| 非営利団体・教育機関・公的研究機関の利用 | **無償** |
| 改変・再配布（非商用の範囲で） | **無償** |
| **商用利用** | **個別にライセンスを設定します。** 下記までご相談ください |

商用利用のご相談は **X (Twitter) の DM** へ: <https://x.com/tukasa_27>

利用している第三者成果物とそのライセンスは
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) にあります。
**そちらは各提供元のライセンス（Apache-2.0 など）のままで、本ライセンスは及びません。**
Windows 版のインストーラは Java 実行環境（Eclipse Temurin / GPLv2 + Classpath Exception）を
同梱しており、そのライセンス文はインストール先の `runtime\legal\` 以下に入ります。

**楽曲は各自で用意してください。** このリポジトリにも配布物にも音源は含まれません。
