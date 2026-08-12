package com.mixednuts.nutplayer.desktop.audio

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.file.Path
import kotlin.io.path.exists

/**
 * `nutaudio.dll` の束縛（docs/adr/0034 決定3）。
 *
 * **JNI のグルーを書かない。** JDK 22 で正式化された FFM API で、
 * Kotlin から DLL の関数を直接呼ぶ。ビルドが要るのは C 側の1ファイルだけになる。
 *
 * 束縛しているのは `native/nutaudio.h` の平たい関数だけで、
 * miniaudio の構造体レイアウトには一切依存しない。
 * miniaudio を上げても、この層は `nutaudio.h` が変わらない限り無傷。
 */
object NutAudioLibrary {

    private val linker: Linker = Linker.nativeLinker()

    /**
     * DLL は**プロセスが終わるまで載せたまま**にする。
     * `Arena.global()` なので解放されない。
     * 音声デバイスを開き直すたびに読み込み直す理由が無い。
     */
    private val lookup: SymbolLookup by lazy {
        val path = locate()
        SymbolLookup.libraryLookup(path, Arena.global())
    }

    /**
     * DLL の在り処。
     *
     * 1. `nutplayer.native.dir`（実行時の指定。開発中はここを使う）
     * 2. 実行ファイルの隣（配布時。jpackage が同梱する）
     * 3. リポジトリの `native/build`（IDE から直接起動したとき）
     */
    private fun locate(): Path {
        val candidates = sequenceOf(
            System.getProperty("nutplayer.native.dir"),
            System.getProperty("compose.application.resources.dir"),
            "native/build",
        ).filterNotNull().map { Path.of(it).resolve(LIBRARY_FILE_NAME) }

        return candidates.firstOrNull { it.exists() }
            ?: error(
                "$LIBRARY_FILE_NAME が見つからない。" +
                    "`powershell native/build.ps1` でビルドするか、" +
                    "-Dnutplayer.native.dir=<dir> で置き場所を指定すること。",
            )
    }

    private fun handleOf(name: String, descriptor: FunctionDescriptor): MethodHandle {
        val symbol = lookup.find(name)
            .orElseThrow { IllegalStateException("$LIBRARY_FILE_NAME に $name が無い") }
        return linker.downcallHandle(symbol, descriptor)
    }

    private val POINTER = ValueLayout.ADDRESS
    private val INT = ValueLayout.JAVA_INT
    private val LONG = ValueLayout.JAVA_LONG
    private val FLOAT = ValueLayout.JAVA_FLOAT

    // ---- 出力デバイス ----

    // ---- デバイスの列挙 ----

    val devicesRefresh: MethodHandle =
        handleOf("nut_devices_refresh", FunctionDescriptor.of(INT))

    val deviceName: MethodHandle =
        handleOf("nut_device_name", FunctionDescriptor.of(INT, INT, POINTER, INT))

    val deviceId: MethodHandle =
        handleOf("nut_device_id", FunctionDescriptor.of(INT, INT, POINTER, INT))

    val deviceIsDefault: MethodHandle =
        handleOf("nut_device_is_default", FunctionDescriptor.of(INT, INT))

    // ---- 出力デバイス ----

    val outputOpenDevice: MethodHandle =
        handleOf(
            "nut_output_open_device",
            FunctionDescriptor.of(POINTER, POINTER, INT, INT, INT, INT),
        )

    val outputOpen: MethodHandle =
        handleOf("nut_output_open", FunctionDescriptor.of(POINTER, INT, INT, INT, INT))

    val outputNativeSampleRate: MethodHandle =
        handleOf("nut_output_native_sample_rate", FunctionDescriptor.of(INT, POINTER))

    val outputNativeBits: MethodHandle =
        handleOf("nut_output_native_bits", FunctionDescriptor.of(INT, POINTER))

    val outputIsExclusive: MethodHandle =
        handleOf("nut_output_is_exclusive", FunctionDescriptor.of(INT, POINTER))

    val outputIsRaw: MethodHandle =
        handleOf("nut_output_is_raw", FunctionDescriptor.of(INT, POINTER))

    val outputIsConverted: MethodHandle =
        handleOf("nut_output_is_converted", FunctionDescriptor.of(INT, POINTER))

    val outputEndpointVolume: MethodHandle =
        handleOf("nut_output_endpoint_volume", FunctionDescriptor.of(FLOAT, POINTER))

    val outputLateEvents: MethodHandle =
        handleOf("nut_output_late_events", FunctionDescriptor.of(LONG, POINTER))

