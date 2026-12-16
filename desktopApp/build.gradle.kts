import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.io.File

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
 * **実サーバに繋ぎ、鳴らすところまで動いている。**
 * 認証と同期は `shared` の通信層をそのまま使い（docs/adr/0041）、
 * 一覧は実ライブラリ、再生は miniaudio + FFM（docs/adr/0042・0034）。
 * 出力は WASAPI を自前で叩き、排他と共有 BP に対応する（docs/adr/0050・0052）。
 *
 * フェイクを一覧に出していたのは骨組みの頃の話で、いまは `src/test` の
 * ユースケース試験でしか使っていない。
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
    // 起動直後の重なりを作るのに要る（docs/adr/0080 決定4 の直列化）。
    testImplementation(libs.kotlinx.coroutines.test)
}

/**
 * **実行も JDK 22 で行う。** `jvmToolchain(22)` はコンパイルにしか効かず、
 * 実行タスクは既定で Gradle デーモンの JDK（現状 21）を使う。
 * FFM は 22 で正式化されたので、そのままだと `UnsupportedClassVersionError` で落ちる。
 */
val javaRuntime22 = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(22))
}

/**
 * **Windows 版の版。ここだけを書き換える**（docs/adr/0053）。
 *
 * Android 版（`androidApp` の `appVersionName`）とは**独立**させる
 * （docs/adr/0036 決定4）。片方を上げてももう片方は上げない。
 *
 * `major.minor.patch` の3つ組。jpackage が 1.0.0 未満を受け付けないので
 * ここから始める。インストーラの上書き判定にも使うため、
 * **配布するたびに必ず上げること。**
 */
val desktopAppVersion = "1.9.3"

/**
 * `nutaudio.dll` をアプリへ同梱する置き場（docs/adr/0053 決定3）。
 *
 * Compose はここの `windows/` 配下を配布物の `app/resources` へ写し、
 * 実行時に `compose.application.resources.dir` で指し示す。
 * `NutAudioLibrary` はそのシステムプロパティを見るので、開発中と配布後で
 * 同じ探索経路が使える。
 *
 * **DLL は生成物なのでリポジトリに置かない。** ビルドのたびにここへ写す。
 */
val appResources: Provider<Directory> = layout.buildDirectory.dir("appResources")

/*
 * **設定キャッシュに乗せるため、パスは文字列で握る。**
 * タスクの中から `rootProject` を触るとスクリプトごと直列化しようとして落ちる。
 */
val nativeLibraryPath: String = rootProject.file("native/build/nutaudio.dll").absolutePath

val copyNativeLibrary by tasks.registering(Copy::class) {
    description = "nutaudio.dll を配布物へ同梱する置き場へ写す"
    from(nativeLibraryPath)
    into(appResources.map { it.dir("windows") })

    /*
     * **DLL が無ければ止める。** 無いまま配布物を作ると、
     * 起動して初めて「見つからない」で落ちる installer ができ上がる。
     *
     * `Copy` は元が無くても黙って何もしないので、入力として宣言して落とす。
     * （`doFirst` で自前の文言を出すとスクリプトごと直列化しようとして
     * 設定キャッシュに乗らない。）
     */
    inputs.file(nativeLibraryPath)
        .withPropertyName("nutaudio.dll（先に `powershell native/build.ps1`）")
}

/**
 * インストーラの同意画面に出す文面を作る（docs/adr/0074 決定3）。
 *
 * **[LICENSE] を手で写さない。** 2枚になると必ず片方が古くなる。
 * リポジトリ直下の [LICENSE] と [THIRD-PARTY-NOTICES.md] を読み、
 * Inno Setup の `LicenseFile` が受け取れる1枚の txt に束ねる。
 *
 * 同梱 JRE（GPLv2 + Classpath Exception）の在りかもここで案内する。
 * 条項そのものは jpackage が `runtime/legal/` へ置いて満たしている。
 */
val licenseSourceFile: String = rootProject.file("LICENSE").absolutePath
val noticesSourceFile: String = rootProject.file("THIRD-PARTY-NOTICES.md").absolutePath
val installerLicenseFile: Provider<RegularFile> =
    layout.buildDirectory.file("installer/LICENSE.txt")

