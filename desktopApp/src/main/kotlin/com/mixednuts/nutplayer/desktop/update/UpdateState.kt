package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.model.AppVersion
import java.nio.file.Path

/** 更新まわりで画面に出す状態（docs/adr/0054）。 */
sealed interface UpdateState {

    /** まだ確かめていない。 */
    data object Idle : UpdateState

    data object Checking : UpdateState

    /** サーバの版が自分と同じか古い。**未公開もここ。** */
    data object UpToDate : UpdateState

    data class Available(val release: AppRelease) : UpdateState

    /** [progress] は 0.0〜1.0。長さが分からなければ null。 */
    data class Downloading(val release: AppRelease, val progress: Float?) : UpdateState

    /** 落とし切って照合も通った。あとは入れるだけ。 */
    data class Ready(val release: AppRelease, val installer: Path) : UpdateState

    /** 確かめられなかった、あるいは落とせなかった。 */
    data class Failed(val message: String) : UpdateState

    /**
     * **自分の版が分からない。**
     *
     * `-Dnutplayer.version` が渡っていないときに起きる。
     * 比べようがないので、更新の確認そのものをしない。
     */
    data object VersionUnknown : UpdateState
}

/**
 * 更新があるかどうかの判定（docs/adr/0054 決定2）。
 *
 * **画面から切り離して置く。** ここは純粋な計算なので、
 * 通信も画面も無しで確かめられる（docs/06-coding-standards.md §5）。
 */
object UpdateDecision {

    /**
     * [installed] が null なら比べようがない。[release] が null なら未公開。
     *
     * **どちらも「更新なし」に畳まない。** 未公開は静かに何もしないのが正しいが、
     * 版が分からないのは直せる不備なので、区別して出す。
     */
    fun of(installed: AppVersion?, release: AppRelease?): UpdateState = when {
        installed == null -> UpdateState.VersionUnknown
        release == null -> UpdateState.UpToDate
        release.isNewerThan(installed.code) -> UpdateState.Available(release)
        else -> UpdateState.UpToDate
    }
}
