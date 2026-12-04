// Root of the monorepo: no code of its own, only the lifecycle tasks that run every subproject.
//   ./gradlew build   jar of the CLI + .vsix of the VS Code extension
//   ./gradlew test    tests of the CLI, the hooks, install.sh and the extension (unit tests and real VS Code)
plugins {
    base
}

tasks.named("build") {
    dependsOn(subprojects.map { "${it.path}:build" })
}

tasks.register("test") {
    group = "verification"
    description = "Runs the tests of every subproject"
    dependsOn(subprojects.map { "${it.path}:test" })
    // The extension also runs in a real VS Code (opens a window; first run downloads VS Code)
    dependsOn(":vscode-extension:integrationTest")
}
