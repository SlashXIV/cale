package com.gabrielifrim.cale.core.shizuku

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.system.exitProcess

@Serializable
internal data class ShizukuWireEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val isHidden: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)

/**
 * Service utilisateur AIDL exécuté côté processus Shizuku (uid shell) pour parcourir et gérer
 * Android/data et Android/obb sans root sur Android 11–17 / HyperOS.
 */
@Keep
class ShizukuFsUserService : IShizukuFsService.Stub() {

    private val json = Json { ignoreUnknownKeys = true }

    override fun listDirectoryJson(path: String, includeHidden: Boolean): String {
        val dir = Paths.get(path)
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return "[]"
        val out = mutableListOf<ShizukuWireEntry>()
        Files.newDirectoryStream(dir).use { stream ->
            for (entry in stream) {
                val name = entry.fileName?.toString() ?: continue
                val hidden = name.startsWith(".")
                if (!includeHidden && hidden) continue
                val attrs = runCatching {
                    Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                }.getOrNull() ?: continue
                out += ShizukuWireEntry(
                    path = entry.toAbsolutePath().toString(),
                    name = name,
                    isDirectory = attrs.isDirectory,
                    isSymlink = attrs.isSymbolicLink,
                    isHidden = hidden,
                    sizeBytes = if (attrs.isDirectory) 0L else attrs.size().coerceAtLeast(0L),
                    lastModifiedMs = attrs.lastModifiedTime().toMillis(),
                )
            }
        }
        return json.encodeToString(out)
    }

    override fun createDirectory(path: String): Boolean = runCatching {
        Files.createDirectory(Paths.get(path))
        true
    }.getOrDefault(false)

    override fun renamePath(src: String, dst: String): Boolean = runCatching {
        Files.move(Paths.get(src), Paths.get(dst), StandardCopyOption.ATOMIC_MOVE)
        true
    }.getOrElse {
        runCatching { Files.move(Paths.get(src), Paths.get(dst)); true }.getOrDefault(false)
    }

    // Exécuté en uid shell : File.deleteRecursively suivrait un lien vers DCIM et l'effacerait.
    // La version NIO supprime le lien sans le traverser.
    @OptIn(ExperimentalPathApi::class)
    override fun deleteRecursive(path: String): Boolean = runCatching {
        Paths.get(path).deleteRecursively()
        true
    }.getOrDefault(false)

    override fun copyFile(src: String, dst: String): Boolean = runCatching {
        val srcFile = File(src)
        val dstFile = File(dst)
        if (!srcFile.isFile) return@runCatching false
        dstFile.parentFile?.mkdirs()
        val tmp = File(dstFile.parentFile, ".${dstFile.name}.cale_part")
        try {
            val buf = ByteArray(128 * 1024)
            BufferedInputStream(FileInputStream(srcFile), buf.size).use { ins ->
                BufferedOutputStream(FileOutputStream(tmp), buf.size).use { outs ->
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        outs.write(buf, 0, n)
                    }
                }
            }
            Files.move(tmp.toPath(), dstFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            dstFile.setLastModified(srcFile.lastModified())
            true
        } catch (t: Throwable) {
            tmp.delete()
            false
        }
    }.getOrDefault(false)

    override fun destroy() {
        exitProcess(0)
    }
}
