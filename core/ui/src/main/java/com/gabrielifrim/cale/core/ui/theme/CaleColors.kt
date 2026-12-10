package com.gabrielifrim.cale.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.gabrielifrim.cale.core.domain.model.FileKind
import com.gabrielifrim.cale.core.domain.model.StorageCategory

/**
 * Palettes de Cale, calibrées et protégées par PaletteContrastTest :
 * - texte courant >= 7:1 (AAA)
 * - texte secondaire, accents et familles sémantiques >= 4,5:1 (AA)
 * - bordures actives >= 3:1
 * - 5 couleurs de familles de fichiers distinctes en protanopie et deutéranopie (ΔE OKLab >= 8)
 */
@Immutable
data class CalePalette(
    val id: String,
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val recess: Color,
    val edge: Color,
    val edgeSubtle: Color,
    val ink: Color,
    val ink2: Color,
    val dim: Color,
    val accent: Color,
    val onAccent: Color,
    val accentTint: Color,
    val secondary: Color,
    val secondaryTint: Color,
    val danger: Color,
    val dangerTint: Color,
    val semFolder: Color,
    val semMedia: Color,
    val semArchive: Color,
    val semDoc: Color,
    val semApk: Color,
) {
    fun colorFor(kind: FileKind): Color = when (kind) {
        FileKind.FOLDER -> semFolder
        FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO -> semMedia
        FileKind.ARCHIVE -> semArchive
        FileKind.DOCUMENT, FileKind.OTHER -> semDoc
        FileKind.APK -> semApk
    }

    fun colorFor(category: StorageCategory): Color = when (category) {
        StorageCategory.MEDIA -> semMedia
        StorageCategory.ARCHIVES -> semArchive
        StorageCategory.APPS -> semApk
        StorageCategory.DOCUMENTS -> semDoc
        StorageCategory.OTHER -> semFolder
    }
}

object CalePalettes {
    val CaleNuit = CalePalette(
        id = "cale_nuit",
        isDark = true,
        bg = Color(0xFF0D120F),
        surface = Color(0xFF151C17),
        surface2 = Color(0xFF1E2821),
        recess = Color(0xFF090D0A),
        edge = Color(0xFF546A5C),
        edgeSubtle = Color(0xFF26332A),
        ink = Color(0xFFEDF2E8),
        ink2 = Color(0xFFA7B7AA),
        dim = Color(0xFF859789),
        accent = Color(0xFFA6DC50),
        onAccent = Color(0xFF0D120F),
        accentTint = Color(0x21A6DC50),
        secondary = Color(0xFF5AC2EE),
        secondaryTint = Color(0x245AC2EE),
        danger = Color(0xFFFF7575),
        dangerTint = Color(0x24FF7575),
        semFolder = Color(0xFFB8E860),
        semMedia = Color(0xFF4FB8E8),
        semArchive = Color(0xFFD98A3C),
        semDoc = Color(0xFFDCE3DA),
        semApk = Color(0xFFEE6EA2),
    )

    val PierreDeQuai = CalePalette(
        id = "pierre_de_quai",
        isDark = false,
        bg = Color(0xFFECEFE8),
        surface = Color(0xFFF7F9F5),
        surface2 = Color(0xFFFFFFFF),
        recess = Color(0xFFDDE4D8),
        edge = Color(0xFF6D7C6B),
        edgeSubtle = Color(0xFFCBD4C7),
        ink = Color(0xFF141A13),
        ink2 = Color(0xFF3C493B),
        dim = Color(0xFF4F5E4E),
        accent = Color(0xFF2B5B13),
        onAccent = Color(0xFFF7F9F5),
        accentTint = Color(0x1A2B5B13),
        secondary = Color(0xFF10587A),
        secondaryTint = Color(0x1A10587A),
        danger = Color(0xFFB22222),
        dangerTint = Color(0x1AB22222),
        semFolder = Color(0xFF1C4509),
        semMedia = Color(0xFF0B5EA8),
        semArchive = Color(0xFF945B00),
        semDoc = Color(0xFF636C64),
        semApk = Color(0xFF5B1454),
    )

    val all: List<Pair<String, CalePalette>> = listOf(
        "CaleNuit" to CaleNuit,
        "PierreDeQuai" to PierreDeQuai,
    )
}
