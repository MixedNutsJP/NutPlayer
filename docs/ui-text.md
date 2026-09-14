# Windows 版の画面に出る文言

**日本語を読みやすくするための作業用の一覧。** 設計文書ではない。
直し終えたら消してよい。

- 抽出はコメントを除いた文字列リテラルから。`docs/` の文章は含まない
- **probe（`./gradlew :desktopApp:probe*`）の出力は載せていない。**
  検証用で利用者の目に触れないため（208 件あった）
- 「変更後」の欄に書いていただければ、そのとおりに直します

## ログイン

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| LoginScreen.kt:66 | 会員制です。登録はブラウザで行ってください。 | |
| LoginScreen.kt:75 | 接続先 | |
| LoginScreen.kt:84 | ユーザー名 | |
| LoginScreen.kt:92 | パスワード | |
| LoginScreen.kt:103 | 接続しています… | |
| LoginScreen.kt:103 | ログイン | |
| LoginScreen.kt:122 | 前回のセッションを復元できませんでした: ${describe(restoreError)} | |
| LoginScreen.kt:138 | ユーザー名かパスワードが違います | |
| LoginScreen.kt:139 | 試行が多すぎます。少し待ってからやり直してください | |
| LoginScreen.kt:140 | 許可されていません（${error.reason}） | |
| LoginScreen.kt:141 | サーバに繋がりません（${error.cause}） | |
| LoginScreen.kt:142 | 見つかりません（${error.what}） | |
| LoginScreen.kt:143 | サーバがエラーを返しました（${error.statusCode}） | |
| LoginPresenter.kt:31 | すべて入力してください | |

## 起動・全体

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| RootScreen.kt:34 | 起動しています… | |
| RootScreen.kt:35 | 前回のセッションを確かめています… | |
| RootScreen.kt:36 | ライブラリを同期しています… | |
| RootScreen.kt:56 | 同期に失敗しました: $it | |

## ライブラリ（一覧・サイドバー）

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| LibraryScreen.kt:311 | ${artist.albumCount} アルバム ・ ${artist.trackCount} 曲 | |
| LibraryScreen.kt:329 | ${albums.size} アルバム | |
| LibraryScreen.kt:338 |  ・ $it | |
| LibraryScreen.kt:339 |  ・ HR | |
| LibraryScreen.kt:341 | ${album.trackCount} 曲 | |
| LibraryScreen.kt:372 | フォルダの情報がありません（サーバが階層を返していない可能性があります） |フォルダの情報がありません サーバが階層を返していない可能性があります |
| LibraryScreen.kt:432 | ${column.entries.size} 件 | |
| LibraryScreen.kt:434 | 再生 | |
| LibraryScreen.kt:451 | ＋ 配下 | |
| LibraryScreen.kt:463 | フォルダ | |
| LibraryScreen.kt:464 | ${entry.trackCount} 曲 | |
| LibraryScreen.kt:574 | アルバムを選ぶと曲が並びます | |
| LibraryScreen.kt:584 | ${selected.tracks.size} 曲 | |
| LibraryScreen.kt:592 | ＋ 全曲 | |
| LibraryUiState.kt:61 | すべて | |
| LibraryUiState.kt:115 | アーティスト | |
| LibraryUiState.kt:116 | アルバム | |
| LibraryUiState.kt:117 | フォルダ | |
| LibraryUiState.kt:125 | プレイリスト | |
| LibraryUiState.kt:135 | EQ/VFX | |
| LibraryUiState.kt:136 | 設定 | |

