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
    inputs.dir(layout.projectDirectory.dir("hooks"))
    inputs.dir(layout.projectDirectory.dir("git"))
    inputs.dir(layout.projectDirectory.dir("test"))
    inputs.dir(project(":cli").layout.buildDirectory.dir("libs"))
    outputs.upToDateWhen { false }
}
