package com.mixednuts.nutplayer.ui.screen.effect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.audio.GainDb

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioEffectScreen(
    onBack: () -> Unit,
    viewModel: AudioEffectViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("オーディオ効果") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            // 効果量は EQ・Filter・VEFX すべてに掛かる係数なので最上段に置く。
            // 下に置くと出力音量に見える（docs/adr/0014）。
            SectionTitle("効果量")
            Caption("EQ・フィルター・VEFX の設定値すべてに掛かる倍率です")

            LabeledSlider(
                label = "効果量",
                value = state.settings.intensity.value,
                valueText = EffectSliderScale.formatIntensity(state.settings.intensity),
                onValueChange = viewModel::onIntensityChange,
                onValueChangeFinished = viewModel::onEditFinished,
            )

            HorizontalDivider()
            SectionTitle("VEFX")
            VefxChips(selected = state.kind, onSelect = viewModel::onKindSelected)

            LabeledSlider(
                label = "深さ",
                value = state.depth.value,
                valueText = EffectSliderScale.formatDepth(state.depth.value),
                // OFF と EQ ONLY は深さを持たない。
                enabled = state.kind.hasDepth,
                onValueChange = viewModel::onDepthChange,
                onValueChangeFinished = viewModel::onEditFinished,
            )

            HorizontalDivider()
            SectionTitle("イコライザ")

            GainSlider("Low-EQ（低音域）", state.settings.equalizer.low, EqualizerBandId.LOW, viewModel)
            GainSlider("Low-Mid-EQ（低中音域）", state.settings.equalizer.lowMid, EqualizerBandId.LOW_MID, viewModel)
            GainSlider("Hi-Mid-EQ（高中音域）", state.settings.equalizer.hiMid, EqualizerBandId.HI_MID, viewModel)
            GainSlider("Hi-EQ（高音域）", state.settings.equalizer.hi, EqualizerBandId.HI, viewModel)

            HorizontalDivider()
            SectionTitle("フィルター")

            LabeledSlider(
                label = "LPF ← バイパス → HPF",
                value = state.settings.filter.value,
                valueText = EffectSliderScale.formatFilter(state.settings.filter),
                valueRange = -1f..1f,
                onValueChange = { viewModel.onFilterChange(EffectSliderScale.snapFilter(it)) },
                onValueChangeFinished = viewModel::onEditFinished,
            )

            HorizontalDivider()
            SectionTitle("プリセット（${state.presetLabel}）")
            PresetChips(current = state.presetLabel, onSelect = viewModel::onPresetSelected)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = viewModel::onResetFx, modifier = Modifier.weight(1f)) {
                    Text("FX を既定値に戻す")
                }
                TextButton(onClick = viewModel::onResetEqualizer, modifier = Modifier.weight(1f)) {
                    Text("EQ をフラットに戻す")
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Caption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
    )
}

@Composable
private fun VefxChips(selected: VefxKind, onSelect: (VefxKind) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(VefxKind.entries.size, key = { VefxKind.entries[it].name }) { index ->
            val kind = VefxKind.entries[index]
            FilterChip(
                selected = kind == selected,
                onClick = { onSelect(kind) },
                label = { Text(kind.label) },
            )
        }
    }
}

@Composable
private fun PresetChips(current: String, onSelect: (EffectPreset) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(EffectPresets.all.size, key = { EffectPresets.all[it].label }) { index ->
            val preset = EffectPresets.all[index]
            FilterChip(
                selected = preset.label == current,
                onClick = { onSelect(preset) },
                label = { Text(preset.label) },
            )
        }
    }
}

@Composable
private fun GainSlider(
    label: String,
    gain: GainDb,
    band: EqualizerBandId,
    viewModel: AudioEffectViewModel,
) {
    LabeledSlider(
        label = label,
        value = gain.decibels,
        valueText = EffectSliderScale.formatGain(gain),
        valueRange = -GainDb.MAX_ABS_DB..GainDb.MAX_ABS_DB,
        onValueChange = { viewModel.onBandChange(band, EffectSliderScale.snapGainDb(it)) },
        onValueChangeFinished = viewModel::onEditFinished,
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            enabled = enabled,
            // ラベルより内側に寄せる。実機で端のつまみを掴もうとすると
            // 戻るジェスチャーが先に反応して画面から出てしまう（docs/03 §6）。
            modifier = Modifier.padding(horizontal = SLIDER_EDGE_INSET),
        )
    }
}

/**
 * スライダーの左右に足す余白。行の 16 dp と合わせて画面端から 32 dp 空く。
 *
 * `Modifier.systemGestureExclusion()` は使わない。
 * OS が1辺あたり合計 200 dp までしか除外を受け付けず、本画面は7本のスライダーを積むので
 * **どれが効くかが端末とスクロール位置に依存する**。余白なら決定的に効く。
 */
private val SLIDER_EDGE_INSET = 16.dp
