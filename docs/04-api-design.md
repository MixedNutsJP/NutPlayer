# 04. API 設計

Android クライアント **NutPlayer** と サーバ **nutplayer-api** の唯一の契約。
サーバ実装は別担当。本書に無いものをクライアントは前提にしない。

- ベース URL: `https://<公開ドメイン>`（HTTPS / Let's Encrypt。Cloudflare Tunnel 経由）
  **具体の値は書かない**（→ [ADR-0074](adr/0074-make-the-repository-publishable.md) 決定4）。
  アプリにも焼き込まない（→ [ADR-0022](adr/0022-do-not-bake-in-the-server-url.md)）
- プレフィックス: `/api/v1`
- 文字コード: UTF-8
- 日時: ISO 8601（例 `2026-07-31T05:12:33.284Z`）

---

## 1. 前提と実測値

音源は整備済み。**ファイルには一切手を加えないこと**
（NAS の SMB 共有を正本としてサーバへ同期済み）。

```
<配信ルート>/Music   2,035 ファイル / 84.7 GB
  FLAC 約1,760 / MP3 約270
  ハイレゾ 330曲 (96/24: 230、48/24: 67、44.1/24: 32、88.2/24: 1)
  平均 47.9 MB/曲、平均ビットレート 約1.4 Mbps

階層  第1階層（シリーズ）→ 第2階層 → 曲
集約  series 45 / album_artist 71 / album_id 204 / artist 約210
ジャケット  埋め込み PICTURE（最大2MB程度）。画像ファイルは実質存在しない
```

集約の数値は **2026-08-01 に稼働中の API から全件取得して再計測したもの**
（本書の初版はタグ整備前の NAS スキャン値「44 / 72 / 199」を載せていた）。
**契約には影響しない参考値**。

### 階層の意味が一定でない（重要）

第2階層はアルバム名のこともユニット名のこともある。

```
欅坂46/永遠より長い一瞬…/     ← アルバム
ラブライブ/μ's/                ← ユニット。配下に複数アルバムが同居
けいおん/放課後ティータイム/    ← ユニット
```

**アルバムの正はタグ、フォルダは補助。**

| 論理項目 | 取得元 |
|---|---|
| `album_artist` | `ALBUMARTIST` タグ（整備済みで欠落ゼロ） |
| `series` | 第1階層フォルダ名 |
| `album` | `ALBUM` タグ、無ければ第2階層フォルダ名 |
| `artist` | `ARTIST` タグ（曲ごとの実演者。声優連名を含む） |

アーティスト一覧は **`album_artist` で作る**こと。`artist` で集約すると
「星井美希 (長谷川明子), 高槻やよい (仁後真耶子), …」が1アーティストとして並ぶ。

---

## 2. 認証（会員制）

本システムは**会員のみが利用できる**。未認証のリクエストは全て 401 を返す。
アカウントの発行・停止は **NutStream 側の管理 CLI と招待 URL** で行い、
NutPlayer に登録機能は持たない。招待からの登録も**ブラウザで完結**し、
アプリはワンタイムコードをセッションへ交換するだけ（§2.6）。
NutStream のアカウントは NutBox とは**別管理**で、NutBox の認証情報では入れない
（2026-07-31 サーバ側 ADR-0009 による。API の形状には影響しない）。

### 2.1 トークン方式

**アクセストークン（短命） + リフレッシュトークン（長命・ローテーション）** の2本立て。

| トークン | 有効期間 | 用途 | 保存場所（クライアント） |
|---|---|---|---|
| アクセストークン | 1時間 | 全 API リクエストの `Authorization` ヘッダ | EncryptedSharedPreferences |
| リフレッシュトークン | 90日 | アクセストークンの再発行 | EncryptedSharedPreferences |

単一の長命トークンにしない理由は [ADR-0008](adr/0008-membership-and-token-lifecycle.md) を参照。
要点は**失効を成立させるため**で、退会・端末紛失時にリフレッシュトークンを無効化すれば、
遅くとも1時間でアクセスが遮断される。

#### トークンは不透明（opaque）として扱う ― 確認済み

**サーバはアクセストークンの形式を自由に選んでよい。** JWT でも不透明ランダムでも構わない。
クライアントはトークンを**解釈しない**ことを実装で保証している。

```
保存        EncryptedSharedPreferences に文字列としてそのまま
送信        Authorization: Bearer <token> と前置するのみ
形式検証    無し。npa_ 等の接頭辞判定も、JWT のデコードも行わない
```

