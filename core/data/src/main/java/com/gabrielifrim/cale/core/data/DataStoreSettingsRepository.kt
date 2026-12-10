package com.gabrielifrim.cale.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gabrielifrim.cale.core.domain.model.AppSettings
import com.gabrielifrim.cale.core.domain.model.FavoriteFolder
import com.gabrielifrim.cale.core.domain.model.FolderDisplayPrefs
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.MotionPreference
import com.gabrielifrim.cale.core.domain.model.SortDirection
import com.gabrielifrim.cale.core.domain.model.SortField
import com.gabrielifrim.cale.core.domain.model.SortSpec
import com.gabrielifrim.cale.core.domain.model.ThemePreference
import com.gabrielifrim.cale.core.domain.model.ViewMode
import com.gabrielifrim.cale.core.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.caleDataStore: DataStore<Preferences> by preferencesDataStore(name = "cale_prefs")

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private val keyTheme = stringPreferencesKey("theme")
    private val keyMotion = stringPreferencesKey("motion")
    private val keyHaptics = booleanPreferencesKey("haptics")
    private val keyShowHidden = booleanPreferencesKey("show_hidden")
    private val keyFavorites = stringSetPreferencesKey("pinned_favorites")

    override val settings: Flow<AppSettings> = context.caleDataStore.data.map { prefs ->
        AppSettings(
            theme = enumOrDefault(prefs[keyTheme], ThemePreference.DARK),
            motion = enumOrDefault(prefs[keyMotion], MotionPreference.EXPRESSIVE),
            hapticsEnabled = prefs[keyHaptics] ?: true,
            showHiddenFiles = prefs[keyShowHidden] ?: false,
        )
    }

    override val pinnedFavorites: Flow<List<FavoriteFolder>> = context.caleDataStore.data.map { prefs ->
        (prefs[keyFavorites] ?: emptySet())
            .sorted()
            .map { raw ->
                val path = FsPath(raw)
                FavoriteFolder(path = path, label = path.fileName, isPinnedDefault = false)
            }
    }

    override fun folderPrefs(path: FsPath): Flow<FolderDisplayPrefs> =
        context.caleDataStore.data.map { prefs ->
            val defaultSort = defaultSortFor(path)
            val saved = prefs[folderKey(path)] ?: return@map FolderDisplayPrefs(sort = defaultSort)
            decodeFolderPrefs(saved, defaultSort)
        }

    override suspend fun setTheme(theme: ThemePreference) {
        context.caleDataStore.edit { it[keyTheme] = theme.name }
    }

    override suspend fun setMotion(motion: MotionPreference) {
        context.caleDataStore.edit { it[keyMotion] = motion.name }
    }

    override suspend fun setHapticsEnabled(enabled: Boolean) {
        context.caleDataStore.edit { it[keyHaptics] = enabled }
    }

    override suspend fun setShowHiddenFiles(show: Boolean) {
        context.caleDataStore.edit { it[keyShowHidden] = show }
    }

    override suspend fun setFolderSort(path: FsPath, sort: SortSpec) {
        context.caleDataStore.edit { prefs ->
            val current = prefs[folderKey(path)]?.let { decodeFolderPrefs(it, defaultSortFor(path)) }
                ?: FolderDisplayPrefs(sort = defaultSortFor(path))
            prefs[folderKey(path)] = encodeFolderPrefs(current.copy(sort = sort))
        }
    }

    override suspend fun setFolderViewMode(path: FsPath, viewMode: ViewMode) {
        context.caleDataStore.edit { prefs ->
            val current = prefs[folderKey(path)]?.let { decodeFolderPrefs(it, defaultSortFor(path)) }
                ?: FolderDisplayPrefs(sort = defaultSortFor(path))
            prefs[folderKey(path)] = encodeFolderPrefs(current.copy(viewMode = viewMode))
        }
    }

    override suspend fun toggleFavorite(folder: FavoriteFolder) {
        context.caleDataStore.edit { prefs ->
            val next = (prefs[keyFavorites] ?: emptySet()).toMutableSet()
            if (!next.add(folder.path.raw)) {
                next.remove(folder.path.raw)
            }
            prefs[keyFavorites] = next
        }
    }

    private fun folderKey(path: FsPath) = stringPreferencesKey("folder_pref_${path.raw.hashCode()}")

    private fun defaultSortFor(path: FsPath): SortSpec {
        val tail = path.raw.trimEnd('/').lowercase()
        return if (tail.endsWith("/download") || tail.endsWith("/dcim/camera") || tail.endsWith("/pictures/screenshots")) {
            SortSpec(field = SortField.DATE, direction = SortDirection.DESC, foldersFirst = true)
        } else {
            SortSpec(field = SortField.NAME, direction = SortDirection.ASC, foldersFirst = true)
        }
    }

    private fun encodeFolderPrefs(prefs: FolderDisplayPrefs): String =
        listOf(
            prefs.sort.field.name,
            prefs.sort.direction.name,
            prefs.sort.foldersFirst.toString(),
            prefs.viewMode.name,
        ).joinToString("|")

    private fun decodeFolderPrefs(raw: String, fallbackSort: SortSpec): FolderDisplayPrefs {
        val parts = raw.split("|")
        if (parts.size < 4) return FolderDisplayPrefs(sort = fallbackSort)
        return FolderDisplayPrefs(
            sort = SortSpec(
                field = enumOrDefault(parts[0], fallbackSort.field),
                direction = enumOrDefault(parts[1], fallbackSort.direction),
                foldersFirst = parts[2].toBooleanStrictOrNull() ?: true,
            ),
            viewMode = enumOrDefault(parts[3], ViewMode.LIST),
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
}
