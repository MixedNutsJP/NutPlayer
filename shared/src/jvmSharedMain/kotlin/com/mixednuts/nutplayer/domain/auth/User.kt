package com.mixednuts.nutplayer.domain.auth

@JvmInline
value class UserId(val value: Long)

/** 会員。トークン文字列は含めない（UI 層へ秘匿値を流さないため）。 */
data class User(
    val id: UserId,
    val username: String,
    val displayName: String,
    val permissions: Set<Permission>,
) {
    val canReadLibrary: Boolean
        get() = Permission.MUSIC_READ in permissions
}

enum class Permission {
    /** ライブラリ閲覧とストリーミング。これが無い会員は 403。 */
    MUSIC_READ,

    /** サーバが将来追加した未知の権限。落とさずここに写す。 */
    UNKNOWN,
    ;

    companion object {
        fun fromApi(value: String): Permission = when (value) {
            "music.read" -> MUSIC_READ
            else -> UNKNOWN
        }
    }
}
