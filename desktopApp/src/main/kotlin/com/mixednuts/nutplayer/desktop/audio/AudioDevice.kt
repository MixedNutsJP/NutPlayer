package com.mixednuts.nutplayer.desktop.audio

import java.lang.foreign.Arena

/**
 * 出せる機器（docs/adr/0049）。
 *
 * [id] は WASAPI のエンドポイント識別子。**設定に保存して次の起動で引き当てる**ために持つ。
 * 並び順は機器の抜き差しで変わるので、添字を保存しても意味を成さない。
 */
data class AudioDevice(
    val id: String,
    val name: String,
    val isDefault: Boolean,
) {
    companion object {

        /**
         * 既定のデバイスを表す。**「特定の機器を選んでいない」状態**で、
         * 実体としての既定デバイスとは別物。
         *
         * これを選んでおくと、機器を差し替えても Windows の既定に追随する。
         */
        val FollowSystem: AudioDevice = AudioDevice(id = "", name = "既定のデバイス", isDefault = true)
    }
}

/**
 * 機器を数える（docs/adr/0049）。
 *
 * **一覧を出すたびに数え直す。** 抜き差しで変わるものを覚え込まない。
 * 数えるのに音声デバイスは開かないので、再生中に呼んでも影響しない。
 */
object AudioDevices {

    /** 先頭は必ず「既定のデバイス」。その後ろに実体が並ぶ。 */
    fun list(): List<AudioDevice> {
        val count = NutAudioLibrary.devicesRefresh.invokeExact() as Int
        if (count <= 0) return listOf(AudioDevice.FollowSystem)

        return Arena.ofConfined().use { arena ->
            val buffer = arena.allocate(TEXT_BYTES.toLong())

            listOf(AudioDevice.FollowSystem) + (0 until count).mapNotNull { index ->
                val name = read(index, buffer, NutAudioLibrary.deviceName)
                val id = read(index, buffer, NutAudioLibrary.deviceId)
                // 識別子を出せない機器は選ばせない。保存しても引き当てられない。
                if (id.isBlank()) {
                    null
                } else {
                    AudioDevice(
                        id = id,
                        name = name.ifBlank { id },
                        isDefault = (NutAudioLibrary.deviceIsDefault.invokeExact(index) as Int) != 0,
                    )
                }
            }
        }
    }

    private fun read(
        index: Int,
        buffer: java.lang.foreign.MemorySegment,
        handle: java.lang.invoke.MethodHandle,
    ): String {
        val length = handle.invokeExact(index, buffer, TEXT_BYTES) as Int
        return if (length <= 0) "" else buffer.getString(0)
    }

    /** 名前と識別子の上限。WASAPI の識別子は長い（GUID を含む）。 */
    private const val TEXT_BYTES = 512
}
