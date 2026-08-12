pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

/**
 * Gradle にツールチェーン（JDK）を取りに行かせる。
 *
 * 音声出力に **FFM（JDK 22 で正式化）** を使うため（docs/adr/0034）、
 * 手元の JDK 21 では足りない。開発機に何が入っているかへ依存させず、
 * **必要な版を Gradle が落としてくる**形にする。
 *
 * `settings.gradle.kts` では `pluginManagement` → `plugins` の順でなければならない。
 */
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "NutPlayer"

/**
 * Windows 版を足すにあたり、Gradle ルートを `android/` からリポジトリ直下へ上げた
 * （→ docs/adr/0036-keep-one-repository.md）。
 *
 * `:app` という名前はプラットフォームが1つのときにしか成り立たない。
 * 今後 `:shared` / `:desktopApp` が並ぶので、**どのアプリかが名前で分かる**ようにする。
 */
include(":shared")
include(":androidApp")
include(":desktopApp")
