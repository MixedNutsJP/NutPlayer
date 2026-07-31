package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.audio.AudioEffectConfig
import kotlinx.coroutines.flow.Flow

/**
 * EQ / FX 設定の保持。
 *
 * v1 では保存と読み出しのみで、再生には反映しない。実装方式を決めずに
 * 構造だけ確保しておくための箱（docs/adr/0009）。
 */
interface AudioEffectRepository {

    fun observeConfig(): Flow<AudioEffectConfig>

    suspend fun update(config: AudioEffectConfig)
}
