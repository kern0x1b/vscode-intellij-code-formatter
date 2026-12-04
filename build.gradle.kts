import java.io.ByteArrayOutputStream

plugins {
    java
    application
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

// The only line to change when moving to a newer IntelliJ IDEA: `intellijBuild` in gradle.properties
// (the build number of a release listed at https://www.jetbrains.com/intellij-repository/releases).
val intellijBuild: String by project

repositories {
    mavenCentral()
    maven(url = "https://cache-redirector.jetbrains.com/intellij-repository/releases")
    maven(url = "https://cache-redirector.jetbrains.com/intellij-dependencies")
}

dependencies {
    // Standalone IntelliJ platform modules (no IDE distribution): the formatting engine plus the
    // language modules. Transitive module dependencies are resolved from the POMs.
    implementation("com.jetbrains.intellij.platform:code-style-impl:$intellijBuild")
    implementation("com.jetbrains.intellij.platform:lang-impl:$intellijBuild")
    implementation("com.jetbrains.intellij.platform:core-impl:$intellijBuild")
    implementation("com.jetbrains.intellij.platform:util:$intellijBuild")
    implementation("com.jetbrains.intellij.java:java-impl:$intellijBuild")
    implementation("com.jetbrains.intellij.java:java-psi-impl:$intellijBuild")
    implementation("com.jetbrains.intellij.json:json:$intellijBuild")
    implementation("com.jetbrains.intellij.yaml:yaml:$intellijBuild")
    implementation("com.jetbrains.intellij.properties:properties:$intellijBuild")
    implementation("com.jetbrains.intellij.xml:xml-psi-impl:$intellijBuild")
    implementation("com.jetbrains.intellij.xml:xml-impl:$intellijBuild")

    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testCompileOnly("org.projectlombok:lombok:1.18.42")
    testAnnotationProcessor("org.projectlombok:lombok:1.18.42")

    testImplementation("org.junit.jupiter:junit-jupiter:5.9.2")
}

// The JetBrains POMs declare every module dependency with runtime scope, so compile against the runtime closure.
sourceSets.main { compileClasspath += configurations.runtimeClasspath.get() }
sourceSets.test { compileClasspath += configurations.runtimeClasspath.get() }

application {
    mainClass.set("com.intellij.formatter.JetbrainsFormatterApplication")
}

tasks.test {
    useJUnitPlatform()
}

val runtimeJvmFlags = listOf(
    "--add-opens", "java.base/java.lang=ALL-UNNAMED",
    "--add-opens", "java.base/java.lang.reflect=ALL-UNNAMED",
    "--add-opens", "java.base/java.io=ALL-UNNAMED",
    "--add-opens", "java.base/java.util=ALL-UNNAMED",
    "--add-opens", "java.base/java.util.concurrent=ALL-UNNAMED",
    "--add-opens", "java.desktop/sun.awt=ALL-UNNAMED",
    "--add-opens", "java.desktop/java.awt=ALL-UNNAMED",
    "--add-opens", "java.desktop/javax.swing=ALL-UNNAMED",
    "-Djava.awt.headless=true"
)

tasks.withType<JavaExec> {
    jvmArgs = runtimeJvmFlags
}

tasks.named("startScripts") { dependsOn("fatJar") }
tasks.named("distTar") { dependsOn("fatJar") }
tasks.named("distZip") { dependsOn("fatJar") }

tasks.jar { enabled = false }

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
            listOf("--check", "--style", "${profile.path}/style/code-style.xml", "${profile.path}/Sample.java:5-9,20-25"),
        )
        runs.forEachIndexed { index, runArgs ->
            val differences = ByteArrayOutputStream()
            val result = execOperations.javaexec {
                executable = launcher.get().executablePath.asFile.path
                standardOutput = differences
                classpath = runtimeClasspath
                mainClass.set("com.intellij.formatter.JetbrainsFormatterApplication")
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
    runtimeClasspath.from(sourceSets.main.get().runtimeClasspath)
    profileInputs.set(layout.projectDirectory.dir("src/profile"))
    referenceInputs.set(layout.projectDirectory.dir("src/test/resources/reference"))
    logDirectory.set(layout.buildDirectory.dir("profile"))
    jvmFlags.set(runtimeJvmFlags)
    launcher.set(javaToolchains.launcherFor(java.toolchain))
}

// Packages of language support (PSI, parsers, formatter blocks) are packed completely once one of their
// classes was loaded: which of their classes a file needs depends on the syntax in it, and a profile
// cannot cover every construct. All other packages are packed class by class.
val completeClassPackagePrefixes = listOf(
    "com/intellij/psi/", "com/intellij/lang/", "com/intellij/formatting/", "com/intellij/json/",
    "org/jetbrains/yaml/", "com/intellij/java/", "com/intellij/codeInsight/", "com/intellij/xml/",
    "com/intellij/platform/syntax/", "com/siyeh/"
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
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    isZip64 = true
    dependsOn(profileClasses)

    manifest {
        attributes(
            "Main-Class" to "com.intellij.formatter.JetbrainsFormatterApplication",
            "Multi-Release" to "true",
            "Implementation-Version" to intellijBuild
        )
    }

    from(sourceSets.main.get().output)

    val logDirectory = layout.buildDirectory.dir("profile")
    inputs.dir(logDirectory)
    val loaded by lazy { loadedClassPaths(logDirectory.get().asFile) } // read at execution time, after profileClasses
    val completePackages by lazy {
        loaded.map { packageOf(it) }.filter { pkg -> completeClassPackagePrefixes.any { "$pkg/".startsWith(it) } }.toSet()
    }
    from(provider {
        configurations.runtimeClasspath.get().filter { it.isFile && it.name.endsWith(".jar") }.map { zipTree(it) }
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

tasks.build {
    dependsOn("fatJar")
    dependsOn("buildVscode")
}

tasks.named<Delete>("clean") {
    delete("vscode-extension/node_modules")
    delete("vscode-extension/out")
    delete("vscode-extension/formatter")
    delete(fileTree("vscode-extension") { include("*.vsix") })
}

val vscodeDir = layout.projectDirectory.dir("vscode-extension")

tasks.register<Exec>("npmInstall") {
    group = "vscode"
    description = "Install npm dependencies for VSCode extension"
    workingDir = vscodeDir.asFile
    commandLine = listOf("npm", "install")

    inputs.file(vscodeDir.file("package.json"))
    outputs.dir(vscodeDir.dir("node_modules"))

    onlyIf {
        !vscodeDir.dir("node_modules").asFile.exists()
    }
}

tasks.register<Exec>("npmCompile") {
    group = "vscode"
    description = "Compile TypeScript for VSCode extension"
    workingDir = vscodeDir.asFile
    commandLine = listOf("npm", "run", "compile")
    dependsOn("npmInstall")

    inputs.dir(vscodeDir.dir("src"))
    inputs.file(vscodeDir.file("tsconfig.json"))
    outputs.dir(vscodeDir.dir("out"))
}

tasks.register<Copy>("bundleJar") {
    group = "vscode"
    description = "Bundle formatter JAR into VSCode extension"
    dependsOn("fatJar")

    from(layout.buildDirectory.file("libs/vscode-idea-code-formatter.jar"))
    into(vscodeDir.dir("formatter"))
}

tasks.register<Exec>("vscodePackage") {
    group = "vscode"
    description = "Package VSCode extension as .vsix"
    workingDir = vscodeDir.asFile
    commandLine = listOf("npm", "run", "package")
    dependsOn("npmCompile", "bundleJar")

    inputs.dir(vscodeDir.dir("out"))
    inputs.dir(vscodeDir.dir("formatter"))
    inputs.file(vscodeDir.file("package.json"))
    outputs.files(fileTree(vscodeDir) { include("*.vsix") })
}

tasks.register("buildVscode") {
    group = "vscode"
    description = "Build VSCode extension (compile + package)"
    dependsOn("vscodePackage")
}

tasks.register<Copy>("copyVsix") {
    group = "vscode"
    description = "Copy .vsix to build/libs"
    dependsOn("vscodePackage")

    from(fileTree(vscodeDir) { include("*.vsix") })
    into(layout.buildDirectory.dir("libs"))
}