ただし1点だけ依存がある。**クライアントは有効期限を応答の `expires_in` から算出する**
（JWT の `exp` クレームは見ない）。`expires_in` は実際の期限と一致させること。

本文中の `npa_xxxxxxxx` は例示であり、接頭辞を要求するものではない。

### 2.2 POST /api/v1/auth/login

```jsonc
// Request
{ "username": "tukasa", "password": "...", "device_name": "Pixel 9" }

// 200
{
  "access_token": "npa_xxxxxxxx",
  "refresh_token": "npr_yyyyyyyy",
  "expires_in": 3600,
  "user": {
    "id": 1,
    "username": "tukasa",
    "display_name": "tukasa",
    "permissions": ["music.read"]
  }
}
```

| 状況 | 応答 |
|---|---|
| 認証失敗 | 401 `invalid_credentials` |
| アカウント停止中 | 403 `account_disabled` |
| 音楽ライブラリの利用権なし | 403 `forbidden` |

**ブルートフォース対策としてレート制限を設けること**（同一 IP / 同一ユーザ名で
一定回数失敗したら 429）。失敗応答で「ユーザ名が存在しない」と
「パスワードが違う」を区別しないこと。

### 2.3 POST /api/v1/auth/refresh

```jsonc
// Request
{ "refresh_token": "npr_yyyyyyyy" }

// 200 — リフレッシュトークンもローテーションして返す
{ "access_token": "npa_zzzzzzzz", "refresh_token": "npr_wwwwwwww", "expires_in": 3600 }
```

- 使用済みのリフレッシュトークンは**即座に無効化する**（再利用検知）
- 無効・期限切れの場合は 401 `invalid_refresh_token` を返す。
  クライアントはログイン画面へ戻る

### 2.4 POST /api/v1/auth/logout

```jsonc
// Request
{ "refresh_token": "npr_yyyyyyyy" }
// 204 No Content
```

該当リフレッシュトークンを無効化する。冪等とし、無効なトークンでも 204 を返す。

### 2.5 GET /api/v1/auth/me

```jsonc
// 200
{ "id": 1, "username": "tukasa", "display_name": "tukasa", "permissions": ["music.read"] }
```

起動時のセッション有効性確認に使う。

### 2.6 POST /api/v1/auth/exchange（招待からの引き継ぎ）

利用者は招待 URL `…/invite/?t=<招待トークン>` を**ブラウザで**開いて登録する。
登録が終わると受諾ページが deep link でアプリを起こす。

```
nutplayer://login?code=<ワンタイムコード>&server=<パーセント符号化した接続先>
```

| クエリ | 説明 |
|---|---|
| `code` | ワンタイムコード。5分・一回限り |
| `server` | 接続先。**スキームとホストまで**（`/api/v1` も末尾スラッシュも含めない）。https のみ。**パーセント符号化する** |

アプリはこのコードを**通常のセッションへ交換する**。

`server` は**新規インストールの端末で交換先を決められない問題**への対応として
v1.1.0 で追加した（→ [ADR-0028](adr/0028-accept-the-server-url-from-the-invite-link.md)）。
サーバ側は設定値 `public_base_url` から出力する。

**符号化は必須。** 符号化されていない `://` を含む URI は
`java.net.URI` の解析に失敗し、**コードごと読めなくなる**。
アプリは `URLDecoder` で復号するため、`+` は `%2B` として送ること（空白と解釈される）。

`server` は任意で、**無くても従来どおり動く**。1.0.0 のクライアントは
知らないクエリを無視するため、サーバ側を先に変更しても壊れない。

受け取り側は https 必須・資格情報なしを検査し、**接続先が未設定のときだけ**、
ホスト名を利用者に見せて確認したうえで採用する。

```jsonc
// Request — Authorization ヘッダは不要
{ "code": "<ワンタイムコード>" }

// 200 — /auth/login と完全に同一形状
{
  "access_token": "npa_xxxxxxxx",
  "refresh_token": "npr_yyyyyyyy",
  "expires_in": 3600,
  "user": {
    "id": 1,
    "username": "tukasa",
    "display_name": "tukasa",
    "permissions": ["music.read"]
  }
}
```

| 状況 | 応答 |
|---|---|
| 無効・期限切れ・使用済み | 401 `invalid_handoff_code` |

