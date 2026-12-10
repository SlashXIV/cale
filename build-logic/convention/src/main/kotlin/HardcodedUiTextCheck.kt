import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SkipWhenEmpty
import org.gradle.api.tasks.TaskAction

/**
 * Échoue si un texte visible est codé en dur dans un composable.
 * Les textes vivent dans strings.xml ; un faux positif se lève par
 * « // texte-technique : <raison> » en fin de ligne.
 */
@CacheableTask
abstract class HardcodedUiTextCheck : DefaultTask() {

    @get:InputFiles
    @get:SkipWhenEmpty
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val findings = sources.files.sortedBy { it.path }.flatMap { file ->
            findHardcodedUiText(file.readLines()).map { (line, text) -> "${file.path}:$line  $text" }
        }
        report.get().asFile.writeText(findings.joinToString("\n"))
        if (findings.isNotEmpty()) {
            throw GradleException(
                "Texte visible codé en dur (à déplacer dans strings.xml, ou à justifier par " +
                    "« // texte-technique : raison ») :\n" + findings.joinToString("\n"),
            )
        }
    }
}

private val VISIBLE_TEXT = Regex(
    """(?:\b(?:Basic)?Text\(\s*|\bshowSnackbar\(\s*|\b(contentDescription|title|message|label|hint|""" +
        """actionLabel|confirmLabel|text|placeholder)\s*=\s*)"((?:[^"\\]|\\.)*)"""",
)
private val TEMPLATE = Regex("""\$\{[^}]*}|\$[A-Za-z_][A-Za-z0-9_]*""")
private val OPT_OUT = Regex("""//\s*texte-technique\s*:\s*\S""")
private val ANIMATION_CALL = Regex("""\b(?:animate\w*|\w*Transition|AnimatedVisibility|AnimatedContent|Crossfade)\s*\(""")
private const val ANIMATION_LOOKBACK = 3

internal fun findHardcodedUiText(lines: List<String>): List<Pair<Int, String>> =
    lines.withIndex().mapNotNull { (index, line) ->
        val code = line.trimStart()
        if (code.startsWith("//") || code.startsWith("*") || code.startsWith("/*")) return@mapNotNull null
        if (OPT_OUT.containsMatchIn(line)) return@mapNotNull null
        val hardcoded = VISIBLE_TEXT.findAll(line).any { match ->
            val (name, text) = match.destructured
            TEMPLATE.replace(text, "").any(Char::isLetter) && !(name == "label" && inAnimationCall(lines, index))
        }
        if (hardcoded) index + 1 to code else null
    }

private fun inAnimationCall(lines: List<String>, index: Int): Boolean =
    (maxOf(0, index - ANIMATION_LOOKBACK)..index).any { ANIMATION_CALL.containsMatchIn(lines[it]) }
