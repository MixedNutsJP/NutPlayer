import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    // 設定とトークンを JSON で保存する（docs/adr/0041）。@Serializable を使うので要る。
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Windows 版（docs/adr/0033）。
 *
 * 現時点では**骨組み**。フェイクのライブラリを一覧に出すところまでで、
 * 通信も再生もまだ繋いでいない。目的は
 * **`shared` の jvm ターゲットが実際にリンクできることを確かめる**こと。
 */
kotlin {
    /**
     * **FFM（Foreign Function & Memory API）は JDK 22 で正式化された**ので 22 を要求する。
     * 音声出力が miniaudio を FFM 経由で叩くため（docs/adr/0034）。
     *
     * 開発機に入っているかに依存させず、Gradle のツールチェーン解決に落とさせる
     * （`settings.gradle.kts` の foojay-resolver）。
     * Kotlin 2.0.21 が出せる JVM ターゲットの上限も 22 なので、ここを上げるときは
     * Kotlin の版も一緒に見ること。
     *
     * `shared` は 11 で出しているが、上位の JVM から問題なく読める。
     */
    jvmToolchain(22)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    // 通信の組み立て。Retrofit / OkHttp / DTO は shared から api で降りてくるので、
    // ここで足すのは「組み立てに要るもの」だけ。
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp.logging)

    // Compose Desktop の Dispatchers.Main は Swing の EDT に乗る。
    implementation(libs.kotlinx.coroutines.swing)

    // 純粋なロジックだけを JVM のテストで検証する（`:desktopApp:test`）。
    // 画面も音声デバイスもここでは触らない。
    testImplementation(libs.junit)
}

/**
 * **実行も JDK 22 で行う。** `jvmToolchain(22)` はコンパイルにしか効かず、
 * 実行タスクは既定で Gradle デーモンの JDK（現状 21）を使う。
 * FFM は 22 で正式化されたので、そのままだと `UnsupportedClassVersionError` で落ちる。
 */
val javaRuntime22 = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(22))
}

compose.desktop {
    application {
        mainClass = "com.mixednuts.nutplayer.desktop.MainKt"

        /*
         * Compose の `run` は `executable` を自分で設定するため、`javaLauncher` を
         * 重ねると衝突する（"does not match toolchain from javaLauncher property"）。
         * こちらは `javaHome` で渡す。
         */
        javaHome = javaRuntime22.get().metadata.installationPath.asFile.absolutePath

        /*
         * 開発中の起動時に渡すもの。
         *
         * - `--enable-native-access`: FFM を使うと決めているので警告を黙らせる
         * - `nutplayer.native.dir`: nutaudio.dll の置き場（`native/build.ps1` の出力）
         *
         * 音源の場所は固定しない。`-Pmusic=<path>` で渡す（docs/adr/0040）。
         */
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED")
        jvmArgs += "-Dnutplayer.native.dir=${rootProject.file("native/build").absolutePath}"
        (project.findProperty("music") as String?)?.let {
            jvmArgs += "-Dnutplayer.music.dir=$it"
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "NutPlayer"
            // jpackage は 1.0.0 未満を受け付けない。Android 版の版とは独立させる
            // （docs/adr/0036 決定4）。
            packageVersion = "1.0.0"
        }
    }
}

/**
 * 音声経路の疎通確認（docs/adr/0034）。**アプリの機能ではなく検証用。**
 *
 *   ./gradlew :desktopApp:probeAudio -Pfile=<path> [-Pmode=shared|shared-bp|exclusive]
 *
 * `nutaudio.dll` は `native/build.ps1` で先に作っておくこと。
 */
tasks.register<JavaExec>("probeAudio") {
    group = "verification"
    description = "デコード → DSP → WASAPI を1曲流して、アンダーランの有無を見る"
    mainClass.set("com.mixednuts.nutplayer.desktop.audio.AudioProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    // FFM は既定で警告を出す。使うと決めているので黙らせる。
    // 標準出力は UTF-8 に固定する。既定だとコンソールのコードページ（日本語環境は
    // CP932）で出るため、リダイレクトすると日本語が壊れる。
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)

    // `project` を実行時に触ると configuration cache と衝突する。
    // Provider にして構成フェーズで解決させる。
    val probeFile = providers.gradleProperty("file")
    val probeMode = providers.gradleProperty("mode")
    val probeEffects = providers.gradleProperty("effects")
    val probeVolume = providers.gradleProperty("volume")
    argumentProviders.add(
        CommandLineArgumentProvider {
            // 位置引数なので、後ろだけ渡すことはできない。空文字で埋める。
            listOf(
                probeFile.orNull.orEmpty(),
                probeMode.orNull.orEmpty(),
                probeEffects.orNull.orEmpty(),
                probeVolume.orNull.orEmpty(),
            )
        },
    )
}

