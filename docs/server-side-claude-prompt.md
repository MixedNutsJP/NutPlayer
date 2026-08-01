# サーバ側 Claude 向け指示プロンプト

> **この依頼は完了済み（2026-08-02 時点）。以下は当時の依頼文をそのまま残した記録です。**
> 本文中の「TLS 証明書 未発行」などは**依頼時点の状態**であり、現況ではありません。
> 現況は [01-overview.md §3](01-overview.md) と [04-api-design.md](04-api-design.md) を参照してください。

このファイルの「---」以下をそのまま貼り付けてください。
**あわせて [04-api-design.md](04-api-design.md) を添付してください。** これが唯一の契約です。

添付が難しい場合でも作業できるよう、外せない要件は本文にも書いてあります。

---

## 依頼

自宅サーバ上の音楽ライブラリを Android アプリ **NutPlayer** から再生するための
バックエンド API サーバ `nutplayer-api` を新規に実装してください。

Android クライアントは別の担当が実装済み（基盤とドメイン層まで完了）で、
添付の `04-api-design.md` の契約に沿って作られています。**この契約に合わせてください。**
契約を変えたい箇所があれば、実装する前に指摘してください。

### リポジトリ構成

```
MixedNuts-Dev/NutStream    ← あなたの作業対象（サーバ）
MixedNuts-Dev/NutPlayer    ← Android クライアント。契約 docs/04-api-design.md はここで管理
```

契約はクライアント側リポジトリで管理しています（実装より先に確定しているため）。
サーバ側で契約を書き換えず、変更が必要なら指摘してください。

## 開発の厳守事項

### 1. 設計書を先に作る

実装より先に設計書を書き、レビューを受けてからコードを書いてください。
プロダクションコードは設計書の承認後に着手します。

```
docs/01-overview.md         概要設計（目的・スコープ・全体構成・非機能要件）
docs/02-basic-design.md     基本設計（レイヤ構成・モジュール責務・処理フロー）
docs/03-detailed-design.md  詳細設計（クラス設計・公開シグネチャ・スキャナの状態遷移）
docs/04-api-design.md       API設計（クライアントから提供される契約。これに従う）
docs/05-data-model.md       データモデル（テーブル定義・Pydantic モデル・対応表）
docs/06-coding-standards.md コーディング規約
docs/adr/                   アーキテクチャ決定記録（判断とその根拠を1決定1ファイル）
```

設計と実装が食い違ったら、**コードを先に直さず設計書を更新してから**実装を直してください。

### 2. オブジェクト指向に基づくクラス分割

- 1クラス1責務。ルーティング層にスキャン処理や SQL を書かない
- 依存はインターフェース（`Protocol` または抽象基底クラス）に向ける
- レイヤを分ける。ドメインロジックは FastAPI にも SQLAlchemy にも依存させない
- 変換（DB モデル ↔ ドメイン ↔ API スキーマ）は専用クラスに切り出す

### 3. `Any` などの汎用型を使わない

- `typing.Any` を使わない。`dict[str, Any]` も禁止。Pydantic モデルで型を付ける
- 全ての関数に型注釈を付け、戻り値の型を明示する
- `mypy --strict` が通ることを目標にする
- 可変のグローバル状態を持たない（既存 NutBox の `active_tokens` のような
  プロセス内 dict は再起動で消え、ワーカー複数化で破綻する）

## 推奨技術スタック

| 領域 | 推奨 | 理由 |
|---|---|---|
| 言語 / FW | Python 3.12 + **FastAPI** | Pydantic で入出力に型が付き規約3と整合。OpenAPI が自動生成され、設計書がコードと乖離しない |
| ASGI | uvicorn | |
| DB | PostgreSQL 15（既存インスタンスに **`music` スキーマ**を新設） | 既存 NutBox のテーブルには触れない |
| ORM | SQLAlchemy 2.0（型付き Mapped スタイル） | |
| タグ解析 | **mutagen** | ffprobe を1ファイル1プロセスで回すと 2,035曲で数分。mutagen なら30秒程度 |
| 画像 | Pillow | 埋め込みジャケットの抽出とリサイズ |
| 配信 | **nginx `X-Accel-Redirect`** | 後述 |
| 配置 | 既存 docker-compose に `nutplayer-api` を追加 | |

Flask を選ぶ判断もあり得ますが、別サービスとして分離する以上、
型と自動ドキュメントの利点から FastAPI を推奨します。

## 環境