val writeInstallerLicense by tasks.registering {
    group = "distribution"
    description = "インストーラの同意画面に出すライセンス文面を束ねる"

    // **パスは文字列に畳んでから握る。** タスクの中から layout や rootProject を
    // 触るとスクリプトごと直列化しようとして設定キャッシュに乗らない。
    val license = licenseSourceFile
    val notices = noticesSourceFile
    val target = installerLicenseFile

    inputs.file(license).withPropertyName("LICENSE")
    inputs.file(notices).withPropertyName("THIRD-PARTY-NOTICES.md")
    outputs.file(target)

    doLast {
        val out = target.get().asFile
        out.parentFile.mkdirs()
        out.writeText(
            buildString {
                // **ここで名乗らない。** LICENSE の冒頭が既に "NutPlayer" で始まる
                // （docs/adr/0077 で差し替えた）。足すと二重になる。
                appendLine(File(license).readText().trim())
                appendLine()
                appendLine("=".repeat(70))
                appendLine()
                appendLine("第三者成果物について")
                appendLine()
                appendLine("本アプリは Kotlin / Compose Multiplatform / OkHttp / miniaudio など")
                appendLine("の成果物を利用しています。一覧と各ライセンスは、インストール後の")
                appendLine("THIRD-PARTY-NOTICES.md にあります。")
                appendLine("**上記のライセンスはそれらには及びません。**")
                appendLine()
                appendLine("同梱の Java 実行環境（Eclipse Temurin）は GNU General Public")
                appendLine("License version 2 with the Classpath Exception で提供されています。")
                appendLine("ライセンス文と第三者成果物の告知は、インストール後の")
                appendLine("runtime/legal/ 以下にあります。")
                appendLine()
                appendLine("=".repeat(70))
                appendLine()
                appendLine(File(notices).readText().trim())
            },
        )
    }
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
         * **ここに書いたものは配布物にも焼き込まれる。**
         * 開発機のパスを混ぜないこと（`-Dnutplayer.native.dir` を入れていたため、
         * インストールした版が開発ツリーの DLL を読んでしまう状態だった）。
         * 開発中だけの指定は下の `run` タスクで足す。
         */
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED")

        /*
         * **自分の版を実行時に知るため**（docs/adr/0054）。
         *
         * 更新の判定に要る。`jpackage.app-version` でも取れるが、あれは
         * 配布物でしか入らないので、開発中の起動と食い違う。
         * ここへ書けば `run` にも配布物にも同じ値が入る。
         *
         * **開発機のパスと違い、版は焼き込んでよい**（機械に依存しないため）。
         */
        jvmArgs += "-Dnutplayer.version=$desktopAppVersion"

        /*
         * **ProGuard は通さない**（docs/adr/0074 決定6。docs/adr/0060 を撤回）。
         *
         * リポジトリを公開したので、名前を隠しても意味がない。
         * 縮小も同時に外した — 配布物は 15 MB ほど大きくなるが、
         * **keep 規則の取りこぼしで配布物だけが壊れる罠が消える。**
         * FFM とリフレクションで名前を引いている箇所が多く、
         * あの罠は ADR-0060 の背景でも ADR-0069 でも実際に踏んでいる。
         *
         * 配布に使うのは `createDistributable`（素の経路）。
         */

        nativeDistributions {
            /*
             * **配布するのは Inno Setup で包んだ exe**（docs/adr/0053 決定2）。
             * 材料は `createDistributable` が出す「JRE 同梱のアプリ一式」で、
             * jpackage の `exe` / `msi` は使わない（あれは WiX を呼ぶ）。
             *
             * ただし `targetFormats` を空にはできない（Compose が拒む）。
             * **`AppImage` を指定して jpackage の installer を作らせない。**
             */
            targetFormats(TargetFormat.AppImage)

            packageName = "NutPlayer"
            packageVersion = desktopAppVersion
            description = "NutPlayer — 自宅 LAN の音楽ライブラリを再生する"
            vendor = "MixedNuts"

            appResourcesRootDir.set(appResources)

            /*
             * 同梱する JRE のモジュール（docs/adr/0053 決定4）。
             *
             * `suggestRuntimeModules` が挙げるのは `java.instrument` と
             * `jdk.unsupported` の2つだけ。**あれは静的解析なので、
             * 実行時に読み込まれるものを見つけられない。**
             *
             * `jdk.crypto.ec` がそれ。楕円曲線の暗号方式で、NutStream は
             * Cloudflare 経由（ECDSA 証明書・ECDHE 鍵交換）なので、
             * 抜けると**インストールした版だけ HTTPS が繋がらない。**
             * 開発中は完全な JDK で動くので気づけない。
             */
            modules("java.instrument", "jdk.unsupported", "jdk.crypto.ec")

            windows {
                /*
                 * **Android 版と同じアイコン**（docs/adr/0053 の追記）。
                 *
                 * 手で似せたものではなく、`androidApp` のベクタと色から起こしてある
                 * （`installer/IconFromAndroid.java`）。Android 側を変えたときは
                 * あれを走らせ直すこと。
                 */
                iconFile.set(project.file("installer/NutPlayer.ico"))
            }
        }
    }
}

