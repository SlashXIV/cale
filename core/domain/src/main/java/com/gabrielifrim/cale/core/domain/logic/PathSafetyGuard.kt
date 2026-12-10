package com.gabrielifrim.cale.core.domain.logic

/**
 * Gardes de sécurité pures JVM pour les opérations fichiers et archives :
 * - empêche la copie / le déplacement d'un dossier dans lui-même ou un descendant ;
 * - valide les noms de fichiers/dossiers saisis ;
 * - bloque toute tentative de Zip Slip (path traversal) ;
 * - détermine si une extraction ZIP doit créer un sous-dossier dédié (smart extract).
 */
object PathSafetyGuard {

    fun isSelfOrDescendant(sourceCanonical: String, targetDirCanonical: String): Boolean {
        val src = normalize(sourceCanonical)
        val dst = normalize(targetDirCanonical)
        return dst == src || dst.startsWith("$src/")
    }

    fun isValidEntryName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return false
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) return false
        return true
    }

    /**
     * Vérifie que le chemin résolu d'une entrée ZIP reste strictement à l'intérieur
     * du dossier de destination (protection anti-Zip Slip).
     */
    fun isSafeExtractedPath(destRootCanonical: String, resolvedEntryCanonical: String): Boolean {
        val root = normalize(destRootCanonical)
        val entry = normalize(resolvedEntryCanonical)
        return entry == root || entry.startsWith("$root/")
    }

    /**
     * Extraction intelligente : si toutes les entrées de l'archive partagent un unique
     * dossier racine (ex. « pack/a.txt », « pack/b.txt »), inutile de créer un second
     * niveau « pack/pack/ ». Sinon, on extrait dans un sous-dossier au nom de l'archive.
     */
    fun shouldWrapExtractionInSubfolder(entryNames: List<String>): Boolean {
        val topLevels = entryNames
            .map { it.replace('\\', '/').trimStart('/') }
            .filter { it.isNotEmpty() }
            .map { path ->
                val slash = path.indexOf('/')
                if (slash > 0) path.substring(0, slash) to true else path to false
            }
        if (topLevels.isEmpty()) return false
        val distinctNames = topLevels.map { it.first }.toSet()
        if (distinctNames.size > 1) return true
        // Un seul élément racine : si c'est un dossier (contient '/'), pas besoin d'envelopper.
        val hasNested = topLevels.any { it.second }
        return !hasNested
    }

    private fun normalize(path: String): String =
        path.replace('\\', '/').trimEnd('/').ifEmpty { "/" }
}
