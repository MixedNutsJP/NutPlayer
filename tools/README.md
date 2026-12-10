# tools/

NAS 上の音楽ライブラリを整備する Python スクリプト群です。
**アプリのビルドには不要**で、タグの監査・重複解消・同期差分の確認に使います。

## ライブラリのルートを渡す

**パスは直書きしていません**（→ [ADR-0074](../docs/adr/0074-make-the-repository-publishable.md) 決定5）。
走らせる人ごとに違う値なので、環境変数で渡します。

```powershell
$env:NUTPLAYER_LIBRARY_ROOT = "\nas\share\MUSIC"
```

```sh
export NUTPLAYER_LIBRARY_ROOT=/mnt/nas/MUSIC
```

設定せずに走らせると、**どこを見ればいいか分からないと言って止まります。**
カレントディレクトリへ落ちることはありません — これらはタグを書き換えるので、
ルートを間違えると別のファイルを書き換えてしまいます。

個別に渡すこともできます。

```sh
python tag_audit.py --root /mnt/nas/MUSIC
```

## 要るもの

```sh
pip install mutagen
```

**mutagen は GPL-2.0** です。アプリの配布物には入りません
（→ [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md)）。

## 中身

| | |
|---|---|
| `nas_lib.py` | 共通処理。タグの読み書き、走査、除外フォルダ |
| `tag_audit.py` | タグの不整合を洗い出し、直す計画を作る |
| `tag_apply.py` | 計画を適用する |
| `tag_backup.py` | 適用前のタグを控え、戻す |
| `integrity_check.py` | FLAC の STREAMINFO の MD5 で中身を検める |
| `verify_library.py` | ライブラリ全体の検査 |
| `sync_diff.py` / `sync_lists.py` | NAS とサーバの差分を出す |
| `review_plan.py` | 計画を人が読める形で確かめる |
| `dedupe_idolmaster.py` | 2026-08-02 の重複解消（**一度きりの作業の記録**） |

**ファイル名とフォルダ名は変えません。** 書き換えるのはタグだけです。
