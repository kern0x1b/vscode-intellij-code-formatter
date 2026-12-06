// Slim jar: only the platform classes a formatting run really loads (about 15 MB instead of 165 MB).
// Applied from build.gradle.kts; the runtime JVM flags come from there.
import java.io.ByteArrayOutputStream

val intellijBuild: String by project
val sourceSets = the<SourceSetContainer>()
val javaToolchains = the<JavaToolchainService>()
val javaExtension = the<JavaPluginExtension>()
@Suppress("UNCHECKED_CAST")
val runtimeJvmFlags = extra["runtimeJvmFlags"] as List<String>

// Which platform classes formatting really needs is recorded by running the formatter over the sample files
// in src/profile and the reference fixtures (-Xlog:class+load); fatJar then packs only those classes.
// Bumping `intellijBuild` re-runs the profile automatically, so the version stays a one-line change.
abstract class ProfileClasses @Inject constructor(private val execOperations: ExecOperations) : DefaultTask() {
    @get:Classpath
    abstract val runtimeClasspath: ConfigurableFileCollection

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val profileInputs: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val referenceInputs: DirectoryProperty

    @get:OutputDirectory
    abstract val logDirectory: DirectoryProperty

    @get:Input
    abstract val jvmFlags: ListProperty<String>

    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    @TaskAction
    fun profile() {
        val logs = logDirectory.get().asFile
        logs.deleteRecursively()
        logs.mkdirs()
        val profile = profileInputs.get().asFile
        val reference = referenceInputs.get().asFile
        val sampleFiles = profile.listFiles { f -> f.isFile && !f.name.startsWith(".") && f.extension != "md" }!!
            .sorted().map { it.path }
        val corpusFiles = profile.resolve("corpus").listFiles { f -> f.extension == "java" }!!.sorted().map { it.path }
        val referenceFiles = reference.walkTopDown().filter { it.name == "before.java" }.sorted().map { it.path }.toList()
        // run 1: whole files; run 2: line ranges and a diff on stdin; run 3: a style XML; these take other code paths
        val runs = listOf(
            listOf("--check", "--default-style") + sampleFiles + referenceFiles + corpusFiles,
            listOf("--check", "--default-style", "--diff", "${profile.path}/Sample.java:12-40,60-70"),
            // run 3: a code style XML (reads it with the XML parser) and a file with several ranges
            listOf("--check", "--style", "${profile.path}/style/code-style.xml", "${profile.path}/Sample.java:5-9,20-25", "${profile.path}/sample.kt:5-12"),
        )
        runs.forEachIndexed { index, runArgs ->
            val differences = ByteArrayOutputStream()
            val result = execOperations.javaexec {
                executable = launcher.get().executablePath.asFile.path
                standardOutput = differences
                classpath = runtimeClasspath
                mainClass.set("io.github.kern0x1b.ideaformat.IdeaFormat")
                workingDir = profile
                jvmArgs(jvmFlags.get())
                jvmArgs("-Xshare:off", "-Xlog:class+load:file=${logs.resolve("class-load-$index.log").path}")
                args(runArgs)
                standardInput = "--- a/x\n+++ b/${sampleFiles.first { it.endsWith("sample.yaml") }}\n@@ -1,1 +1,3 @@\n".byteInputStream()
                isIgnoreExitValue = true
            }
            // 0 = nothing differs, 1 = --check found differences (and listed them); anything else is a failure
            check(result.exitValue == 0 || (result.exitValue == 1 && differences.size() > 0)) {
                "Profile run $index failed with exit code ${result.exitValue}"
            }
        }
    }
}

val profileClasses = tasks.register<ProfileClasses>("profileClasses") {
    group = "build"
    description = "Records which platform classes formatting needs (input of fatJar)"
    runtimeClasspath.from(sourceSets["main"].runtimeClasspath)
    profileInputs.set(layout.projectDirectory.dir("src/profile"))
    referenceInputs.set(layout.projectDirectory.dir("src/test/resources/reference"))
    logDirectory.set(layout.buildDirectory.dir("profile"))
    jvmFlags.set(runtimeJvmFlags)
    launcher.set(javaToolchains.launcherFor(javaExtension.toolchain))
}

