# NutPlayer 設計文書

自宅 LAN の音楽ライブラリ（1,943 曲 / 82 GB）を Android から再生する自作アプリ。

## 読む順序

| # | 文書 | 内容 |
|---|---|---|
| 01 | [概要設計](01-overview.md) | 目的・スコープ・全体構成・実測値・非機能要件 |
| 02 | [基本設計](02-basic-design.md) | レイヤ構成・画面遷移・データフロー・同期とキャッシュ |
| 03 | [詳細設計](03-detailed-design.md) | クラス設計・公開シグネチャ・再生状態遷移 |
| 04 | [API 設計](04-api-design.md) | クライアントとサーバの契約 |
| 05 | [データモデル](05-data-model.md) | domain / entity / dto の3表現と対応 |
| 06 | [コーディング規約](06-coding-standards.md) | 型規約・クラス設計原則・命名 |
| 07 | [オーディオ DSP](07-audio-dsp.md) | EQ / Filter / VEFX の信号処理と係数 |
| 08 | [プレイリストと M3U](08-playlist-and-m3u.md) | プレイリストの保持、M3U の書式・文字コード・照合、フォルダツリー |
| — | [ADR](adr/) | 設計判断とその根拠 |

## 担当分界

- **クライアント（本リポジトリ `android/`）**: Kotlin + Compose + Media3
- **サーバ（別担当）**: `04-api-design.md` が唯一の契約。本リポジトリからサーバは操作しない

サーバ側へ作業を依頼するときは
**[server-side-claude-prompt.md](server-side-claude-prompt.md)** を使う
（`04-api-design.md` を添付すること）。

不具合の報告は依頼書を分ける。契約は変わらないので `04-api-design.md` の添付は不要。

| 依頼書 | 内容 | 状態 |
|---|---|---|
| [server-side-claude-prompt-scanner-fix.md](server-side-claude-prompt-scanner-fix.md) | タグのみの変更が再スキャンで反映されない / ALBUMARTIST の括弧除去が末尾1組だけ | **対応済み**（2026-08-01） |
| [server-side-claude-prompt-relpath.md](server-side-claude-prompt-relpath.md) | `TrackOut` に `rel_path` を追加 | **対応済み**（2026-08-01。受け入れ条件を全件検証） |

**サーバ側の依頼はすべて完了している。** `04-api-design.md` の転送も済み。

## ライブラリの整備記録

| 文書 | 内容 |
|---|---|
| [THE IDOLM@STER の二重置きを解消した記録](library-dedupe-idolmaster.md) | 同じ音源が2箇所に置かれていた 92 ファイルを整理（2026-08-02）。重複の判定を音声 MD5 で行う手順つき |

## 未完了の宿題

| 件 | 内容 | 誰が |
|---|---|---|
| `ゆず / TOWA` の14曲 | NAS の正本のファイル名が ゲスの極み乙女 の曲名のまま。タグは空で、サーバはファイル名から題を作っている。正本を直せば、B小町 と同じ手順（MD5 照合つき）で転送できる | 正本の修正待ち |
| `-LOVE&PEACE!-` の Disc 1 | 15曲がライブラリに無い。Disc 2 だけが取り込まれている（→ [記録](library-dedupe-idolmaster.md)） | 追加するか未決 |
| NAS のごみ箱 | 今回削除した 3.29 GB はごみ箱に入っている。空にすれば容量が戻る | 確認後に手動で |

## 関連ディレクトリ

| パス | 内容 |
|---|---|
| `android/` | Android クライアント |
| `tools/` | NAS ライブラリのタグ監査・修正ツール（Python）。整備は完了済み |
| `fixes/` | タグ修正の適用記録とロールバック用バックアップ |