/**
 * 再生の一連の操作を UI と同じ経路で確かめる（docs/adr/0040）。
 *
 *   ./gradlew :desktopApp:probePlayback -Pmusic=<dir> [-Palbum=<albumId>]
 *
 * **画面を合成クリックで動かす検証はしない。** 利用者のマウスと取り合ううえ、
 * 座標がずれると黙って別のものを押す。
 */
tasks.register<JavaExec>("probePlayback") {
    group = "verification"
    description = "アルバム再生・シーク・一時停止・曲送りを通しで確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.audio.PlaybackProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)

    val musicDir = providers.gradleProperty("music")
    val album = providers.gradleProperty("album")
    doFirst {
        musicDir.orNull?.let { systemProperty("nutplayer.music.dir", it) }
    }
    argumentProviders.add(CommandLineArgumentProvider { listOfNotNull(album.orNull) })
}

/**
 * 実サーバとの疎通確認（docs/adr/0041）。**アプリの機能ではなく検証用。**
 *
 *   $env:NUTPLAYER_USER = "…"; $env:NUTPLAYER_PASSWORD = "…"
 *   ./gradlew :desktopApp:probeServer -Pserver=https://…
 *
 * **パスワードは環境変数で渡す。** コマンドライン引数はシェルの履歴に残り、
 * 実行中は他プロセスから読める。-Ppassword= も受けるが推奨しない。
 *
 * 一度ログインすればトークンが保存されるので、次からは -Pserver も省ける。
 */
tasks.register<JavaExec>("probeServer") {
    group = "verification"
    description = "ログイン → /auth/me → ライブラリ同期 を通しで確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.data.ServerProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("-Dstdout.encoding=UTF-8")

    // 切り分け用。NUTPLAYER_PREFER_IPV6 を設定すると IPv6 を先に試す。
    if (System.getenv("NUTPLAYER_PREFER_IPV6") != null) {
        jvmArgs("-Djava.net.preferIPv6Addresses=true")
    }

    // 環境変数はそのまま子プロセスへ渡る。ここでは何もしない。
    val server = providers.gradleProperty("server")
    val user = providers.gradleProperty("user")
    val password = providers.gradleProperty("password")
    argumentProviders.add(
        CommandLineArgumentProvider {
            // 位置引数なので、後ろだけ渡すことはできない。空文字で埋める。
            listOf(server.orNull.orEmpty(), user.orNull.orEmpty(), password.orNull.orEmpty())
        },
    )
}

/**
 * 出力先の列挙と、開けるかどうかを確かめる（docs/adr/0049）。
 *
 *   ./gradlew :desktopApp:probeDevices
 *
 * **音は鳴らない。** 1フレームも書かないので、デバイスは回り始めないまま閉じる。
 */
tasks.register<JavaExec>("probeDevices") {
    group = "verification"
    description = "再生デバイスを列挙し、共有／排他で開けるかと実際の形式を確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.audio.OutputProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)
}

/**
 * アーティストとフォルダの経路を実データで確かめる（docs/adr/0047）。
 *
 *   ./gradlew :desktopApp:probeLibrary
 *
 * 先に probeServer でログインしておくこと。**音は鳴らない。**
 */
tasks.register<JavaExec>("probeLibrary") {
    group = "verification"
    description = "アーティストでの絞り込みと、フォルダの木・フォルダからの再生を確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.data.LibraryProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("-Dstdout.encoding=UTF-8")
}

/**
 * サーバから落として鳴らすところまでを通しで確かめる（docs/adr/0042）。
 *
 *   ./gradlew :desktopApp:probeStreaming [-Palbum=<albumId>] [-Plimit=<MB>] [-Pmode=exclusive|shared-bp]
 *
 * 先に probeServer でログインしておくこと。
 *
 * `-Plimit` はキャッシュ上限の上書き。**捨てる動きを確かめる**ときに使う
 * （既定の 8GB のままではこの検証で埋まらない）。
 */
tasks.register<JavaExec>("probeStreaming") {
    group = "verification"
    description = "同期 → ストリーミング再生 → シーク → 曲送り → 曲間 → キャッシュ整理 を通しで確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.data.StreamingProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)

    val album = providers.gradleProperty("album")
    val cacheLimit = providers.gradleProperty("limit")
    val outputMode = providers.gradleProperty("mode")
    argumentProviders.add(
        CommandLineArgumentProvider {
            // 位置引数なので、後ろだけ渡すことはできない。空文字で埋める。
            listOf(album.orNull.orEmpty(), cacheLimit.orNull.orEmpty(), outputMode.orNull.orEmpty())
        },
    )
}