| メソッド・パス | リクエスト | 成功 | 失敗 |
|---|---|---|---|
| `POST /api/v1/auth/exchange` | `{ code }` | `{ access_token, refresh_token, expires_in, user{…} }` | `401 invalid_handoff_code` |

**コードは発行から5分・1回限り。** サーバは sha256 で保存し、交換した時点で無効化する。
クライアントは**再試行しない**（2回目は必ず 401 になる）。
失効した場合の復帰手段は「招待ページを開き直す」のみ。

`code` を**クエリ文字列ではなくボディで受けること。** §2.8 のトークンと同じ理由で、
クエリに載せると nginx のアクセスログとクライアントの HTTP ログに残る。

**アプリに登録画面は持たない。** 登録はブラウザで完結し、
アプリが受け持つのはこの交換の1回だけ。
交換後は通常のセッション（access 1時間 / refresh 90日ローテーション）として扱い、
§2.3 のリフレッシュがそのまま効く。

スキーム `nutplayer://login` は**サーバが URL を組み立てる**ため、
変更する場合は両者で合わせること。

→ [ADR-0021](adr/0021-hand-off-login-from-browser.md)、
[ADR-0028](adr/0028-accept-the-server-url-from-the-invite-link.md)

### 2.7 権限

| 権限 | 意味 |
|---|---|
| `music.read` | ライブラリ閲覧とストリーミング。**これが無い会員は 403** |

将来 `music.download` 等を追加できるよう配列で持つ。

### 2.8 実装上の注意

- 資格情報は NutStream 独自のストア（`music.accounts`）で完結させ、
  NutBox の `users` テーブルは**参照しない**。**セッション Cookie も使わない**
- 既存の `/api/media/token` → `/api/m/s/<token>` 経路は Referer・player_key・
  `no-store`・5秒ルールでネイティブクライアントを弾く設計のため**流用しない**
- パスワードのハッシュ方式は NutStream 側で選定する（現行 Werkzeug scrypt）。
  **認証バックエンドはクライアントから不可視**であり、差し替えても本契約は変わらない
- `/api/v1/stream/{id}` も認証必須。**トークンをクエリ文字列に載せないこと**
  （nginx のアクセスログに残る）。`Authorization` ヘッダで受ける

---

## 3. エラー形式

全エンドポイント共通。

```jsonc
{ "error": { "code": "not_found", "message": "track 9999 は存在しません" } }
```

| HTTP | `code` | クライアントの扱い |
|---|---|---|
| 400 | `bad_request` | `AppError.Unexpected` |
| 401 | `unauthorized` / `invalid_credentials` / `invalid_refresh_token` | `AppError.Unauthorized` → リフレッシュを1回試行し、失敗ならログイン画面へ |
| 401 | `invalid_handoff_code` | `AppError.Unauthorized`。**専用の型は作らない**。文言だけ引き継ぎ側で差し替える（→ [ADR-0021](adr/0021-hand-off-login-from-browser.md)） |
| 403 | `forbidden` / `account_disabled` | `AppError.Forbidden` → 理由を表示しログアウト |
| 404 | `not_found` | `AppError.NotFound` |
| 429 | `rate_limited` | `AppError.RateLimited` → 待機を促す |
| 5xx | `server_error` | `AppError.Server` |

---

## 4. ライブラリ

### GET /api/v1/sync

**クライアントが主に使うのはこれ。** トラックを単一の真実とし、
アルバム・アーティストは端末側で導出する（→ [05. データモデル](05-data-model.md) §1）。

| クエリ | 型 | 既定 | 説明 |
|---|---|---|---|
| `since` | `string?` | なし | 省略時は全件。指定時は `updated_at > since` |
| `limit` | `int` | 1000 | 1ページの最大件数。**1000 を超える値は 400 `bad_request`**（2026-08-12 に `limit=2000` で実測。→ [ADR-0041](adr/0041-connect-desktop-to-the-real-server.md)） |

```jsonc
// 200
{
  "server_time": "2026-07-31T05:12:33.284Z",
  "has_more": false,
  "next_since": null,          // has_more が true のとき、次ページに渡す値
  "deleted_ids": [1204, 1205],
  "tracks": [
    {
      "id": 1,
      "title": "ひらがなけやき",
      "artist": "けやき坂46",
      "album_id": "3f2a1c9e5b7d4a10",
      "album": "真っ白なものは汚したくなる (Complete Edition)",
      "album_artist": "欅坂46",
      "series": "欅坂46",
      "rel_path": "欅坂46/真っ白なものは汚したくなる (Complete Edition)/07 ひらがなけやき.flac",
      "disc_no": 1,
      "track_no": 7,
      "year": 2017,
      "duration": 284.3,
      "codec": "flac",
      "sample_rate": 96000,
      "bit_depth": 24,
      "channels": 2,
      "bitrate": 2810,
      "has_art": true
    }
  ]
}
```

