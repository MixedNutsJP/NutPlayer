package com.mixednuts.nutplayer.ui.screen.library.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.model.Series
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.TwoLineText

@Composable
fun SeriesList(series: List<Series>, onSeriesClick: (SeriesName) -> Unit) {
    if (series.isEmpty()) {
        EmptyMessage("シリーズがありません。")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(series, key = { it.name.value }) { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSeriesClick(entry.name) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TwoLineText(
                    primary = entry.name.value,
                    secondary = entry.subtitle(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 配下が1組なら名前を、複数なら組数を出す。
 * 判定は [Series.soleArtist] に一本化してある（docs/adr/0011）。
 */
private fun Series.subtitle(): String {
    val head = soleArtist?.value ?: "${artistCount}組"
    return "$head ・ ${albumCount}枚 ・ ${trackCount}曲"
}
