# 【推しの子】B小町の ALBUMARTIST を揃えた記録

- 日付: 2026-09-02
- 対象: NAS 正本 `\\<NAS>\online\MUSIC\推しの子\B小町`（3ファイル）
- 状態: **完了**（マスター・サーバ反映済み）

## 何が起きていたか

「サーバへ曲を足したのにプレイヤーへ反映されない」という報告から始まった。

**同期は正しく動いていた。** 足された3曲はサーバが返しており、クライアントも受け取っていた
（曲数 1,967 → 1,970、アーティスト 73 → 74）。

見えなかったのは、**`ALBUMARTIST` が既存曲と違った**ため。
集約は ALBUMARTIST で行う（→ [ADR-0003](adr/0003-aggregate-by-albumartist.md)）ので、
アーティスト軸の**別の場所**に並んでいた。

| | ALBUMARTIST |
|---|---|
| `POP IN 2`（既存） | `B小町` |
| 追加の3曲 | `B小町 ルビー(CV：伊駒ゆりえ)、有馬かな(CV：潘めぐみ)、MEMちょ(CV：大久保瑠美)` |

**ADR-0003 が避けたかったのは「連名が1アーティストとして並ぶこと」**だが、
今回は **`ALBUMARTIST` 自体が連名で付いていた**ケース。
タグがそうなっている以上、クライアント側では直せない。

## 直したこと

`ALBUMARTIST` を `B小町` に揃えた。**それだけ。**

```
HEART's♡KISS -New Arrange Ver.-.flac    連名 → B小町
STAR☆T☆RAIN -New Arrange Ver-.flac      連名 → B小町
サインはB -New Arrange Ver.-.flac        連名 → B小町
POP IN 2.flac                           変更なし（元から B小町）
```

**`ARTIST` は触っていない。** あれは実演者で、連名のままが正しい。
既存の `POP IN 2` も `ARTIST` は連名・`ALBUMARTIST` は `B小町` という同じ形になっている。

`tools/nas_lib.py` の `write_fields` を使った。**削除も改名もしていない**し、
音声そのものにも触れていない（[TOWA の記録](library-fix-yuzu-towa.md)と同じ方針）。

### 記録ファイル

| ファイル | 内容 |
|---|---|
| `fixes/oshinoko_b_komachi_before_20260902.json` | **変更前のタグ。** 戻すならこれを使う |
| `fixes/oshinoko_b_komachi_applied_20260902.json` | 実際に適用した対応（before / after） |

## 結果

利用者がサーバを再スキャンし、**正しく取り込めたことを確認した。**

3曲は `B小町` の下に `TVアニメ「【推しの子】」キャラクターソングCD Vol.2` として並ぶ
（`Vol.4` の `POP IN 2` と同じアーティストの別アルバム）。

## 副産物

この調査で「**取り込み直す手段が無い**」ことが分かり、
手動同期を足した（→ [ADR-0061](adr/0061-resync-the-library-on-demand.md)）。

**症状の原因ではなかった**が、切り分けのたびにアプリを再起動するのは無駄だった。