- `server_time` はクライアントが**次回の同期**で `since` に使う。**端末時計を使わせない**
- `next_since` は**同一同期内のページ送り**に使う。`has_more` が true のとき必須。
  クライアントは `since=next_since` で次を要求する。
  `updated_at` の昇順で返し、`next_since` は最後の要素の `updated_at` とすること。
  **`since` を進めずに `offset` で送ると、ページング中の更新で取りこぼす**
- 同一 `updated_at` が `limit` 件を超えると進まなくなるため、
  タイブレークに `id` を併用するか、`updated_at` にマイクロ秒精度を持たせること
- `album_id` は **内容から決まる安定した文字列**にすること
  （例 `md5(album_artist + "\x1f" + album)` の先頭16桁）。
  連番だと再スキャンで ID が変わり、端末キャッシュとジャケットキャッシュが壊れる
- `artist` は null 可。`album_artist` / `album` / `series` / `title` / `rel_path` は必須
- **`rel_path` は音源ルートからの相対パス。** 区切りは `/`、**先頭に `/` を付けない**。
  絶対パス（`/storage/...`）を返さないこと。サーバ側の配置はクライアントの関心事ではない
- **`rel_path` を正規化しない。** 実ファイル名をそのまま返す。
  NFKC を掛けると `μ's` `☆` `≡` が別文字に潰れる（→ [ADR-0004](adr/0004-avoid-nfkc-normalization.md)）

`rel_path` はクライアントが2つの用途に使う。

| 用途 | 内容 |
|---|---|
| M3U のエクスポート | プレイリストを他アプリでも読める形で書き出す |
| フォルダ表示 | `/` で分割して階層を組み立てる。**階層用のエンドポイントは要らない** |

実測で平均 69 バイト、全 2,035 曲で 137 KB の増分（→ [08](08-playlist-and-m3u.md)）。

### GET /api/v1/tracks/{id}

単一トラック。応答は `sync` の `tracks[]` 要素と同一形式。

### GET /api/v1/artists

```jsonc
[{ "album_artist": "μ's", "series": "ラブライブ", "album_count": 12, "track_count": 78 }]
```

### GET /api/v1/albums

| クエリ | 型 | 説明 |
|---|---|---|
| `album_artist` | `string?` | 絞り込み |
| `series` | `string?` | 絞り込み |
| `offset` / `limit` | `int` | ページング |

```jsonc
[{
  "id": "3f2a1c9e5b7d4a10", "album": "…", "album_artist": "欅坂46", "series": "欅坂46",
  "year": 2017, "track_count": 15, "disc_total": 2, "has_art": true,
  "max_sample_rate": 96000, "max_bit_depth": 24
}]
```

### GET /api/v1/albums/{album_id}

アルバム情報 + `tracks[]`（`disc_no`, `track_no` 昇順）。

### GET /api/v1/search

| クエリ | 型 |
|---|---|
| `q` | `string` |
| `limit` | `int`（既定 50） |

```jsonc
{ "artists": [...], "albums": [...], "tracks": [...] }
```

> `/artists` `/albums` `/albums/{id}` `/search` は v1 のクライアントでは使わない。
> サーバ側の確認と将来の機能拡張のために定義しておく。

---

## 5. ジャケット

### GET /api/v1/cover/{album_id}

| クエリ | 値 | 既定 |
|---|---|---|
| `size` | `128` / `512` / `original` | `512` |

- 応答: `image/jpeg`
- スキャン時に埋め込み PICTURE を抽出し
  `/var/cache/nutplayer/covers/{album_id}_{size}.jpg` にキャッシュする
- **`Cache-Control: public, max-age=31536000, immutable` を付ける**
  （`album_id` が内容依存なので安全）。`ETag` も付ける
- 画像を持たないアルバムは 404 を返す（クライアントは代替表示に切り替える）

---

## 6. ストリーミング（最重要）

### GET /api/v1/stream/{track_id}