## プレイリスト

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| PlaylistPanes.kt:97 | 新しいプレイリスト | |
| PlaylistPanes.kt:101 | 作る | |
| PlaylistPanes.kt:105 | 取り込み | |
| PlaylistPanes.kt:123 | まだありません。名前を入れて「作る」か、M3U を取り込みます。 |まだありません。名前を入れて作成するか、M3U を取り込めます。 |
| PlaylistPanes.kt:156 | ${playlist.trackCount} 曲 | |
| PlaylistPanes.kt:171 | 左から選びます。 | |
| PlaylistPanes.kt:194 | 名前を変える | |
| PlaylistPanes.kt:201 | 再生 | |
| PlaylistPanes.kt:202 | 書き出し | |
| PlaylistPanes.kt:208 | 削除 | |
| PlaylistPanes.kt:217 | ${playlist.missingCount} 曲がライブラリで見つかりません（再生時は飛ばします） |${playlist.missingCount} 曲がライブラリで見つかりません 再生時は飛ばします |
| PlaylistPanes.kt:284 | × | |
| PlaylistPanes.kt:288 | ≡ | |
| AddToPlaylistButton.kt:41 | ＋ | |
| AddToPlaylistButton.kt:60 | 新規「$newPlaylistName」 | |
| AddToPlaylistButton.kt:71 | ${playlist.name}（${playlist.trackCount} 曲） | |
| M3uFileDialog.kt:20 | M3U を取り込む | |
| M3uFileDialog.kt:24 | M3U に書き出す | |
| PlaylistPresenter.kt:99 | 「$name」に ${tracks.size} 曲を入れた |「$name」に ${tracks.size} 曲を追加しました |
| PlaylistPresenter.kt:107 | 新しいプレイリスト | |
| PlaylistPresenter.kt:110 | 「$created」を作って ${tracks.size} 曲を入れた | 「$created」を作って ${tracks.size} 曲を追加しました|
| PlaylistPresenter.kt:136 | 取り込めなかった: ${result.error} | 取り込めませんでした: ${result.error}|
| PlaylistPresenter.kt:145 | 書き出した: $path |書き出し完了: $path |
| PlaylistPresenter.kt:146 | 書き出せなかった: ${result.error} |書き出し失敗: ${result.error} |
| PlaylistPresenter.kt:167 | 「${report.playlistName}」に $resolved 曲を取り込んだ |「${report.playlistName}」に $resolved 曲を取り込みました |
| PlaylistPresenter.kt:169 | 「${report.playlistName}」に $resolved 曲を取り込んだ |「${report.playlistName}」に $resolved 曲を取り込みました|
| PlaylistPresenter.kt:170 | （$unresolved 曲はライブラリで見つからなかった） |（$unresolved 楽曲はライブラリでにありません） |

## 再生バー

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| PlayerBar.kt:78 | ⏮ | |
| PlayerBar.kt:80 | ⏸ | |
| PlayerBar.kt:80 | ▶ | |
| PlayerBar.kt:84 | ⏭ | |
| PlayerBar.kt:88 | 再生していません | |
| PlayerBar.kt:223 | ${device.name}（既定） | |
| PlayerBar.kt:254 | — | |
| PlayerBar.kt:292 | `$format（理由・理由）` — 書式の右に、成立しない理由を「・」で連ねる | |
| PlayerBar.kt:353 | 選択中の機器 | |
| PlayerBar.kt:454 | 再生モード: ${mode.label} | |
| PlayerBar.kt:489 | 一覧から曲を選ぶと再生します |この項目は不要|
| PlayerBar.kt:490 | 読み込み中… | |
| PlayerBar.kt:491 | 再生できません: ${state.error} | |
| BitPerfectState.kt:31 | Bit P | |
| BitPerfectState.kt:34 | Bit P | |
| BitPerfectState.kt:37 | Bit P | |
| BitPerfectState.kt:40 | Bit P? | |
| PlaybackMode.kt:21 | 順再生 | |
| PlaybackMode.kt:22 | 全曲リピート | |
| PlaybackMode.kt:23 | 1曲リピート | |
| PlaybackMode.kt:24 | シャッフル | |
| PlaybackMode.kt:25 | シャッフル + 全曲リピート | |
| PlaybackMode.kt:28 | シャッフル + 1曲リピート | |

## 出力（機器・方式・ビットパーフェクト）

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| OutputControl.kt:186 | レートが違う |レートが違います |
| OutputControl.kt:187 | 量子化ビット数が足りない |量子化ビット数が足りません |
| OutputControl.kt:188 | Windows が変換している |Windowsが変換しています |
| OutputControl.kt:189 | Windows の音の効果が乗っている |Windowsの音響効果が乗っています |
| OutputControl.kt:190 | 機器の音量が 100% でない |機器の音量が 100% ではありません |
| OutputTransport.kt:16 | 共有 | |
| OutputTransport.kt:17 | 排他 | |
| AudioDevice.kt:24 | 既定のデバイス | |
| DesktopPlayer.kt:546 | 音声デバイスを開けない |音声デバイスを開けません |
| DesktopPlayer.kt:636 | ${describe(settings)}で開けませんでした（${describe(previous)}に戻しました） | |
| DesktopPlayer.kt:642 | 音声デバイスを開けない |音声デバイスを開けません |
| DesktopPlayer.kt:688 | $transport（ビットパーフェクト） | |

