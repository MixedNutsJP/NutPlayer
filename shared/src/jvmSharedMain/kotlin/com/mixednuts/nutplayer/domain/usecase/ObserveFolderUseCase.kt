package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * フォルダツリー。画面が [FolderTree.childrenOf] で任意の階層を引く。
 *
 * **階層ごとに UseCase を分けない。** 木は1度組めば全階層に使えるので、
 * パスを引数に取ると潜るたびに購読し直すことになる。
 */
class ObserveFolderUseCase @Inject constructor(
    private val repository: LibraryRepository,
) {
    operator fun invoke(): Flow<FolderTree> = repository.observeFolderTree()
}
