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
    implementation("com.jetbrains.intellij.kotlin:kotlin-formatter:$intellijBuild")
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
    mainClass.set("io.github.kern0x1b.ideaformat.IdeaFormat")
}

tasks.test {
    useJUnitPlatform()
}

// install.sh is tested against the release archive built here.
val installScriptTest = tasks.register<Exec>("installScriptTest") {
    group = "verification"
    description = "Runs install.sh from the release archive into a temporary prefix"
    dependsOn("releaseArchive")
    workingDir = rootProject.projectDir
    commandLine("bash", "cli/test/install.test.sh")
    // the installed command runs on the JDK 25 of the build toolchain, wherever the machine keeps it
    val toolchainJavaHome = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }
        .map { it.metadata.installationPath.asFile.absolutePath }
    doFirst { environment("IDEA_FORMAT_JAVA_HOME", toolchainJavaHome.get()) }
    inputs.file("install.sh")
    inputs.dir(layout.buildDirectory.dir("distributions"))
    outputs.upToDateWhen { false }
}
tasks.test { dependsOn(installScriptTest) }

val formulaScriptTest = tasks.register<Exec>("formulaScriptTest") {
    group = "verification"
    description = "Runs the Homebrew formula renderer against its template"
    workingDir = rootProject.projectDir
    commandLine("bash", "cli/test/render-formula.test.sh")
    inputs.dir("packaging/homebrew")
    inputs.file("test/render-formula.test.sh")
}
tasks.test { dependsOn(formulaScriptTest) }

// Keep in sync with cli/scripts/idea-format and vscode-extension/src/formatterProcess.ts (vscode-extension/src/test/cliContract.test.ts checks it).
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

extra["runtimeJvmFlags"] = runtimeJvmFlags

tasks.withType<JavaExec> {
    jvmArgs = runtimeJvmFlags
}

// The slim jar (gradle/slim-jar.gradle.kts) replaces the plain jar and is what gets shipped.
tasks.jar { enabled = false }
// The application plugin's start scripts and distributions would ship the whole 165 MB classpath: not used.
listOf("startScripts", "distTar", "distZip").forEach { tasks.named(it) { enabled = false } }

apply(from = "gradle/slim-jar.gradle.kts")

// Release archive: bin/idea-format + libexec/idea-format.jar. The Homebrew formula and install.sh unpack this layout.
val releaseArchive = tasks.register<Tar>("releaseArchive") {
    group = "distribution"
    description = "Creates build/distributions/idea-format-<version>.tar.gz"
    dependsOn("fatJar")
    archiveBaseName.set("idea-format")
    archiveVersion.set(project.version.toString())
    compression = Compression.GZIP
    archiveExtension.set("tar.gz")
    into("idea-format-${project.version}") {
        from("scripts/idea-format") { into("bin"); filePermissions { unix("rwxr-xr-x") } }
        from(layout.buildDirectory.file("libs/idea-format.jar")) { into("libexec") }
        from(rootProject.layout.projectDirectory.file("LICENSE"))
        from(rootProject.layout.projectDirectory.file("LICENSE-APACHE-2.0"))
        from(rootProject.layout.projectDirectory.file("NOTICE"))
    }
}

tasks.build {
    dependsOn("fatJar", releaseArchive)
}

