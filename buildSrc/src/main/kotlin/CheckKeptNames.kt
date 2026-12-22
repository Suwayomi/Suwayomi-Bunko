import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class CheckKeptNames : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mapping: RegularFileProperty

    @get:Input
    abstract val names: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val kept = mutableSetOf<String>()
        mapping.get().asFile.useLines { lines ->
            lines.filter { !it.startsWith(" ") && !it.startsWith("#") }.forEach { line ->
                val (from, to) = line.removeSuffix(":").split(" -> ").takeIf { it.size == 2 } ?: return@forEach
                if (from == to) kept += from
            }
        }
        val renamed = names.get().filterNot { it in kept }
        if (renamed.isNotEmpty()) throw GradleException("R8 renamed or removed classes stored by name: $renamed")
        report.get().asFile.writeText(names.get().joinToString("\n", postfix = "\n"))
    }
}