| クエリ | 説明 |
|---|---|
| `quality` | 任意。`origin`（既定・原音）/ `middle`（mp3 320k）/ `low`（mp3 256k）。未対応値は 400 `bad_request` |

クライアントは既定で **FLAC を無変換で受け取る**
（→ [ADR-0002](adr/0002-serve-flac-without-transcoding.md)）。

#### quality（v7 で追加）

**省略時は `origin`。後方互換なので、付けなければ従来どおり原音が返る。**

| 値 | 内容 | 1曲あたり |
|---|---|---|
| `origin` | 原音（FLAC / MP3 を無変換）＝**既定** | HR 100〜160MB / CD-FLAC 30〜60MB |
| `middle` | mp3 320kbps | 10〜12MB |
| `low` | mp3 256kbps | 8〜10MB |

`middle` / `low` は**事前生成した実体ファイル**である。動的変換ではないため、
**Range/206 とシークが原音とまったく同じに効く**。下の必須要件5が
「変換ストリームはシークできない」と言っているのは動的変換の話で、こちらは該当しない。

**クライアントは `quality` からコーデックを決め打ちしてはいけない。**
variant 未生成の曲、および原本が mp3 の曲は、`middle` / `low` を指定しても
**原音（`audio/flac` または `audio/mpeg`）にフォールバックする**。
判別は Content-Type と中身で行う（→ [ADR-0025](adr/0025-choose-stream-quality-by-network.md)）。

クライアントは接続が非従量なら `origin`、従量なら設定した音質を送る。
**`origin` のときはクエリ自体を付けない**（音声キャッシュの鍵が URL 文字列のため）。

以前ここに置いていた `format` / `bitrate` は、実装されないまま `quality` に置き換わった。

#### 必須要件

1. **`X-Accel-Redirect` で nginx に委譲すること。** Python がバイト列に触れてはいけない。
   現行 NutBox の `media_streamer.py` は 4KB ずつ Python のジェネレータで流しており、
   40MB の FLAC で1万回ループする。ホストは他に20以上のコンテナが動いている

   ```python
   resp = make_response("")
   resp.headers["X-Accel-Redirect"] = f"/_music/{quote(rel_path)}"
   resp.headers["Content-Type"] = mime
   return resp
   ```
   ```nginx
   location /_music/ { internal; alias <配信ルート>/Music/; }
   ```

2. **Range に 206 で応答すること。** nginx に委譲すれば自動的に満たされる。
   満たされないと ExoPlayer のシークが動作しない

   **Windows 版はこれに全面的に依存する。** 1曲を落とし切らずに
   Range で少しずつデコーダへ食わせている（→ [ADR-0043](adr/0043-feed-the-decoder-with-http-range.md)）。
   206 が返らなくなると、鳴り出すまでの待ちが 0.5 秒から**25 秒に戻る**。
   `Content-Range` の `/<total>` も曲全体の大きさを知るために読んでいる

   ```
   # 2026-08-12 実測
   Range: bytes=0-1023
   → 206 / Content-Range: bytes 0-1023/84327980
   ```

3. **`Cache-Control: no-store` を付けないこと。**
   Media3 の `CacheDataSource` とオフライン DL が機能しなくなる。
   `private, max-age=0` 程度に留める

4. **Referer / User-Agent / player_key による遮断を入れないこと。**
   ExoPlayer は Referer を送らない

5. `format=opus` を実装する場合、変換ストリームは Content-Length 不明で
   シークできない点に注意する

---

## 7. サーバ内部設計（参考）

クライアントの契約ではないが、性能と正しさに直結するため記す。

### tracks テーブル

```sql
CREATE SCHEMA IF NOT EXISTS music;

CREATE TABLE music.tracks (
  id             BIGSERIAL PRIMARY KEY,
  rel_path       TEXT NOT NULL UNIQUE,
  file_size      BIGINT NOT NULL,
  mtime          DOUBLE PRECISION NOT NULL,
  audio_md5      TEXT,

  title          TEXT NOT NULL,
  artist         TEXT,
  album_artist   TEXT NOT NULL,
  album          TEXT NOT NULL,
  series         TEXT NOT NULL,
  track_no       INTEGER,  track_total INTEGER,
  disc_no        INTEGER,  disc_total  INTEGER,
  year           INTEGER,

  duration       REAL NOT NULL,
  codec          TEXT NOT NULL,
  sample_rate    INTEGER NOT NULL,
  bit_depth      INTEGER,
  channels       INTEGER NOT NULL,
  bitrate        INTEGER,
  has_art        BOOLEAN NOT NULL DEFAULT FALSE,

  title_norm     TEXT NOT NULL,
  album_norm     TEXT NOT NULL,
  artist_norm    TEXT NOT NULL,

  scanned_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ON music.tracks (album_artist, album, disc_no, track_no);
CREATE INDEX ON music.tracks (series);
CREATE INDEX ON music.tracks (updated_at);
```

