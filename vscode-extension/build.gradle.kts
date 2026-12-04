// VS Code extension: compiles the TypeScript, bundles the formatter jar built by :cli and packs the .vsix.
//   ./gradlew :vscode-extension:build    -> vscode-extension/intellij-formatter-<version>.vsix
plugins {
    base
}

val extensionDir = layout.projectDirectory

val npmInstall = tasks.register<Exec>("npmInstall") {
    group = "vscode"
    description = "Installs the npm dependencies exactly as pinned in package-lock.json"
    workingDir = extensionDir.asFile
    commandLine("npm", "ci")
    inputs.file(extensionDir.file("package-lock.json"))
    outputs.dir(extensionDir.dir("node_modules"))
    onlyIf { !extensionDir.dir("node_modules").asFile.exists() }
}

val compile = tasks.register<Exec>("compile") {
    group = "vscode"
    description = "Compiles the TypeScript"
    dependsOn(npmInstall)
    workingDir = extensionDir.asFile
    commandLine("npm", "run", "compile")
    inputs.dir(extensionDir.dir("src"))
    inputs.file(extensionDir.file("tsconfig.json"))
    outputs.dir(extensionDir.dir("out"))
}

tasks.register<Exec>("test") {
    group = "verification"
    description = "Runs the unit tests of the extension (compiles first)"
    dependsOn(compile)
    workingDir = extensionDir.asFile
    commandLine("npm", "test")
    outputs.upToDateWhen { false }
}

val bundleFormatter = tasks.register<Copy>("bundleFormatter") {
    group = "vscode"
    description = "Copies the formatter jar built by :cli into the extension"
    dependsOn(":cli:fatJar")
    from(project(":cli").layout.buildDirectory.file("libs/idea-format.jar"))
    into(extensionDir.dir("formatter"))
}

// vsce wants the licence next to package.json; the single copy lives in the repository root.
val bundleLicense = tasks.register("bundleLicense") {
    group = "vscode"
    description = "Copies LICENSE into the extension"
    val source = rootProject.layout.projectDirectory.file("LICENSE")
    val target = extensionDir.file("LICENSE")
    inputs.file(source)
    outputs.file(target)
    doLast { source.asFile.copyTo(target.asFile, overwrite = true) }
}

val vsix = tasks.register<Exec>("vsix") {
    group = "vscode"
    description = "Packs the extension as .vsix"
    dependsOn(compile, bundleFormatter, bundleLicense)
    workingDir = extensionDir.asFile
    commandLine("npm", "run", "package")
    inputs.dir(extensionDir.dir("out"))
    inputs.dir(extensionDir.dir("formatter"))
    inputs.file(extensionDir.file("LICENSE"))
    inputs.files(extensionDir.file("package.json"), extensionDir.file("README.md"), extensionDir.file("CHANGELOG.md"))
    outputs.file(extensionDir.file("intellij-formatter-${project.version}.vsix"))
}

tasks.named("assemble") { dependsOn(vsix) }

tasks.named<Delete>("clean") {
    delete("node_modules", "out", "formatter", "LICENSE")
    delete(fileTree(extensionDir) { include("*.vsix") })
}
