package com.gabrielifrim.cale.core.fs

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.FileNode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pipeline asynchrone de miniatures (Images & RAW Leica, Vidéos, PDF, APK) avec :
 * - cache mémoire LruCache ;
 * - cache disque LRU borné (cacheDir/thumbs) indexé par (chemin, mtime, taille) ;
 * - concurrence bornée pour tenir le 144 Hz sans pression GC.
 */
@Singleton
class ThumbnailLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val decodeSemaphore = Semaphore(permits = 3)
    private val diskDir: File by lazy { File(context.cacheDir, "thumbs").apply { mkdirs() } }
    private val memoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun supportsThumbnail(node: FileNode): Boolean {
        if (node.isDirectory) return !node.ownerPackageName.isNullOrBlank()
        if (node.sizeBytes <= 0L) return false
        return when (node.kind) {
            FileKind.IMAGE, FileKind.VIDEO, FileKind.APK -> true
            FileKind.DOCUMENT -> node.extension == "pdf"
            else -> false
        }
    }

    suspend fun load(node: FileNode, targetPx: Int = 144): Bitmap? {
        if (!supportsThumbnail(node)) return null
        val key = cacheKey(node, targetPx)
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            val diskFile = File(diskDir, "$key.jpg")
            if (diskFile.isFile) {
                val cached = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
                if (cached != null) {
                    diskFile.setLastModified(System.currentTimeMillis()) // vrai LRU : la lecture rajeunit l'entrée
                    memoryCache.put(key, cached)
                    return@withContext cached
                }
            }

            decodeSemaphore.withPermit {
                memoryCache.get(key)?.let { return@withPermit it }
                val decoded = runCatching { decodeFresh(node, targetPx) }.getOrNull() ?: return@withPermit null
                memoryCache.put(key, decoded)
                runCatching {
                    // Écriture via un temporaire : une miniature tronquée ne doit jamais entrer en cache.
                    val tmp = File(diskDir, "$key.tmp")
                    FileOutputStream(tmp).use { out ->
                        // PNG si transparence (le JPEG la noircit) ; BitmapFactory lit les deux quel que soit le nom.
                        val format = if (decoded.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                        decoded.compress(format, 82, out)
                    }
                    if (!tmp.renameTo(diskFile)) tmp.delete()
                    trimDiskCacheIfNeeded()
                }
                decoded
            }
        }
    }

    private fun decodeFresh(node: FileNode, targetPx: Int): Bitmap? {
        if (node.isDirectory) {
            val pkg = node.ownerPackageName ?: return null
            return decodeInstalledAppIcon(pkg, targetPx)
        }
        val file = File(node.path.raw)
        if (!file.isFile) return null
        return when {
            node.kind == FileKind.IMAGE -> decodeImage(file, targetPx)
            node.kind == FileKind.VIDEO -> decodeVideo(file, targetPx)
            node.kind == FileKind.APK -> decodeApkIcon(file, targetPx)
            node.extension == "pdf" -> decodePdf(file, targetPx)
            else -> null
        }
    }

    private fun decodeInstalledAppIcon(packageName: String, targetPx: Int): Bitmap? {
        val drawable = runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull() ?: return null
        val bmp = createBitmap(targetPx, targetPx)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, targetPx, targetPx)
        drawable.draw(canvas)
        return bmp
    }

    private fun decodeImage(file: File, targetPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width.coerceAtLeast(1)
                    val h = info.size.height.coerceAtLeast(1)
                    val scale = targetPx.toFloat() / maxOf(w, h).toFloat()
                    if (scale < 1f) {
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > targetPx * 2 || bounds.outHeight / sample > targetPx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun decodeVideo(file: File, targetPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetPx,
                    targetPx,
                )
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodePdf(file: File, targetPx: Int): Bitmap? {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return pfd.use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val ratio = targetPx.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1).toFloat()
                    val w = (page.width * ratio).toInt().coerceAtLeast(1)
                    val h = (page.height * ratio).toInt().coerceAtLeast(1)
                    val bmp = createBitmap(w, h)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeApkIcon(file: File, targetPx: Int): Bitmap? {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            pm.getPackageArchiveInfo(file.absolutePath, 0)
        } ?: return null
        val appInfo = info.applicationInfo ?: return null
        appInfo.sourceDir = file.absolutePath
        appInfo.publicSourceDir = file.absolutePath
        val drawable = appInfo.loadIcon(pm) ?: return null
        val bmp = createBitmap(targetPx, targetPx)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, targetPx, targetPx)
        drawable.draw(canvas)
        return bmp
    }

    private fun cacheKey(node: FileNode, targetPx: Int): String {
        val raw = "${node.path.raw}|${node.lastModifiedEpochMs}|${node.sizeBytes}|$targetPx"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun trimDiskCacheIfNeeded() {
        val files = diskDir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return
        val oldestFirst = files.sortedBy { it.lastModified() }
        for (f in oldestFirst) {
            if (total <= MAX_DISK_BYTES * 3 / 4) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private companion object {
        const val MAX_DISK_BYTES = 48L * 1024L * 1024L
    }
}
