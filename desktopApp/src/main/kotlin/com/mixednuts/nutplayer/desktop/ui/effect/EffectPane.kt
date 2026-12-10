package com.mixednuts.nutplayer.desktop.ui.effect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.EffectMode

/**
 * 効果（EQ / Filter / VEFX）の面（docs/adr/0051）。
 *
 * 並びは IIDX の SOUND 設定に倣う（docs/adr/0013）。
 * **設定と同じく右側だけを差し替える**（docs/adr/0046 決定1）ので、
 * 触りながら音を聴ける。
 */
@Composable
fun EffectPane(
    presenter: EffectPresenter,
    onSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by presenter.effects.collectAsState()
    val applies by presenter.applies.collectAsState()

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "EQ/VFX",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            // Android 版と同じ2つに分ける（docs/adr/0051 決定8）。
            TextAction(label = "FX を既定値に戻す", onClick = { presenter.resetFx(); onSettled() })
            TextAction(label = "EQ をフラットに戻す", onClick = { presenter.resetEqualizer(); onSettled() })
        }

        if (!applies) {
            Spacer(Modifier.height(12.dp))
            Text(
                // 値は保持したまま掛からない。**消さずに理由を出す**（docs/adr/0048 決定6 と同じ）。
                text = "ビットパーフェクトのあいだは効果が掛かりません。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle("VEFX")
        VefxRackRow(settings = settings, presenter = presenter, onSettled = onSettled)

        Spacer(Modifier.height(12.dp))
        BypassRow(settings = settings, presenter = presenter, onSettled = onSettled)

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        SectionTitle("イコライザ")
        EqualizerBand.entries.forEach { band ->
            val decibels = band.decibelsOf(settings.equalizer)
            LabeledSlider(
                label = "${band.label}  ${band.hint}",
                value = decibels,
                range = -GainDb.MAX_ABS_DB..GainDb.MAX_ABS_DB,
                readout = formatDecibels(decibels),
                onChange = { presenter.setBand(band, it) },
                onSettled = onSettled,
            )
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        SectionTitle("フィルタ", "中央でバイパス")
        LabeledSlider(
            label = "LOW ← → HIGH",
            value = settings.filter.value,
            range = -1f..1f,
            readout = describeFilter(settings),
            onChange = presenter::setFilter,
            onSettled = onSettled,
        )

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        SectionTitle("効果量", "EQ・Filter・VEFX の設定値すべてに掛かる")
        LabeledSlider(
            label = "INTENSITY",
            value = settings.intensity.value,
            range = 0f..1f,
            readout = "${(settings.intensity.value * 100).toInt()}%",
            onChange = presenter::setIntensity,
            onSettled = onSettled,
            // **戻す先は 100%。** ここだけ 0 が「既定」ではない（0% は効果が全部外れる）。
            resetTo = 1f,
            parse = { it.toFloatOrNull()?.div(100f) },
        )
        Text(
            // ADR-0014 の要点。ここを取り違えると「音量つまみが2つある」ことになる。
            text = "出力音量ではありません。0% にすると効果だけが外れます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 8種類を横一列に並べ、それぞれの下に縦スライダーを置く（docs/adr/0071 決定3・4）。
 *
 * **矢印は描かない。** 並びは探しやすさのためで、信号が流れる順ではない
 * （信号の順は `VefxStage`）。描くと嘘になる。
 */
@Composable
private fun VefxRackRow(
    settings: EffectSettings,
    presenter: EffectPresenter,
    onSettled: () -> Unit,
) {
    val rack = settings.vefx.rack

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        VefxKind.entries.forEach { kind ->
            VefxColumn(
                kind = kind,
                value = kind.depthOf(rack).value,
                onChange = { presenter.setDepth(kind, it) },
                onSettled = onSettled,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 1種類ぶん。**名前の下に縦スライダー。**
 *
 * 掛かっている段は名前を強調する。0 の段は掛からないので、
 * **一目で「いま何が鳴っているか」が分かる**ようにしておく。
 */
@Composable
private fun VefxColumn(
    kind: VefxKind,
    value: Float,
    onChange: (Float) -> Unit,
    onSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActive = value > 0.005f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Text(
            text = kind.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
        )

        /*
         * **縦に使う。** Compose に縦スライダーは無いので、
         * 横のものを 270 度回して縦の箱へ収める。
         * `graphicsLayer` では当たり判定が回らないので `rotate` を使う。
         */
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.height(VERTICAL_SLIDER_HEIGHT).fillMaxWidth(),
        ) {
            Slider(
                value = value,
                onValueChange = onChange,
                onValueChangeFinished = onSettled,
                valueRange = 0f..1f,
                modifier = Modifier
                    .requiredWidth(VERTICAL_SLIDER_HEIGHT)
                    .rotate(-90f),
            )
        }

        /*
         * 深さは % で打つ（`45` と打てば 45%）。
         * **内部は 0..1 なので 100 で割る。** 打つ側に 0.45 を要求しない。
         */
        ValueReadout(
            value = value,
            format = { "${(it * 100).toInt()}%" },
            range = 0f..1f,
            parse = { text -> text.toFloatOrNull()?.div(100f) },
            resetTo = 0f,
            onChange = onChange,
            onSettled = onSettled,
            width = 44.dp,
        )
    }
}

/**
 * まるごと素通しと、8つとも 0（＝ EQ ONLY）（docs/adr/0071 決定5）。
 *
 * **別々の意味を持つ。** 素通しは EQ と Filter も止めるので
 * 加工前との A/B 比較になる（docs/07 §1）。
 */
@Composable
private fun BypassRow(
    settings: EffectSettings,
    presenter: EffectPresenter,
    onSettled: () -> Unit,
) {
    val bypassed = settings.vefx.isBypassed

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip(
            label = "すべて初期値",
            selected = bypassed,
            onClick = { presenter.setBypass(!bypassed); onSettled() },
        )
        Chip(
            label = "VEFX をすべて初期値",
            selected = !bypassed && settings.vefx.rack.isSilent,
            onClick = { presenter.clearVefx(); onSettled() },
        )
    }
}

/** 縦スライダーの長さ。8本を横に並べても面からはみ出さない高さ。 */
private val VERTICAL_SLIDER_HEIGHT = 140.dp

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/**
 * つまみ1本。
 *
 * **動かしている最中は反映し、保存は離したとき**（docs/adr/0048 決定7 と同じ）。
 * 反映を遅らせると、動かしながら音の変化を聴けない。
 */
@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onChange: (Float) -> Unit,
    onSettled: () -> Unit,
    /** 「0」ボタンで戻す先。EQ は 0 dB、Filter は中央（docs/adr/0071 の続き）。 */
    resetTo: Float = 0f,
    /** 打ち込まれた文字列を値にする。読めなければ null。 */
    parse: (String) -> Float? = { it.toFloatOrNull() },
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(140.dp),
        )
        Slider(
            value = value,
            valueRange = range,
            onValueChange = onChange,
            onValueChangeFinished = onSettled,
            modifier = Modifier.width(320.dp),
        )
        Row(modifier = Modifier.padding(start = 12.dp)) {
            // ダブルクリックで直打ち、「0」で1本だけ戻す（2026-12-11 の要望）。
            ValueReadout(
                value = value,
                format = { readout },
                range = range,
                parse = parse,
                resetTo = resetTo,
                onChange = onChange,
                onSettled = onSettled,
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String, hint: String = "") {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        // 添え書きが無ければ出さない。空の `Text` を置くと余白だけ残る。
        if (hint.isNotBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun formatDecibels(decibels: Float): String =
    if (decibels > -0.05f && decibels < 0.05f) "0.0 dB" else "%+.1f dB".format(decibels)

private fun describeFilter(settings: EffectSettings): String = when {
    settings.filter.isBypass -> "素通し"
    settings.filter.lowPassAmount > 0f -> "LOW ${(settings.filter.lowPassAmount * 100).toInt()}%"
    else -> "HIGH ${(settings.filter.highPassAmount * 100).toInt()}%"
}
