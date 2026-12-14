import java.security.MessageDigest
import java.util.Locale
import java.util.Properties
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.api.tasks.wrapper.Wrapper

plugins { base }

if (!JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_22)) {
    throw GradleException("JDK 22+ is required for the final FFM API. Set JAVA_HOME to a supported JDK; no preview flag is needed.")
}

val releaseVersion = providers.gradleProperty("releaseVersion").orElse("0.1.0").get()
val hostOs = System.getProperty("os.name").lowercase(Locale.ROOT)
val hostArch = System.getProperty("os.arch").lowercase(Locale.ROOT)
val hostClassifier = when {
    hostOs.startsWith("windows") && hostArch in listOf("amd64", "x86_64", "x64") -> "windows-x64"
    hostOs.contains("mac") || hostOs.contains("darwin") -> when(hostArch) {
        "amd64", "x86_64", "x64" -> "macos-x64"
        "aarch64", "arm64" -> "macos-arm64"
        else -> throw GradleException("Unsupported native architecture: $hostArch")
    }
    hostOs.contains("linux") -> when(hostArch) {
        "amd64", "x86_64", "x64" -> "linux-x64"
        "aarch64", "arm64" -> "linux-arm64"
        else -> throw GradleException("Unsupported native architecture: $hostArch")
    }
    else -> throw GradleException("Unsupported native platform: $hostOs/$hostArch")
}
val nativeClassifier = providers.gradleProperty("native.classifier").orElse(hostClassifier).get()
val supportedClassifiers = listOf("linux-x64", "linux-arm64", "windows-x64", "macos-x64", "macos-arm64")
require(nativeClassifier in supportedClassifiers) { "Unsupported native.classifier: $nativeClassifier" }
val nativeOutput = layout.buildDirectory.dir("native/$nativeClassifier")
val nativeResources = layout.buildDirectory.dir("generated/native-resources")
val skipNativeBuild = providers.gradleProperty("native.skipBuild").orElse(providers.environmentVariable("DSL_PDF_NATIVE_PREBUILT")).map(String::toBoolean).orElse(false)
val python = providers.gradleProperty("pythonExecutable").orElse(if(hostOs.startsWith("windows")) "python" else "python3")

fun verifyNativeBundle(directory: File) {
    val manifestFile = directory.resolve("manifest.properties")
    require(manifestFile.isFile) { "Precompiled native manifest missing: $manifestFile. Run buildNative, or supply a verified bundle for -Pnative.skipBuild=true." }
    val manifest = Properties().apply { manifestFile.inputStream().use { load(it) } }
    require(manifest.getProperty("schema.version") == "1") { "Unsupported native manifest schema" }
    require(manifest.getProperty("platform") == nativeClassifier) { "Native platform does not match $nativeClassifier" }
    mapOf("yoga" to "3.2.1", "harfbuzz" to "8.3.0").forEach { (engine, version) ->
        require(manifest.getProperty("$engine.version") == version) { "$engine native version mismatch; expected $version" }
        val name = manifest.getProperty("$engine.file") ?: error("Missing $engine.file")
        require(name == File(name).name && !name.contains("..")) { "Invalid native filename: $name" }
        val library = directory.resolve(name)
        require(library.isFile) { "Missing native library: $library" }
        val actual = library.inputStream().use { input ->
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(65536)
            while (true) { val count = input.read(buffer); if (count < 0) break; hash.update(buffer, 0, count) }
            hash.digest().joinToString("") { "%02x".format(it) }
        }
        require(actual == manifest.getProperty("$engine.sha256")) { "Native checksum mismatch: $library" }
    }
}

