import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

/**
 * 署名設定はリポジトリ直下の `keystore.properties` から読む。
 *
 * **鍵ファイルもパスワードもリポジトリに入れない。** 鍵の実体はリポジトリの外に置き、
 * ここにはその絶対パスだけを書く（docs/09-release.md）。
 *
 * ファイルが無い環境（クローン直後・CI・他の開発者）でも `assembleRelease` は通す。
 * ここで失敗させると、**鍵を持たない人がビルドの検証すらできなくなる**。
 * その場合は未署名 APK が出るだけで、端末には入らないので事故にはならない。
 */
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}
val releaseStoreFile: String? = keystoreProperties.getProperty("storeFile")

/**
 * 版はここだけを書き換える。**`versionCode` は手で触らない。**
 *
 * `versionCode` は整数しか取れず、`versionName` とは別物。
 * 2つを別々に管理すると必ずズレるので、**`versionName` を唯一の情報源**にして導出する。
 *
 * ## 規則
 *
 * `versionName` を **[VERSION_RADIX] 進の位取り**として読むだけ（docs/09-release.md §5）。
 *
 * ```
 * versionCode = Σ part[i] × RADIX^(n-1-i)
 *
 * 0.1.0    →   0×100² +  1×100¹ +  0  =    100
 * 1.0.0    →   1×100² +  0×100¹ +  0  =  10000
 * 12.34.56 →  12×100² + 34×100¹ + 56  = 123456
 * ```
 *
 * **桁数も基数も式の中に埋めない。** 各桁の上限 0〜99 は基数から自動的に決まり、
 * 「なぜ 100 なのか」を覚えておく必要がない。
 * 4桁にしたくなったら `versionName` を4つにするだけで式は変わらない。
 *
 * **`versionCode` が下がる APK は上書きインストールできない。**
 * 自前配布には Play のような保護が無いので、単調増加はここで守る。
 */
val appVersionName = "1.8.0"

/** 各桁の取りうる値は 0 以上この未満。32bit に収まる範囲で余裕がある（major は 21万まで可）。 */
val versionRadix = 100

val appVersionCode = appVersionName.split(".").let { parts ->
    require(parts.size == 3) { "versionName は x.y.z 形式にすること: $appVersionName" }
    // Horner 法。桁数に依存しないので、これがそのまま一般項になる。
    parts.map(String::toInt).fold(0) { acc, part ->
        require(part in 0 until versionRadix) {
            "各桁は 0〜${versionRadix - 1} にすること（$versionRadix 進の位取りのため）: $appVersionName"
        }
        acc * versionRadix + part
    }
}

// 逆算して元に戻ることを確かめる。**式を触ったときにここで落ちる。**
// 位取りである以上ここは必ず一致し、一致しないなら規則が壊れている。
require(
    generateSequence(appVersionCode) { it / versionRadix }
        .take(appVersionName.split(".").size)
        .map { it % versionRadix }
        .toList().asReversed().joinToString(".") == appVersionName,
) { "versionCode $appVersionCode から $appVersionName を復元できない" }

android {
    namespace = "com.mixednuts.nutplayer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mixednuts.nutplayer"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // 鍵が無ければ設定ごと作らない。findByName が null を返し、未署名で出る。
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")

                // v1（JAR 署名）は API 24 未満のためのもの。minSdk 26 なので要らない。
                enableV1Signing = false
                // v2 は API 24 以降。これが実際に効く経路。
                enableV2Signing = true
                // v3 は API 28 以降で、**鍵のローテーションを可能にする**。
                // 将来ここを使いたくなったとき、後から足しても既存の利用者には適用できない。
                // 入れておくだけなら害が無いので最初から有効にする。
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")

            /*
             * **R8 は通さない**（docs/adr/0074 決定6。docs/adr/0060 を撤回）。
             *
             * リポジトリを公開したので、名前を隠しても意味がない。
             * 縮小も同時に外した — **APK は 3.12 MB から 16.19 MB になる**（実測）。
             * 代償は承知のうえで、keep 規則の取りこぼしで
             * **配布物だけが壊れる罠**を無くす方を採った。
             *
             * 大きさを取り戻すなら `isMinifyEnabled = true` と
             * `-dontobfuscate` の組み合わせに戻す。ADR-0074 決定6 の代替案。
             */
            isMinifyEnabled = false
            isShrinkResources = false
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

/**
 * 出力する APK の名前を `NutPlayer_v1.0.0.apk` にする。
 *
 * 既定の `app-release.apk` は**どの版かがファイル名から分からない**。
 * 自前配布ではファイルそのものを人に渡し、受け取った側の端末にも
 * その名前で残るため、版を名前に入れておく（docs/09-release.md §4）。
 *
 * **debug には `-debug` を付ける。** 付けないと release と同名になり、
 * 配布用と取り違えて上げてしまう目が生まれる。出力先のフォルダは別だが、
 * 手元にコピーした後は名前しか手掛かりが無い。
 */
androidComponents {
    onVariants { variant ->
        val suffix = if (variant.buildType == "release") "" else "-${variant.buildType}"
        variant.outputs.forEach { output ->
            (output as? com.android.build.api.variant.impl.VariantOutputImpl)
                ?.outputFileName
                ?.set("NutPlayer_v$appVersionName$suffix.apk")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // domain・DSP・M3U。Windows 版と共有する（docs/adr/0033）。
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Playback: ExoPlayer + MediaSession. media3-session is what gives us the
    // notification, Bluetooth controls and Android Auto for free.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    // Lets ExoPlayer share the app's OkHttp stack, so the auth header and the
    // connection pool are configured in exactly one place.
    implementation(libs.androidx.media3.datasource.okhttp)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.coil.compose)

    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
