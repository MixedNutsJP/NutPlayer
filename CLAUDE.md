# NutPlayer — 作業の前提

自宅 LAN の音楽ライブラリ（1,943 曲 / 82 GB）を再生する自作クライアント。
サーバは **NutStream**（別リポジトリ・別担当）。

Android 版が稼働中。**Windows 版を同じリポジトリで作る**（→ [ADR-0033](docs/adr/0033-build-windows-with-kmp.md)）。

```
NutPlayer/
├ shared/        KMP。domain・DSP・M3U・通信層・フェイク。**Android を一切 import しない**
├ androidApp/    Android アプリ（data / playback / ui / di）
├ desktopApp/    Windows アプリ（Compose Desktop 1.7.3）。**実サーバに繋ぎ、実動**
├ native/        nutaudio（miniaudio 0.11.21 同梱）。`native/build.ps1` で DLL を作る
├ docs/          設計文書。仕様の source of truth。**adr/ は公開していない**（ADR-0075）
├ scripts/       配布物を作り、手元で起動する。**公開していない**（ADR-0075 決定1）
├ fixes/ tools/  NAS ライブラリ整備用（アプリのビルドには不要）
└ settings.gradle.kts, gradlew, ...   Gradle ルートはリポジトリ直下
```

**`shared` に `android` / `androidx` を持ち込まない。** 境界は
[ADR-0037](docs/adr/0037-draw-the-shared-module-boundary.md)。

## 必ず守る3つのルール

1. **設計文書を残す** — 概要・基本・詳細・API 設計を `docs/` に反映し、判断は ADR に残す
2. **オブジェクト指向に基づいたファイル構成・クラス分けとする**
3. **`Any` や `var` など汎用的な型を原則使わない**

3 の詳細と例外は [docs/06-coding-standards.md](docs/06-coding-standards.md) §1。
`var ... by remember`（Compose のローカル状態）と `@Inject lateinit var`（Hilt）だけが例外。

## 進め方（2026-08-13 以降）

**この順で進める。実装から始めない。**

```
1. 調査          いまどうなっているか、どこが足りないかを実物で確かめる
2. 調査報告      分かったことをユーザーへ伝える
3. ADR 起こし    判断と却下案を書く
4. ADR 承認依頼  ★ ここで止まる。ユーザーの承認を待つ
5. 設計書追記    docs/ の該当箇所を直す
6. 実装開始      ここで初めてコードを書く
```

**4 は待つ。** 承認を得ずに 5・6 へ進まない。ADR は実装の後づけの説明ではなく、
**実装してよいかを決めるためのもの。**

不具合の調査でも同じ。原因が分かった時点で報告し、直し方に判断が要るなら
ADR を起こして承認を得る。**「明らかだから」で飛ばさない**
（2026-08-13 に、原因の仮説を確かめないまま直して2度外した）。

例外は**打ち間違い・文言・書式のような判断を伴わない直し**だけ。

## 設計文書が仕様の source of truth

[docs/README.md](docs/README.md) が索引。**実装前に該当箇所を読み、実装後に更新する。**

判断を伴う変更は `docs/adr/` に ADR を追加し、[docs/adr/README.md](docs/adr/README.md) へ索引を足す。
却下した案とその理由も書く。**後から「なぜこうしなかったか」を辿れることが目的。**

## ビルドとテスト

**リポジトリ直下で実行する。** `cd android` は 2026-08-11 の構成変更で不要になった
（→ [ADR-0036](docs/adr/0036-keep-one-repository.md)）。

