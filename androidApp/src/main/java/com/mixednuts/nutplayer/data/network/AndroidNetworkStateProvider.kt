package com.mixednuts.nutplayer.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import com.mixednuts.nutplayer.domain.network.NetworkStateProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 従量課金かどうかを `ConnectivityManager` に聞く（docs/adr/0025）。
 *
 * **回線の種別（`TRANSPORT_CELLULAR`）では見ない。** 利用者が「従量制課金接続」に
 * 設定した Wi-Fi を取りこぼし、無制限のモバイル回線を従量として扱ってしまう。
 * `NET_CAPABILITY_NOT_METERED` は**利用者と OS の判断がすでに畳み込まれた結果**なので、
 * こちらを信じる。
 *
 * `ACCESS_NETWORK_STATE` は AndroidManifest に宣言済み。実行時許可は不要。
 */
@Singleton
class AndroidNetworkStateProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : NetworkStateProvider {

    /**
     * 毎回引き直す。保持すると回線が切り替わったときに古い判定が残る。
     * 呼ばれるのはキュー投入時だけなので、頻度は問題にならない。
     */
    override fun isMetered(): Boolean {
        val manager = context.getSystemService<ConnectivityManager>() ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
