package com.gabrielifrim.cale.core.domain.repository

import com.gabrielifrim.cale.core.domain.model.AppSettings
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FolderDisplayPrefs
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.MotionPreference
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.StorageVolumeInfo
import com.gabrielifrim.cale.core.domain.model.ThemePreference
import com.gabrielifrim.cale.core.domain.model.ViewMode
import kotlinx.coroutines.flow.Flow

interface FileSystemRepository {
    fun hasAllFilesAccess(): Boolean
    suspend fun getVolumes(): List<StorageVolumeInfo>
    suspend fun listDirectory(path: FsPath, includeHidden: Boolean): DirectoryListingResult
    suspend fun getDefaultFavorites(): List<FavoriteFolder>
    suspend fun getChildCount(path: FsPath, includeHidden: Boolean): Int?
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    val pinnedFavorites: Flow<List<FavoriteFolder>>
    fun folderPrefs(path: FsPath): Flow<FolderDisplayPrefs>

    suspend fun setTheme(theme: ThemePreference)
    suspend fun setMotion(motion: MotionPreference)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setShowHiddenFiles(show: Boolean)
    suspend fun setFolderSort(path: FsPath, sort: SortSpec)
    suspend fun setFolderViewMode(path: FsPath, viewMode: ViewMode)
    suspend fun toggleFavorite(folder: FavoriteFolder)
}
