# 09. リリースと配布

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
android/keystore.properties                          ← パスと資格情報（.gitignore 対象）
android/keystore.properties.example                  ← 書式の見本（これはコミットする）
```

`android/.gitignore` では `keystore.properties` に加えて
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

`app/build.gradle.kts` は `keystore.properties` が無ければ **署名設定そのものを作らない**。
`signingConfigs.findByName("release")` が `null` を返し、未署名 APK が出る。

**ここで失敗させない理由**は、鍵を持たない人がビルドの検証すらできなくなるから。
未署名 APK は端末に入らないので、誤って配ってしまう事故にはならない。

```
鍵あり  app/build/outputs/apk/release/app-release.apk
鍵なし  app/build/outputs/apk/release/app-release-unsigned.apk
```

## 3. まだ確認していないこと

**リリースビルドを実機で動かしていない。** これまで端末に入れたのは全て debug ビルド。

`release` は `isMinifyEnabled = true` で R8 が走る。`proguard-rules.pro` には
kotlinx.serialization と Retrofit の keep を書いてあるが、
**Room・Hilt・Media3 は各ライブラリ同梱のルール頼みで未検証**である。

配布の前に、release ビルドで最低限これを通すこと。

```
起動 → サーバ設定 → ログイン → 同期 → 再生 → EQ → プレイリスト → 招待リンク
```

**debug で動いても release で落ちるのが R8 の典型的な事故**なので、
「ビルドが通った」を「動く」と読み替えないこと。

## 4. 配布方法

未定。候補と論点は
[Windows 版プランと同じ場所](../README.md)ではなく、決まった時点でここに追記する。

現時点で分かっていること:

- 利用者は**招待した友人だけ**。Google Play で一般公開する意味がない
- すでに HTTPS のサーバと招待フロー（[ADR-0021](adr/0021-hand-off-login-from-browser.md)）がある
- `versionCode` は `1` のまま。**更新のたびに上げる運用を決める必要がある**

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

`AppSettings.SUGGESTED_SERVER_BASE_URL` は既に本番 URL を持っているが、
「ServerSetup 画面の初期値の候補。既定値ではない」という位置づけになっている。
**接続先が1つしかないアプリ**なので、これを既定値へ格上げすれば解決する見込み。
配布に着手する時点で判断する。
