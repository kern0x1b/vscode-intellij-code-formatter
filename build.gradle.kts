// Root of the monorepo: no code of its own, only the lifecycle tasks that run every subproject.
//   ./gradlew build   jar of the CLI + .vsix of the VS Code extension
//   ./gradlew test    tests of the CLI, the hooks, install.sh and the extension (unit tests and real VS Code)
plugins {
    base
}

tasks.named("build") {
    dependsOn(subprojects.map { "${it.path}:build" })
}

// The jar, the release archive and the .vsix all carry the Apache License 2.0 text and the NOTICE (Apache-2.0 asks for it).
val licenseFilesTest = tasks.register<Exec>("licenseFilesTest") {
    group = "verification"
    description = "Checks the license files inside the jar, the release archive and the .vsix"
    dependsOn(":cli:fatJar", ":cli:releaseArchive", ":vscode-extension:vsix")
    workingDir = projectDir
    commandLine("bash", "cli/test/license-files.test.sh")
    outputs.upToDateWhen { false }
}

tasks.register("test") {
    group = "verification"
    description = "Runs the tests of every subproject"
    dependsOn(subprojects.map { "${it.path}:test" })
    dependsOn(licenseFilesTest)
    // The extension also runs in a real VS Code (opens a window; first run downloads VS Code)
    dependsOn(":vscode-extension:integrationTest")
}
