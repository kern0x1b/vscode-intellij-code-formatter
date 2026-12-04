// Root of the monorepo: no code of its own, only the lifecycle tasks that run every subproject.
//   ./gradlew build   jar of the CLI + .vsix of the VS Code extension
//   ./gradlew test    tests of the CLI and of the extension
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
}
