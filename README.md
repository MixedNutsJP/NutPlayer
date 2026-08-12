# NutPlayer

自宅 LAN の音楽ライブラリを Android から再生する、自作の音楽プレイヤーです。

サーバ側の **NutStream** が NAS 上のライブラリ（1,943 曲 / 82 GB）を配信し、
本アプリがそのクライアントになります。**会員制で、未認証では何も見えません。**

## 主な機能

| | |
|---|---|
| **ライブラリ** | アーティスト / アルバム / フォルダ（NAS の実階層）/ プレイリストの4タブ。**スワイプでタブ移動** |
| **再生** | バックグラウンド再生・通知コントロール・Bluetooth 操作・シーク・ギャップレス |
| **再生モード** | 順再生 / 全曲リピート / 1曲リピート / シャッフル / シャッフル+リピート を1ボタンで巡回 |
| **イコライザ / エフェクト** | 4バンド EQ・Filter・効果量・VEFX 5種を自前 DSP で実装 |
| **プレイリスト** | 作成・並べ替え・M3U の入出力（端末ローカル保持） |
| **ストリーム音質** | 接続種別で自動的に出し分け。既定は **Wi-Fi = 原音 / モバイル = mp3 320kbps** |
| **引き継ぎログイン** | 招待リンク（`nutplayer://login?code=…`）からパスワード入力なしで参加 |
| **アプリ更新** | 設定画面からサーバの最新版を確認・ダウンロード・インストール |
| **キャッシュ** | ライブラリと音声を端末に保持。上限は設定画面から変更可能 |

折りたたみ端末に対応しています（Galaxy Z Fold6 / Flip6 のカバー画面を含む）。

## 構成

```
NutPlayer (Android)  ──HTTPS──>  NutStream (API)  ──>  NAS の音楽ライブラリ
```

- **クライアント（本リポジトリ）**: Kotlin + Jetpack Compose + Media3、Clean Architecture
- **サーバ（別リポジトリ・別担当）**: 契約は [docs/04-api-design.md](docs/04-api-design.md) のみ

| | |
|---|---|
| 言語 / ビルド | Kotlin 2.0.21 / AGP 8.10.1 |
| 対応 OS | Android 8.0 (API 26) 以上 |
| 主要ライブラリ | Media3 1.4.1 / Hilt / Room / Retrofit + OkHttp / DataStore / Coil |

### Windows 版（着手済み・未完成）

Kotlin Multiplatform + Compose Multiplatform で **同じリポジトリに同居**させます。
domain 層と DSP は Android 版と共有し、音声出力だけを差し替える方針です
（→ [ADR-0033](docs/adr/0033-build-windows-with-kmp.md)）。

```
shared/       共有する domain・DSP・M3U・通信層・フェイク（Android 非依存）
androidApp/   Android アプリ（data・playback・ui・di）
desktopApp/   Windows アプリ。ライブラリはフェイク、**再生は実動**
native/       nutaudio（miniaudio 同梱）。WASAPI 共有 / 排他
```

domain・DSP・M3U・通信層の共有と、音声出力までできています
（→ [ADR-0037](docs/adr/0037-draw-the-shared-module-boundary.md) /
[ADR-0038](docs/adr/0038-share-the-network-layer.md) /
[ADR-0034](docs/adr/0034-implement-audio-output-with-miniaudio.md)）。

**Android では 16bit に落ちていたハイレゾが、Windows では 96kHz/24bit のまま出ます。**
イコライザは Android 版と同じ DSP がそのまま動きます。

一覧から曲を選んで再生・一時停止・シーク・曲送りができます
（→ [ADR-0040](docs/adr/0040-drive-desktop-playback-through-the-shared-controller.md)）。

```bash
powershell native/build.ps1              # nutaudio.dll（音声に必要）
./gradlew :desktopApp:run -Pmusic=<音源のルート>
```

JDK 22 以上が要ります（FFM を使うため）。手元に無ければ Gradle が調達します。

## ビルド

リポジトリ直下で実行します。

```bash
./gradlew :androidApp:assembleDebug
```

リリースビルドには署名設定が必要です。`keystore.properties.example` を
`keystore.properties` にコピーして値を埋めてください（**このファイルはコミットしません**）。

```bash
./gradlew :androidApp:assembleRelease      # → NutPlayer_v<version>.apk
```

テストは JVM 上で完結します（`androidTest` は使っていません）。

```bash
./gradlew :shared:jvmTest                  # domain / DSP / M3U
./gradlew :androidApp:testDebugUnitTest    # data / playback / ui
```

## ドキュメント

設計文書は [`docs/`](docs/) にあります。読む順序は [docs/README.md](docs/README.md) を参照してください。

設計判断の経緯は [`docs/adr/`](docs/adr/) に ADR として残しています。
**却下した案とその理由も併記**しているので、「なぜこうしなかったか」を辿れます。

## 補足

`tools/` は NAS 上のライブラリを整備するための Python スクリプト群です
（タグの監査・重複解消・同期差分の確認など）。アプリのビルドには不要です。
