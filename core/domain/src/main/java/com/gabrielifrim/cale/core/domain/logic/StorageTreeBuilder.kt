package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.FsPath
import com.gabrielifrim.cale.core.domain.model.StorageTreeNode

/**
 * Agrégateur pur JVM pour l'analyseur d'espace disque (« Pesée de cale »).
 * Construit une hiérarchie triée par taille décroissante à partir d'entrées de fichiers.
 */
object StorageTreeBuilder {

    data class ScannedEntry(
        val relativePath: String,
        val sizeBytes: Long,
        val isDirectory: Boolean = false,
    )

    fun build(rootPath: FsPath, rootName: String, entries: List<ScannedEntry>): StorageTreeNode {
        class MutableNode(
            val path: FsPath,
            val name: String,
            val isDirectory: Boolean,
            var ownBytes: Long = 0L,
            var fileCount: Int = 0,
            val children: MutableMap<String, MutableNode> = linkedMapOf(),
        )

        val root = MutableNode(rootPath, rootName, isDirectory = true)

        for (entry in entries) {
            val clean = entry.relativePath.replace('\\', '/').trim('/')
            if (clean.isEmpty()) continue
            val parts = clean.split('/')
            var cur = root
            var accPath = rootPath
            for (i in parts.indices) {
                val part = parts[i]
                accPath = accPath.resolve(part)
                val isLast = i == parts.lastIndex
                val isDir = if (isLast) entry.isDirectory else true
                val child = cur.children.getOrPut(part) {
                    MutableNode(accPath, part, isDirectory = isDir)
                }
                if (isLast && !entry.isDirectory) {
                    child.ownBytes += entry.sizeBytes.coerceAtLeast(0L)
                    child.fileCount = 1
                }
                cur = child
            }
        }

        fun freeze(node: MutableNode): StorageTreeNode {
            val frozenChildren = node.children.values
                .map { freeze(it) }
                .sortedWith(compareByDescending<StorageTreeNode> { it.totalBytes }.thenBy { it.name })
            val total = node.ownBytes + frozenChildren.sumOf { it.totalBytes }
            val count = node.fileCount + frozenChildren.sumOf { it.fileCount }
            return StorageTreeNode(
                path = node.path,
                name = node.name,
                totalBytes = total,
                fileCount = count,
                isDirectory = node.isDirectory,
                children = frozenChildren,
            )
        }

        return freeze(root)
    }
}
