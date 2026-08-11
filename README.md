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

## ビルド

```bash
cd android
./gradlew :app:assembleDebug
```

リリースビルドには署名設定が必要です。`android/keystore.properties.example` を
`keystore.properties` にコピーして値を埋めてください（**このファイルはコミットしません**）。

```bash
./gradlew :app:assembleRelease      # → NutPlayer_v<version>.apk
```

テストは JVM 上で完結します（`androidTest` は使っていません）。

```bash
./gradlew :app:testDebugUnitTest
```

## ドキュメント

設計文書は [`docs/`](docs/) にあります。読む順序は [docs/README.md](docs/README.md) を参照してください。

設計判断の経緯は [`docs/adr/`](docs/adr/) に ADR として残しています。
**却下した案とその理由も併記**しているので、「なぜこうしなかったか」を辿れます。

## 補足

`tools/` は NAS 上のライブラリを整備するための Python スクリプト群です
（タグの監査・重複解消・同期差分の確認など）。アプリのビルドには不要です。
