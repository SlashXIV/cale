package com.gabrielifrim.cale.core.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.gabrielifrim.cale.core.domain.model.FileKind

/**
 * Icônes maison dessinées au trait uniforme (1,75 dp, bouts arrondis).
 * Aucune bibliothèque Material Icons ni glyphe Unicode.
 */
object CaleIcons {

    private val stroke = SolidColor(Color.Black)

    private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.line(pathBlock: PathBuilder.() -> Unit) {
        path(
            fill = null,
            stroke = stroke,
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero,
            pathBuilder = pathBlock,
        )
    }

    val Folder: ImageVector by lazy {
        strokeIcon("Folder") {
            line {
                moveTo(3f, 6.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 5f)
                horizontalLineTo(9.2f)
                lineTo(11.3f, 7.2f)
                horizontalLineTo(19.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 21f, 8.7f)
                verticalLineTo(17.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 19f)
                horizontalLineTo(4.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 3f, 17.5f)
                close()
            }
        }
    }

    val File: ImageVector by lazy {
        strokeIcon("File") {
            line {
                moveTo(6f, 3.5f)
                horizontalLineTo(14f)
                lineTo(18f, 7.5f)
                verticalLineTo(20f)
                arcTo(1f, 1f, 0f, false, true, 17f, 21f)
                horizontalLineTo(6f)
                arcTo(1f, 1f, 0f, false, true, 5f, 20f)
                verticalLineTo(4.5f)
                arcTo(1f, 1f, 0f, false, true, 6f, 3.5f)
                close()
            }
            line {
                moveTo(14f, 3.5f)
                verticalLineTo(7.5f)
                horizontalLineTo(18f)
            }
        }
    }

    val Image: ImageVector by lazy {
        strokeIcon("Image") {
            line {
                moveTo(5.5f, 4.5f)
                horizontalLineTo(18.5f)
                arcTo(2f, 2f, 0f, false, true, 20.5f, 6.5f)
                verticalLineTo(17.5f)
                arcTo(2f, 2f, 0f, false, true, 18.5f, 19.5f)
                horizontalLineTo(5.5f)
                arcTo(2f, 2f, 0f, false, true, 3.5f, 17.5f)
                verticalLineTo(6.5f)
                arcTo(2f, 2f, 0f, false, true, 5.5f, 4.5f)
                close()
            }
            line {
                moveTo(20.5f, 16f)
                lineTo(15.7f, 11.5f)
                lineTo(9.5f, 17.5f)
            }
            line {
                moveTo(9f, 8.2f)
                arcTo(1.3f, 1.3f, 0f, true, false, 9.01f, 8.2f)
            }
        }
    }

    val Video: ImageVector by lazy {
        strokeIcon("Video") {
            line {
                moveTo(5.5f, 5f)
                horizontalLineTo(18.5f)
                arcTo(2f, 2f, 0f, false, true, 20.5f, 7f)
                verticalLineTo(17f)
                arcTo(2f, 2f, 0f, false, true, 18.5f, 19f)
                horizontalLineTo(5.5f)
                arcTo(2f, 2f, 0f, false, true, 3.5f, 17f)
                verticalLineTo(7f)
                arcTo(2f, 2f, 0f, false, true, 5.5f, 5f)
                close()
            }
            line {
                moveTo(10f, 9.5f)
                lineTo(15f, 12f)
                lineTo(10f, 14.5f)
                close()
            }
        }
    }

    val Audio: ImageVector by lazy {
        strokeIcon("Audio") {
            line {
                moveTo(9f, 17.5f)
                verticalLineTo(6.5f)
                lineTo(19f, 4.5f)
                verticalLineTo(15.5f)
            }
            line {
                moveTo(6.5f, 17.5f)
                arcTo(2.5f, 2f, 0f, true, false, 9f, 17.5f)
            }
            line {
                moveTo(16.5f, 15.5f)
                arcTo(2.5f, 2f, 0f, true, false, 19f, 15.5f)
            }
        }
    }

