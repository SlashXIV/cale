package com.gabrielifrim.cale.core.domain.logic

import com.gabrielifrim.cale.core.domain.model.BatchCaseMode
import com.gabrielifrim.cale.core.domain.model.BatchRenamePlan
import com.gabrielifrim.cale.core.domain.model.BatchRenamePreviewItem
import com.gabrielifrim.cale.core.domain.model.BatchRenameSpec
import com.gabrielifrim.cale.core.domain.model.FileNode
import java.util.Locale

/**
 * Moteur pur JVM de renommage par lots avec aperçu instantané et détection de collisions
 * (intra-lot et avec les fichiers déjà présents dans le dossier).
 */
object BatchRenameEngine {

    fun preview(
        selectedNodes: List<FileNode>,
        existingNamesInFolder: Set<String>,
        spec: BatchRenameSpec,
    ): BatchRenamePlan {
        val compiledRegex: Regex? = if (spec.useRegex && spec.search.isNotEmpty()) {
            runCatching { Regex(spec.search) }.getOrElse {
                return BatchRenamePlan(
                    items = selectedNodes.map {
                        BatchRenamePreviewItem(
                            sourcePath = it.path,
                            originalName = it.name,
                            newName = it.name,
                            isDirectory = it.isDirectory,
                        )
                    },
                    regexInvalid = true,
                )
            }
        } else {
            null
        }

        val selectedNames = selectedNodes.map { it.name }.toSet()
        val unchangedExternalNames = existingNamesInFolder - selectedNames
        val step = spec.numberStep.coerceAtLeast(1)
        val pad = spec.numberPadding.coerceIn(1, 6)

        val rawItems = selectedNodes.mapIndexed { idx, node ->
            val (base, ext) = splitName(node.name, node.isDirectory, spec.preserveExtension)
            var transformed = base

            if (spec.search.isNotEmpty()) {
                transformed = if (compiledRegex != null) {
                    runCatching { compiledRegex.replace(transformed, spec.replace) }.getOrDefault(transformed)
                } else {
                    transformed.replace(spec.search, spec.replace)
                }
            }

            if (spec.prefix.isNotEmpty()) {
                transformed = spec.prefix + transformed
            }
            if (spec.suffix.isNotEmpty()) {
                transformed += spec.suffix
            }
            if (spec.addNumbering) {
                val number = (spec.startNumber + idx * step).toString().padStart(pad, '0')
                transformed = if (transformed.isEmpty()) number else "${transformed}_$number"
            }

            transformed = applyCase(transformed, spec.caseMode)
            val finalName = (transformed + ext).trim()

            BatchRenamePreviewItem(
                sourcePath = node.path,
                originalName = node.name,
                newName = finalName,
                isDirectory = node.isDirectory,
                isInvalid = !PathSafetyGuard.isValidEntryName(finalName),
            )
        }

        val targetCounts = rawItems.groupingBy { it.newName.lowercase(Locale.ROOT) }.eachCount()
        val externalLower = unchangedExternalNames.map { it.lowercase(Locale.ROOT) }.toSet()

        val checked = rawItems.map { item ->
            val lower = item.newName.lowercase(Locale.ROOT)
            val duplicateInBatch = (targetCounts[lower] ?: 0) > 1
            val collidesExternal = item.isChanged && lower in externalLower
            item.copy(hasCollision = duplicateInBatch || collidesExternal)
        }

        return BatchRenamePlan(items = checked, regexInvalid = false)
    }

    private fun splitName(name: String, isDirectory: Boolean, preserveExt: Boolean): Pair<String, String> {
        if (isDirectory || !preserveExt) return name to ""
        val compound = listOf(".tar.gz", ".tar.bz2", ".tar.xz", ".tar.zst")
        val lower = name.lowercase(Locale.ROOT)
        for (ext in compound) {
            if (lower.endsWith(ext) && name.length > ext.length) {
                val cut = name.length - ext.length
                return name.substring(0, cut) to name.substring(cut)
            }
        }
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && dot < name.length - 1) {
            name.substring(0, dot) to name.substring(dot)
        } else {
            name to ""
        }
    }

    private fun applyCase(text: String, mode: BatchCaseMode): String = when (mode) {
        BatchCaseMode.UNCHANGED -> text
        BatchCaseMode.LOWER -> text.lowercase(Locale.FRENCH)
        BatchCaseMode.UPPER -> text.uppercase(Locale.FRENCH)
        BatchCaseMode.TITLE -> text.split(Regex("(?<=[\\s_-])|(?=[\\s_-])")).joinToString("") { token ->
            token.lowercase(Locale.FRENCH).replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.FRENCH) else ch.toString()
            }
        }
    }
}