/*
 * **Compose のタスクは `afterEvaluate` で登録される。**
 * `tasks.named(...)` で掴むとこの時点ではまだ存在せず、
 * 「Task with name 'createDistributable' not found」で設定ごと落ちる。
 * 名前で待ち構える形にする。
 */
tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(copyNativeLibrary)
}

/**
 * Inno Setup のコンパイラ（docs/adr/0053 決定2）。
 *
 * winget で入れると `%LOCALAPPDATA%\Programs` の下に来る（ユーザー単位）。
 * 手で入れると `Program Files (x86)` になる。**どちらも見る。**
 * 別の場所なら `-Piscc=<path>` で渡す。
 */
val innoSetupCompiler: String? = (project.findProperty("iscc") as String?)
    ?: sequenceOf(
        "${System.getenv("LOCALAPPDATA")}\\Programs\\Inno Setup 6\\ISCC.exe",
        "C:\\Program Files (x86)\\Inno Setup 6\\ISCC.exe",
        "C:\\Program Files\\Inno Setup 6\\ISCC.exe",
    ).firstOrNull { File(it).exists() }

val installerScript: String = layout.projectDirectory.file("installer/NutPlayer.iss").asFile.absolutePath
val installerOutputDir: Provider<Directory> = layout.buildDirectory.dir("installer")

/**
 * 配布用のインストーラを作る（docs/adr/0053）。
 *
 * ```
 * powershell native/build.ps1                    # 先に DLL を作っておくこと
 * ./gradlew :desktopApp:packageInstaller
 * ```
 *
 * 出力は `desktopApp/build/installer/NutPlayer_v<version>_setup.exe`。
 * **版は [desktopAppVersion] だけを書き換える。**
 */
val packageInstaller by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Inno Setup で配布用のインストーラ（JRE 同梱）を作る"
    // **素の `createDistributable` を使う**（docs/adr/0074 決定6 で ProGuard を外した）。
    dependsOn("createDistributable")
    // 同意画面の文面（docs/adr/0074 決定3）。
    dependsOn(writeInstallerLicense)

    /*
     * **引数は文字列に畳んでから渡す。**
     * `argumentProviders` にラムダを積むとスクリプトごと直列化しようとして
     * 設定キャッシュに乗らない（`copyNativeLibrary` の `doFirst` と同じ罠）。
     */
    val appImagePath = layout.buildDirectory
        .dir("compose/binaries/main/app/NutPlayer").get().asFile.absolutePath
    val outputPath = installerOutputDir.get().asFile.absolutePath

    // **無いことを実行時まで黙らせない。** 入れ忘れは一番よくある失敗。
    executable = innoSetupCompiler
        ?: "ISCC.exe が見つからない。`winget install JRSoftware.InnoSetup` で入れるか -Piscc=<path> で渡すこと"

    val licensePath = installerLicenseFile.get().asFile.absolutePath
    val noticesPath = noticesSourceFile

    args(
        "/DAppVersion=$desktopAppVersion",
        "/DAppDir=$appImagePath",
        "/DOutputDir=$outputPath",
        // 同意画面に出す文面と、アプリへ同梱する告知（docs/adr/0074 決定3）。
        "/DLicenseFile=$licensePath",
        "/DNoticesFile=$noticesPath",
        installerScript,
    )

    /*
     * **入力を宣言しないと古いインストーラが残る。**
     *
     * 出力だけ宣言していたときは、アプリ一式を作り直しても
     * `packageInstaller` が `UP-TO-DATE` になり、**中身が古いまま**の
     * exe が出来ていた。作り直したつもりで配る事故になる。
     */
    inputs.dir(appImagePath).withPropertyName("アプリ一式")
    inputs.file(installerScript).withPropertyName("Inno Setup のスクリプト")
    inputs.file(licensePath).withPropertyName("同意画面の文面")
    inputs.file(noticesPath).withPropertyName("第三者成果物の告知")
    inputs.property("version", desktopAppVersion)

    outputs.dir(installerOutputDir)
}

