package com.gabrielifrim.cale.core.fs

import android.content.Context
import android.media.MediaScannerConnection
import com.gabrielifrim.cale.core.domain.model.FsPath
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Réindexe MediaStore après les opérations POSIX/NIO pour que Aves et la galerie
 * reflètent immédiatement les ajouts, déplacements et suppressions.
 */
@Singleton
class MediaStoreNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun notifyPaths(paths: Collection<FsPath>) {
        if (paths.isEmpty()) return
        val raw = paths.map { it.raw }.distinct().toTypedArray()
        runCatching {
            MediaScannerConnection.scanFile(context, raw, null, null)
        }
    }
}

/** Pont léger vers le ForegroundService déclaré dans :app. */
interface OperationServiceController {
    fun ensureStarted()
    fun stopIfIdle()
}
