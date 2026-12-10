package com.mixednuts.nutplayer.desktop.data

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle

/**
 * DPAPI（`CryptProtectData` / `CryptUnprotectData`）を FFM で呼ぶ
 * （[ADR-0069](../../../../../../../docs/adr/0069-encrypt-what-the-app-leaves-on-the-device.md) 決定1）。
 *
 * **JNI のグルーを書かない。** miniaudio と同じ要領で、JDK 22 の FFM から
 * システム DLL の関数を直接呼ぶ（docs/adr/0034 決定3）。
 *
 * ## 何から守れて、何から守れないか
 *
 * スコープは**利用者**（`CRYPTPROTECT_LOCAL_MACHINE` を渡さない）。
 * 暗号文は **その Windows 利用者**でなければ復号できない。
 *
 * | 守れる | 守れない |
 * |---|---|
 * | 同じ PC の別アカウント | **その利用者本人** |
 * | 別の利用者権限で動くプログラム | 本人が書いたスクリプト |
 * | ファイルを持ち出して別の PC で開くこと | |
 *
 * **本人からは守れない。** これは DPAPI の仕様どおりで、欠陥ではない。
 * 守れる範囲を偽らないこと（ADR-0069 決定5）。
 */
object DataProtection {

    private val linker: Linker = Linker.nativeLinker()

    /**
     * DLL は**プロセスが終わるまで載せたまま**にする（`Arena.global()`）。
     * トークンは通信のたびに読む可能性があり、都度読み込み直す理由が無い。
     */
    private val crypt32: SymbolLookup by lazy {
        SymbolLookup.libraryLookup(CRYPT32, Arena.global())
    }

    private val kernel32: SymbolLookup by lazy {
        SymbolLookup.libraryLookup(KERNEL32, Arena.global())
    }

    private val pointer = ValueLayout.ADDRESS
    private val int = ValueLayout.JAVA_INT

    /**
     * `DATA_BLOB { DWORD cbData; BYTE* pbData; }`。
     *
     * **64bit では詰め物が 4 バイト入る。** `cbData` が 4 バイトなのに
     * 続くポインタが 8 バイト境界に揃うため。詰め物を書かないと
     * `pbData` を 4 バイトずれた位置から読み、**まず間違いなく落ちる。**
     */
    private val dataBlob: MemoryLayout = MemoryLayout.structLayout(
        int.withName("cbData"),
        MemoryLayout.paddingLayout(PADDING_BYTES),
        pointer.withName("pbData"),
    )

    /**
     * `BOOL CryptProtectData(DATA_BLOB*, LPCWSTR, DATA_BLOB*, PVOID, PROMPTSTRUCT*, DWORD, DATA_BLOB*)`
     *
     * `CryptUnprotectData` は第2引数が `LPWSTR*`（出力）になるだけで、
     * **どちらも NULL を渡すので記述子は同じ。**
     */
    private val protectDescriptor: FunctionDescriptor = FunctionDescriptor.of(
        int,
        pointer, pointer, pointer, pointer, pointer, int, pointer,
    )

    private val protectHandle: MethodHandle by lazy {
        handleOf(crypt32, "CryptProtectData", protectDescriptor)
    }

    private val unprotectHandle: MethodHandle by lazy {
        handleOf(crypt32, "CryptUnprotectData", protectDescriptor)
    }

    /** `HLOCAL LocalFree(HLOCAL)`。**出力ブロブはこれで解放する。** */
    private val localFree: MethodHandle by lazy {
        handleOf(kernel32, "LocalFree", FunctionDescriptor.of(pointer, pointer))
    }

    /**
     * 暗号化する。**失敗したら投げる。**
     *
     * 黙って平文のまま書くと、暗号化したつもりの平文が残る。
     * それは今より悪い（「暗号化してある」と思って扱うため）。
     */
    fun protect(plain: ByteArray): ByteArray =
        transform(protectHandle, plain) ?: error("DPAPI で暗号化できなかった")

