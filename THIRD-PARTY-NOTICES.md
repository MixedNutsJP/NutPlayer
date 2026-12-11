# 第三者成果物の告知

NutPlayer は以下の成果物を利用しています。
本体のライセンスは [LICENSE](LICENSE)（PolyForm Noncommercial License 1.0.0）です。

**以下の成果物に本体のライセンスは及びません。** それぞれ提供元のライセンスのままです。

**ここに挙げたのは直接依存だけです。** 推移的依存は列挙していません
（直接依存がすべて Apache-2.0 / パブリックドメイン相当なので、その先も同じ系列に収まります）。
網羅を装うより、手で確かめた範囲を正確に書くことを選びました（→ [ADR-0074](docs/adr/0074-make-the-repository-publishable.md) 決定2）。

## 配布物に入るもの

### Apache License 2.0

全文: https://www.apache.org/licenses/LICENSE-2.0

| 成果物 | 版 | 権利者 |
|---|---|---|
| Kotlin Standard Library | 2.0.21 | JetBrains s.r.o. and Kotlin Programming Language contributors |
| kotlinx.coroutines（core / android / swing） | 1.9.0 | JetBrains s.r.o. |
| kotlinx.serialization（json） | 1.7.3 | JetBrains s.r.o. |
| Compose Multiplatform | 1.7.3 | JetBrains s.r.o. |
| Jetpack Compose（ui / graphics / material3 / material-icons-extended） | BOM 2024.09.03 | The Android Open Source Project |
| AndroidX Core KTX | 1.13.1 | The Android Open Source Project |
| AndroidX Lifecycle（runtime-ktx / viewmodel-compose） | 2.8.7 | The Android Open Source Project |
| AndroidX Activity Compose | 1.9.3 | The Android Open Source Project |
| AndroidX Navigation Compose | 2.8.4 | The Android Open Source Project |
| AndroidX Media3（exoplayer / session / ui / datasource-okhttp） | 1.4.1 | The Android Open Source Project |
| AndroidX Room（runtime / ktx / compiler） | 2.6.1 | The Android Open Source Project |
| AndroidX DataStore Preferences | 1.1.1 | The Android Open Source Project |
| AndroidX Security Crypto | 1.1.0-alpha06 | The Android Open Source Project |
| AndroidX Hilt Navigation Compose | 1.2.0 | The Android Open Source Project |
| Dagger Hilt | 2.52 | Google LLC |
| javax.inject | 1 | Google LLC / JSR-330 contributors |
| Retrofit | 2.11.0 | Square, Inc. |
| OkHttp（okhttp / logging-interceptor） | 4.12.0 | Square, Inc. |
| retrofit2-kotlinx-serialization-converter | 1.0.0 | Jake Wharton |
| Coil | 2.7.0 | Coil Contributors |

### miniaudio — パブリックドメイン（Unlicense）または MIT-0

| | |
|---|---|
| 成果物 | miniaudio v0.11.21（2023-11-15） |
| 作者 | David Reid |
| 配布元 | https://github.com/mackron/miniaudio |
| 同梱場所 | [`native/miniaudio.h`](native/miniaudio.h) |

**ソースをそのまま同梱しています。** 作者が「パブリックドメインか MIT-0 のどちらかを選べる」
という形で公開しており、**どちらを選んでも帰属表示は不要**です。
それでも明記するのは、同梱しているものを隠さないためです。

ライセンス文の全文は `native/miniaudio.h` の末尾にあります。

### Eclipse Temurin（Windows 版に同梱する Java 実行環境）

| | |
|---|---|
| 成果物 | Eclipse Temurin JDK 22.0.2+9（OpenJDK ベース） |
| 提供元 | Eclipse Adoptium — https://adoptium.net/ |
| ライセンス | **GNU General Public License, version 2, with the Classpath Exception** |

Windows 版のインストーラは、利用者に Java を別途入れさせないために
実行環境を `runtime/` へ同梱しています。

**Classpath Exception により、NutPlayer 本体が GPL になることはありません。**
この例外は、GPL のライブラリと独立したモジュールをリンクして配布することを明示的に許しています。

#### ライセンス文の在りか

インストールすると、以下の場所に同梱されます。

```
<インストール先>\runtime\legal\java.base\LICENSE               GPLv2 の全文
<インストール先>\runtime\legal\java.base\ASSEMBLY_EXCEPTION     Classpath Exception
<インストール先>\runtime\legal\java.base\*.md                   OpenJDK が含む第三者成果物の告知
<インストール先>\runtime\legal\<モジュール名>\                  モジュールごとの告知
```

既定のインストール先は `%LOCALAPPDATA%\Programs\NutPlayer` です。

#### 対応するソースコードの入手

GPLv2 が求める対応ソースは、提供元が公開しています。

- Temurin のビルド元: https://github.com/adoptium/temurin22-binaries
- OpenJDK 本体: https://github.com/openjdk/jdk22u

同梱しているのは `22.0.2+9` のタグに対応するものです。

## ビルドにだけ使うもの（配布物に入りません）

| 成果物 | 版 | ライセンス | 用途 |
|---|---|---|---|
| Gradle | wrapper 同梱の版 | Apache-2.0 | ビルド |
| Android Gradle Plugin | 8.10.1 | Apache-2.0 | ビルド |
| Kotlin Symbol Processing | 2.0.21-1.0.28 | Apache-2.0 | Room / Hilt の生成 |
| foojay-resolver-convention | 0.8.0 | Apache-2.0 | JDK の調達 |
| Inno Setup | 6 | 独自（生成したインストーラの配布は自由） | Windows のインストーラを包む |
| JUnit 4 | 4.13.2 | **Eclipse Public License 1.0** | テスト |
| Turbine | 1.2.0 | Apache-2.0 | テスト |
| kotlinx-coroutines-test | 1.9.0 | Apache-2.0 | テスト |
| mutagen | — | GPL-2.0 | `tools/` のタグ整備スクリプト（アプリのビルドには不要） |

**JUnit 4 の EPL-1.0 と mutagen の GPL-2.0 は配布物に入りません。**
テストと NAS 整備スクリプトでしか使わないため、本体のライセンスには影響しません。

## 素材

アイコンは自作です（[`desktopApp/src/main/resources/icon.png`](desktopApp/src/main/resources/icon.png) と
[`androidApp/src/main/res/drawable/ic_launcher_foreground.xml`](androidApp/src/main/res/drawable/ic_launcher_foreground.xml)）。
第三者のフォント・画像・音源は含みません。

**楽曲は利用者が自分で用意します。** リポジトリにも配布物にも音源は入っていません。
