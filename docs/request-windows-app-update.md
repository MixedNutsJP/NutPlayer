# 依頼: アプリ更新の配信を Windows 版にも広げる

宛先: NutStream（サーバ側）
差出: NutPlayer（クライアント側）
日付: 2026-08-13

**この文書と [04-api-design.md](04-api-design.md) §7 を渡してください。**
契約はあちらが本体で、こちらは背景と受け入れ条件です。

---

## 何をしてほしいか

`GET /api/v1/app/latest` と `GET /api/v1/app/download` に
**`platform` クエリ引数**を足し、`windows` を扱えるようにしてください。

```
GET /api/v1/app/latest?platform=windows
GET /api/v1/app/download?platform=windows
```

併せて、publish CLI が **Windows のインストーラ（`NutPlayer_v<version>_setup.exe`）**
を受け付けるようにしてください。

## なぜ要るか

Windows 版ができ、**JRE 同梱のインストーラ exe（約 50 MB）で配れる**ように
なりました。ただし Play も Store も使わない自前配布なので、Android と同じく
サーバから更新を受け取る経路が要ります。

Android 版はすでにこの仕組みで動いています（v1.2.0 から）。
**入口を増やさず、同じ2本に `platform` を足すだけ**にしたいと考えています。

## 決めてほしくないこと（すでに決まっていること）

契約の詳細は 04-api-design.md §7 に書き足してあります。要点だけ再掲します。

### 1. `platform` を省いたら `android`

**既存の Android クライアント（v1.3.0 以前）はこの引数を送りません。**
省略時の挙動を変えると、いま動いている端末の更新が壊れます。

### 2. 未知の `platform` は 400。黙って android を返さない

`ios` などが来たら `bad_request` で落としてください。
**android の APK を返してしまうと、Windows 版がそれをインストーラとして
実行しかねません。**

### 3. 版は配布物そのものから読む

ここが Android 側で一番効いている性質なので、Windows でも同じにしてください。

| | 読み取り元 | `version_code` |
|---|---|---|
| android | APK の `AndroidManifest.xml` | 書かれている整数をそのまま |
| windows | **setup.exe の VersionInfo**（`FileVersion` / `ProductVersion`） | `x.y.z` を 100 進の位取りで畳む |

```
1.0.0 → 10000     1.2.3 → 10203     12.34.56 → 123456
```

各桁は 0〜99。外れていたら **publish を失敗させてください**（黙って丸めない）。
Android の `versionCode` と同じ規則なので、クライアント側の比較は1本で済みます。

インストーラの VersionInfo は Inno Setup の `VersionInfoVersion` が書き込みます。
`NutPlayer_v1.0.0_setup.exe` なら `1.0.0` が入っています。

**ファイル名から読まないでください。** 名前は人が付け替えられるので、
中身とずれたときに気づけません。

### 4. 応答に `platform` を必ず入れる

```jsonc
{ "platform": "windows", "version_code": 10000, "version_name": "1.0.0", ... }
```

**要求した値をそのまま返してください。** クライアントは突き合わせ、
違えば「更新なし」として何もしません。

これが要る理由は、**`platform` を知らないサーバがこの引数を黙って無視する**ためです。
無視されると Windows 版が **APK の版情報を受け取り**、「更新があります」と出した
うえで APK を `setup.exe` として実行しに行きます。
`sha256` も `size_bytes` も APK のものとして正しいので、**落とした後の照合では
気づけません。**

応答が自分の素性を名乗れば、この取り違えは構造的に起きません。
クライアント側は先に実装済みで、**名乗らない応答はすでに捨てています。**
つまりこの欄が入るまで、Windows 版の更新は動きません。

### 5. `sha256` と `size_bytes` は実バイトから

クライアントは落としたあと `sha256` を照合し、**違えば実行しません。**
インストーラは任意のコードを走らせるものなので、ここは Android より重く見ています。

## 受け入れ条件

上から順に確かめられます。

1. `GET /api/v1/app/latest`（引数なし）が**いままでと同じ応答**を返す
2. `GET /api/v1/app/latest?platform=android` が 1 と同じ応答を返す
3. `GET /api/v1/app/latest?platform=windows` が、publish 済みなら
   `platform="windows"` / `version_code=10000` / `version_name="1.0.0"` を返す
   （**`platform` が欠けているとクライアントは更新なしとして扱います**）
4. Windows 版を publish していない状態では 3 が **404 `not_found`**
   （android 側は 200 のまま。**片方だけ公開は正常な状態**）
5. `GET /api/v1/app/latest?platform=ios` が **400 `bad_request`**
6. `GET /api/v1/app/download?platform=windows` が setup.exe のバイトを返し、
   `Content-Length` が 3 の `size_bytes` と一致する
7. 6 で落としたバイトの sha256 が 3 の `sha256` と一致する
8. `?platform=windows` に **Range 要求**が効く（206 が返る）
9. 版が `1.0.100` のような桁外れのインストーラを publish しようとすると失敗する

## こちらの状況

- クライアント側は**実装済みです。** サーバが未対応の間は、
  404 でも「`platform` を名乗らない応答」でも**「更新なし」として静かに扱います**
  （赤字を出しません）。安全側に倒してあるので、急がず進めてください
- **1.0.0 の publish はまだしていません。** 受け入れ確認のために置いていただくか、
  こちらから渡す形かはご都合に合わせます
- 認証は既存の Bearer（`music.read`）のまま。**新しい認証方式は要りません**

## 補足: Windows 版の配布物について

参考情報です。サーバ側で扱ううえで知っておくと楽かもしれません。

| | |
|---|---|
| 形式 | Inno Setup 製のインストーラ exe（JRE 同梱） |
| 大きさ | 約 50 MB（Android の APK は約 3 MB） |
| 版 | Android 版とは**独立**。`1.0.0` から始まります |
| 署名 | **未署名**。SmartScreen の警告が出ますが、配布経路の問題ではありません |

大きさが APK の 15 倍ほどあるので、帯域や保存量が気になる場合は
言ってください。差分配信は現時点では考えていません（更新頻度が低いため）。