```bash
./gradlew :shared:jvmTest                  # domain / DSP / M3U / remote のテスト
./gradlew :androidApp:testDebugUnitTest    # data / playback / ui のテスト
./gradlew :desktopApp:test                 # Windows 版の純粋ロジック（stream/ など）
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:assembleRelease      # keystore.properties が必要（配るときは上の script）

powershell scripts/build-android.ps1       # APK を作る（検証つき）。-Debug / -SkipTests
powershell scripts/build-windows.ps1       # インストーラを作る（検証つき）。-SkipTests
gh release create v<版> <installer> <apk> SHA256SUMS   # 配布は GitHub Releases
                                           #   タグと資産名は docs/09 の書式に従う（ADR-0075）
                                           #   scripts/publish-to-server.ps1 は使わなくなった

powershell native/build.ps1                # nutaudio.dll（音声を触る前に必要）
powershell scripts/run-desktop.ps1         # Windows 版を開発ツリーから起動する
                                           #   -Music <dir> / -Rebuild / -LogHttp
./gradlew :desktopApp:run -Pmusic=<dir>    # 素で起動する（上の script が呼んでいるもの）
./gradlew :desktopApp:probeAudio -Pfile=<path> [-Pmode=exclusive] [-Peffects=on] [-Pvolume=0.2]
./gradlew :desktopApp:probePlayback -Pmusic=<dir> [-Palbum=<id>]
./gradlew :desktopApp:probeServer -Pserver=https://…   # 資格情報は環境変数で渡す
./gradlew :desktopApp:probeStreaming [-Palbum=<id>] [-Plimit=<MB>] [-Pmode=exclusive|shared-bp]
./gradlew :desktopApp:probeLibrary                     # 絞り込みとフォルダの木（音は鳴らない）
./gradlew :desktopApp:probeDevices                     # 機器の列挙と開閉（音は鳴らない）
./gradlew :desktopApp:probePlaylist                    # M3U の往復（音は鳴らない）
./gradlew :desktopApp:probeIcons                       # 再生モードの絵柄を PNG に焼く
```

- **`desktopApp` は JDK 22 以上**（FFM が要る）。手元に無ければ Gradle が落としてくる
- `nutaudio.dll` は生成物。**コミットしない**。miniaudio.h は版を固定して同梱してある
- **音を鳴らす検証をしたら、鳴りっぱなしにしない**
- **画面の検証を合成クリック（座標指定のマウス操作）でやらない。**
  ユーザーのマウスと取り合い、座標がずれると黙って別のものを押す。
  `probePlayback` のように**画面と同じ経路をコードから叩く**
  （→ [ADR-0040](docs/adr/0040-drive-desktop-playback-through-the-shared-controller.md) 決定8）
- **`nutaudio.dll` はアプリ起動中は置き換えられない。** 作り直す前にアプリを止める

- **`shared` のテストは JVM で1回だけ走らせる。** Android 側でも走らせない
  （Android を参照しないコードなので、JVM で通れば端末でも通る）

- **`androidTest` と Robolectric は使わない。** レイアウトや判定ロジックは
  純粋関数へ切り出し、JVM のテストで検証する
- 規約違反（`Any` / `var` / domain の Android 依存 / インセット未指定の `Scaffold`）は
  [docs/06-coding-standards.md](docs/06-coding-standards.md) §6 の grep で機械的に洗い出せる

## 版と署名

- 版は `androidApp/build.gradle.kts` の **`appVersionName` だけ**を書き換える。
  `versionCode` は位取りで導出されるので**手で触らない**
- **Android と Windows の版は独立**。片方を上げてももう片方は上げない
- **`keystore.properties`（リポジトリ直下）は絶対にコミットしない**（gitignore 済み）。
  **署名パスワードはユーザーが管理しており、こちらは知らない**
- 生成物は `NutPlayer_v<version>[-debug].apk`
- 手順と履歴は [docs/09-release.md](docs/09-release.md)

## サーバとの分界

- 契約は [docs/04-api-design.md](docs/04-api-design.md) **1本のみ**。サーバへ依頼するときはこれを渡す
- **サーバは自分で操作しない。** 調査目的の読み取りは可、**変更は依頼プロンプトを書いて渡す**。
  設定にも DB にも触らない。
  **配布は GitHub Releases に移した**ので、サーバへ写す作業そのものが無くなった
  （→ [ADR-0075](docs/adr/0075-ship-from-github-and-keep-the-decision-record-local.md) 決定5）
