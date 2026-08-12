package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.audio.EffectSettings
import kotlinx.coroutines.flow.Flow

/**
 * エフェクト設定の保持。
 *
 * 端末ごとの好みなのでサーバとは同期しない（docs/05-data-model.md §7）。
 */
interface AudioEffectRepository {

    fun observeSettings(): Flow<EffectSettings>

    suspend fun update(settings: EffectSettings)
}
