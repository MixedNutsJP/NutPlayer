# 開発に参加する

PR を歓迎します。

## 先に読むもの

| | |
|---|---|
| **設計文書** | [docs/README.md](docs/README.md) が索引。**実装前に該当箇所を読んでください。** 仕様はここが正です |
| **コーディング規約** | [docs/06-coding-standards.md](docs/06-coding-standards.md)。`Any` と `var` を原則使いません（§1）。違反は §6 の grep で機械的に洗えます |

コードのコメントに `docs/adr/00xx` という参照が出てきますが、
**ADR（判断の記録）は公開していません。** 迷った過程や却下した案の記録なので、
**いまどうなっているかを知るうえでは雑音になります。**
必要なことは [docs/](docs/) の設計文書に書いてあります。

## 進め方

**大きな変更や、設計の判断を伴う変更は、先に issue で相談**してください。
設計文書の書き換えを伴うことが多く、方向を合わせてからの方が手戻りが減ります。

小さな修正（打ち間違い・文言・明らかな不具合）は、そのまま PR で構いません。

## テスト

すべて JVM 上で完結します（`androidTest` と Robolectric は使っていません）。

```bash
./gradlew :shared:jvmTest                  # domain / DSP / M3U / タグ / 通信層
./gradlew :androidApp:testDebugUnitTest    # data / playback / ui
./gradlew :desktopApp:test                 # Windows 版の純粋ロジック
```

**画面の検証に合成クリック（座標指定の操作）を使いません。**
判定ロジックは純粋関数へ切り出し、JVM のテストで検証してください。
音を鳴らさずに動きを確かめる `probe*` タスクがあります
（`probePlayback` / `probeLibrary` / `probeDevices` / `probePlaylist` など）。

## コミットメッセージ

Conventional Commits + 日本語の要約。

```
fix(playback): シークバーが再生中に追従しない
```

使っている prefix は `feat` / `fix` / `docs` / `build` です。

## 貢献したコードの扱い

**本プロジェクトは [PolyForm Noncommercial License 1.0.0](LICENSE) で公開しており、
商用利用は個別のライセンスで対応します。**

PR を送ることで、あなたはその貢献を
**本プロジェクトの所有者が任意の条件で再許諾できる**ことに同意するものとします。

### なぜこれが要るのか

商用ライセンスを設定するとき、**その中にあなたの著作物が含まれます。**
再許諾の権利をいただいていないと、**こちらが許諾できないものを許諾する**ことになります。

署名を集める仕組み（CLA）は置いていません。**PR を送る行為をもって同意**とします。
これに同意できない場合は、PR ではなく issue で提案してください。
内容を伺って、こちらで書き直します。
