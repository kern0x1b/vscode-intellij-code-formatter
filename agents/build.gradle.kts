// Tests of the agent hooks (agents/hooks, agents/git) against the real formatter jar built by :cli.
plugins {
    base
}

tasks.register<Exec>("test") {
    group = "verification"
    description = "Runs the shell tests of the agent hooks"
    dependsOn(":cli:fatJar")
    workingDir = rootProject.projectDir
    commandLine("bash", "agents/test/format-on-edit.test.sh")
    // the hooks run the formatter on the JDK 25 of the build toolchain, wherever the machine keeps it
    val toolchainJavaHome = project(":cli").extensions.getByType<JavaToolchainService>()
        .launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }
        .map { it.metadata.installationPath.asFile.absolutePath }
    doFirst { environment("IDEA_FORMAT_JAVA_HOME", toolchainJavaHome.get()) }
    inputs.dir(layout.projectDirectory.dir("hooks"))
    inputs.dir(layout.projectDirectory.dir("git"))
    inputs.dir(layout.projectDirectory.dir("test"))
    inputs.dir(project(":cli").layout.buildDirectory.dir("libs"))
    outputs.upToDateWhen { false }
}