```
サーバ    <LAN のサーバ> (mixednuts-ubuntu, Ubuntu 24.04, Docker)
音源      <配信ルート>/Music     ← 読み取り専用でマウントすること
既存      /opt/nutbox                    NutBox（Flask + Vue、本番稼働中）
          コンテナ nutbox_backend / nutbox_nginx / nginx-proxy ほか20以上
DB        PostgreSQL 15（外部サーバ。接続情報は /opt/nutbox/.env）
公開      <管理UIのドメイン>（Let's Encrypt、webroot 認証で自動更新）
```

ホストでは Prometheus / Grafana / InfluxDB / Minecraft / VPN など多数のコンテナが
動いています。**CPU を無駄に使う実装をしないでください。**

### 音源の実測特性（設計判断の根拠）

```
2,035 ファイル / 84.7 GB    FLAC 約1,760 / MP3 約270
平均 47.9 MB/曲、平均ビットレート 約1.4 Mbps
ハイレゾ 330曲 (16%)  96/24: 230、48/24: 67、44.1/24: 32、88.2/24: 1
階層  第1階層 44（シリーズ）→ 第2階層 199 → 曲
集約  album_artist 72種 / artist 210種 / album 199種
ジャケット  埋め込み PICTURE（最大2MB程度）。画像ファイルは実質存在しない
```

**タグは整備済みです。** `ALBUMARTIST` の欠落はゼロ、文字化けもゼロ。
NAS を正本として同期済みで、サーバ側と完全一致しています。

## 絶対に外せない要件

### A. アーティストの集約は `ALBUMARTIST` で行う

`ARTIST` で集約してはいけません。楽曲ごとの実演者が連名で入るため、

```
artist = "星井美希 (長谷川明子), 高槻やよい (仁後真耶子), 萩原雪歩 (浅倉杏美), …"
```

がそのまま1アーティストとして並びます。実測で `artist` は 210種、
`album_artist` は 72種です。

第2階層フォルダの意味は一定ではありません（アルバムのこともユニットのこともある）。

```
欅坂46/永遠より長い一瞬…/     ← アルバム
ラブライブ/μ's/                ← ユニット。配下に複数アルバムが同居
```

**アルバムの正はタグ、フォルダは補助**です。第1階層フォルダ名は
`series`（シリーズ／フランチャイズ軸）として別に保持してください。

### B. ストリーミングは `X-Accel-Redirect` で nginx に委譲する

Python がバイト列に触れてはいけません。

```python
resp.headers["X-Accel-Redirect"] = f"/_music/{quote(rel_path)}"
```
```nginx
location /_music/ { internal; alias <配信ルート>/Music/; }
```

既存 NutBox の `backend/utils/media_streamer.py` は 4KB ずつ Python の
ジェネレータで流しており、平均 47.9MB の FLAC で**1曲あたり約12,000回**
ループします。これを真似しないでください。

nginx に委譲すれば **Range の 206 応答が自動的に正しく**なります。
自前実装すると `Content-Range` や境界条件を誤り、クライアントのシークが壊れます。

### C. ExoPlayer を弾く実装を入れない

以下は既存 NutBox のブラウザ用経路に実装されていますが、**流用しないでください**。
ネイティブクライアントが動作しなくなります。

| 禁止 | 理由 |
|---|---|
| `Cache-Control: no-store` | Media3 のキャッシュとオフライン再生が無効化される |
| Referer 必須チェック | ExoPlayer は Referer を送らない |
| User-Agent によるブロック | 同上 |
| `X-Player-Key` のような独自ヘッダ必須化 | 同上 |
| 「初回アクセスから N 秒後は拒否」 | 同上 |

### D. 文字列正規化に NFKC を使わない

検索用の正規化列は以下の規則で作ってください。

```
1. Unicode NFC
2. 全角英数 → 半角      U+FF10-19, U+FF21-3A, U+FF41-5A
3. 全角スペース U+3000 → 半角スペース
4. 全角ハイフン U+FF0D → U+002D
5. チルダ ~ (U+007E) / 〜 (U+301C) → 〜 (U+FF5E) に統一
6. 小文字化
```

NFKC を使うと `μ's` の μ、`☆`、`≡`、`♰` が別文字に潰れます。
実ライブラリにこれらが含まれており、潰れるとアーティスト名が壊れて集約が破綻します。

**クライアント側と完全に同じ規則である必要があります。** 片方だけ変えると検索が一致しません。

### E. 会員制

未認証のリクエストは全て 401。アクセストークン（1時間）+
リフレッシュトークン（90日・ローテーション・再利用検知）の2本立てです。

- ログイン失敗時、**ユーザ名の存在有無を推測させない**（応答を統一する）
- ブルートフォース対策のレート制限（429）
- 権限 `music.read` を持たない会員は 403
- **ストリーミング URL にトークンをクエリ文字列で載せない**（nginx のログに残る）