- **NAS の空き容量が逼迫しているため、削除作業は極力行わない**（ゴミ箱に入るため）
- 2026-08-11 から NutStream は **Cloudflare Tunnel 経由**（ルータの 80/443 は閉鎖済み）。
  **2026-12-11 にリポジトリを公開したが、従来のドメインは私有のまま。**
  サーバ側は**公開用リポジトリを別に立てて**おり、稼働中の個人用とは別物
  （→ [ADR-0074](docs/adr/0074-make-the-repository-publishable.md)）。
  **「リポジトリを公開したからドメインも公開」ではない。** 実ホスト名は
  文書・コード・**履歴の全コミット**から外してあり、2026-12-11 に 0 件を確認した。
  **Bot 対策を有効にすると okhttp が弾かれる**ためサーバ側で無効に保たれている。
  理由不明の 403 / 429 / 503（HTML ボディ）を見たら Cloudflare を疑う
- **DNS が返した値を「サーバの設定」と決めつけない。** リゾルバのキャッシュかもしれない。
  `Resolve-DnsName` の **TTL を見る**（権威の値より大きければキャッシュ）。
  2026-08-12 に古い A レコードのキャッシュをサーバ側の不備と誤診した
  （→ [ADR-0041](docs/adr/0041-connect-desktop-to-the-real-server.md)）
- **資格情報をコマンドライン引数で渡さない。** 履歴に残り、実行中は他プロセスから読める。
  環境変数（`NUTPLAYER_USER` / `NUTPLAYER_PASSWORD`）を使う

## 実機テスト

- Galaxy 2台がワイヤレスデバッグで接続済み（Fold6 = SM-F956Q / Flip6 = SM-F741Q）。
  **`adb -s <serial>` でシリアル指定が必須**。シリアルは再ペアリングで変わるので `adb devices` で都度確認する
- **再生を伴うテストの後は必ず停止する**（`adb -s <serial> shell input keyevent 127`）
- **端末に入っている版を当てにしない。** ユーザーが自分でサーバへ publish して端末を更新するため、
  不具合報告を受けたらまず `dumpsys package` で実際の `versionName` を確認する

## 公開の境界（2026-12-11 以降）

リポジトリは `MixedNutsJP/NutPlayer`。
**ライセンスは PolyForm Noncommercial 1.0.0**（非商用は無償、**商用は個別相談**。
→ [ADR-0077](docs/adr/0077-allow-noncommercial-use-and-negotiate-commercial-use.md)。ADR-0074 決定1 の MIT は破棄）。
配布と公開しないものの扱いは [ADR-0075](docs/adr/0075-ship-from-github-and-keep-the-decision-record-local.md)。

- **「オープンソース」と名乗らない。** OSI の定義から外れる（利用分野で条件が分かれる）。
  `source-available`（ソース公開）と書く
- 商用の問い合わせ先は **X の DM**（`https://x.com/tukasa_27`）。LICENSE と README の両方に書く

- **private → public の切り替えはユーザーが行う。** `gh repo edit --visibility` も
  Web の設定も**こちらから絶対に触らない**
- **公開しないもの**は `.git/info/exclude` で管理する（`.gitignore` ではない。
  あれは追跡されるので「何を隠したか」が読める）
  - `docs/adr/` — 判断の記録。**外から見れば雑音**。必要なことは `docs/01`〜`09` に書く
  - `scripts/` — ビルドと配布の手順
  - `fixes/` — NAS 整備の作業記録（蔵書目録そのもの）
- **実ホスト名・LAN アドレス・配信パス・公開 IP を書かない。** `<公開ドメイン>` のように記号化する。
  テストは `example.invalid`（RFC 2606 の予約）
- **難読化も縮小もしていない**（ADR-0074 決定6 で ADR-0060 を撤回）
- 新しく ADR を書いたら**索引（`docs/adr/README.md`）も手元だけ**で足りる

## コミット

- **AI の署名や `Co-Authored-By` を入れない**
- Conventional Commits + 日本語の要約（例: `fix(playback): シークバーが再生中に追従しない`）
- 使われている prefix: `feat` / `fix` / `docs` / `build`