    /**
     * 復号する。**できなければ null。投げない。**
     *
     * 別の利用者が書いたもの、別の PC から持って来たもの、暗号化前の古い版が
     * 書いたもの、単に壊れたもの —— どれも通常運転の範囲で、
     * 呼び出し側は「無かったこと」にして進めばよい。
     */
    fun unprotect(cipher: ByteArray): ByteArray? = transform(unprotectHandle, cipher)

    /**
     * 入出力ともブロブで受け渡す。**[Arena] を閉じると入力側の領域は消える**ので、
     * 出力は配列へ写してから返す。
     *
     * 出力ブロブの中身は **DPAPI が `LocalAlloc` で確保している**ため、
     * `Arena` では解放されない。[localFree] で明示的に返す。
     */
    private fun transform(handle: MethodHandle, input: ByteArray): ByteArray? =
        Arena.ofConfined().use { arena ->
            val inputBlob = blobOf(arena, input)
            val entropyBlob = blobOf(arena, ENTROPY)
            val outputBlob = arena.allocate(dataBlob)

            val succeeded = handle.invokeExact(
                inputBlob,
                MemorySegment.NULL,
                entropyBlob,
                MemorySegment.NULL,
                MemorySegment.NULL,
                CRYPTPROTECT_UI_FORBIDDEN,
                outputBlob,
            ) as Int

            if (succeeded == 0) return@use null

            val size = outputBlob.get(int, BLOB_SIZE_OFFSET)
            val data = outputBlob.get(pointer, BLOB_DATA_OFFSET)

            /*
             * **返ってきたポインタは長さを持たない**（ゼロ長セグメント）。
             * `reinterpret` で長さを与えないと1バイトも読めない。
             */
            val copied = data.reinterpret(size.toLong()).toArray(ValueLayout.JAVA_BYTE)
            localFree.invokeExact(data) as MemorySegment
            copied
        }

    private fun blobOf(arena: Arena, bytes: ByteArray): MemorySegment {
        val payload = arena.allocate(bytes.size.toLong())
        MemorySegment.copy(bytes, 0, payload, ValueLayout.JAVA_BYTE, 0L, bytes.size)

        val blob = arena.allocate(dataBlob)
        blob.set(int, BLOB_SIZE_OFFSET, bytes.size)
        blob.set(pointer, BLOB_DATA_OFFSET, payload)
        return blob
    }

    private fun handleOf(
        lookup: SymbolLookup,
        name: String,
        descriptor: FunctionDescriptor,
    ): MethodHandle {
        val symbol = lookup.find(name)
            .orElseThrow { IllegalStateException("$name が見つからない") }
        return linker.downcallHandle(symbol, descriptor)
    }

    private const val CRYPT32 = "crypt32.dll"
    private const val KERNEL32 = "kernel32.dll"

    /** 64bit の `DATA_BLOB` で `cbData` の後ろに入る詰め物。 */
    private const val PADDING_BYTES = 4L

    private const val BLOB_SIZE_OFFSET = 0L
    private const val BLOB_DATA_OFFSET = 8L

    /**
     * 利用者に確認の窓を出させない。**出されても困る**（通信の途中で呼ばれる）。
     */
    private const val CRYPTPROTECT_UI_FORBIDDEN = 0x1

    /**
     * 追加のエントロピー。**秘密ではない。**
     *
     * 配布物からも、公開したソースからも読める。これが分けているのは
     * 「本アプリの暗号文」と「同じ利用者の他のアプリの暗号文」だけで、
     * **本人に対する強度は 1 ビットも上がらない。**
     *
     * それでも渡すのは、DPAPI の暗号文を無差別に復号して回る道具が
     * そのままでは通らなくなるため。**気休めであることを承知で置く。**
     */
    private val ENTROPY: ByteArray = "com.mixednuts.nutplayer".toByteArray(Charsets.UTF_8)
}
