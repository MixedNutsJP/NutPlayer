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
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.data.StoredEffects
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx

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
                text = "ビットパーフェクトのあいだは効果が掛かりません。" +
                    "標本に手を入れた時点でビットパーフェクトではなくなるためです。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionTitle("VEFX", "同時に掛かるのは1種類だけ")
        VefxChips(settings = settings, onSelect = { presenter.selectVefx(it); onSettled() })

        (settings.vefx as? Vefx.Modulated)?.let { modulated ->
            Spacer(Modifier.height(12.dp))
            LabeledSlider(
                label = "深さ",
                value = modulated.depth.value,
                range = 0f..1f,
                readout = "${(modulated.depth.value * 100).toInt()}%",
                onChange = presenter::setDepth,
                onSettled = onSettled,
            )
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        SectionTitle("イコライザ", "中央が 0 dB。上下に ±${GainDb.MAX_ABS_DB.toInt()} dB")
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

        SectionTitle("フィルタ", "左でローパス、右でハイパス。中央は素通し")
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
        )
        Text(
            // ADR-0014 の要点。ここを取り違えると「音量つまみが2つある」ことになる。
            text = "出力音量ではありません。0% にすると効果だけが外れます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VefxChips(settings: EffectSettings, onSelect: (Vefx) -> Unit) {
    val currentName = StoredEffects.nameOf(settings.vefx)
    val depth = (settings.vefx as? Vefx.Modulated)?.depth
        ?: com.mixednuts.nutplayer.domain.audio.EffectAmount.Half

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        StoredEffects.NAMES.forEach { name ->
            Chip(
                label = name.replace('_', ' '),
                selected = name == currentName,
                // 深さは持ち越す。選び直すたびに既定へ戻ると聴き比べにならない。
                onClick = { onSelect(StoredEffects.vefxOf(name, depth)) },
            )
        }
    }
}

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
        Text(
            text = readout,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp).width(72.dp),
        )
    }
}

@Composable
private fun SectionTitle(title: String, hint: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp),
        )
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
