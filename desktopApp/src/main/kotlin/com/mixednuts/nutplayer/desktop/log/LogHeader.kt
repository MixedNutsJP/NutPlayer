package com.mixednuts.nutplayer.desktop.log

/**
 * 記録の先頭に置く環境（docs/adr/0082 決定2）。
 *
 * ```
 * SYSTEM [Windows 11, 10.0, amd64]
 * PRODUCT [NutPlayer 1.9.2, C:\…\NutPlayer\NutPlayer.exe]
 * RUNTIME [22.0.2+9, Eclipse Adoptium, heap max 4096MB]
 * USER [tukas]
 * 記録を開始しました。
 * ```
 *
 * **時刻を付けない。** 1行目から「どの版のどの機械か」が読めるようにするためのもので、
 * いつ書かれたかはファイル名が持っている。
 *
 * **トグルの値に関係なく必ず書く**（決定2）。
 * ここを設定の読み込み待ちにすると、標準レベルの筆頭に挙げた
 * 「起動と版」がいちばん出ないことになる。
 *
 * 見本（RoboOperator）の `HOST [MAC アドレス…]` は**採らない**。
 * ライセンス認証のための欄で、NutPlayer には機械を見分ける必要が無い。
 */
data class LogHeader(
    val system: String,
    val product: String,
    val runtime: String,
    val user: String,
) {

    fun lines(): List<String> = listOf(
        "SYSTEM [$system]",
        "PRODUCT [$product]",
        "RUNTIME [$runtime]",
        "USER [$user]",
        OPENING,
    )

    companion object {

        /** 見本の `Logging started.` に当たる行。**文書の言語に合わせる。** */
        const val OPENING = "記録を開始しました。"

        /**
         * いま動いている環境から組み立てる。
         *
         * [version] は `InstalledVersion` から渡す。
         * **読めないことがある**ので、呼ぶ側が「不明」を入れてよい。
         */
        fun ofThisMachine(version: String): LogHeader = LogHeader(
            system = listOf(
                System.getProperty("os.name"),
                System.getProperty("os.version"),
                System.getProperty("os.arch"),
            ).joinToString(", "),
            /*
             * **起動したファイルの場所を書く。** 配布物なら
             * `…\Programs\NutPlayer\NutPlayer.exe`、開発ツリーなら `…\java.exe` になる。
             * 「どちらを動かしているか」は不具合の切り分けで毎回聞くことになるので、
             * 推測できる形で残す。
             */
            product = listOfNotNull(
                "NutPlayer $version",
                ProcessHandle.current().info().command().orElse(null),
            ).joinToString(", "),
            runtime = listOf(
                System.getProperty("java.version"),
                System.getProperty("java.vendor"),
                "heap max ${Runtime.getRuntime().maxMemory() / MEGABYTE}MB",
            ).joinToString(", "),
            // **OS のユーザ名は伏せない**（決定6）。パスに出るので伏せても意味が無い。
            user = System.getProperty("user.name") ?: "不明",
        )

        private const val MEGABYTE = 1024L * 1024L
    }
}