    val outputBufferFrames: MethodHandle =
        handleOf("nut_output_buffer_frames", FunctionDescriptor.of(INT, POINTER))

    val outputWrite: MethodHandle =
        handleOf("nut_output_write", FunctionDescriptor.of(INT, POINTER, POINTER, INT))

    val outputWritable: MethodHandle =
        handleOf("nut_output_writable", FunctionDescriptor.of(INT, POINTER))

    val outputPending: MethodHandle =
        handleOf("nut_output_pending", FunctionDescriptor.of(INT, POINTER))

    val outputSampleRate: MethodHandle =
        handleOf("nut_output_sample_rate", FunctionDescriptor.of(INT, POINTER))

    val outputChannels: MethodHandle =
        handleOf("nut_output_channels", FunctionDescriptor.of(INT, POINTER))

    val outputDeviceName: MethodHandle =
        handleOf("nut_output_device_name", FunctionDescriptor.of(INT, POINTER, POINTER, INT))

    val outputSetVolume: MethodHandle =
        handleOf("nut_output_set_volume", FunctionDescriptor.ofVoid(POINTER, FLOAT))

    val outputVolume: MethodHandle =
        handleOf("nut_output_volume", FunctionDescriptor.of(FLOAT, POINTER))

    val outputFramesPlayed: MethodHandle =
        handleOf("nut_output_frames_played", FunctionDescriptor.of(LONG, POINTER))

    val outputUnderruns: MethodHandle =
        handleOf("nut_output_underruns", FunctionDescriptor.of(LONG, POINTER))

    val outputDrain: MethodHandle =
        handleOf("nut_output_drain", FunctionDescriptor.ofVoid(POINTER))

    val outputFlush: MethodHandle =
        handleOf("nut_output_flush", FunctionDescriptor.ofVoid(POINTER))

    val outputClose: MethodHandle =
        handleOf("nut_output_close", FunctionDescriptor.ofVoid(POINTER))

    // ---- デコーダ ----

    val decoderOpen: MethodHandle =
        handleOf("nut_decoder_open", FunctionDescriptor.of(POINTER, POINTER))

    val decoderOpenStream: MethodHandle =
        handleOf("nut_decoder_open_stream", FunctionDescriptor.of(POINTER, POINTER, POINTER, LONG, POINTER))

    val decoderSampleRate: MethodHandle =
        handleOf("nut_decoder_sample_rate", FunctionDescriptor.of(INT, POINTER))

    val decoderChannels: MethodHandle =
        handleOf("nut_decoder_channels", FunctionDescriptor.of(INT, POINTER))

    val decoderTotalFrames: MethodHandle =
        handleOf("nut_decoder_total_frames", FunctionDescriptor.of(LONG, POINTER))

    val decoderRead: MethodHandle =
        handleOf("nut_decoder_read", FunctionDescriptor.of(INT, POINTER, POINTER, INT))

    val decoderSeek: MethodHandle =
        handleOf("nut_decoder_seek", FunctionDescriptor.of(INT, POINTER, LONG))

    val decoderClose: MethodHandle =
        handleOf("nut_decoder_close", FunctionDescriptor.ofVoid(POINTER))

    // ---- 呼び戻し（Kotlin の関数を C から呼べる形にする） ----

    /** `nut_read_proc`。`int (void* buffer, int bytesToRead)`。 */
    val streamReadDescriptor: FunctionDescriptor = FunctionDescriptor.of(INT, POINTER, INT)

    /** `nut_seek_proc`。`int (long long absoluteOffset)`。 */
    val streamSeekDescriptor: FunctionDescriptor = FunctionDescriptor.of(INT, LONG)

    /**
     * Kotlin 側の関数を C の関数ポインタにする（docs/adr/0043）。
     *
     * **[arena] が閉じると関数ポインタも無効になる。** 呼び戻される可能性がある間は
     * 閉じないこと（[MiniAudioStreamSource] はデコーダを閉じてから閉じている）。
     */
    fun upcallStub(target: MethodHandle, descriptor: FunctionDescriptor, arena: Arena): MemorySegment =
        linker.upcallStub(target, descriptor, arena)

    private val versionHandle: MethodHandle =
        handleOf("nut_version", FunctionDescriptor.of(POINTER))

    /** 束縛している DLL の版。食い違いを早期に見つけるために起動時へ出す。 */
    val version: String by lazy {
        val segment = versionHandle.invokeExact() as MemorySegment
        segment.reinterpret(Long.MAX_VALUE).getString(0)
    }

    private const val LIBRARY_FILE_NAME = "nutaudio.dll"
}
