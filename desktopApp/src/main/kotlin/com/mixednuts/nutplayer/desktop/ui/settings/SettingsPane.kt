package com.mixednuts.nutplayer.desktop.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.mixednuts.nutplayer.desktop.ui.component.rememberSelfRemovingClick
import com.mixednuts.nutplayer.desktop.update.UpdatePresenter
import com.mixednuts.nutplayer.desktop.update.UpdateState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import com.mixednuts.nutplayer.desktop.log.LogDetail
import com.mixednuts.nutplayer.desktop.data.DirectoryChooser
import com.mixednuts.nutplayer.about.LicenseNotice
import com.mixednuts.nutplayer.desktop.update.InstalledVersion
import com.mixednuts.nutplayer.domain.library.LibrarySource
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 設定（docs/adr/0046）。
 *
 * **別ウィンドウにも別画面にもしない。** ライブラリと同じ枠の中で右側だけ差し替える。
 * 再生バーは敷いたままなので、**設定を見ている間も音は止まらず操作もできる。**
 */
@Composable
fun SettingsPane(
    presenter: SettingsPresenter,
    updatePresenter: UpdatePresenter,
    modifier: Modifier = Modifier,
) {
    val state by presenter.uiState.collectAsState()

    // 開くたびに数え直す。閉じている間に増えているのが普通。
    LaunchedEffect(Unit) { presenter.refresh() }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "設定",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(20.dp))
        SourceSection(state = state, presenter = presenter)

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        // **オンラインのときだけ出す。** オフラインでは接続先に意味が無い。
        if (state.librarySource == LibrarySource.Online) {
            ServerSection(state = state, presenter = presenter)

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Spacer(Modifier.height(24.dp))
        }

        LibrarySection(state = state, presenter = presenter)

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        SectionTitle("音声キャッシュ上限")
        Hint("一度受け取った音源を貯めておく量の上限です。超えると古いキャッシュから消えます。")
        Spacer(Modifier.height(12.dp))
        Usage(state)

        Spacer(Modifier.height(12.dp))
        CACHE_LIMIT_CHOICES.forEach { bytes ->
            ChoiceRow(
                bytes = bytes,
                isSelected = bytes == state.cacheLimitBytes,
                onSelect = { presenter.selectCacheLimit(bytes) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Hint("変更は即時反映されます。")

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        UpdateSection(updatePresenter)

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        LogSection(state = state, presenter = presenter)

        // **オフラインではアカウントを出さない。** ログアウトする相手がいない。
        if (state.librarySource == LibrarySource.Online) {
            Spacer(Modifier.height(24.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Spacer(Modifier.height(24.dp))

            AccountSection(presenter)
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        AboutSection()
    }
}

/**
 * このアプリについて（docs/adr/0074 決定8）。
 *
 * **版の表示がこれまで無かった。** 不具合の連絡をもらったときに
 * 「どの版か」を利用者に確かめてもらう場所が要る（Android 版には前からある）。
 *
 * ライセンスは [LicenseNotice] が持つ。**Android 版と同じものを出す。**
 * 片方だけ直すと食い違うので、文言は `shared` に1つだけ置いてある。
 *
 * **一番下に置く。** 読むのは困ったときだけで、普段の操作には要らない。
 */
@Composable
private fun AboutSection() {
    SectionTitle("このアプリについて")

    /*
     * **版は [InstalledVersion] から取る。** 情報源は
     * `build.gradle.kts` の `desktopAppVersion` 一つ（docs/09-release.md §5）。
     * 開発ツリーから起動したときも同じ値が入る。
     *
     * 読めないことがある（`-Dnutplayer.version` が渡っていないとき）。
     * **「不明」と出す。** 0.0.0 と埋めると、それが版だと読まれる。
     */
    val version = InstalledVersion.current?.name ?: "不明"

    Spacer(Modifier.height(8.dp))
    Text(
        text = "NutPlayer $version",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = "${LicenseNotice.COPYRIGHT} — ${LicenseNotice.APP_LICENSE}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // **商用の案内を出す**（docs/adr/0077 決定2）。宛先まで出さないと相談できない。
    Spacer(Modifier.height(10.dp))
    Hint(LicenseNotice.COMMERCIAL_USE)
    Text(
        text = LicenseNotice.COMMERCIAL_CONTACT,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
    )

    Spacer(Modifier.height(16.dp))
    Text(
        text = LicenseNotice.LEAD,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(6.dp))

    // 同梱の Java 実行環境は**最後に、一覧とは分けて出す**。
    // ライセンスが GPL 系で性質が違い、Windows だけに入るもの。
    (LicenseNotice.works + LicenseNotice.bundledRuntime).forEach { work ->
        Text(
            text = "${work.name} — ${work.license}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Spacer(Modifier.height(10.dp))
    Hint(LicenseNotice.WHERE_TO_READ_WINDOWS)
}

/**
 * 出所の切り替え（docs/adr/0070 決定5）。
 *
 * **語は「オンライン」「オフライン」の2つ。** スラッシュで繋がない。
 *
 * **一番上に置く。** ここが何を見ているかで、下の項目の意味が変わる
 * （接続先はオンラインのときだけ、音源の置き場はオフラインのときだけ）。
 */
@Composable
private fun SourceSection(state: SettingsUiState, presenter: SettingsPresenter) {
    SectionTitle("ライブラリの出所")
    Hint(
        "オンラインとオフラインは混ざりません。" +
            "一覧もプレイリストも別々に持ちます。",
    )
    Spacer(Modifier.height(12.dp))

    SourceChoice(
        label = "オンライン",
        description = "サーバのライブラリに繋ぎます。",
        isSelected = state.librarySource == LibrarySource.Online,
        onSelect = { presenter.switchSource(LibrarySource.Online) },
    )

    SourceChoice(
        label = "オフライン",
        description = state.offlineRoot.ifBlank { "音源の置き場が未設定です" },
        isSelected = state.librarySource is LibrarySource.Offline,
        // **置き場が無いうちは押せない。** 押しても進めないものを押させない。
        enabled = state.offlineRoot.isNotBlank(),
        onSelect = { presenter.switchSource(LibrarySource.Offline(state.offlineRoot)) },
    )

    Spacer(Modifier.height(8.dp))
    ActionButton(
        label = if (state.offlineRoot.isBlank()) "音源の置き場を選ぶ…" else "音源の置き場を変える…",
        onClick = {
            val chosen = DirectoryChooser.choose("音源の置き場を選ぶ", state.offlineRoot)
            if (chosen != null) presenter.changeOfflineRoot(chosen)
        },
    )
    Spacer(Modifier.height(4.dp))
    // **画面の文言に `**` を書かない。** Compose の Text は Markdown を解釈しないので、そのまま出る。
    Hint("置き場を変えると取り込み直します。プレイリストの曲は引き当て直せません。")
}

@Composable
private fun SourceChoice(
    label: String,
    description: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else 0.4f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(enabled = enabled && !isSelected, onClick = onSelect)
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        RadioButton(selected = isSelected, onClick = null, enabled = enabled)
        Column(modifier = Modifier.padding(start = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 接続先（docs/adr/0056）。
 *
 * **打ち込んだだけでは切り替わらない。** 1文字ごとに保存すると、
 * 打っている途中の壊れた URL がそのまま接続先になる。
 */
@Composable
private fun ServerSection(state: SettingsUiState, presenter: SettingsPresenter) {
    val switching = state.serverUrlStatus == ServerUrlStatus.Switching

    SectionTitle("接続先")
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = state.serverUrlDraft,
            onValueChange = presenter::editServerUrl,
            placeholder = { Text("https://…") },
            singleLine = true,
            enabled = !switching,
            isError = state.serverUrlStatus is ServerUrlStatus.Rejected,
            modifier = Modifier.width(420.dp),
        )
        // 入力欄の高さの中で釣り合う位置に置く。上端に揃えると浮いて見える。
        ActionButton(
            label = "保存",
            enabled = !switching,
            onClick = presenter::saveServerUrl,
            modifier = Modifier.padding(top = 8.dp),
        )
    }

    Spacer(Modifier.height(8.dp))
    when (val status = state.serverUrlStatus) {
        ServerUrlStatus.Editing ->
            if (state.hasServerUrlEdit) {
                Hint("「保存」を押すまで切り替わりません。")
            } else {
                Hint("現在の接続先")
            }

        is ServerUrlStatus.Rejected -> Text(
            text = status.reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )

        ServerUrlStatus.Unchanged -> Hint("接続先が変更されていません")

        ServerUrlStatus.Switching -> Hint("接続先を切り替えています…")
    }

    Spacer(Modifier.height(4.dp))
    Hint("接続先を変更するとログアウトされます")
}

/**
 * ライブラリ（docs/adr/0061）。
 *
 * **同期は起動時にしか走らない。** サーバで再スキャンしても、
 * 開いたままでは取り込めないので、ここに手で叩く口を置く。
 *
 * この面は右側だけが差し替わるので、**聴きながら取り込み直せる**（docs/adr/0046）。
 */
@Composable
private fun LibrarySection(state: SettingsUiState, presenter: SettingsPresenter) {
    val running = state.syncStatus == LibrarySyncStatus.Running

    SectionTitle("ライブラリ")
    Hint("サーバに曲を足したときは、ここで取り込み直します。")
    Spacer(Modifier.height(12.dp))
    ActionButton(
        label = if (running) "取り込んでいます…" else "手動同期",
        enabled = !running,
        onClick = presenter::syncLibrary,
    )

    // **終わったことを黙らない**（docs/adr/0061 決定2）。
    when (val status = state.syncStatus) {
        LibrarySyncStatus.Idle, LibrarySyncStatus.Running -> Unit

        is LibrarySyncStatus.Done -> {
            Spacer(Modifier.height(8.dp))
            Hint("${status.trackCount} 曲になりました")
        }

        is LibrarySyncStatus.Failed -> {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "取り込めませんでした: ${status.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * アカウント（docs/adr/0056）。
 *
 * ログアウトの置き場が無く、**入り直す手段が事実上無かった。**
 */
@Composable
private fun AccountSection(presenter: SettingsPresenter) {
    SectionTitle("アカウント")
    Spacer(Modifier.height(4.dp))
    Text(
        text = "ログアウト",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(4.dp))
            // 押すとログイン画面へ移り、このボタンごと消える（docs/adr/0057）。
            .clickable(onClick = rememberSelfRemovingClick(presenter::signOut))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * 更新（docs/adr/0054）。
 *
 * **押すまで何もしない。** 起動のたびに勝手に確かめると、
 * サーバが落ちているときに毎回赤字が出る。
 */
@Composable
private fun UpdateSection(presenter: UpdatePresenter) {
    val state by presenter.state.collectAsState()

    SectionTitle("更新")
    Text(
        text = "現在のバージョン: ${presenter.installedVersionName ?: "分からない"}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(12.dp))

    when (val current = state) {
        UpdateState.Idle -> {
            ActionButton("更新を確認", onClick = presenter::check)
        }

        UpdateState.Checking -> Hint("確認しています…")

        UpdateState.UpToDate -> {
            Hint("最新です。")
            Spacer(Modifier.height(8.dp))
            ActionButton("もう一度確認", onClick = presenter::check)
        }

        is UpdateState.Available -> {
            Text(
                text = "${current.release.versionName} があります",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            current.release.notes?.let {
                Spacer(Modifier.height(4.dp))
                Hint(it)
            }
            Spacer(Modifier.height(12.dp))
            ActionButton("ダウンロード", onClick = presenter::downloadUpdate)
        }

        is UpdateState.Downloading -> {
            // 長さが分からないときは割合を装わない（docs/adr/0054 決定3）。
            Hint(
                current.progress
                    ?.let { "ダウンロード中… ${(it * 100).toInt()}%" }
                    ?: "ダウンロード中…",
            )
        }

        is UpdateState.Ready -> {
            Text(
                text = "${current.release.versionName} を入れる準備ができました",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Hint("更新後NutPlayerは自動で再起動します")
            Spacer(Modifier.height(12.dp))
            ActionButton("いま更新する", onClick = presenter::installAndRestart)
        }

        is UpdateState.Failed -> {
            Text(
                text = current.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(12.dp))
            ActionButton("もう一度確認", onClick = presenter::check)
        }

        UpdateState.VersionUnknown -> Hint("この起動ではバージョンが不明なため、更新を確認できません。")
    }
}

/**
 * 押せる場所。
 *
 * **押せないときは押せないように見せる。** 色だけ変えて `clickable` を残すと、
 * 押しても何も起きない場所を作ることになる。
 */
@Composable
private fun ActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = if (enabled) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            )
            /*
             * **押すと自分が消える。** 「更新を確認」は確認中の文へ、
             * 「保存」は切り替え中の文へ入れ替わる。焦点を持ったまま消えると
             * 後で無関係な場所が落ちる（docs/adr/0057）。
             */
            .clickable(enabled = enabled, onClick = rememberSelfRemovingClick(onClick))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * ログ（docs/adr/0082 決定5・7、docs/adr/0085 決定5）。
 *
 * **更新の下・アカウントの上に置く。** 普段は触らず、
 * 不具合の連絡をするときだけ開く場所なので、上の方には置かない。
 *
 * **トグル1つだけにする**（ADR-0082 決定1）。段ごとに選ばせると、
 * 要るものが落ちている組み合わせを作れてしまう。
 *
 * **トグルの説明ではなく、いま選ばれている組の名前を出す**（ADR-0085 決定5）。
 * 文言は [LogDetail.label] をそのまま使う。**画面用に別の文字列を作らない。**
 */
@Composable
private fun LogSection(state: SettingsUiState, presenter: SettingsPresenter) {
    val isDiagnostic = state.logDetail == LogDetail.Diagnostic

    SectionTitle("ログ")
    Hint("直近30日分を保存します。")

    Spacer(Modifier.height(12.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Switch(
            checked = isDiagnostic,
            onCheckedChange = { wanted ->
                presenter.selectLogDetail(if (wanted) LogDetail.Diagnostic else LogDetail.Standard)
            },
        )
        Text(
            /*
             * **色だけに頼らない**（ADR-0085 決定5）。
             * 入／切で文字そのものが変わるので、色が見分けにくくても分かる。
             */
            text = state.logDetail.label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isDiagnostic) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(start = 12.dp),
        )
    }

    Spacer(Modifier.height(12.dp))
    ActionButton("ログの保存先を開く", onClick = presenter::openLogDirectory)
}

@Composable
private fun Usage(state: SettingsUiState) {
    val used = state.cacheUsedBytes
    val limit = state.cacheLimitBytes.coerceAtLeast(1L)

    Text(
        text = if (state.isMeasuring) {
            "数えています…"
        } else {
            "現在 ${formatBytes(used)} / 上限 ${formatBytes(state.cacheLimitBytes)}"
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(6.dp))
    LinearProgressIndicator(
        progress = { (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(0.6f),
    )
}

@Composable
private fun ChoiceRow(bytes: Long, isSelected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth(0.6f)
            .clickable(onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = isSelected, onClick = onSelect)
        Text(
            text = if (isDefaultCacheLimit(bytes)) "${bytes / GIB} GB（初期値）" else "${bytes / GIB} GB",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** GB か MB か。**桁を読み違えさせない**ことだけを狙う。 */
internal fun formatBytes(bytes: Long): String =
    if (bytes >= GIB) "%.1f GB".format(bytes.toDouble() / GIB) else "${bytes / (1024 * 1024)} MB"
