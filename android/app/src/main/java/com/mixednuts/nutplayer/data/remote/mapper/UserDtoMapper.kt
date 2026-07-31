package com.mixednuts.nutplayer.data.remote.mapper

import com.mixednuts.nutplayer.data.remote.dto.UserDto
import com.mixednuts.nutplayer.domain.auth.Permission
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.auth.UserId
import javax.inject.Inject

class UserDtoMapper @Inject constructor() {

    fun toDomain(dto: UserDto): User = User(
        id = UserId(dto.id),
        username = dto.username,
        displayName = dto.displayName.ifBlank { dto.username },
        // 未知の権限は落とさず UNKNOWN に写す。サーバ側の追加で例外にしないため。
        permissions = dto.permissions.map(Permission::fromApi).toSet(),
    )
}