アカウントの発行・停止は NutStream 側（管理 CLI）の責務です。登録機能は作りません。
資格情報は NutStream 独自ストア（`music.accounts`）で完結させ、NutBox の
`users` は参照しません。

## やってはいけないこと

- **音声ファイルの書き換え**（タグ整備は完了済み。再取得・再変換も不要）
- 既存 NutBox `app.py`（4,661行、本番稼働中）への機能追加
- 既存のブラウザ用ストリーミング経路（`/api/media/token`, `/api/m/s/`）の改変
- 既存の PostgreSQL テーブルの変更
- `<配信ルート>/` 配下の他グループのデータ（glow / moominsbridal /
  kinakusai 等）への一切のアクセス

## 参考にしてよい既存実装

クライアント側リポジトリの `tools/nas_lib.py` に、タグ読み取り・
`n/m` 形式の分解・文字列正規化の実装があります（Python + mutagen）。
**そのまま流用できます。**

## 公開方法（決定済み）

**専用サブドメイン `<公開ドメイン>` を使います。**

```
A レコード     登録済み → <公開 IP>（WAN グローバル IP）
TCP 443        到達可（nginx-proxy が応答）
TLS 証明書     未発行。★これはあなたの作業です
```

現状 `<公開ドメイン>` への TLS ハンドシェイクは失敗します。
既存 NutBox と同じ **webroot 認証**で Let's Encrypt の証明書を取得してください。

```
既存の運用: certbot systemd timer（1日2回）、webroot は /var/www/certbot
注意: nginx-proxy がポート80を使用しているため standalone 認証は失敗します
      （NutBox で 2026-05 に踏んだ問題。README に記録あり）
```

証明書が出るまではクライアントから接続できません。
開発中は LAN 内の平文 HTTP（例 `http://<LAN のサーバ>:8090`）でも疎通確認できます。
クライアントは接続先 URL を設定画面で指定できるためです。

## 進め方

1. **設計書を書く**（上記の体系）。ここでレビューを受ける
2. DB スキーマとスキャナ。2,035曲を正しく 72アーティスト / 199アルバムに
   分類できることを CLI で確認
3. 認証（ログイン / リフレッシュ / ログアウト / me）
4. ライブラリ API（`/sync` が最優先。クライアントが常用するのはこれ）
5. ジャケット
6. ストリーミング（`X-Accel-Redirect`）
7. 受け入れ確認

## 受け入れ確認

```bash
# 会員制が成立している
curl -s -o /dev/null -w '%{http_code}\n' .../api/v1/sync            # → 401
# ユーザ名の存在有無で応答が変わらないこと
# リフレッシュトークンを2回使うと2回目が 401 になること

# Range が 206 を返し、no-store が付いていない
curl -I -H "Authorization: Bearer $TOKEN" -H "Range: bytes=0-1023" .../api/v1/stream/1
# → HTTP/1.1 206 Partial Content / Content-Range: bytes 0-1023/…

# 集約が正しい（声優連名が混ざっていないこと）
curl -H "Authorization: Bearer $TOKEN" .../api/v1/artists | jq 'length'   # → 72 前後
curl -H "Authorization: Bearer $TOKEN" .../api/v1/albums  | jq 'length'   # → 199 前後
curl -H "Authorization: Bearer $TOKEN" .../api/v1/artists \
  | jq '.[] | select(.album_artist | contains(","))'                       # → 空

# 差分同期が動く（2回目は 0 件）
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=5" | jq '.server_time, .has_more, .next_since'
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?since=<server_time>" | jq '.tracks | length'

# Python がバイトを触っていない
# → nginx のアクセスログに X-Accel-Redirect 由来の内部リクエストが出ること
```

## 特に注意してほしい実装上の落とし穴

**`/sync` のページング。** `since` と `limit` だけでは2ページ目が取得できません
（`since` が動かないので同じページを返し続ける）。応答に `next_since` を含め、
`updated_at` 昇順で返してください。同一 `updated_at` が `limit` 件を超えると
進まなくなるため、タイブレークに `id` を併用するか
`updated_at` にマイクロ秒精度を持たせてください。

**`album_id` は内容から決まる安定した文字列**にしてください
（例: `md5(album_artist + "\x1f" + album)` の先頭16桁）。
連番だと再スキャンのたびに変わり、クライアントのキャッシュとジャケットキャッシュが
壊れます。

**ジャケットは埋め込み PICTURE から抽出**してください。画像ファイルは実質存在しないため
`folder.jpg` を探す実装は無意味です。`album_id` が内容依存なので
`Cache-Control: public, max-age=31536000, immutable` を付けて構いません。

**スキャンは差分で。** `rel_path + file_size + mtime` が一致するファイルは
再解析しないでください。