val buildNative = tasks.register("buildNative") {
    group = "build"
    description = "Build pinned official Yoga and HarfBuzz for the host, or verify a precompiled bundle."
    inputs.property("classifier", nativeClassifier)
    inputs.property("skipBuild", skipNativeBuild)
    inputs.files(fileTree("native") { include("**/*.py", "**/*.json", "**/*.properties", "**/CMakeLists.txt", "**/*.cmake") })
    // This directory may be supplied by an earlier CI/container step. It is not
    // a Gradle-owned output: stale-output cleanup must never delete that input.
    // The native builder maintains its own verified source/compiler cache.
    doLast {
        val output = nativeOutput.get().asFile
        if (!skipNativeBuild.get()) {
            require(nativeClassifier == hostClassifier) { "Native source builds must run on their target host. Use CI for $nativeClassifier or supply a precompiled bundle." }
            val execution = providers.exec {
                workingDir(rootDir)
                commandLine(python.get(), "native/build_native.py", "--output", output.absolutePath, "--platform", nativeClassifier)
                isIgnoreExitValue = true
            }
            val result = execution.result.get()
            print(execution.standardOutput.asText.get())
            System.err.print(execution.standardError.asText.get())
            result.assertNormalExitValue()
        }
        verifyNativeBundle(output)
    }
}
val syncNativeResources = tasks.register<Sync>("syncNativeResources") {
    dependsOn(buildNative)
    from(nativeOutput) {
        include("*.so*", "*.dll", "*.dylib", "manifest.properties", "manifest.json", "licenses/**")
        into("META-INF/native/$nativeClassifier")
    }
    into(nativeResources)
}
val nativeJar = tasks.register<Jar>("nativeJar") {
    group = "build"
    description = "Package host-specific verified DLL/SO/dylib files, manifests and licenses as a classifier JAR."
    dependsOn(syncNativeResources)
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    archiveBaseName.set(rootProject.name)
    archiveVersion.set(releaseVersion)
    archiveClassifier.set("natives-$nativeClassifier")
    from(nativeResources)
    manifest { attributes("Native-Platform" to nativeClassifier, "Implementation-Version" to releaseVersion) }
}

allprojects {
    group = "cn.lihongjie"
    version = releaseVersion
    repositories { mavenCentral() }
    tasks.withType<Jar>().configureEach {
        from(rootProject.file("LICENSE")) { into("META-INF"); rename { "LICENSE.txt" } }
    }
    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}
subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")
    extensions.configure<JavaPluginExtension> {
        sourceCompatibility = JavaVersion.VERSION_22
        targetCompatibility = JavaVersion.VERSION_22
        withSourcesJar()
        withJavadocJar()
    }
    tasks.withType<JavaCompile>().configureEach { options.release.set(22); options.encoding = "UTF-8" }
    dependencies {
        add("testImplementation", platform("org.junit:junit-bom:5.11.4"))
        add("testImplementation", "org.junit.jupiter:junit-jupiter")
        add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher")
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        workingDir(projectDir)
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        systemProperty("reactpdf.repository", rootDir.absolutePath)
        systemProperty("shaping.test.font", rootDir.resolve("fixtures/fonts/Roboto-Regular.ttf").absolutePath)
        systemProperty("surefire.test.class.path", sourceSetsFor(project).getByName("test").runtimeClasspath.asPath + File.pathSeparator + nativeResources.get().asFile.absolutePath)
        dependsOn(syncNativeResources)
        classpath += files(nativeResources)
        maxHeapSize = "768m"
        testLogging { events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    }
    tasks.withType<JavaExec>().configureEach {
        workingDir(rootDir)
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        if(name != "packagedSmoke") { dependsOn(syncNativeResources); classpath += files(nativeResources) }
    }
    tasks.register("writeRuntimeClasspath") {
        val destination = layout.buildDirectory.file("runtime-classpath.txt")
        outputs.file(destination)
        dependsOn(tasks.named("classes"), syncNativeResources)
        doLast { destination.get().asFile.writeText(sourceSetsFor(project).getByName("main").runtimeClasspath.asPath + File.pathSeparator + nativeResources.get().asFile.absolutePath) }
    }
    tasks.register("writeTestClasspath") {
        val destination = layout.buildDirectory.file("test-classpath.txt")
        outputs.file(destination)
        dependsOn(tasks.named("testClasses"), syncNativeResources)
        doLast { destination.get().asFile.writeText(sourceSetsFor(project).getByName("test").runtimeClasspath.asPath + File.pathSeparator + nativeResources.get().asFile.absolutePath) }
    }
    extensions.configure<PublishingExtension> {
        if (project.name != "foundation-compatibility") {
            publications {
                create<MavenPublication>("java") {
                    from(components["java"])
                    artifactId = if (project.name == "renderer-java") "dsl-pdf-java" else "dsl-pdf-java-${project.name.removeSuffix("-java")}"
                    if (project.name == "renderer-java") artifact(nativeJar)
                    pom {
                        name.set(artifactId)
                        description.set("Java DSL PDF rendering: ${project.name} module")
                        url.set("https://github.com/lihongjie0209/dsl-pdf-java")
                        licenses { license { name.set("MIT License"); url.set("https://opensource.org/license/mit"); distribution.set("repo") } }
                        developers { developer { id.set("lihongjie0209"); name.set("lihongjie"); email.set("lihongjie0209@gmail.com"); url.set("https://github.com/lihongjie0209") } }
                        scm {
                            url.set("https://github.com/lihongjie0209/dsl-pdf-java")
                            connection.set("scm:git:https://github.com/lihongjie0209/dsl-pdf-java.git")
                            developerConnection.set("scm:git:ssh://git@github.com/lihongjie0209/dsl-pdf-java.git")
                        }
                    }
                }
            }
        }
        repositories {
            maven {
                name = "release"
                url = uri(providers.environmentVariable("MAVEN_REPOSITORY_URL").orElse(rootProject.layout.buildDirectory.dir("maven-repository").get().asFile.toURI().toString()).get())
                if (providers.environmentVariable("MAVEN_REPOSITORY_USERNAME").isPresent) {
                    credentials {
                        username = providers.environmentVariable("MAVEN_REPOSITORY_USERNAME").get()
                        password = providers.environmentVariable("MAVEN_REPOSITORY_PASSWORD").get()
                    }
                }
            }
        }
    }
}
fun sourceSetsFor(project: Project): SourceSetContainer = project.extensions.getByType(SourceSetContainer::class.java)
fun Project.apiProject(name: String) { dependencies.add("api", dependencies.project(mapOf("path" to ":$name"))) }
fun Project.testDependency(notation: String) { dependencies.add("testImplementation", notation) }