// Packages of language support (PSI, parsers, formatter blocks) are packed completely once one of their
// classes was loaded: which of their classes a file needs depends on the syntax in it, and a profile
// cannot cover every construct. All other packages are packed class by class.
val completeClassPackagePrefixes = listOf(
    "com/intellij/psi/", "com/intellij/lang/", "com/intellij/formatting/", "com/intellij/json/",
    "org/jetbrains/yaml/", "com/intellij/yaml/", "com/intellij/java/", "com/intellij/codeInsight/", "com/intellij/xml/",
    "com/intellij/platform/syntax/", "com/intellij/util/text/", "com/intellij/html/", "kotlin/", "com/siyeh/",
    "org/jetbrains/kotlin/parsing/", "org/jetbrains/kotlin/psi/", "org/jetbrains/kotlin/lexer/", "org/jetbrains/kotlin/idea/",
    "org/jetbrains/kotlin/kdoc/"
)

fun packageOf(classPath: String) = classPath.substringBeforeLast('/', "")

fun loadedClassPaths(logDirectory: File): Set<String> {
    val loaded = HashSet<String>()
    val line = Regex("""\[class,load] (\S+) source: (?:jar:)?file:.*\.jar""")
    logDirectory.listFiles { f -> f.name.endsWith(".log") }!!.forEach { log ->
        log.forEachLine { text ->
            line.find(text)?.let { loaded.add(it.groupValues[1].replace('.', '/')) }
        }
    }
    return loaded
}

tasks.register<Jar>("fatJar") {
    description = "Executable jar with only the platform classes the profile run loaded"
    archiveBaseName.set("idea-format")
    archiveVersion.set("")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    isZip64 = true
    dependsOn(profileClasses)

    manifest {
        attributes(
            "Main-Class" to "io.github.kern0x1b.ideaformat.IdeaFormat",
            "Multi-Release" to "true",
            "Implementation-Version" to intellijBuild
        )
    }

    from(sourceSets["main"].output)
    // The license texts travel with the classes: this project's MIT license, the Apache License 2.0 of the bundled
    // IntelliJ platform classes, and the NOTICE (the platform modules ship no NOTICE of their own).
    into("META-INF") {
        from(rootProject.layout.projectDirectory.files("LICENSE", "LICENSE-APACHE-2.0", "NOTICE"))
    }

    val logDirectory = layout.buildDirectory.dir("profile")
    inputs.dir(logDirectory)
    val loaded by lazy { loadedClassPaths(logDirectory.get().asFile) } // read at execution time, after profileClasses
    val completePackages by lazy {
        loaded.map { packageOf(it) }.filter { pkg -> completeClassPackagePrefixes.any { "$pkg/".startsWith(it) } }.toSet()
    }
    from(provider {
        configurations["runtimeClasspath"].filter { it.isFile && it.name.endsWith(".jar") }.map { zipTree(it) }
    }) {
        exclude { element ->
        val path = element.relativePath.pathString
        !element.isDirectory && !when {
            path.endsWith(".class") -> {
                val name = path.removeSuffix(".class")
                name in loaded || name.substringBefore('$') in loaded || packageOf(name) in completePackages
            }
            path.startsWith("META-INF/services/") -> true
            // runtime configuration and message bundles; images, sounds and schemas are not needed to format
            path.matches(Regex("(messages|misc|settings|idea|kotlin|plugins)/.*")) -> true
            !path.contains('/') && (path.endsWith(".properties") || path.endsWith(".xml")) -> true
            path.matches(Regex("(intellij\\.[^/]+|META-INF/[^/]+)\\.xml")) -> path != "META-INF/plugin.xml"
            else -> false
        }
        }
    }
}

