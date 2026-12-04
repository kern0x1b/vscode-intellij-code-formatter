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

tasks.withType<JavaExec> {
    jvmArgs = listOf(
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
}

tasks.named("startScripts") { dependsOn("fatJar") }
tasks.named("distTar") { dependsOn("fatJar") }
tasks.named("distZip") { dependsOn("fatJar") }

tasks.jar { enabled = false }

tasks.register<Jar>("fatJar") {
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    isZip64 = true

    manifest {
        attributes(
            "Main-Class" to "com.intellij.formatter.JetbrainsFormatterApplication",
            "Multi-Release" to "true"
        )
    }

    from(sourceSets.main.get().output)

    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.exists() }
            .map { if (it.isDirectory) it else zipTree(it) }
    }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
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
