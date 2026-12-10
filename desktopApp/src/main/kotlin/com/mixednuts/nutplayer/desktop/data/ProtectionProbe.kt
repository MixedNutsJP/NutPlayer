package com.mixednuts.nutplayer.desktop.data

import kotlin.system.measureNanoTime

/**
 * DPAPI が FFM から素直に呼べるかを確かめる
 * （[ADR-0069](../../../../../../../docs/adr/0069-encrypt-what-the-app-leaves-on-the-device.md) の宿題1）。
 *
 * ```
 * ./gradlew :desktopApp:probeProtection
 * ```
 *
 * **音も通信も無い。** ファイルも書かない。見たいのは5つ。
 *
 * 1. **往復するか。** `DATA_BLOB` の詰め物とポインタの受け渡しが合っているか
 * 2. **暗号文が平文と違うか。** 素通ししていないことの確認
 * 3. **壊した暗号文を拒むか。** 黙って壊れた値を返さないか
 * 4. **解放漏れが無いか。** 1万回まわしてヒープと RSS が膨らまないか
 * 5. **どれだけ時間がかかるか。** トークンは起動時に1回だけ読むが、念のため
 */
object ProtectionProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        val results = listOf(
            roundTrip(),
            differsFromPlain(),
            rejectsTampered(),
            rejectsForeign(),
            survivesRepetition(),
        )

        println()
        val failed = results.count { !it }
        if (failed == 0) {
            println("すべて通った（${results.size} 件）")
        } else {
            println("**$failed 件が通らなかった**（${results.size} 件中）")
        }
    }

    /** 1. 往復するか。トークンほどの大きさと、鍵ほどの大きさの両方で見る。 */
    private fun roundTrip(): Boolean {
        println("--- 往復 ---")

        val samples = listOf(
            "トークンほどの JSON" to SAMPLE_SESSION.toByteArray(Charsets.UTF_8),
            "鍵ほどの乱数 32 バイト" to ByteArray(32) { it.toByte() },
            "1 バイト" to byteArrayOf(0x7F),
            "大きめ 1MB" to ByteArray(1 shl 20) { (it % 251).toByte() },
        )

        return samples.all { (label, plain) ->
            val elapsed = measureNanoTime {
                val sealed = DataProtection.protect(plain)
                val opened = DataProtection.unprotect(sealed)

                if (opened == null || !opened.contentEquals(plain)) {
                    println("  $label → **戻ってこない**")
                    return@all false
                }
                println(
                    "  $label → 平文 ${plain.size}B / 暗号文 ${sealed.size}B" +
                        "（+${sealed.size - plain.size}B）",
                )
            }
            println("      ${"%.1f".format(elapsed / 1_000_000.0)} ms")
            true
        }
    }

    /** 2. 暗号文が平文と違うか。素通ししていたらここで気づく。 */
    private fun differsFromPlain(): Boolean {
        println("--- 素通ししていないか ---")

        val plain = SAMPLE_SESSION.toByteArray(Charsets.UTF_8)
        val sealed = DataProtection.protect(plain)

        /*
         * **部分一致も見る。** 全体が一致しなくても、平文がそのまま
         * 埋まっているなら暗号化できていない。
         */
        val contained = indexOf(sealed, plain) >= 0
        println(if (contained) "  **平文がそのまま入っている**" else "  平文は見当たらない")

        /** 同じ平文を2回暗号化したら違う暗号文になるか（毎回ソルトが変わるはず）。 */
        val again = DataProtection.protect(plain)
        val varies = !sealed.contentEquals(again)
        println(if (varies) "  2回暗号化すると別の暗号文になる" else "  **2回とも同じ暗号文**")

        return !contained && varies
    }

    /** 3. 壊した暗号文を拒むか。**投げずに null を返す**ことまで見る。 */
    private fun rejectsTampered(): Boolean {
        println("--- 壊した暗号文 ---")

        val sealed = DataProtection.protect(SAMPLE_SESSION.toByteArray(Charsets.UTF_8))
        val broken = sealed.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }

        val opened = runCatching { DataProtection.unprotect(broken) }
        return when {
            opened.isFailure -> {
                println("  **投げた**: ${opened.exceptionOrNull()}")
                false
            }
            opened.getOrNull() != null -> {
                println("  **壊れた値を復号して返した**")
                false
            }
            else -> {
                println("  null が返った（想定どおり）")
                true
            }
        }
    }

    /** 4. 本アプリ以外の暗号文（＝エントロピーが違う）を拒むか。 */
    private fun rejectsForeign(): Boolean {
        println("--- 本アプリの暗号文でないもの ---")

        // DPAPI の暗号文の形をしていない、ただのバイト列。
        val notSealed = ByteArray(256) { (it * 7).toByte() }

        val opened = runCatching { DataProtection.unprotect(notSealed) }
        return when {
            opened.isFailure -> {
                println("  **投げた**: ${opened.exceptionOrNull()}")
                false
            }
            opened.getOrNull() != null -> {
                println("  **復号できてしまった**")
                false
            }
            else -> {
                println("  null が返った（想定どおり）")
                true
            }
        }
    }

    /**
     * 5. 繰り返しても壊れないか。
     *
     * **`LocalFree` を忘れていると、ここで増え続ける。** ヒープではなく
     * ネイティブ側なので、`OutOfMemoryError` ではなく RSS の増加として出る。
     */
    private fun survivesRepetition(): Boolean {
        println("--- $REPETITIONS 回まわす ---")

        val plain = SAMPLE_SESSION.toByteArray(Charsets.UTF_8)
        val elapsed = measureNanoTime {
            repeat(REPETITIONS) {
                val sealed = DataProtection.protect(plain)
                val opened = DataProtection.unprotect(sealed)
                if (opened == null || !opened.contentEquals(plain)) {
                    println("  $it 回目で**戻ってこなくなった**")
                    return false
                }
            }
        }

        val perCall = elapsed / REPETITIONS / 1_000.0
        println("  通った。往復 1 回あたり ${"%.1f".format(perCall)} µs")
        println(
            "  **常駐量は OS 側で見ること。** タスクマネージャの「コミット サイズ」が" +
                "走る前後で増えていなければ解放できている",
        )
        return true
    }

    /** [haystack] の中から [needle] を探す。無ければ -1。 */
    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || needle.size > haystack.size) return -1
        val last = haystack.size - needle.size
        return (0..last).firstOrNull { start ->
            needle.indices.all { haystack[start + it] == needle[it] }
        } ?: -1
    }

    /** 本物らしい大きさにする。中身は作り物で、実在のトークンではない。 */
    private val SAMPLE_SESSION = """
        {"accessToken":"${"a".repeat(220)}","refreshToken":"${"r".repeat(64)}",
         "expiresAtEpochMs":1796000000000}
    """.trimIndent()

    private const val REPETITIONS = 10_000
}
