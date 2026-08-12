import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Android 版と Windows 版で共有するコード（docs/adr/0033）。
 *
 * 置くのは **domain・DSP・M3U** だけ。UI は共有しない。
 * Android 固有のもの（Media3・Room・DataStore・Hilt の配線）は `androidApp` に残る。
 */
kotlin {
    androidTarget {
        compilerOptions {
            // androidApp と揃える。ここだけ上げると androidApp から読めなくなる。
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        /**
         * **両ターゲットとも JVM なので、共有コードは JVM API を使ってよい**（docs/adr/0033 決定2）。
         *
         * `commonMain` は全ターゲット共通のメタデータとしてコンパイルされるため、
         * `javax.inject`（注釈）・`java.nio`（M3U の文字コード判定）・
         * `java.text`（曲順の自然順ソート）が**使えない**。
         * 中間ソースセットを1つ挟むことで、そのまま置ける。
         *
         * iOS を作る予定は無い（docs/01-overview §2）。将来ターゲットが増えたときに
         * **本当に共通なものだけ `commonMain` へ降ろす**、という順序で足りる。
         */
        val jvmSharedMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                api(libs.kotlinx.coroutines.core)
                api(libs.javax.inject)

                // 通信層（docs/04-api-design.md の実装）も共有する。
                // Retrofit と OkHttp は JVM のライブラリなので、両ターゲットでそのまま動く。
                // Retrofit のインターフェースと DTO を呼び出し側が触るので api で公開する。
                api(libs.retrofit)
                api(libs.okhttp)
                api(libs.kotlinx.serialization.json)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        jvmMain.get().dependsOn(jvmSharedMain)

        /**
         * テストは JVM ターゲットで1回だけ走らせる（`:shared:jvmTest`）。
         *
         * Android 側でも走らせると同じ検証が二重になる。ここにあるのは
         * **Android を一切参照しないコード**なので、JVM で通れば端末でも通る。
         */
        jvmTest.dependencies {
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

android {
    namespace = "com.mixednuts.nutplayer.shared"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
