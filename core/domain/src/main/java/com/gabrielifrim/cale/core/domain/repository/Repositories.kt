package com.gabrielifrim.cale.core.domain.repository

import com.gabrielifrim.cale.core.domain.model.ApkInspectInfo
import com.gabrielifrim.cale.core.domain.model.AppSettings
import com.gabrielifrim.cale.core.domain.model.BrowserTab
import com.gabrielifrim.cale.core.domain.model.ClipboardMode
import com.gabrielifrim.cale.core.domain.model.ClipboardState
import com.gabrielifrim.cale.core.domain.model.ConflictDecision
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.DiskAnalysisProgress
import com.gabrielifrim.cale.core.domain.model.DuplicateScanProgress
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FileChecksums
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FolderDisplayPrefs
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.MotionPreference
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.QuickOpResult
import com.gabrielifrim.cale.core.domain.model.SafTreeRoot
import com.gabrielifrim.cale.core.domain.model.ShizukuStatus
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.StorageVolumeInfo
import com.gabrielifrim.cale.core.domain.model.TextPreviewContent
import com.gabrielifrim.cale.core.domain.model.ThemePreference
import com.gabrielifrim.cale.core.domain.model.TrashItem
import com.gabrielifrim.cale.core.domain.model.TrashSummary
import com.gabrielifrim.cale.core.domain.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface FileSystemRepository {
    fun hasAllFilesAccess(): Boolean
    suspend fun getVolumes(): List<StorageVolumeInfo>
    suspend fun listDirectory(path: FsPath, includeHidden: Boolean): DirectoryListingResult
    suspend fun getDefaultFavorites(): List<FavoriteFolder>
    suspend fun getChildCount(path: FsPath, includeHidden: Boolean): Int?
    fun searchRecursive(root: FsPath, query: String, includeHidden: Boolean): Flow<FileNode>
}

interface FileOperationsRepository {
    val activeOperation: StateFlow<OperationProgress?>
    val clipboard: StateFlow<ClipboardState?>
    val operationCompletedTick: StateFlow<Long>
    val busyEvents: SharedFlow<Unit>

    fun setClipboard(mode: ClipboardMode, items: List<FsPath>)
    fun clearClipboard()

    suspend fun createFolder(parent: FsPath, name: String): QuickOpResult
    suspend fun rename(path: FsPath, newName: String): QuickOpResult
    suspend fun batchRename(renames: List<Pair<FsPath, String>>): QuickOpResult

    fun startCopy(sources: List<FsPath>, destinationDir: FsPath)
    fun startMove(sources: List<FsPath>, destinationDir: FsPath)
    fun startTrash(sources: List<FsPath>)
    fun startRestore(trashIds: List<String>)
    fun startDeletePermanent(trashIds: List<String>)
    fun startZip(sources: List<FsPath>, destinationDir: FsPath, archiveName: String)
    fun startUnzip(archivePath: FsPath, destinationDir: FsPath, entryPrefixes: List<String>? = null)

    fun resolveConflict(decision: ConflictDecision)
    fun cancelActiveOperation()
    fun dismissFinishedOperation()
}

interface FileInspectionRepository {
    suspend fun computeChecksums(path: FsPath): FileChecksums?
    suspend fun inspectApk(path: FsPath): ApkInspectInfo?
    suspend fun readTextPreview(path: FsPath, maxBytes: Int = 512 * 1024): TextPreviewContent?
    fun analyzeDirectory(root: FsPath): Flow<DiskAnalysisProgress>
    fun findDuplicates(root: FsPath): Flow<DuplicateScanProgress>
}

interface ShizukuFileSystemGateway {
    val status: StateFlow<ShizukuStatus>
    fun refreshStatus()
    fun requestPermission()
    fun isRestrictedAndroidPath(path: FsPath): Boolean
    suspend fun listDirectory(path: FsPath, includeHidden: Boolean): DirectoryListingResult
    suspend fun createFolder(parent: FsPath, name: String): QuickOpResult
    suspend fun rename(path: FsPath, newName: String): QuickOpResult
    suspend fun delete(path: FsPath): Boolean
    suspend fun copyFile(source: FsPath, target: FsPath): Boolean
}

interface TrashRepository {
    val items: StateFlow<List<TrashItem>>
    val summary: StateFlow<TrashSummary>

    suspend fun refresh()
    suspend fun purgeExpired(maxAgeDays: Int = 30)
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    val pinnedFavorites: Flow<List<FavoriteFolder>>
    val browserTabs: Flow<List<BrowserTab>>
    val activeTabId: Flow<String?>
    val safRoots: Flow<List<SafTreeRoot>>
    fun folderPrefs(path: FsPath): Flow<FolderDisplayPrefs>

    suspend fun setTheme(theme: ThemePreference)
    suspend fun setMotion(motion: MotionPreference)
    suspend fun setHapticsEnabled(enabled: Boolean)
    suspend fun setShowHiddenFiles(show: Boolean)
    suspend fun setLockHiddenWithBiometrics(locked: Boolean)
    suspend fun setFolderSort(path: FsPath, sort: SortSpec)
    suspend fun setFolderViewMode(path: FsPath, viewMode: ViewMode)
    suspend fun toggleFavorite(folder: FavoriteFolder)
    suspend fun saveBrowserTabs(tabs: List<BrowserTab>, activeId: String?)
    suspend fun addSafRoot(root: SafTreeRoot)
    suspend fun removeSafRoot(treeUri: String)
}