project(":native-runtime") {
    tasks.named<ProcessResources>("processResources") { dependsOn(syncNativeResources); from(nativeResources) }
    // The portable base JAR is deliberately thin. Consumers select a native
    // classifier JAR; local development tasks use the generated resource tree.
    tasks.named<Jar>("jar") { exclude("META-INF/native/**") }
}
project(":yoga-java") { apiProject("native-runtime"); testDependency("com.fasterxml.jackson.core:jackson-databind:2.18.3") }
project(":font") { dependencies.add("api", "org.apache.pdfbox:fontbox:3.0.8"); testDependency("org.apache.pdfbox:pdfbox:3.0.8") }
project(":font-registry") { apiProject("font") }
project(":shaping") { apiProject("native-runtime") }
project(":unicode") { dependencies.add("api", "com.ibm.icu:icu4j:76.1") }
project(":paragraph") { listOf("font-registry", "shaping", "unicode").forEach { apiProject(it) } }
project(":pdf-output") {
    apiProject("font")
    dependencies.add("api", "org.apache.pdfbox:pdfbox:3.0.8")
    dependencies.add("testImplementation", dependencies.project(mapOf("path" to ":shaping")))
}
project(":foundation-compatibility") {
    apiProject("unicode"); apiProject("shaping")
    dependencies.add("implementation", "com.fasterxml.jackson.core:jackson-databind:2.18.3")
    tasks.register<JavaExec>("runReferenceComparison") {
        dependsOn(tasks.named("classes"))
        mainClass.set("cn.lihongjie.pdf.infra.compatibility.FoundationRunner")
        classpath += sourceSetsFor(project).getByName("main").runtimeClasspath
        args(projectDir.resolve("cases.json"), projectDir.resolve("output/java.json"))
    }
}
project(":renderer-java") {
    listOf("yoga-java", "font-registry", "paragraph", "pdf-output").forEach { apiProject(it) }
    testDependency("com.fasterxml.jackson.core:jackson-databind:2.18.3")
    tasks.register<JavaExec>("runFixtures") {
        dependsOn(tasks.named("testClasses"))
        mainClass.set("cn.lihongjie.pdf.acceptance.FixtureRunner")
        classpath += sourceSetsFor(project).getByName("test").runtimeClasspath
        args(providers.gradleProperty("${project.name}.fixtureDir").orElse(projectDir.resolve("compatibility/fixtures").absolutePath).get(), providers.gradleProperty("${project.name}.fixtureOutput").orElse(projectDir.resolve("compatibility/output/java").absolutePath).get())
    }
    tasks.register<JavaExec>("generateInvoice") {
        dependsOn(tasks.named("classes"))
        mainClass.set("cn.lihongjie.pdf.examples.GenerateInvoice")
        classpath += sourceSetsFor(project).getByName("main").runtimeClasspath
    }
    tasks.register<JavaExec>("packagedSmoke") {
        group = "verification"
        description = "Run the invoice example using only Java JARs and the packaged native classifier JAR."
        dependsOn(tasks.named("jar"), nativeJar)
        mainClass.set("cn.lihongjie.pdf.examples.GenerateInvoice")
        classpath = files(tasks.named<Jar>("jar").flatMap { it.archiveFile }, configurations.getByName("runtimeClasspath"), nativeJar.flatMap { it.archiveFile })
        environment("PATH", "")
        doFirst {
            require(classpath.files.all { it.isFile && it.extension == "jar" }) { "Packaged smoke must use only JARs, without development class/resource directories" }
        }
        args(layout.buildDirectory.file("packaged-smoke.pdf").get().asFile.absolutePath, rootDir.absolutePath)
    }
}
project(":yoga-java") {
    tasks.register<JavaExec>("runFixtures") {
        dependsOn(tasks.named("testClasses"))
        mainClass.set("cn.lihongjie.pdf.yoga.ParityRunner")
        classpath += sourceSetsFor(project).getByName("test").runtimeClasspath
        args(providers.gradleProperty("${project.name}.fixtureDir").orElse(projectDir.resolve("compatibility/fixtures").absolutePath).get(), providers.gradleProperty("${project.name}.fixtureOutput").orElse(projectDir.resolve("compatibility/output/java").absolutePath).get())
    }
}
tasks.named("check") { dependsOn(subprojects.map { "${it.path}:check" }) }
tasks.named("assemble") { dependsOn(subprojects.map { "${it.path}:assemble" }, nativeJar) }
tasks.register("test") { group="verification"; dependsOn(subprojects.map { "${it.path}:test" }) }
tasks.named<Wrapper>("wrapper") {
    gradleVersion = "9.2.1"
    distributionType = Wrapper.DistributionType.BIN
    distributionSha256Sum = "72f44c9f8ebcb1af43838f45ee5c4aa9c5444898b3468ab3f4af7b6076c5bc3f"
}

tasks.register("prepareMavenPublication") {
    group = "publishing"
    description = "Build release JARs, sources, Javadoc, POMs and Gradle module metadata."
    dependsOn(tasks.named("assemble"))
    dependsOn(subprojects.filter { it.name != "foundation-compatibility" }.flatMap {
        listOf("${it.path}:generatePomFileForJavaPublication", "${it.path}:generateMetadataFileForJavaPublication")
    })
}
