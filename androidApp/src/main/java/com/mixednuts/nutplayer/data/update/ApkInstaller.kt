package com.mixednuts.nutplayer.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 落とした APK を OS のインストーラへ渡す（docs/adr/0031）。
 *
 * **無言で入れ替えることはできない。** 端末所有者権限を持たないアプリは、
 * 必ず OS の標準インストール画面を経由する。ここでできるのはそこへ渡すところまで。
 */
@Singleton
class ApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * 「不明なアプリのインストール」が本アプリに許可されているか。
     *
     * minSdk 26 なので、この API は常に存在する。
     */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /**
     * いま端末に入っている版。
     *
     * **`BuildConfig.VERSION_CODE` では判定できない。** あちらはビルド時に焼かれた値で、
     * 動いているプロセスの中では更新しても変わらない。実際に入れ替わったかは
     * `PackageManager` に聞くしかない。
     */
    fun installedVersionCode(): Long = PackageInfoCompat.getLongVersionCode(
        context.packageManager.getPackageInfo(context.packageName, 0),
    )

    /** いま端末に入っている版の表示名。[installedVersionCode] と同じ理由で PackageManager から取る。 */
    fun installedVersionName(): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** 許可を与える設定画面。**アプリ一覧から探させない。** */
    fun permissionSettingsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * インストール画面を開く。
     *
     * **`file://` では渡せない。** API 24 以降は `FileUriExposedException` になるため、
     * [FileProvider] の `content://` にして読み取り許可を付ける。
     */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, MIME_APK)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private companion object {
        const val MIME_APK = "application/vnd.android.package-archive"
    }
}
