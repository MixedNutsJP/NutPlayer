# サーバ側 Claude 向け指示プロンプト（`TrackOut` に `rel_path` を追加）

> **2026-08-01 対応済み。** 依頼は完了しており、以下は記録として残す。
>
> ```
> 受け入れ条件      7項目すべて OK
>   先頭 / なし / 絶対パスなし / 区切りは / のみ / null なし / 一意
>   μ's が NFKC で潰れていない（110 曲で確認）
>   深さの分布 {1:173, 2:1643, 3:213, 4:6}
> NAS との突き合わせ  2,035 件が完全一致（API のみ 0 / NAS のみ 0）
> ```
>
> 深さの分布は NAS を直接走査した実測値と一致した。
> これによりフォルダ表示の実ツリー化（[ADR-0018](adr/0018-browse-real-folder-tree.md)）と
> M3U エクスポートの両方が成立している。
>
> **`04-api-design.md` の転送も完了済み。**

このファイルの「---」以下をそのまま貼り付けてください。

初回実装時の依頼は [server-side-claude-prompt.md](server-side-claude-prompt.md)、
契約は [04-api-design.md](04-api-design.md) です。
**本件は契約の変更を伴う**ため、更新後の `04-api-design.md` を添付してください。

---

## 依頼

`/api/v1/sync` などが返す `TrackOut` に **`rel_path` を1フィールド追加**してください。

**追加はこの1フィールドだけです。** 新しいエンドポイントは要りません。

### 追加するもの

```jsonc
{
  "id": 1,
  "title": "ひらがなけやき",
  "artist": "けやき坂46",
  "album_id": "3f2a1c9e5b7d4a10",
  "album": "真っ白なものは汚したくなる (Complete Edition)",
  "album_artist": "欅坂46",
  "series": "欅坂46",
  "rel_path": "欅坂46/真っ白なものは汚したくなる (Complete Edition)/07 ひらがなけやき.flac",
  // …以下既存のフィールド
}
```

| 項目 | 内容 |
|---|---|
| フィールド名 | `rel_path` |
| 型 | `string`（**null 不可**にできるならそうしてください） |
| 値 | **`<配信ルート>/Music` からの相対パス** |
| 区切り | `/`（先頭に `/` を付けない） |
| 例 | `Pile/チェックメイト.flac` / `ラブライブ/Aqours/AZALEA/トリコリコPLEASE!!/ときめき分類学.flac` |

**DB の `tracks.rel_path` にすでに入っている値**なので、
スキーマ変更は不要で、Pydantic のレスポンスモデルに1行足すだけのはずです。

### 値の形式について（重要）

クライアント側はこの値を**そのまま文字列として `/` で分割**して階層を組み立てます。

- **先頭に `/` を付けない**（`欅坂46/…` であって `/欅坂46/…` ではない）
- **絶対パスにしない**（`<配信ルート>/Music/欅坂46/…` ではない）
- 拡張子は含める
- **正規化しない。** 実ファイル名をそのまま返してください
  （`μ's` `☆` `≡` を NFKC で潰さないこと。→ [ADR-0004](adr/0004-avoid-nfkc-normalization.md)）

DB に絶対パスで入っている場合は、**API の応答で相対に落として**ください。
`<配信ルート>/Music` はサーバの都合であり、クライアントに漏らす必要がありません。

## なぜ要るか

**1フィールドで2つの機能が成立します。**

### ① M3U のエクスポート

プレイリスト機能を実装中で、バックアップ・端末移行のために M3U を書き出します。
M3U は本質的に**パスの列**なので、パスが無いと他アプリで意味のあるファイルになりません。

```
#EXTM3U
#EXTINF:284,欅坂46 - ひらがなけやき
#NUTPLAYER:id=1,album_id=3f2a1c9e5b7d4a10
欅坂46/真っ白なものは汚したくなる (Complete Edition)/07 ひらがなけやき.flac   ← ここ
```

`rel_path` が無い間はストリーム URL を書いて代替できるので、
**この依頼が届かなくてもプレイリスト機能自体は動きます。** 急ぎではありません。

### ② フォルダ表示を NAS の実階層にする

現在クライアントは `series`（第1階層フォルダ名）でしか階層を表現できていません。
`rel_path` があれば**実際のフォルダ構造をそのまま辿れる**ようになります。

実測した構造（NAS を直接走査）:

```
深さ1  173件   Pile/チェックメイト.flac
深さ2 1643件   capsule/FLASH BEST/レトロメモリー.flac
深さ3  213件   けいおん/放課後ティータイム/「けいおん!」放課後ティータイム Disc 1/カレーのちライス.flac
深さ4    6件   ラブライブ/Aqours/AZALEA/トリコリコPLEASE!!/ときめき分類学.flac
```

**階層用のエンドポイントは要りません。**
クライアントは全 2,035 曲を同期済みなので、`rel_path` の列を1度読んで木にします。

## コスト

```
rel_path のバイト長: 平均 69 / 中央 59 / 最大 269
全 2,035 曲ぶんの増分: 137 KB
```

`/sync` のペイロードが 137 KB 増えます。無視できる範囲と判断しています。

## 受け入れ条件

```bash
# 1. rel_path が返る
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=1" | jq '.tracks[0].rel_path'
# → "AKB48/0と1の間 [Complete Singles] [Disc 2]/Beginner.flac" のような相対パス

# 2. 先頭に / が付かない、絶対パスでない
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=1000" \
  | jq -r '.tracks[].rel_path' | grep -c '^/'
# → 0

curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=1000" \
  | jq -r '.tracks[].rel_path' | grep -c '<配信ルート>'
# → 0

# 3. 全曲に入っている（null / 空文字が無い）
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=1000" \
  | jq '[.tracks[] | select(.rel_path == null or .rel_path == "")] | length'
# → 0

# 4. 正規化されていない（μ's が壊れていない）
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=1000" \
  | jq -r '.tracks[].rel_path' | grep "μ's" | head -1
# → ラブライブ/μ's/… が出る（μ が u に潰れていないこと）

# 5. 階層の深さが 1〜4 に分布する
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/sync?limit=1000" \
  | jq -r '.tracks[].rel_path' | awk -F/ '{print NF-1}' | sort | uniq -c
# → 1〜4 のみ（0 や 5 以上が出たら実データと食い違っている）

# 6. /tracks/{id} でも返る
curl -H "Authorization: Bearer $TOKEN" ".../api/v1/tracks/1" | jq '.rel_path'
```

## 開発の厳守事項（初回依頼から継続）

1. **設計書を先に更新する。** `docs/05-data-model.md` の対応表と
   `docs/03-detailed-design.md` を直してからコードを触ってください
2. **オブジェクト指向に基づくクラス分割。** 絶対パス→相対パスの変換をルーティング層に
   直接書かず、変換を担うクラス（Mapper）に置いてください
3. **`Any` などの汎用型を使わない。** `mypy --strict` が通ることを目標にしてください

## 補足

- **クライアント側は `rel_path` が無くても動きます。** 届いた時点で
  エクスポートの互換性が上がり、フォルダ表示が実階層に切り替わります
- スキャナの差分検知は先日の修正で正しく動くことを確認済みです
  （33件を書き換えて `server_time` の前進と差分33件を実測）。
  フィールドを足して再スキャンすれば確実に反映されるはずです
- 音源の正本は NAS `\\<NAS>\online\MUSIC` で、サーバはその複製です。
  したがって `rel_path` は NAS 側の階層とも一致します
