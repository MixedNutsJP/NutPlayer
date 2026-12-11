# NutPlayer 設計文書

手元の音楽を Windows と Android で鳴らす自作プレイヤー。
サーバ（NutStream）を建てれば、NAS 上のライブラリ（1,943 曲 / 82 GB）を外からも聴ける。

**2026-12-11 にリポジトリを公開した**（PolyForm Noncommercial 1.0.0。
非商用は無償、**商用は個別相談**。「オープンソース」ではなく `source-available`）。
実ホスト名と内部アドレスはこの文書群からも外してある。`<公開ドメイン>` のような
記号は各自の環境で埋まる値。

**ADR（判断の記録）は公開していない**（手元で管理している）。
迷った過程と却下した案の記録で、**いまどうなっているかを知るうえでは雑音になる**ため。
コードや本書に `docs/adr/00xx` の参照が残っているが、**たどれない。**
**必要なことは 01〜09 に書く** — ADR にしか無い判断を残さないこと。

利用者向けの説明は [README.md](../README.md)、
ライセンスは [LICENSE](../LICENSE) と [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md)。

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

## 担当分界

- **クライアント（本リポジトリ）**: Kotlin + Compose + Media3。
  `androidApp/` が Android 版、Windows 版は同じリポジトリに同居させる
  （→ [ADR-0033](adr/0033-build-windows-with-kmp.md) / [ADR-0036](adr/0036-keep-one-repository.md)）
- **サーバ（別担当）**: `04-api-design.md` が唯一の契約。本リポジトリからサーバは操作しない

サーバ側へ作業を依頼するときは `04-api-design.md` を渡す。**契約はこれ1本**で、
本書の他の文書はクライアント側の都合なので送らなくてよい。

**依頼文は公開していない**（手元で管理。→ ADR-0075 決定1）。
別担当とのやり取りで設計文書ではなく、**外から見れば雑音**。
サーバに関してこちらが前提にしていることは、すべて `04-api-design.md` に書いてある。

## ライブラリの整備記録

| 文書 | 内容 |
|---|---|
| [THE IDOLM@STER の二重置きを解消した記録](library-dedupe-idolmaster.md) | 同じ音源が2箇所に置かれていた 92 ファイルを整理（2026-08-02）。重複の判定を音声 MD5 で行う手順つき |
| [ゆず『TOWA』のタグとファイル名を直した記録](library-fix-yuzu-towa.md) | 14曲がゲスの極み乙女。の曲名になっていたのを、再生時間で突き合わせて修正（2026-08-02）。**完了** |
| [【推しの子】B小町の ALBUMARTIST を揃えた記録](library-fix-oshinoko-b-komachi.md) | 追加した3曲だけ ALBUMARTIST が連名で、別アーティストとして並んでいたのを揃えた（2026-09-02）。**完了** |

## 未完了の宿題

**ライブラリ側の宿題は無い。**

`-LOVE&PEACE!-` の Disc 1（15曲）はライブラリに無いままだが、
**追加しない方針で決着している**（→ [記録](library-dedupe-idolmaster.md)）。

配布まわりの未決事項は [09. リリースと配布](09-release.md) を参照。

## 関連ディレクトリ

Gradle ルートはリポジトリ直下。**`cd` せずに `./gradlew` を叩く。**

| パス | 内容 |
|---|---|
| `shared/` | Android / Windows で共有する domain・DSP・M3U・通信層・フェイク（→ [ADR-0037](adr/0037-draw-the-shared-module-boundary.md) / [ADR-0038](adr/0038-share-the-network-layer.md)） |
| `androidApp/` | Android クライアント（data・playback・ui・di） |
| `desktopApp/` | Windows クライアント。実サーバから**落としながら鳴らす**（→ [ADR-0043](adr/0043-feed-the-decoder-with-http-range.md)） |
| `native/` | nutaudio（miniaudio 同梱）。Windows の音声出力（→ [ADR-0034](adr/0034-implement-audio-output-with-miniaudio.md)） |
| `tools/` | NAS ライブラリのタグ監査・修正ツール（Python）。整備は完了済み |
| `fixes/` | タグ修正の適用記録とロールバック用バックアップ |