    val Archive: ImageVector by lazy {
        strokeIcon("Archive") {
            line {
                moveTo(5.5f, 4.5f)
                horizontalLineTo(18.5f)
                arcTo(2f, 2f, 0f, false, true, 20.5f, 6.5f)
                verticalLineTo(17.5f)
                arcTo(2f, 2f, 0f, false, true, 18.5f, 19.5f)
                horizontalLineTo(5.5f)
                arcTo(2f, 2f, 0f, false, true, 3.5f, 17.5f)
                verticalLineTo(6.5f)
                arcTo(2f, 2f, 0f, false, true, 5.5f, 4.5f)
                close()
            }
            line {
                moveTo(3.5f, 9f)
                horizontalLineTo(20.5f)
                moveTo(10f, 13.5f)
                horizontalLineTo(14f)
            }
        }
    }

    val Apk: ImageVector by lazy {
        strokeIcon("Apk") {
            line {
                moveTo(12f, 3.5f)
                lineTo(4.5f, 7.5f)
                verticalLineTo(16.5f)
                lineTo(12f, 20.5f)
                lineTo(19.5f, 16.5f)
                verticalLineTo(7.5f)
                close()
            }
            line {
                moveTo(4.5f, 7.5f)
                lineTo(12f, 11.5f)
                lineTo(19.5f, 7.5f)
                moveTo(12f, 11.5f)
                verticalLineTo(20.5f)
            }
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            line {
                moveTo(11f, 4.5f)
                arcTo(6.5f, 6.5f, 0f, true, false, 11f, 17.5f)
                arcTo(6.5f, 6.5f, 0f, true, false, 11f, 4.5f)
                moveTo(16f, 16f)
                lineTo(20.2f, 20.2f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            line {
                moveTo(12f, 9f)
                arcTo(3f, 3f, 0f, true, false, 12f, 15f)
                arcTo(3f, 3f, 0f, true, false, 12f, 9f)
                moveTo(12f, 4f)
                verticalLineTo(6.2f)
                moveTo(12f, 17.8f)
                verticalLineTo(20f)
                moveTo(4f, 12f)
                horizontalLineTo(6.2f)
                moveTo(17.8f, 12f)
                horizontalLineTo(20f)
                moveTo(6.3f, 6.3f)
                lineTo(7.9f, 7.9f)
                moveTo(16.1f, 16.1f)
                lineTo(17.7f, 17.7f)
                moveTo(17.7f, 6.3f)
                lineTo(16.1f, 7.9f)
                moveTo(7.9f, 16.1f)
                lineTo(6.3f, 17.7f)
            }
        }
    }

    val Back: ImageVector by lazy {
        strokeIcon("Back") {
            line {
                moveTo(19f, 12f)
                horizontalLineTo(5.5f)
                moveTo(11f, 6.5f)
                lineTo(5.5f, 12f)
                lineTo(11f, 17.5f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            line {
                moveTo(9f, 6f)
                lineTo(15f, 12f)
                lineTo(9f, 18f)
            }
        }
    }

    val Grid: ImageVector by lazy {
        strokeIcon("Grid") {
            line {
                moveTo(4f, 4f)
                horizontalLineTo(10f)
                verticalLineTo(10f)
                horizontalLineTo(4f)
                close()
                moveTo(14f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(10f)
                horizontalLineTo(14f)
                close()
                moveTo(4f, 14f)
                horizontalLineTo(10f)
                verticalLineTo(20f)
                horizontalLineTo(4f)
                close()
                moveTo(14f, 14f)
                horizontalLineTo(20f)
                verticalLineTo(20f)
                horizontalLineTo(14f)
                close()
            }
        }
    }

    val ListView: ImageVector by lazy {
        strokeIcon("ListView") {
            line {
                moveTo(4.5f, 7f)
                horizontalLineTo(19.5f)
                moveTo(4.5f, 12f)
                horizontalLineTo(19.5f)
                moveTo(4.5f, 17f)
                horizontalLineTo(19.5f)
            }
        }
    }

    val Sort: ImageVector by lazy {
        strokeIcon("Sort") {
            line {
                moveTo(4.5f, 7f)
                horizontalLineTo(16.5f)
                moveTo(4.5f, 12f)
                horizontalLineTo(13f)
                moveTo(4.5f, 17f)
                horizontalLineTo(9.5f)
                moveTo(17.5f, 10f)
                verticalLineTo(18f)
                moveTo(15f, 15.5f)
                lineTo(17.5f, 18f)
                lineTo(20f, 15.5f)
            }
        }
    }

    val Share: ImageVector by lazy {
        strokeIcon("Share") {
            line {
                moveTo(8.5f, 10.9f)
                lineTo(15.5f, 7.1f)
                moveTo(8.5f, 13.1f)
                lineTo(15.5f, 16.9f)
                moveTo(17.5f, 3.8f)
                arcTo(2.2f, 2.2f, 0f, true, false, 17.5f, 8.2f)
                arcTo(2.2f, 2.2f, 0f, true, false, 17.5f, 3.8f)
                moveTo(6.5f, 9.8f)
                arcTo(2.2f, 2.2f, 0f, true, false, 6.5f, 14.2f)
                arcTo(2.2f, 2.2f, 0f, true, false, 6.5f, 9.8f)
                moveTo(17.5f, 15.8f)
                arcTo(2.2f, 2.2f, 0f, true, false, 17.5f, 20.2f)
                arcTo(2.2f, 2.2f, 0f, true, false, 17.5f, 15.8f)
            }
        }
    }

    val Pin: ImageVector by lazy {
        strokeIcon("Pin") {
            line {
                moveTo(9f, 4.5f)
                horizontalLineTo(15f)
                lineTo(14f, 10f)
                lineTo(17f, 13f)
                horizontalLineTo(7f)
                lineTo(10f, 10f)
                close()
                moveTo(12f, 13f)
                verticalLineTo(20f)
            }
        }
    }

    val Usb: ImageVector by lazy {
        strokeIcon("Usb") {
            line {
                moveTo(7.5f, 4f)
                horizontalLineTo(16.5f)
                verticalLineTo(9f)
                horizontalLineTo(7.5f)
                close()
                moveTo(6f, 9f)
                horizontalLineTo(18f)
                verticalLineTo(16.5f)
                arcTo(2f, 2f, 0f, false, true, 16f, 18.5f)
                horizontalLineTo(8f)
                arcTo(2f, 2f, 0f, false, true, 6f, 16.5f)
                close()
                moveTo(10f, 18.5f)
                verticalLineTo(21f)
                moveTo(14f, 18.5f)
                verticalLineTo(21f)
            }
        }
    }

    val Alert: ImageVector by lazy {
        strokeIcon("Alert") {
            line {
                moveTo(12f, 4f)
                lineTo(3.5f, 19f)
                horizontalLineTo(20.5f)
                close()
                moveTo(12f, 10f)
                verticalLineTo(14f)
                moveTo(12f, 16.8f)
                verticalLineTo(17f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            line {
                moveTo(5f, 12.5f)
                lineTo(9.5f, 17f)
                lineTo(19f, 7.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            line {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        strokeIcon("OpenInNew") {
            line {
                moveTo(14f, 5f)
                horizontalLineTo(19f)
                verticalLineTo(10f)
                moveTo(10f, 14f)
                lineTo(19f, 5f)
                moveTo(18f, 13.5f)
                verticalLineTo(18f)
                arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 19.5f)
                horizontalLineTo(6f)
                arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 18f)
                verticalLineTo(7.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 6f, 6f)
                horizontalLineTo(10.5f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            line {
                moveTo(10f, 8.5f)
                horizontalLineTo(18f)
                arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 10f)
                verticalLineTo(18f)
                arcTo(1.5f, 1.5f, 0f, false, true, 18f, 19.5f)
                horizontalLineTo(10f)
                arcTo(1.5f, 1.5f, 0f, false, true, 8.5f, 18f)
                verticalLineTo(10f)
                arcTo(1.5f, 1.5f, 0f, false, true, 10f, 8.5f)
                close()
                moveTo(15.5f, 8.5f)
                verticalLineTo(6f)
                arcTo(1.5f, 1.5f, 0f, false, false, 14f, 4.5f)
                horizontalLineTo(6f)
                arcTo(1.5f, 1.5f, 0f, false, false, 4.5f, 6f)
                verticalLineTo(14f)
                arcTo(1.5f, 1.5f, 0f, false, false, 6f, 15.5f)
                horizontalLineTo(8.5f)
            }
        }
    }

    val Move: ImageVector by lazy {
        strokeIcon("Move") {
            line {
                moveTo(5f, 9f)
                horizontalLineTo(19f)
                lineTo(15.5f, 5.5f)
                moveTo(19f, 15f)
                horizontalLineTo(5f)
                lineTo(8.5f, 18.5f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            line {
                moveTo(4.5f, 7f)
                horizontalLineTo(19.5f)
                moveTo(9f, 7f)
                verticalLineTo(4.8f)
                horizontalLineTo(15f)
                verticalLineTo(7f)
                moveTo(7f, 7f)
                lineTo(8f, 19.5f)
                horizontalLineTo(16f)
                lineTo(17f, 7f)
            }
        }
    }

    val AddFolder: ImageVector by lazy {
        strokeIcon("AddFolder") {
            line {
                moveTo(3f, 6.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 5f)
                horizontalLineTo(9.2f)
                lineTo(11.3f, 7.2f)
                horizontalLineTo(19.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 21f, 8.7f)
                verticalLineTo(17.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 19f)
                horizontalLineTo(4.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 3f, 17.5f)
                close()
                moveTo(12f, 10.5f)
                verticalLineTo(16f)
                moveTo(9.2f, 13.2f)
                horizontalLineTo(14.8f)
            }
        }
    }

    val Rename: ImageVector by lazy {
        strokeIcon("Rename") {
            line {
                moveTo(4.5f, 19.5f)
                lineTo(8.5f, 18.5f)
                lineTo(18.8f, 8.2f)
                lineTo(15.8f, 5.2f)
                lineTo(5.5f, 15.5f)
                close()
                moveTo(13.5f, 7.5f)
                lineTo(16.5f, 10.5f)
            }
        }
    }

    val Restore: ImageVector by lazy {
        strokeIcon("Restore") {
            line {
                moveTo(6f, 9f)
                horizontalLineTo(14.5f)
                arcTo(4.5f, 4.5f, 0f, true, true, 14.5f, 18f)
                horizontalLineTo(9f)
                moveTo(9.5f, 5.5f)
                lineTo(6f, 9f)
                lineTo(9.5f, 12.5f)
            }
        }
    }

    val Add: ImageVector by lazy {
        strokeIcon("Add") {
            line {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val Chart: ImageVector by lazy {
        strokeIcon("Chart") {
            line {
                moveTo(4f, 19f)
                horizontalLineTo(20f)
                moveTo(6.5f, 19f)
                verticalLineTo(12f)
                horizontalLineTo(9.5f)
                verticalLineTo(19f)
                moveTo(11.5f, 19f)
                verticalLineTo(6f)
                horizontalLineTo(14.5f)
                verticalLineTo(19f)
                moveTo(16.5f, 19f)
                verticalLineTo(9.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(19f)
            }
        }
    }

    val Code: ImageVector by lazy {
        strokeIcon("Code") {
            line {
                moveTo(8.5f, 7f)
                lineTo(4f, 12f)
                lineTo(8.5f, 17f)
                moveTo(15.5f, 7f)
                lineTo(20f, 12f)
                lineTo(15.5f, 17f)
                moveTo(13.5f, 5.5f)
                lineTo(10.5f, 18.5f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            line {
                moveTo(12f, 3.5f)
                lineTo(19f, 6.5f)
                verticalLineTo(12.2f)
                curveTo(19f, 16.5f, 15.8f, 19.6f, 12f, 21f)
                curveTo(8.2f, 19.6f, 5f, 16.5f, 5f, 12.2f)
                verticalLineTo(6.5f)
                close()
                moveTo(9f, 12.2f)
                lineTo(11f, 14.2f)
                lineTo(15.2f, 10f)
            }
        }
    }

    fun forKind(kind: FileKind): ImageVector = when (kind) {
        FileKind.FOLDER -> Folder
        FileKind.IMAGE -> Image
        FileKind.VIDEO -> Video
        FileKind.AUDIO -> Audio
        FileKind.ARCHIVE -> Archive
        FileKind.DOCUMENT -> File
        FileKind.APK -> Apk
        FileKind.OTHER -> File
    }
}