/*
 * **開発中の起動でだけ渡すもの。**
 *
 * - `nutplayer.native.dir`: `native/build.ps1` の出力（配布物には焼かない）
 * - 音源の場所は固定しない。`-Pmusic=<path>` で渡す（docs/adr/0040）
 */
tasks.withType<JavaExec>().matching { it.name == "run" }.configureEach {
    jvmArgs("-Dnutplayer.native.dir=${rootProject.file("native/build").absolutePath}")
    (project.findProperty("music") as String?)?.let {
        jvmArgs("-Dnutplayer.music.dir=$it")
    }

    /*
     * **外から開かれた1曲を渡す**（docs/adr/0079 決定6）。
     *
     *   ./gradlew :desktopApp:run -Popen=<path>
     *
     * 配布物ではエクスプローラが `args[0]` に入れてくる経路。
     * **画面を出してから鳴るか**（docs/adr/0084）を開発ツリーで確かめるのに要る。
     *
     * **`args(...)` をここで足しても効かない。** Compose の `run` が後から
     * 自前の値で上書きするため（2026-12-16 に実測。`OPEN` の行が出なかった）。
     * **実行直前に入れ直す。**
     */
    (project.findProperty("open") as String?)?.let { opened ->
        doFirst { args = listOf(opened) }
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
/**
 * プレイリストの作成・書き出し・取り込みを通しで確かめる（docs/adr/0055）。
 *
 *   ./gradlew :desktopApp:probePlaylist
 *
 * **音は鳴らない。** 見たいのは M3U の往復で、特に自分が書いたものを
 * 自分で読み直せるか（＝ Android 版が書いたものも読めるか）。
 */
/**
 * 外から開かれた1曲の扱いを確かめる（docs/adr/0079）。
 *
 * ```
 * ./gradlew :desktopApp:probeOpenFile -Pfile=<音源のパス>
 * ```
 *
 * **音は鳴らない。** タグが読めるか・ライブラリに触らないか・
 * 単一起動の受け渡しが往復するかを見る。
 */
tasks.register<JavaExec>("probeOpenFile") {
    group = "verification"
    description = "外から開かれた1曲の組み立てと、単一起動の受け渡しを確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.openfile.OpenFileProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)
    (project.findProperty("file") as String?)?.let { systemProperty("nutplayer.file", it) }
    // ロックを握ったまま留まる秒数。二重起動の検算に使う（docs/adr/0079 決定7）。
    (project.findProperty("hold") as String?)?.let { systemProperty("nutplayer.hold", it) }
}

/**
 * 実行時クラスパスをファイルへ出す（docs/adr/0079 決定7 の検算用）。
 *
 * **Gradle を介さずに2プロセス走らせるために要る。**
 * `gradlew` を2回呼ぶとプロジェクトロックで直列化され、
 * 「2つ目がロックを取れない」ことを確かめられない。
 */
tasks.register("dumpRuntimeClasspath") {
    group = "verification"
    description = "実行時クラスパスを build/runtime-classpath.txt へ出す"
    val classpath = sourceSets["main"].runtimeClasspath
    val target = layout.buildDirectory.file("runtime-classpath.txt")
    inputs.files(classpath)
    outputs.file(target)
    doLast {
        val out = target.get().asFile
        out.parentFile.mkdirs()
        out.writeText(classpath.joinToString(File.pathSeparator))
    }
}

tasks.register<JavaExec>("probePlaylist") {
    group = "verification"
    description = "プレイリストを作り、M3U へ書き出し、読み直せるかを確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.data.PlaylistProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)
}

/**
 * 保存されている暗号文が正しく復号できるかを実ファイルで確かめる（2026-12-11 の追跡）。
 *
 *   ./gradlew :desktopApp:probeCacheDump -Ptrack=1576
 *
 * **音も通信も無い。** 置き場のファイルを読んで復号するだけ。
 */
tasks.register<JavaExec>("probeCacheDump") {
    group = "verification"
    description = "暗号化した音声キャッシュが復号できるかを確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.stream.CacheDumpProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)
    (findProperty("track") as String?)?.let { args(it) }
}

/**
 * つまみの深さに対して各段がどれだけ効くかを測る（docs/adr/0072）。
 *
 *   ./gradlew :desktopApp:probeEffectSweep
 *
 * **音は鳴らない。** 音声デバイスを開かず、EffectChain にバッファを通すだけ。
 * `nutaudio.dll` も要らない。
 */
tasks.register<JavaExec>("probeEffectSweep") {
    group = "verification"
    description = "VEFX 8 段が深さに対してどう効くかを測る（音は鳴らない）"
    mainClass.set("com.mixednuts.nutplayer.desktop.audio.EffectSweepProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("-Dstdout.encoding=UTF-8")
}

/**
 * 手元のフォルダを歩いて Track が作れるかを実データで確かめる（docs/adr/0070 の宿題）。
 *
 *   ./gradlew :desktopApp:probeLocalScan -Pmusic=<dir>
 *
 * **音も通信も無く、読み取りだけで何も書かない。** スキャン時間も測る。
 */
tasks.register<JavaExec>("probeLocalScan") {
    group = "verification"
    description = "手元のフォルダを歩き、タグの読み取りと id の安定を確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.data.LocalScanProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("-Dstdout.encoding=UTF-8")
    (findProperty("music") as String?)?.let { args(it) }
}

/**
 * 暗号化したキャッシュが再生開始をどれだけ遅らせるかを測る（docs/adr/0069 の宿題2）。
 *
 *   ./gradlew :desktopApp:probeCache
 *
 * **音は鳴らない。** 音声デバイスを開かず、デコーダだけを開いて読む。
 * 通信もしない（手元のキャッシュを材料にする）。
 */
tasks.register<JavaExec>("probeCache") {
    group = "verification"
    description = "暗号化したキャッシュの開きとデコードを、直接開きと比べる"
    mainClass.set("com.mixednuts.nutplayer.desktop.stream.CacheProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
    systemProperty("nutplayer.native.dir", rootProject.file("native/build").absolutePath)
    (findProperty("file") as String?)?.let { args(it) }
}

/**
 * DPAPI が FFM から呼べるかを確かめる（docs/adr/0069 の宿題1）。
 *
 *   ./gradlew :desktopApp:probeProtection
 *
 * **音も通信も無く、ファイルも書かない。** 見たいのは往復と解放漏れ。
 * `nutaudio.dll` も要らない（叩くのは `crypt32.dll` と `kernel32.dll`）。
 */
tasks.register<JavaExec>("probeProtection") {
    group = "verification"
    description = "DPAPI の暗号化と復号が FFM から往復するかを確かめる"
    mainClass.set("com.mixednuts.nutplayer.desktop.data.ProtectionProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8")
}

/**
 * 再生モードの絵柄を PNG に焼く。
 *
 *   ./gradlew :desktopApp:probeIcons
 *
 * **画面は開かない。** パスは文字列で持っているので書き間違えても組み上がり、
 * テストでは捕まらない（ShuffleOn が一色の四角になっていた。docs/adr/0019 の追記）。
 * 出た絵は `desktopApp/build/icons` に置く。**目で見るための道具。**
 */
tasks.register<JavaExec>("probeIcons") {
    group = "verification"
    description = "再生モードの絵柄を PNG に焼いて目で確かめられるようにする"
    mainClass.set("com.mixednuts.nutplayer.desktop.ui.player.IconProbe")
    classpath = sourceSets["main"].runtimeClasspath
    javaLauncher.set(javaRuntime22)
    jvmArgs("-Dstdout.encoding=UTF-8")
    args(layout.buildDirectory.dir("icons").get().asFile.absolutePath)
}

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
