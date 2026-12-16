# 09. リリースと配布

**Android と Windows は別物として扱う。** 版も配布経路も独立している
（→ [ADR-0036](adr/0036-keep-one-repository.md) 決定4）。
§1〜§5 は Android（APK）の話で、Windows は [§6](#6-windows-版の配布) にまとめてある。

## 1. 署名鍵

### 鍵を失うと取り返しがつかない

Android は **同じ `applicationId` のアプリを、別の鍵で署名して上書き更新できない**。
鍵を失うと選択肢は2つしか残らない。

| | 結果 |
|---|---|
| `applicationId` を変える | 別アプリ扱い。利用者は入れ直しになる |
| 利用者にアンインストールさせる | **端末内のプレイリストが消える**（[ADR-0015](adr/0015-keep-playlists-on-device.md)） |

どちらも利用者に不利益が出る。**鍵とパスワードは必ず別媒体へバックアップする。**

### 置き場所

**リポジトリの外に置く。** `.gitignore` の設定ミスひとつで公開されるのを構造的に避けるため。
リポジトリを消しても鍵が残るという利点もある。

```
C:\Users\<user>\.keystores\nutplayer-release.jks     ← 鍵の実体（リポジトリ外）
keystore.properties                                  ← パスと資格情報（.gitignore 対象）
keystore.properties.example                          ← 書式の見本（これはコミットする）
```

**どちらもリポジトリ直下。** 2026-08-11 に Gradle ルートを `android/` から上げた際に移した
（→ [ADR-0036](adr/0036-keep-one-repository.md)）。
`androidApp/build.gradle.kts` は `rootProject.file("keystore.properties")` で読むので、
**Gradle ルートと同じ場所に置く必要がある。**

`.gitignore` では `keystore.properties` に加えて
`*.jks` `*.keystore` `*.p12` も落としている。**置き間違えても上がらないようにする**ための二重の網。

### 鍵の作り方

```bash
keytool -genkeypair -v \
  -keystore "C:\Users\<user>\.keystores\nutplayer-release.jks" \
  -alias nutplayer \
  -keyalg RSA -keysize 2048 \
  -validity 10000
```

- `-validity 10000` は約27年。**有効期限が切れると更新版を出せなくなる**ので長く取る
- パスワードと所有者情報は対話で聞かれる
- 生成後、`keystore.properties.example` を `keystore.properties` にコピーして書き換える

### 作成済みの鍵（2026-08-02）

**フィンガープリントは秘密ではない。** APK から誰でも読める公開情報で、
「このビルドは同じ鍵で署名されているか」を後から照合するために記録しておく。

```
DN            CN=MixedNuts, OU=Unknown, O=MixedNuts, L=Unknown, ST=Unknown, C=JP
鍵            RSA 2048 bit
証明書 SHA-256  e7ff38fe727c89c01f80fd19789ff59c4a5df536d4f82a2b6e1d94440ec9ddc2
証明書 SHA-1    c64174d785fa26ab5b4c56447d17f67dd9adacb7
```

照合はこれで行う。パスワードは要らない。

```bash
apksigner verify --verbose --print-certs app-release.apk
```

### 署名スキーム

| スキーム | 有効 | 理由 |
|---|---|---|
| v1（JAR 署名） | **無効** | API 24 未満のためのもの。minSdk 26 なので不要 |
| v2 | **有効** | API 24 以降。実際に効く経路 |
| v3 | **有効** | API 28 以降。**鍵のローテーションを可能にする** |
| v4 | 無効 | adb の増分インストール用。配布には不要 |

**v3 は最初から入れておく。** 後から足しても、既に旧署名で入れた利用者には適用されない。
ただし v3 のローテーションは**旧鍵で新鍵を承認する**仕組みなので、
**鍵を失った場合の救済にはならない**。バックアップの代わりにはならない。

## 2. 鍵が無い環境でもビルドは通る

`androidApp/build.gradle.kts` は `keystore.properties` が無ければ **署名設定そのものを作らない**。
`signingConfigs.findByName("release")` が `null` を返し、未署名 APK が出る。

**ここで失敗させない理由**は、鍵を持たない人がビルドの検証すらできなくなるから。
未署名 APK は端末に入らないので、誤って配ってしまう事故にはならない。

```
androidApp/build/outputs/apk/release/NutPlayer_v<version>.apk
```

出力名は `androidComponents` で固定しているため（§4）、**署名の有無はファイル名に出ない。**
確かめるときは `apksigner verify` を使う（§1）。

## 3. R8 の実機検証（2026-08-02 / Flip6 SM-F741Q）

**debug で動いても release で落ちるのが R8 の典型的な事故**なので、
「ビルドが通った」を「動く」と読み替えず、署名済み APK を実機で通した。

`proguard-rules.pro` に書いてあるのは kotlinx.serialization と Retrofit の keep だけで、
Room・Hilt・Media3・Coil は各ライブラリ同梱のルール頼み。**すべて素通しで動いた。**

| 経路 | 結果 | 何が証明されたか |
|---|---|---|
| インストール | 合格 | 端末が `version:3` 署名として認識 |
| 起動 | 合格 | **Hilt の DI グラフ構築が生き残っている** |
| サーバ設定 | 合格 | 新規インストールの経路。DataStore の読み書き |
| 招待リンク（無効コード） | 合格 | deep link 受信、Retrofit のインターフェース生成、TLS、**送信側のシリアライズ** |
| ログイン | 合格 | **`LoginResponseDto` の受信**、EncryptedSharedPreferences への保存 |
| 同期 | 合格 | **`TrackDto` 1,943件の受信と Room 書き込み**。曲数が debug と完全一致 |
| ジャケット表示 | 合格 | 認証付き Coil ImageLoader |
| 再生 | 合格 | `PLAYING(3)`。`c2.sec.flac.decoder` を確保。Media3 + 認証付き DataSource |
| オーディオ効果 | 合格 | 画面描画、プリセット変更 |
| 効果設定の永続化 | 合格 | CHORUS を選び **force-stop → 再起動しても保持**。`EffectSettingsPayload` の JSON 往復 |
| セッションの復元 | 合格 | 再起動後もログイン状態を維持 |

**送信側と受信側を分けて確認したのが要点。**
`ErrorMapper.readErrorCode()` は `runCatching{}.getOrNull()` で囲まれており、
401 → `Unauthorized` の変換は `code` の中身を見ない。
つまり **エラー経路だけでは受信側のデシリアライズを証明できない**。
成功経路（ログインと同期）を通して初めて確認できる。

### 残っている未検証

- プレイリストの作成・M3U 入出力（SAF）
- 招待 URL からの**成功**経路（release ビルドで）
- Fold6 での動作（Flip6 でのみ確認）

## 4. 配布方法

### 作り方

```powershell
powershell scripts/build-android.ps1            # release（署名つき）
powershell scripts/build-android.ps1 -Debug     # debug
```

script は版を `androidApp/build.gradle.kts` から読み、テストを通し、
**出来た APK の署名を `apksigner` で確かめて証明書の SHA-256 を出す。**
§1 に控えてある値と見比べれば、鍵を取り違えていないか分かる。

**鍵が無くてもビルドは通る**（§2）ので、その場合は作る前に警告を出す。
作った後では取り違えたまま配りうる。

**版は上げない。** どの桁を上げるかは判断なので手で書き換える（§5）。

### 置き場所

**自前のサーバに APK を置く**（2026-08-10 決定）。

```
https://<管理UIのドメイン>/?folder=App%2FNutPlayer
```

利用者は**招待した友人だけ**なので、Google Play で一般公開する意味がない。
すでに HTTPS のサーバと招待フロー（[ADR-0021](adr/0021-hand-off-login-from-browser.md)）があり、
配る先も限られている。

### ファイル名に版を入れる

```
NutPlayer_v1.0.0.apk          ← release
NutPlayer_v1.0.0-debug.apk    ← debug
```

既定の `app-release.apk` は**どの版かがファイル名から分からない**。
自前配布ではファイルそのものを人に渡し、受け取った側の端末にもその名前で残る。
「どの版を入れましたか」を聞ける状態にしておく。

**debug に `-debug` を付けるのは、取り違えて上げないため。**
出力先のフォルダは別だが、手元へコピーした後は名前しか手掛かりが無い。

命名は `androidApp/build.gradle.kts` の `androidComponents` で `versionName` から組み立てる。
手で付け直さない（版の情報源は §5 のとおり `versionName` 一つ）。

### 新規インストール時の既知の問題

**招待リンクからの自動ログインは、新規インストールの端末では成功しない。**

```
RootViewModel.decide()  →  isServerConfigured が false なら ServerSetup へ
一方 handoff の交換はサーバ URL 未設定でも走る
  →  ServerUrlInterceptor が書き換え先を持たない
  →  PLACEHOLDER_BASE_URL（http://localhost/）へ飛んで失敗
```

[ADR-0021](adr/0021-hand-off-login-from-browser.md) の検証は
**すでにサーバ設定済みの端末**で行ったため、この経路を通っていない。

**既定値へ格上げする案は却下した**（→ [ADR-0022](adr/0022-do-not-bake-in-the-server-url.md)）。
現行の接続先は私的なライブラリを含む個人サーバであり、
公開版を出す可能性がある以上、**焼き込むと後で剥がす作業と消し忘れの目が生まれる**。

**解消済み**（→ [ADR-0028](adr/0028-accept-the-server-url-from-the-invite-link.md)）。

サーバが招待リンクに接続先を載せるようになった。

```
nutplayer://login?code=<code>&server=https%3A%2F%2F<公開ドメイン>
```

アプリは接続先が**未設定のときだけ**、ホスト名を見せて確認したうえで採用する。
順序を守る必要は無くなった。

1.0.0 で入れた文言（→ [ADR-0027](adr/0027-make-the-guide-readable-before-login.md)）は残す。
`server` の無い古いリンクではまだ順序が要る。

---

## 5. 版の付け方

### 書き換えるのは `versionName` だけ

```kotlin
// androidApp/build.gradle.kts
val appVersionName = "0.1.0"      // ← ここだけ手で書き換える
val appVersionCode = ...          // ← 導出される。触らない
```

`versionCode` は**整数しか取れず**、`versionName` とは別物である。
2つを別々に管理すると必ずズレるので、**`versionName` を唯一の情報源**にして導出する。

### 規則は「100 進の位取り」ひとつだけ

```
versionCode = Σ part[i] × RADIX^(n-1-i)        RADIX = 100
```

| versionName | 計算 | versionCode |
|---|---|---|
| 0.1.0 | 0×100² + 1×100¹ + 0 | 100 |
| 0.2.0 | 0×100² + 2×100¹ + 0 | 200 |
| 0.2.1 | 0×100² + 2×100¹ + 1 | 201 |
| 1.0.0 | 1×100² + 0×100¹ + 0 | 10000 |
| 12.34.56 | 12×100² + 34×100¹ + 56 | 123456 |

実装は Horner 法の畳み込みで、**桁数も基数も式に埋めていない。**

```kotlin
parts.map(String::toInt).fold(0) { acc, part -> acc * versionRadix + part }
```

**覚えることを1つにするための形。** `10000` や `100` を直に書くと
「なぜその数か」を別に覚える必要があり、桁を増やしたくなったときに
式ごと書き直すことになる。位取りとして書けば、**各桁の上限 0〜99 は基数から自動的に決まり**、
4桁にしたければ `versionName` を4つにするだけで式は変わらない。

範囲にも余裕がある。`versionCode` は 32bit（上限 2,147,483,647）で、
100 進なら **major は 21万まで**使える。

**`versionCode` が下がる APK は上書きインストールできない。**
自前配布には Play のような保護が無く、下げてしまうと利用者は
アンインストールが必要になり、**端末内プレイリストが消える**（[ADR-0015](adr/0015-keep-playlists-on-device.md)）。
単調増加はビルドスクリプトで守る。

### ビルド時に弾く

規則から外れた値は**ビルドを落とす**ので、気づかず出荷することはない。
実際に落ちることを確認した。

```
1.0.100  →  各桁は 0〜99 にすること（100 進の位取りのため）: 1.0.100
0.1.-1   →  各桁は 0〜99 にすること（100 進の位取りのため）: 0.1.-1
1.0      →  versionName は x.y.z 形式にすること: 1.0
```

加えて、**導出した `versionCode` から `versionName` を逆算して一致を確かめている。**
位取りである以上ここは必ず戻るはずで、戻らないなら規則そのものが壊れている。
式に手を入れたときにその場で落ちる。

### どの桁を上げるか

| 桁 | 上げるとき |
|---|---|
| major | **サーバ側の変更が要る**、または利用者の入れ直しが要る規模の変更 |
| minor | 機能追加。既存の使い方は変わらない |
| patch | 不具合の修正のみ |

いわゆる [Semantic Versioning](https://semver.org/lang/ja/) だが、**本アプリには公開 API が無い**ので
本来の「互換性」の定義はそのまま当てはまらない。

代わりに **`04-api-design.md` の契約を互換性の境界とみなす**。
サーバの新しいエンドポイントを前提にする変更（招待からの引き継ぎのような）が入ったら major、
というのが本アプリにとって意味のある線引きになる。

### 1.0.0（2026-08-10）

**配布を始めるにあたって `0.1.0` から上げた。** 自分しか使っていないうちは
いつ壊してもよいが、他人が入れた瞬間からそうではなくなる。
SemVer で `0.x` は「いつ何が変わってもよい段階」を意味するため、
版の意味が変わる区切りとして分かりやすい。

```
versionName  1.0.0
versionCode  10000    ← 1×100² + 0×100¹ + 0
```

この版で入っているもの: v1〜v7（再生・フォルダ・プレイリストと M3U・
オーディオ効果・低い画面への対応・招待リンクからの引き継ぎ・音質の出し分け）に加え、
設定への全画面からの導線、使い方、版と著作権表示。

### 1.1.0（2026-08-10）

```
versionName  1.1.0
versionCode  10100    ← 0×100² + 1×100¹ + 0 を 1 の位に足した形
```

招待リンクからの接続先受け入れ（→ [ADR-0028](adr/0028-accept-the-server-url-from-the-invite-link.md)）。

**patch ではなく minor にした。** §5「どの桁を上げるか」では
「サーバ側の変更が要る」を major としているが、これは**サーバの新しい機能を
前提にする**変更を指す。本件のクライアントは `server` の無いリンクでも
従来どおり動くため、前提にはしていない。利用者から見れば機能追加なので minor とする。

### 1.2.0（2026-08-11）

```
versionName  1.2.0
versionCode  10200
```

アプリ内更新（→ [ADR-0031](adr/0031-update-the-app-from-the-server.md)）。
設定画面のサーバ変更・キャッシュ上限変更、シークバーの追従修正も含む。

**この版から、以降の更新は端末内で完結する。** 1.1.0 以前の利用者だけは
一度だけ手で入れ替えてもらう必要がある。

### 1.2.1（2026-08-11）

```
versionName  1.2.1
versionCode  10201
```

インストール結果の表示と、版表記の即時反映。

**「現在」の版を `BuildConfig` から取るのをやめた。** ビルド時に焼かれた値なので、
更新しても表示が古いまま残る。`PackageManager` を情報源にし、画面が再開したときに
読み直す。更新の有無を判定する `versionCode` の比較も同じ情報源に揃えた。

### 1.3.0（2026-08-11）

```
versionName  1.3.0
versionCode  10300
```

ライブラリのタブを左右スワイプで移動（→ [ADR-0032](adr/0032-swipe-between-library-tabs.md)）。
1.2.1 のインストール結果表示と版表記の即時反映も含む。

**1.2.1 は配布しなかった。** ビルドはしたが端末にもサーバにも出す前に
スワイプ移動が入り、機能追加になったため minor へ繰り上げた。

### 1.4.0（2026-08-13）

```
versionName  1.4.0
versionCode  10400
```

アーティストの画面から「再生」「シャッフル再生」ができるようにした
（→ [ADR-0058](adr/0058-start-playback-from-the-level-above.md)）。
これまではアルバムを1つ選ばないと、まとめて聴く手段に届かなかった。

**Windows 版の同じ指摘に合わせた変更。** 共有の `PlayArtistUseCase` を
両方から使うので、並び（アルバム順・収録順）も揃っている。

### 1.5.0（2026-08-13）

```
versionName  1.5.0
versionCode  10500
```

フォルダにも「再生」を置き、**最上位でもパンくずの行を出す**
（→ [ADR-0059](adr/0059-play-a-folder-from-the-android-breadcrumb-row.md)）。
これまで最上位は行ごと消えていたため、**全曲シャッフルに到達できなかった。**

機能追加なので minor（§5）。1.4.0 のアーティスト再生も含む。

### 1.6.0（2026-09-02）

```
versionName  1.6.0
versionCode  10600
```

ライブラリを手で取り込み直せるようにした
（→ [ADR-0061](adr/0061-resync-the-library-on-demand.md)）。上部バーの更新アイコン。
これまでは起動時にしか同期せず、**開いたままではサーバの再スキャンを取り込めなかった。**

**画面は目視していない。** 曲を足さないと確かめられず、その場で用意できなかったため
（利用者と合意のうえ）。

### 1.6.1（2026-09-14）

```
versionName  1.6.1
versionCode  10601
```

コンプレッサーを深く掛けるほど音が小さくなるのを直した
（→ [ADR-0066](adr/0066-restore-the-level-the-compressor-takes-away.md)）。
26 dB 潰して 6 dB しか戻していなかった。実測 −12.0 dB → ±2 dB。

**不具合は Windows 側の報告で見つかったが、`dsp` は共有なので同じものが入っていた**
（→ [ADR-0012](adr/0012-implement-effects-with-media3-audioprocessor.md)）。
画面に変更は無い。不具合修正なので patch（§5）。

### 1.7.0（2026-09-14）

```
versionName  1.7.0
versionCode  10700
```

**再生画面にキューを出した**（→ [ADR-0067](adr/0067-swipe-the-artwork-up-to-see-the-queue.md)）。
ジャケットを上へ払うとその場所にキューが出る。下へ引くとミニプレイヤーまで畳む。
行をタップするとその曲へ飛ぶ。上の階層から「再生」「シャッフル」を押すと、
**キューを出した状態で再生画面が開く。**

併せて**シャッフルを一周ごとに組み直す**ようにした
（→ [ADR-0068](adr/0068-reshuffle-on-android-inside-the-service.md)）。
これまでは同じ順を繰り返していた。`PlaybackService` の中で閉じており、画面には口を足していない。

**実機（Flip6）で目視・ログの両方を確認した。** 機能追加なので minor（§5）。

### 版に載せる表示

設定画面の末尾に `NutPlayer <versionName>` と著作権表示を出す。

**版は `BuildConfig.VERSION_NAME` から取る。** 画面に直接書くと
`build.gradle.kts` と二重管理になり、上げ忘れたほうが利用者に見える。
情報源は `versionName` 一つに保つ。

不具合の連絡を受けたときに**「どの版か」を利用者に確認できる場所**が要る、
というのが表示する理由。自前配布では Play のような管理画面が無い。

---

## 6. Windows 版の配布

**JRE 同梱のインストーラ exe を1つ配る**（→ [ADR-0053](adr/0053-ship-windows-as-an-inno-setup-installer.md)）。
利用者に Java を入れさせない。**FFM を使うので JDK 22 以上が要る**（→ [ADR-0034](adr/0034-implement-audio-output-with-miniaudio.md)）。

### 作り方

```powershell
powershell scripts/build-windows.ps1
```

出力は `desktopApp/build/installer/NutPlayer_v<version>_setup.exe`。

script は**道具の有無を先に見て、テストを通し、出来たものを確かめる**ところまでやる。
`-SkipTests` で検証を飛ばせるが、**配るものには使わないこと。**

中でやっているのはこの2つ。

```bash
powershell native/build.ps1                  # 先に nutaudio.dll を作る
./gradlew :desktopApp:packageInstaller
```

### 難読化はしない（2026-12-11 から）

**ProGuard も R8 も通さない**（→ [ADR-0074](adr/0074-make-the-repository-publishable.md) 決定6）。
リポジトリを公開したので、配布物の名前を隠しても意味がない。
[ADR-0060](adr/0060-obfuscate-the-windows-distributable.md) は破棄した。

縮小（未使用コードの削除）も同時に外してある。**配布物は大きくなった。**

| | 縮小あり（〜2026-12-11） | いま |
|---|---|---|
| Android APK | 3.12 MB | **16.21 MB** |
| Windows インストーラ | 37.5 MB | **51.0 MB** |

代わりに **keep 規則の取りこぼしで配布物だけが壊れる罠が消えた。**
FFM とリフレクションで名前を引いている箇所が多く、あの罠は実際に2度踏んでいる
（ADR-0060 の背景・ADR-0069）。**スタックトレースもそのまま読める。**

大きさを取り戻すなら、`isMinifyEnabled = true` と `-dontobfuscate` の組み合わせに戻す
（ADR-0074 決定6 の代替案）。その場合は keep 規則を書き直すこと。

材料は `createDistributable`（素の経路）。`createReleaseDistributable` は使わない。

### ライセンスの同梱（2026-12-11 から）

インストーラは同意画面にライセンスを出し、アプリ本体にも置く
（→ [ADR-0074](adr/0074-make-the-repository-publishable.md) 決定3）。

| | |
|---|---|
| 同意画面 | `LicenseFile`。`writeInstallerLicense` が [LICENSE](../LICENSE) と [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md) を束ねて作る |
| インストール先 | `LICENSE.txt` と `THIRD-PARTY-NOTICES.md`。スタートメニューに「ライセンス」も置く |
| 同梱 JRE | `runtime\legal\` 以下。**jpackage が置き、Inno Setup が丸ごと取り込む** |

**手で書いた写しを置かない。** 2枚になると必ず片方が古くなる。

`build-windows.ps1` は `runtime\legal\java.base\LICENSE` と `ASSEMBLY_EXCEPTION` の
存在を検査する。**GPLv2 の条項を満たせないものを配らない**ための機械的な歯止め。

**DLL を作らずに走らせると止まる。** 無いまま包むと、起動して初めて
「見つからない」で落ちるインストーラができ上がるため、意図的に落としてある。

**アプリが起動していると止まる。** `nutaudio.dll` は起動中に置き換えられない。

### GitHub Releases へ上げる

**配布物と自動更新は Releases に一本化してある**
（→ [ADR-0075](adr/0075-ship-from-github-and-keep-the-decision-record-local.md) 決定5）。
自前サーバへの publish はもう使わない。

```powershell
# タグと資産の名前は仕様（ADR-0075 決定7）。書式を外すと更新が届かない
gh release create v1.7.2 `
    desktopApp\build\installer\NutPlayer_v1.7.2_setup.exe `
    androidApp\build\outputs\apk\release\NutPlayer_v1.7.2.apk `
    SHA256SUMS `
    --title "v1.7.2" --notes "直した点"
```

| | 書式 | 外すと |
|---|---|---|
| タグ | **縛らない**（`v1.7.2` でも `2026-12-11` でもよい） | — |
| Windows | `NutPlayer_v<x.y.z>_setup.exe` | **Windows 版に更新が届かない** |
| Android | `NutPlayer_v<x.y.z>.apk` | **Android 版に更新が届かない** |
| 照合値 | `SHA256SUMS` | **照合されなくなる**（大きさの確認だけ残る） |

**版の出どころは資産の名前だけ**（→ [ADR-0078](adr/0078-take-the-version-from-the-asset-name.md) 決定1・2）。
タグからは読まない。

**だからタグと版が食い違っていてよい。** Android と Windows の版は独立なので
（→ [ADR-0036](adr/0036-keep-one-repository.md) 決定4）、**1つの Release に版の違う2つが同居する**のが普通の状態。

```
タグ v1.7.2
  NutPlayer_v1.7.0.apk          ← Android は 1.7.0 と名乗る
  NutPlayer_v1.7.2_setup.exe    ← Windows は 1.7.2 と名乗る
  SHA256SUMS
```

**各桁は 0〜99。** `AppVersion` が 100 進の位取りで `versionCode` を導くため。

**資産名の書式は厳しく見る。** `matchEntire` なので前後に何か付いているものは採らない。

```
NutPlayer_v1.7.0.apk          採る
NutPlayer_v1.7.0-debug.apk    採らない
NutPlayer_v1.7.0.apk.sig      採らない
NutPlayer_v1.7.100.apk        採らない（桁が 100 以上）
```

同じ形が複数あれば**版が一番大きいものを採る**（置き直しが残っていても古いほうを掴まない）。

#### `SHA256SUMS` を作る

```powershell
Get-FileHash -Algorithm SHA256 <ファイル> |
    ForEach-Object { "{0}  {1}" -f $_.Hash.ToLower(), (Split-Path $_.Path -Leaf) }
```

**上げ忘れても更新は止まらない**（ADR-0075 決定8）。
止めると、忘れた版で誰も更新できなくなる。代わりに**照合が静かに省かれる**ので、
インストーラは大きさだけを見て実行する。

#### 関連付けは**任意の項目**（docs/adr/0079 決定8）

インストーラの「追加のタスク」に出る。**既定で外してある。**

```
[ ] 音楽ファイル（.flac / .mp3 / .wav）を NutPlayer で開く
```

**既定のアプリを黙って奪わない。** `ChangesAssociations=yes` を付けてあるので
アンインストールで消える（`uninsdeletekey` / `uninsdeletevalue`）。

**`.m4a` は入れない。** miniaudio で鳴らないものの既定になってはいけない。

#### **下書きと事前公開は配られない**

`ReleaseAssets` が `draft` と `prerelease` を見て落とす。
**出来たものを確かめてから publish する**のに使える。

#### **private のままでは更新が届かない**

無認証の GitHub API は private リポジトリに 404 / 401 を返す。
クライアントはそれを「更新なし」に畳むので、**赤字は出ないが更新も来ない。**
公開してから確かめること。

無認証のレート制限は **60回/時 / IP**。
枯れても「更新なし」に畳むので、利用者には失敗として見えない。
### 手元で動かす（配布物ではない）

```powershell
powershell scripts/run-desktop.ps1                  # そのまま起動
powershell scripts/run-desktop.ps1 -Music D:\music  # 手元のファイルを鳴らす経路で
powershell scripts/run-desktop.ps1 -Rebuild         # DLL を作り直してから
powershell scripts/run-desktop.ps1 -LogHttp         # 通信のログを出す（ボディは出ない）
```

`:desktopApp:run` を呼ぶだけだが、**DLL が無ければ作り**、
**入れた版が起動していれば止める。** 設定と `session.json` を
`%LOCALAPPDATA%\NutPlayer` で共有するので、同時に開くと後から閉じたほうが勝つ。

**資格情報は引数で渡さない**（CLAUDE.md）。ログインは画面から行う。

### 必要な道具

| | |
|---|---|
| **Inno Setup 6** | `winget install JRSoftware.InnoSetup`。別の場所に入れたなら `-Piscc=<ISCC.exe のパス>` |
| JDK 22 以上 | 無ければ Gradle が落としてくる |
| MSVC | `native/build.ps1` が `cl.exe` を直に叩く |

**WiX は要らない。** jpackage の `exe` / `msi` は使っていない（ADR-0053 決定2）。

### 版の付け方

**`desktopApp/build.gradle.kts` の `desktopAppVersion` だけ**を書き換える。

```kotlin
val desktopAppVersion = "1.0.0"
```

- **Android 版とは独立。** 片方を上げてももう片方は上げない
- `major.minor.patch` の3つ組。jpackage が 1.0.0 未満を受け付けない
- **配布するたびに必ず上げる。** インストーラの上書き判定に使う

Android の `versionCode` のような位取りは無い。Windows 側には
「単調増加する整数」を要求する仕組みが無いため。

### 入る場所

| | |
|---|---|
| プログラム | `%LOCALAPPDATA%\Programs\NutPlayer` |
| 設定・セッション・音声キャッシュ | `%LOCALAPPDATA%\NutPlayer` |
| **ログ** | **`%LOCALAPPDATA%\NutPlayer\logs`**（1起動1本・**直近30日ぶん**。ADR-0085） |

**この2つを混ぜないこと。** 同じ場所にすると、アンインストールの巻き添えで
キャッシュ（数 GB）が消える。アンインストーラはデータに触らない。

ユーザー単位なので**管理者権限が要らない**。UAC のダイアログは出ない。

### 確かめること

インストーラを作り直したら、**入れて動かすところまでやる。**

```powershell
# 入れる（サイレント）
Start-Process <setup.exe> -ArgumentList "/VERYSILENT","/SUPPRESSMSGBOXES","/NORESTART" -Wait

# 同梱した JRE のモジュール。jdk.crypto.ec が要る
Get-Content "$env:LOCALAPPDATA\Programs\NutPlayer\runtime\release" | Select-String "^MODULES="

# 開発ツリーのパスが焼かれていないか
Select-String -Path "$env:LOCALAPPDATA\Programs\NutPlayer\app\NutPlayer.cfg" -Pattern "develop"

# サーバと通信できているか（起動してから）
Get-NetTCPConnection -OwningProcess (Get-Process NutPlayer).Id | Where-Object RemotePort -eq 443
```

見るのは4つ。**どれも「開発機で動いた」では代わりにならない。**

**1〜2 は `scripts/build-windows.ps1` が自動で見る**（欠けていればビルドを落とす）。
3〜4 は入れてからでないと分からないので手で確かめる。

1. **`jdk.crypto.ec` が入っているか。** 抜けると配布した版だけ HTTPS が繋がらない。
   `suggestRuntimeModules` は**これを挙げない**（静的解析なので実行時の読み込みが見えない）
2. **開発ツリーのパスが焼かれていないか。** 焼かれていると、この機械では
   開発中の DLL を読んで動いてしまい、他の機械で落ちる
3. **実際にサーバへ繋がるか。** 起動しただけでは分からないので TCP の接続を見る
4. **音が出るか。** `nutaudio.dll` は再生を始めるまで読み込まれない（遅延ロード）ので、
   1曲鳴らすまで確かめたことにならない

### 不具合の連絡を受けたら（2026-12-16 から）

**まずログをもらう**（→ [ADR-0082](adr/0082-keep-a-log-file-in-the-shipped-build.md)）。
設定の面の「ログ」から**保存先を開ける**ようにしてある。

**直近30日ぶん残る**（ADR-0085）。「先週こうなった」でも手元にある。

```
%LOCALAPPDATA%\NutPlayer\logs\  の、いちばん新しい .log
```

1行目から**版・機械・同梱物**が読めるので、
「どの版を動かしていますか」を聞かずに済む。

```
SYSTEM [Windows 11, 10.0, amd64]
PRODUCT [NutPlayer 1.9.2, C:\…\Programs\NutPlayer\NutPlayer.exe]
```

**出ていないなら「調査用」を入れてもらう。** 標準では
`ERROR` / `WARN` と、起動・出所・出力機器・更新確認しか出ない。
トグルは**押した瞬間に効く**ので、症状が出ている最中に入れてもらってよい。
トグルの右に**いまの組（「標準」/「調査用」）が出ている**ので、
「入っていますか」を聞かずに済む。

**音の出方がおかしいときは `AUDIO` の行を見る**（ADR-0083）。
機器が受け取っている形式と、変換が挟まっているかが書いてある。

```
AUDIO [スピーカー (…), 96000Hz, 2ch, Shared, 960 frames（10.0ms）, 機器=48000Hz/32bit, 変換=あり]
```

**変換=あり は不具合ではない。** Windows の「既定の形式」が音源と違うだけで、
サウンド設定を揃えれば消える。**音程はずれない**（実測済み）。
ビットパーフェクトを選んでいて成立していないときは、同じ行に `!! BP 不成立: …` が付く。

**トークン・パスワード・サーバのユーザ名は伏せてある**が、
**曲名とフォルダのパスはそのまま載る。** 外へ出すものではない。

### まだやっていないこと

| | |
|---|---|
| 署名 | 未署名。初回起動で SmartScreen の警告が出る |
| オンライン更新 | 未着手。`app/latest` / `app/download` は `shared` にある |

### アイコン

`desktopApp/installer/NutPlayer.ico`。**Android 版と同じもの**を
`androidApp/src/main/res/` の実体から起こしてある。

```bash
java desktopApp/installer/IconFromAndroid.java desktopApp/installer/NutPlayer.ico
```

**Android のアイコンを変えたときだけ**走らせる。手で描き直さないこと
（→ [ADR-0053](adr/0053-ship-windows-as-an-inno-setup-installer.md) 決定6）。

### 履歴

| 版 | 日付 | 中身 |
|---|---|---|
| 1.0.0 | 2026-08-12 | 最初の配布物。インストーラ 50.3 MB / 展開後 128 MB |
| 1.1.0 | 2026-08-13 | EQ/VFX の面（ADR-0051）・共有 BP（ADR-0052）・オンライン更新（ADR-0054）。50.4 MB。**更新テストの土台**。1.0.0 とは中身が違うので、同じ番号で出さずに minor を上げた |
| 1.2.0 | 2026-08-13 | プレイリスト（ADR-0055）。M3U の取り込みと書き出し・掴んでの並べ替え・アルバム／フォルダからの追加 |
| 1.3.0 | 2026-08-13 | ログアウトと接続先の変更（ADR-0056）。**これまで入り直す手段が無かった。** 併せて画面の文言を直し、シャッフル／リピートをアイコンにした。**配らずに次版へ送った**（下の不具合が入っていたため） |
| 1.4.0 | 2026-08-13 | HR バッジを Windows にも出す。**フォルダから曲を選ぶと落ちる不具合を直した**（ADR-0057。1.3.0 に入っていた）。**配らずに次版へ送った**（下の絵柄の不具合が入っていたため） |
| 1.4.1 | 2026-08-13 | 「シャッフル + 全曲リピート」の絵柄が一色の四角になっていたのを直した（ADR-0019 の追記）。併せて `probeIcons` で絵柄を目視できるようにした |
| 1.5.0 | 2026-08-13 | アーティスト・アルバム・フォルダ・プレイリストの見出しから「再生」「シャッフル」を対で行えるようにした（ADR-0058）。フォルダはルート（すべて）にも置き、**全曲シャッフルの入口**になる |
| 1.5.1 | 2026-08-13 | **配布物を難読化した**（ADR-0060）。50.6 → 35.7 MB（展開後 128 → 112 MB）。機能の変更は無い |
| 1.6.0 | 2026-09-02 | 設定の面に「ライブラリ」の節を作り、**手で取り込み直せる**ようにした（ADR-0061）。**画面は未目視**（曲を足さないと確かめられないため） |
| 1.7.0 | 2026-09-14 | **再生キューの面**（ADR-0062）。再生バーの下に敷き、アルバムごとに区切って並べる。行を押すとその曲へ飛ぶ。**Windows 版で初めてジャケットを出す**（Coil を入れず OkHttp + skiko）。併せて**シャッフルは一周ごとに順を組み直し**（ADR-0063）、**末尾の曲で ⏭ が押せなくなる不具合**を直した（ADR-0064）。**開け閉めで画面がちらつく不具合があり、1.7.1 で直した** |
| 1.7.1 | 2026-09-14 | **キューの開け閉めで画面がちらつくのを直した**（ADR-0065）。窓を伸ばすのをやめ、面のぶん一覧が縮む形にした。代わりに**窓の大きさを覚える**ので、一度広げれば次からその大きさで開く |
| 1.7.2 | 2026-09-14 | **コンプレッサーを深く掛けるほど音が小さくなるのを直した**（ADR-0066）。26 dB 潰して 6 dB しか戻していなかった。実測 −12.0 dB → ±2 dB。**DSP は共有なので Android にも同じ不具合がある**（あちらは 1.6.0 のままで未配布） |
| 1.8.0 | 2026-12-11 | **GitHub Releases からの初めての配布**（ADR-0075）。Android と Windows を同じ Release に入れた（版は独立のまま。ADR-0078）。**ライセンスを PolyForm Noncommercial 1.0.0 へ**（ADR-0077。商用は個別相談）。**Android にオフライン再生**（ADR-0076）。壊れた音声キャッシュの検出と落とし直し（ADR-0073）。**難読化と縮小を外した**ので APK は 3.12 → 16.24 MB、インストーラは 37.5 → 51.0 MB（ADR-0074 決定6）。**更新経路は 1.9.0 を出した後に実証**（下記） |
| 1.9.0 | 2026-12-11 | **落としてきた音楽ファイルの既定アプリとして使える**ようにした（ADR-0079）。既存ツリーに一切触らず、**一覧にも出さず**、その場でのみ鳴る。EQ と VEFX は全部効く（決定10）。Windows は**単一起動**にしてから関連付けた（決定7。関連付けはインストーラで選ばせる・既定は入れない）。**1.8.0 を入れた状態からの更新を確かめるための版でもある**（1.8.0 では最新と最新が同じで更新経路を踏めなかった）。**2026-12-11 に 1.8.0 → 1.9.0 の更新が画面から通った** — 認証なしで `releases/latest` を読み、資産名から版を解決し（ADR-0078）、落とした installer の照合値が `SHA256SUMS` と一致した。**ADR-0075 以来の「未検証」が解消** |
| 1.9.1 | 2026-12-11 | **Windows だけ。** 出所を選ぶ前に開かれた1曲でも、**再生画面を出す**ようにした（ADR-0080）。1.9.0 は再生だけして画面を送っておらず、**選択画面やログイン画面のまま鳴っていた**（ADR-0079 決定11 が Windows で効いていなかった）。鳴らせなかった理由も一覧画面でしか出ておらず、そこから開くと無言だった。**関連付けを入れた利用者の最初のダブルクリックは出所が必ず未選択なので、100% 踏む経路だった。** 振り分けと同じ鍵で直列化した（鍵を外すと試験が落ちることを確認済み）。**Android は変えないので 1.9.0 のまま**（`releases/latest` は1件しか返さないので、**1.9.0 の APK を同じ Release に置いた** — 置かないと古い Android が更新を知る手立てを失う）。**2026-12-12 に画面を目視して問題なし。** 併せて **1.9.0 の関連付け（エクスプローラからのダブルクリック）とキュー差し替えの見え方も確認済み** |
| 1.9.2 | 2026-12-16 | **Windows だけ。** 2つ。**(1) 1 秒未満の音源で「音源を読み取れませんでした。取り直しても直りません。」と出て、2 回鳴っていた**のを直した（ADR-0081）。鳴り終わりの検算が**デバイスが鳴らしたフレームと音源の総フレームを比べて**おり、読み切った瞬間にはリングバッファに 500ms 残っているので、**長さが 1.0 秒を下回ると必ず誤判定していた**（単位も違った）。音源から読めたフレームで測るようにし、捨てるものが無いときは鳴らし直さないようにした。同じ 0.6 秒の FLAC で前後を比較済み（修正前 `[cache]` 4 行＋2 回再生 → 修正後 0 行）。**(2) 配布物でも記録を残す**ようにした（ADR-0082）。それまで配布物からは何も取れず（jpackage が標準出力を捨て、同梱 JRE に `java.exe` が無い）、(1) の原因は**配布物を分解して手元の JDK から起動し直して**やっと掴めた。`%LOCALAPPDATA%\NutPlayer\logs` に **1 起動 1 本・新しい順に 5 本**。標準は `ERROR`/`WARN`＋起動・出所・出力機器・更新確認、**調査用は全部**（設定のトグルで**押した瞬間に**切り替わる）。**トークン・パスワード・サーバのユーザ名は伏せる**（曲名とパスは残す）。**Android は変えないので 1.9.0 のまま**（`releases/latest` は1件しか返さないので、**1.9.0 の APK を同じ Release に置いた**。照合値も 1.9.1 のときと同一）。インストーラ 51.1 MB（展開後 129 MB）。**配布物で記録が取れることを確認済み** — 1行目に `PRODUCT [NutPlayer 1.9.2, …\Programs\NutPlayer\NutPlayer.exe]` が出た |
| 1.9.3 | 2026-12-17 | **Windows だけ。** 3つ。**(1) 外から開いた1曲が、窓が出る前に鳴り始めていた**のを直した（ADR-0084）。`controller().play()` まで済ませてから画面を切り替えていたので、**「起動しています…」のまま音が出ていた。**整える／鳴らすを割り、**窓の1枚目を描いてから**鳴らすようにした（`withFrameNanos` を2回待つ。固定時間では待たない）。**窓のハンドルでは順序を測れない**と分かったので、調査用の行（`OPEN [画面=…]` / `OPEN [鳴らし始めた]`）を足して測った — 窓 +1885ms → 画面 +2939ms → 鳴らす +2940ms。**整わなくても画面は送る**（ADR-0080 決定5 を壊さないため。ADR-0084 決定3 の一文は撤回）。**(2) ログの `AUDIO` 行に、機器が受け取っている形式を併記**するようにした（ADR-0083）。1.9.2 で足した「レートが食い違ったら警告」は**要求値どうしを比べていて一生出ない検査**だった。比べる相手を機器側へ直し、**変換は警告にせず**（設定由来の正常な状態）、**ビットパーフェクトを要求して成立していないときだけ**警告する。併せて **ADR-0081 の宿題を実測で閉じた** — 音程はズレない（48kHz のエンジンへ 44.1k と 96k を流して、どちらもきっちり 10 秒。差 0.19 秒）。**(3) ログを本数ではなく直近30日で残す**ようにした（ADR-0085）。5本だと**残る期間が使い方に左右され**、1日に何度も起動すると半日も残らなかった。日付は**ファイル名から**取る（更新時刻はコピーや zip で変わる）。**日付として読めない `.log` は消さない。**設定画面は文言を直し（「記録」→「ログ」ほか）、トグルの右に**いまの組（「標準」/「調査用」）**を出すようにした。砂場で **29 日前は残り 30 日前は消える**ことを確認。**画面に `**` がそのまま出ていた2か所**も直した（Compose の `Text` は Markdown を解釈しない）。**Android は変えないので 1.9.0 のまま。** **2026-12-17 に設定画面を目視済み。** インストーラ 51.1 MB（展開後 129 MB）。**配布物を入れて動かし、順序を確認済み** — 窓 +2576ms → `OPEN [画面=Ready, 整った=true]` +3593ms → `OPEN [鳴らし始めた]` +3594ms → `AUDIO [...]` +3702ms。同じ起動で **0.6 秒の音源に `CACHE` の警告が出ない**ことも確認（ADR-0081 の直りが配布物でも効いている）。`releases/latest` は `v1.9.3` を返し、資産名から Windows 1.9.3 / Android 1.9.0 を解決できた。**APK の照合値は 1.9.1 のときと同一。** |