既存 NutBox のテーブルには触れない。`albums` / `artists` は実テーブルを作らず集約で返してよい。

### スキャナ

- **mutagen を使う。ffprobe を1ファイル1プロセスで回さないこと。**
  2,035曲で数分 vs 30秒
- `rel_path + file_size + mtime` が一致するものは再解析しない
- 起動時 + `POST /api/v1/admin/rescan` + 任意で定期実行
- 参考実装が `tools/nas_lib.py` にある。`read_tags` / `split_numeric` /
  `normalize_text` はそのまま流用できる

### 文字列正規化（クライアントと必ず揃える）

```
1. Unicode NFC
2. 全角英数 → 半角      U+FF10-19, U+FF21-3A, U+FF41-5A
3. 全角スペース U+3000 → 半角スペース
4. 全角ハイフン U+FF0D → U+002D
5. チルダ ~ (U+007E) / 〜 (U+301C) → 〜 (U+FF5E) に統一
6. 小文字化
```

**NFKC を使わないこと。** `μ's` の μ、`☆`、`≡`、`♰` が壊れる
（→ [ADR-0004](adr/0004-avoid-nfkc-normalization.md)）。

---

## 8. やってはいけないこと

- 音声ファイルの書き換え（タグ整備は完了済み。再取得・再変換も不要）
- 既存 NutBox `app.py`（4,661行、本番稼働中）への機能追加
- 既存のブラウザ用ストリーミング経路（`/api/media/token`, `/api/m/s/`）の改変
- `media_streamer.py` の `active_tokens`（プロセス内 dict）に依存する設計。
  再起動で消え、ワーカー複数化で破綻する

---

## 9. 受け入れ確認

```bash
# 0. 会員制が成立している
curl -s -o /dev/null -w '%{http_code}\n' .../api/v1/sync            # → 401
curl -s -X POST .../api/v1/auth/login -d '{"username":"x","password":"y"}' \
  -H 'Content-Type: application/json' | jq -r '.error.code'          # → invalid_credentials
# ユーザ名の存在有無で応答が変わらないこと
# リフレッシュトークンを2回使うと2回目が 401 になること（再利用検知）

# 1. Range が 206 を返し、no-store が付いていない
curl -I -H "Authorization: Bearer $TOKEN" -H "Range: bytes=0-1023" \
  https://<公開ドメイン>/api/v1/stream/1
# → HTTP/1.1 206 Partial Content / Content-Range: bytes 0-1023/…

# 2. 集約が正しい（声優連名が混ざっていないこと）
curl -H "Authorization: Bearer $TOKEN" .../api/v1/artists | jq 'length'   # → 72 前後
curl -H "Authorization: Bearer $TOKEN" .../api/v1/albums  | jq 'length'   # → 199 前後
curl -H "Authorization: Bearer $TOKEN" .../api/v1/artists \
  | jq '.[] | select(.album_artist | contains(","))'                       # → 空

# 3. 差分同期が動く
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=5" | jq '.server_time, .has_more'
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?since=<server_time>" | jq '.tracks | length'
# → 2回目は 0 件

# 4. Python がバイトを触っていない
# → nginx のアクセスログに X-Accel-Redirect 由来の内部リクエストが出ること
```

---

## 7. アプリ更新（v1.2.0 で追加 / v1.3 で Windows 対応）

> **2026-12-11 以降、クライアントはこの節の口を呼びません**
> （→ [ADR-0075](adr/0075-ship-from-github-and-keep-the-decision-record-local.md) 決定5）。
>
> 配布物と自動更新は **GitHub Releases** に一本化しました。
> `/api/v1/app/latest` と `/api/v1/app/download` は**こちらから叩かなくなります。**
>
> **サーバ側で消す必要はありません。** 止めるかどうかはサーバの判断で、
> 本書はクライアントとの契約なので、**こちらが使わなくなったことだけを記します。**
> 以下は、その口が何を約束していたかの記録として残します。