## EQ/VFX

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| EffectPane.kt:55 | EQ/VFX | |
| EffectPane.kt:62 | FX を既定値に戻す | |
| EffectPane.kt:63 | EQ をフラットに戻す | |
| EffectPane.kt:70 | ビットパーフェクトのあいだは効果が掛かりません。 | |
| EffectPane.kt:71 | 標本に手を入れた時点でビットパーフェクトではなくなるためです。 |この項目は不要 |
| EffectPane.kt:78 | 同時に掛かるのは1種類だけ |同時に掛かるのは1種類だけです |
| EffectPane.kt:84 | 深さ | |
| EffectPane.kt:97 | イコライザ | |
| EffectPane.kt:97 | 中央が 0 dB。上下に ±${GainDb.MAX_ABS_DB.toInt()} dB | |
| EffectPane.kt:114 | フィルタ | |
| EffectPane.kt:114 | 左でローパス、右でハイパス。中央は素通し | |
| EffectPane.kt:128 | 効果量 | |
| EffectPane.kt:128 | EQ・Filter・VEFX の設定値すべてに掛かる | |
| EffectPane.kt:139 | 出力音量ではありません。0% にすると効果だけが外れます。 | |
| EffectPane.kt:261 | 素通し | |

## 設定・更新

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| SettingsPane.kt:55 | 設定 | |
| SettingsPane.kt:62 | 接続先 | |
| SettingsPane.kt:64 | 未設定 | |
| SettingsPane.kt:68 | 変えるにはログインし直します。 |変更を反映させるには再ログインが必要です。 |
| SettingsPane.kt:74 | 音声キャッシュ上限 | |
| SettingsPane.kt:75 | 一度受け取った音源を貯めておく量の上限です。超えると、最後に聴いてから古い順に消えます。 |一度受け取った音源を貯めておく量の上限です。超えると古いキャッシュから消えます。 |
| SettingsPane.kt:88 | 下げるとその場で整理します。いま鳴っている曲と、先に読み込んだ次の曲は消しません。 |変更するとその場で反映されます。 |
| SettingsPane.kt:108 | 更新 | |
| SettingsPane.kt:110 | 現在のバージョン: ${presenter.installedVersionName ?:  | |
| SettingsPane.kt:118 | 更新を確認 | |
| SettingsPane.kt:121 | 確認しています… | |
| SettingsPane.kt:124 | 最新です。 | |
| SettingsPane.kt:126 | もう一度確認 | |
| SettingsPane.kt:131 | ${current.release.versionName} があります | |
| SettingsPane.kt:140 | ダウンロード | |
| SettingsPane.kt:147 | ダウンロード中… ${(it * 100).toInt()}% | |
| SettingsPane.kt:148 | ダウンロード中… | |
| SettingsPane.kt:154 | ${current.release.versionName} を入れる準備ができました | |
| SettingsPane.kt:159 | いったん終了し、入れ替えたあと開き直します。再生中なら止まります。 |更新後NutPlayerは自動で再起動します |
| SettingsPane.kt:161 | いま更新する | |
| SettingsPane.kt:171 | もう一度確認 | |
| SettingsPane.kt:175 | この起動では版が分からないため、更新を確認できません。 |この起動ではバージョンが不明なため、更新を確認できません。 |
| SettingsPane.kt:176 | 配布物から起動すると確認できます。 | |
| SettingsPane.kt:202 | 数えています… | |
| SettingsPane.kt:204 | いま ${formatBytes(used)} / 上限 ${formatBytes(state.cacheLimitBytes)} |現在 ${formatBytes(used)} / 上限 ${formatBytes(state.cacheLimitBytes)} |
| SettingsPane.kt:228 | ${bytes / GIB} GB（初期値） | |
| UpdatePresenter.kt:51 | 更新を確認できない: ${result.error} |更新を確認できません: ${result.error} |
| UpdatePresenter.kt:69 | 落とせなかった、または中身が合わない |DL失敗または不明なファイル |
| UpdatePresenter.kt:87 | インストーラを起動できなかった |インストーラーを起動できませんでした |

## ファイルの読み書き（失敗時に画面へ出る）

| ファイル:行 | 現在の文言 | 変更後 |
|---|---|---|
| DesktopDocumentGateway.kt:28 | 読めない |読込み不可 |
| DesktopDocumentGateway.kt:41 | 書けない |書込み不可 |

---

## 参考: 画面には出ないもの

開発中に落ちたときの例外や、標準出力へ出るだけのもの。
**利用者は見ない**ので、読みやすさのために直す必要は薄い。

| ファイル:行 | 文言 |
|---|---|
| OutputControl.kt:175 | 成立していない理由が空（`require` の文言。開発中にしか出ない） |
| NutAudioLibrary.kt:53 | $LIBRARY_FILE_NAME が見つからない。 |
| NutAudioLibrary.kt:54 | `powershell native/build.ps1` でビルドするか、 |
| NutAudioLibrary.kt:55 | -Dnutplayer.native.dir=<dir> で置き場所を指定すること。 |
| NutAudioLibrary.kt:61 | $LIBRARY_FILE_NAME に $name が無い |
| WasapiAudioOutput.kt:102 | samples が短い: ${samples.size} < ${(offsetFrames + frameCount) * channelCount} |
| WasapiAudioOutput.kt:207 |  / 周期 ${periodFrames} フレーム |
| WasapiAudioOutput.kt:208 | （${ |
| WasapiAudioOutput.kt:208 | .format(periodFrames * 1000.0 / actualRate)}ms） |
| WasapiAudioOutput.kt:209 |   !! 要求 $sampleRateHz Hz と違う |
| MiniAudioFileSource.kt:30 | samples が短い: ${samples.size} < ${frameCount * channelCount} |
| MiniAudioStreamSource.kt:41 | samples が短い: ${samples.size} < ${frameCount * channelCount} |
| PlaylistStore.kt:34 | 読めない |
| PlaylistStore.kt:43 | 新しい版 (${parsed.version}) |
| PlaylistStore.kt:69 | [playlist] $FILE_NAME を $reason ため $name へ退避した |
| AudioCache.kt:113 | [cache] ${result.deletedCount} 件 / ${result.freedBytes / MIB} MB を捨てた |
| AudioCache.kt:114 | （${result.sizeBytes / MIB} MB / 上限 ${limitBytes / MIB} MB） |
| ByteRanges.kt:29 | from が負: $from |
| PartialFileCache.kt:89 | [cache] 昇格に失敗: $it |


---

## 追加分（2026-08-13・ログアウトと接続先の変更／ADR-0056）

上の一覧を作ったあとに増えた文言。**同じように「変更後」へ書いていただければ直します。**

| ファイル | 現在の文言 | 変更後 |
|---|---|---|
| SettingsPane.kt | 接続先 | |
| SettingsPane.kt | 保存 | |
| SettingsPane.kt | 現在の接続先 | 済 |
| SettingsPane.kt | 「保存」を押すまで切り替わりません。 | |
| SettingsPane.kt | 接続先が変更されていません | 済 |
| SettingsPane.kt | 接続先を切り替えています… | |
| SettingsPane.kt | 接続先を変更するとログアウトされます | 済 |
| SettingsPane.kt | アカウント | |
| SettingsPane.kt | ~~ログアウトすると再生が止まり、次はユーザー名とパスワードから入り直します。~~ | 削除済 |
| SettingsPane.kt | ログアウト | |
| ServerUrlInput.kt | URL を入力してください。 | |
| ServerUrlInput.kt | http:// または https:// で始まる URL を入力してください。 | |
| ServerUrlInput.kt | ホスト名が入力されていません。 | |

`ServerUrlInput.kt` の3つは `shared` にあり、**Android 版のサーバ設定画面にも同じものが出る**
（→ [ADR-0056](adr/0056-sign-out-and-switch-servers-from-the-desktop-settings-pane.md) 決定5）。
片方だけ変えることはできない。

## 追加分（2026-09-14・キューの面／ADR-0062）

| ファイル | 現在の文言 | 変更後 |
|---|---|---|
| PlayerBar.kt | キュー | |
| PlayerBar.kt | キュー ${trackCount} | |
| QueuePane.kt | キューは空です 一覧から再生を始めてください | |
| QueuePane.kt | ${currentIndex + 1} / ${size} 曲 | |
| CoverArt.kt | ♪（ジャケットが無いときの代わり） | |
