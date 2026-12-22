import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class GenerateLocales : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val values: DirectoryProperty

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun generate() {
        val translations = values.get().asFile.listFiles().orEmpty()
            .filter { it.isDirectory && it.name != "base" }
            .map { it.name.replace("-r", "-") }
            .sorted()
        val text = (listOf("en") + translations).joinToString(",", "{\"langs\":[", "]}") { "\"$it\"" }
        val file = output.get().asFile
        if (!file.isFile || file.readText() != text) file.writeText(text)
    }
}
