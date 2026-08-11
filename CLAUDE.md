# NutPlayer — 作業の前提

自宅 LAN の音楽ライブラリ（1,943 曲 / 82 GB）を Android から再生する自作クライアント。
サーバは **NutStream**（別リポジトリ・別担当）。

## 必ず守る3つのルール

1. **設計文書を残す** — 概要・基本・詳細・API 設計を `docs/` に反映し、判断は ADR に残す
2. **オブジェクト指向に基づいたファイル構成・クラス分けとする**
3. **`Any` や `var` など汎用的な型を原則使わない**

3 の詳細と例外は [docs/06-coding-standards.md](docs/06-coding-standards.md) §1。
`var ... by remember`（Compose のローカル状態）と `@Inject lateinit var`（Hilt）だけが例外。

## 設計文書が仕様の source of truth

[docs/README.md](docs/README.md) が索引。**実装前に該当箇所を読み、実装後に更新する。**

判断を伴う変更は `docs/adr/` に ADR を追加し、[docs/adr/README.md](docs/adr/README.md) へ索引を足す。
却下した案とその理由も書く。**後から「なぜこうしなかったか」を辿れることが目的。**

## ビルドとテスト

```bash
cd android
./gradlew :app:testDebugUnitTest    # JVM ユニットテスト
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease      # keystore.properties が必要
```

- **`androidTest` と Robolectric は使わない。** レイアウトや判定ロジックは
  純粋関数へ切り出し、JVM のテストで検証する
- 規約違反（`Any` / `var` / domain の Android 依存 / インセット未指定の `Scaffold`）は
  [docs/06-coding-standards.md](docs/06-coding-standards.md) §6 の grep で機械的に洗い出せる

## 版と署名

- 版は `android/app/build.gradle.kts` の **`appVersionName` だけ**を書き換える。
  `versionCode` は位取りで導出されるので**手で触らない**
- **`android/keystore.properties` は絶対にコミットしない**（gitignore 済み）。
  **署名パスワードはユーザーが管理しており、こちらは知らない**
- 生成物は `NutPlayer_v<version>[-debug].apk`
- 手順と履歴は [docs/09-release.md](docs/09-release.md)

## サーバとの分界

- 契約は [docs/04-api-design.md](docs/04-api-design.md) **1本のみ**。サーバへ依頼するときはこれを渡す
- **サーバは自分で操作しない。** 調査目的の読み取りは可、**変更は依頼プロンプトを書いて渡す**
- **NAS の空き容量が逼迫しているため、削除作業は極力行わない**（ゴミ箱に入るため）
- 2026-08-11 から NutStream は Cloudflare 経由。**Bot 対策を有効にすると okhttp が弾かれる**ため
  サーバ側で無効に保たれている。理由不明の 403 / 429 / 503（HTML ボディ）を見たら Cloudflare を疑う

## 実機テスト

- Galaxy 2台がワイヤレスデバッグで接続済み（Fold6 = SM-F956Q / Flip6 = SM-F741Q）。
  **`adb -s <serial>` でシリアル指定が必須**。シリアルは再ペアリングで変わるので `adb devices` で都度確認する
- **再生を伴うテストの後は必ず停止する**（`adb -s <serial> shell input keyevent 127`）
- **端末に入っている版を当てにしない。** ユーザーが自分でサーバへ publish して端末を更新するため、
  不具合報告を受けたらまず `dumpsys package` で実際の `versionName` を確認する

## コミット

- **AI の署名や `Co-Authored-By` を入れない**
- Conventional Commits + 日本語の要約（例: `fix(playback): シークバーが再生中に追従しない`）
- 使われている prefix: `feat` / `fix` / `docs` / `build`
