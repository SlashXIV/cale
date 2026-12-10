package com.gabrielifrim.cale.core.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.gabrielifrim.cale.core.domain.logic.FileKindClassifier
import com.gabrielifrim.cale.core.domain.logic.PathSafetyGuard
import com.gabrielifrim.cale.core.domain.model.DirectoryError
import com.gabrielifrim.cale.core.domain.model.DirectoryListingResult
import com.gabrielifrim.cale.core.domain.model.FileNode
import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.QuickOpError
import com.gabrielifrim.cale.core.domain.model.QuickOpResult
import com.gabrielifrim.cale.core.domain.model.ShizukuStatus
import com.gabrielifrim.cale.core.domain.repository.ShizukuFileSystemGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import rikka.shizuku.Shizuku
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Passerelle Shizuku (compatible Shizuku officiel & Shizuku Fork) pour accéder à
 * `Android/data` et `Android/obb` sans root. Repli gracieux si Shizuku est absent ou arrêté.
 */
@Singleton
class ShizukuManager @Inject constructor(
    @ApplicationContext private val context: Context,
) : ShizukuFileSystemGateway {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    override val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }
    private val bindMutex = Mutex()
    @Volatile
    private var service: IShizukuFsService? = null
    @Volatile
    private var pendingBind: CompletableDeferred<IShizukuFsService?>? = null

    private val serviceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ShizukuFsUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("shizuku_fs")
            .debuggable(false)
            .version(1)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val stub = if (binder != null && binder.pingBinder()) {
                IShizukuFsService.Stub.asInterface(binder)
            } else {
                null
            }
            service = stub
            pendingBind?.complete(stub)
            pendingBind = null
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            pendingBind?.complete(null)
            pendingBind = null
        }
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { refreshStatus() }
            Shizuku.addBinderDeadListener {
                service = null
                refreshStatus()
            }
            Shizuku.addRequestPermissionResultListener { requestCode, grantResult ->
                if (requestCode == SHIZUKU_PERMISSION_CODE) {
                    _status.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        ShizukuStatus.READY
                    } else {
                        ShizukuStatus.PERMISSION_DENIED
                    }
                }
            }
        }
        refreshStatus()
    }

    override fun refreshStatus() {
        val next = runCatching {
            if (!Shizuku.pingBinder()) {
                if (isShizukuAppInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
            } else if (Shizuku.isPreV11()) {
                ShizukuStatus.NOT_RUNNING
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_DENIED
            }
        }.getOrElse {
            if (isShizukuAppInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
        }
        _status.value = next
    }

    override fun requestPermission() {
        runCatching {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_CODE)
            } else {
                refreshStatus()
            }
        }
    }

    override fun isRestrictedAndroidPath(path: FsPath): Boolean {
        val norm = path.raw.trimEnd('/')
        return norm == "/storage/emulated/0/Android/data" ||
            norm.startsWith("/storage/emulated/0/Android/data/") ||
            norm == "/storage/emulated/0/Android/obb" ||
            norm.startsWith("/storage/emulated/0/Android/obb/")
    }

    override suspend fun listDirectory(
        path: FsPath,
        includeHidden: Boolean,
    ): DirectoryListingResult = withContext(Dispatchers.IO) {
        val remote = ensureService()
            ?: return@withContext DirectoryListingResult.Failure(path, DirectoryError.AccessDenied)
        runCatching {
            val rawJson = remote.listDirectoryJson(path.raw, includeHidden)
            val entries = json.decodeFromString<List<ShizukuWireEntry>>(rawJson)
            val isAndroidAppContainer = isDirectAndroidAppRoot(path)
            val nodes = entries.map { e ->
                val ext = if (!e.isDirectory) e.name.substringAfterLast('.', "").lowercase(Locale.ROOT) else ""
                val ownerPkg = if (isAndroidAppContainer && e.isDirectory && e.name.contains('.')) e.name else null
                FileNode(
                    path = FsPath(e.path),
                    name = e.name,
                    kind = FileKindClassifier.classify(e.name, e.isDirectory),
                    isDirectory = e.isDirectory,
                    isSymlink = e.isSymlink,
                    isHidden = e.isHidden,
                    sizeBytes = e.sizeBytes,
                    lastModifiedEpochMs = e.lastModifiedMs,
                    extension = ext,
                    ownerPackageName = ownerPkg,
                )
            }
            DirectoryListingResult.Success(path, nodes)
        }.getOrElse {
            service = null
            DirectoryListingResult.Failure(path, DirectoryError.AccessDenied)
        }
    }

    override suspend fun createFolder(parent: FsPath, name: String): QuickOpResult = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (!PathSafetyGuard.isValidEntryName(clean)) return@withContext QuickOpResult.Failure(QuickOpError.INVALID_NAME)
        val remote = ensureService() ?: return@withContext QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
        val target = File(parent.raw, clean).absolutePath
        val ok = runCatching { remote.createDirectory(target) }.getOrDefault(false)
        if (ok) QuickOpResult.Success else QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
    }

    override suspend fun rename(path: FsPath, newName: String): QuickOpResult = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (!PathSafetyGuard.isValidEntryName(clean)) return@withContext QuickOpResult.Failure(QuickOpError.INVALID_NAME)
        val remote = ensureService() ?: return@withContext QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
        val parent = File(path.raw).parent ?: return@withContext QuickOpResult.Failure(QuickOpError.ACCESS_DENIED)
        val dst = File(parent, clean).absolutePath
        val ok = runCatching { remote.renamePath(path.raw, dst) }.getOrDefault(false)
        if (ok) QuickOpResult.Success else QuickOpResult.Failure(QuickOpError.IO_ERROR)
    }

    override suspend fun delete(path: FsPath): Boolean = withContext(Dispatchers.IO) {
        val remote = ensureService() ?: return@withContext false
        runCatching { remote.deleteRecursive(path.raw) }.getOrDefault(false)
    }

    override suspend fun copyFile(source: FsPath, target: FsPath): Boolean = withContext(Dispatchers.IO) {
        val remote = ensureService() ?: return@withContext false
        runCatching { remote.copyFile(source.raw, target.raw) }.getOrDefault(false)
    }

    private suspend fun ensureService(): IShizukuFsService? {
        refreshStatus()
        if (_status.value != ShizukuStatus.READY) return null
        service?.takeIf { runCatching { it.asBinder().pingBinder() }.getOrDefault(false) }?.let { return it }

        return bindMutex.withLock {
            service?.takeIf { runCatching { it.asBinder().pingBinder() }.getOrDefault(false) }?.let { return@withLock it }
            val deferred = CompletableDeferred<IShizukuFsService?>()
            pendingBind = deferred
            val bound = runCatching {
                Shizuku.bindUserService(serviceArgs, connection)
                true
            }.getOrDefault(false)
            if (!bound) {
                pendingBind = null
                return@withLock null
            }
            withTimeoutOrNull(4_000L) { deferred.await() }
        }
    }

    private fun isDirectAndroidAppRoot(path: FsPath): Boolean {
        val norm = path.raw.trimEnd('/')
        return norm == "/storage/emulated/0/Android/data" || norm == "/storage/emulated/0/Android/obb"
    }

    private fun isShizukuAppInstalled(): Boolean {
        val pm = context.packageManager
        return SHIZUKU_PACKAGES.any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
        }
    }

    private companion object {
        const val SHIZUKU_PERMISSION_CODE = 4207
        val SHIZUKU_PACKAGES = listOf("moe.shizuku.privileged.api", "moe.shizuku.manager")
    }
}
