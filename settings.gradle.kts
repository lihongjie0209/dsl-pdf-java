rootProject.name = "dsl-pdf-java"

val modules = mapOf(
    "native-runtime" to "java-infra/native-runtime",
    "yoga-java" to "java-yoga",
    "font" to "java-infra/font",
    "font-registry" to "java-infra/font-registry",
    "shaping" to "java-infra/shaping",
    "unicode" to "java-infra/unicode",
    "paragraph" to "java-infra/paragraph",
    "pdf-output" to "java-infra/pdf-output",
    "foundation-compatibility" to "java-infra/compatibility",
    "renderer-java" to "java-renderer"
)
modules.forEach { (name, directory) ->
    include(name)
    project(":$name").projectDir = file(directory).also { it.mkdirs() }
}