自前配布のため Play の更新経路が無い。**配布物と版情報を NutStream が配る**
（→ [ADR-0031](adr/0031-update-the-app-from-the-server.md) /
[ADR-0054](adr/0054-update-windows-from-the-server.md)）。
認証は既存の Bearer（`music.read`）で、新しい認証方式は無い。

### 配布物は2種類ある

**Android の APK と Windows のインストーラは別物**として配る。
版も配布経路も独立していて、片方を上げてももう片方は上がらない。

| `platform` | 実体 | Content-Type |
|---|---|---|
| `android`（既定） | `NutPlayer_v<version>.apk` | `application/vnd.android.package-archive` |
| `windows` | `NutPlayer_v<version>_setup.exe` | `application/octet-stream` |

**`platform` を省いたら `android`。** 既存のクライアント（v1.3.0 以前の
Android 版）はこの引数を送らないので、省略時の挙動を変えると壊れる。

未知の値（`ios` など）は **400 `bad_request`**。黙って android を返さない。
返してしまうと、Windows 版が APK を掴んで「壊れたインストーラ」を実行しうる。

### GET /api/v1/app/latest?platform=android|windows

```jsonc
// 200
{
  "platform": "windows",      // 必須。**要求と同じ値を返すこと**
  "version_code": 10200,      // 必須。比較はこの値だけで行う
  "version_name": "1.2.0",    // 必須。表示専用
  "notes": "…",               // 任意
  "sha256": "…",              // 任意。破損検出に使う
  "size_bytes": 3300000       // 任意。進捗表示に使う
}
```

**`platform` を必ず返してください。** クライアントは要求した値と突き合わせ、
**違えば「更新なし」として何もしません。**

理由は、`platform` を知らないサーバがこの引数を**黙って無視する**ためです。
無視されると Windows 版が **APK の版情報を受け取り**、
「更新があります」と出したうえで APK を `setup.exe` として実行しに行きます。
`sha256` も `size_bytes` も APK のものとして正しいので、**照合では気づけません。**

応答が自分の素性を名乗れば、この取り違えは構造的に起きません。

**未公開時は 404 `not_found`。** クライアントはこれを失敗ではなく
「更新なし」として扱う（利用者に赤字を出さない）。
**片方だけ公開されている状態は正常**で、Windows 版が未公開なら
`?platform=windows` だけが 404 になる。

`version_name` は表示専用で、比較には使わない。**文字列比較では
`1.10.0 < 1.9.0` になる**ため、判定は `version_code` の整数比較のみ。

### GET /api/v1/app/download?platform=android|windows

配布物をそのまま返す。空ボディ 200 + `X-Accel-Redirect` で nginx へ委譲する
（音声と同じ経路）。未公開時は 404。
Range/206 は nginx 委譲で自動的に満たされる。

**`latest` と `download` は同じ `platform` で揃っていること。**
`latest` が返した `sha256` と、`download` が返すバイトの実測が
食い違ってはならない（クライアントは照合して、違えば入れない）。

### 版の一致

`version_code` は配布物の実体と一致していなければならない。ずれると
「更新があると出るのに、入れても版が変わらない」状態になる。

**どちらの `platform` でも、版は配布物そのものから読む。**
手で書き写す経路を作らないこと。ここが構造的に版ずれを防いでいる。

| | 読み取り元 | `version_code` の作り方 |
|---|---|---|
| android | APK の `AndroidManifest.xml`（バイナリXML） | そこに書かれている整数をそのまま |
| windows | setup.exe の VersionInfo（`FileVersion` / `ProductVersion`） | `x.y.z` を **100 進の位取り**で畳む |

Windows の実行ファイルには整数の版が無いので、`x.y.z` から導出する。

```
version_code = Σ part[i] × 100^(n-1-i)

1.0.0    → 1×100² + 0×100¹ + 0 → 10000
1.2.3    → 1×100² + 2×100¹ + 3 → 10203
12.34.56 →                       123456
```

- 各桁は **0〜99**。外れていたら publish を失敗させる（黙って丸めない）
- Android の `versionCode` と**同じ規則**なので、クライアント側の比較は1本で済む
- `sha256` と `size_bytes` は実バイトから計算する

インストーラの VersionInfo は Inno Setup の `VersionInfoVersion` が書き込む。
クライアント側は `desktopApp/build.gradle.kts` の `desktopAppVersion` から
そこまで一本道になっており、**人が転記する箇所は無い。**
