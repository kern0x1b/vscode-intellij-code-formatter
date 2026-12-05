#!/usr/bin/env kotlin

@file:DependsOn("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.0")

import kotlinx.coroutines.runBlocking
import java.io.File

val files = File(".").listFiles()?.filter { it.isFile }.orEmpty()

runBlocking {
    files.forEach { println(it.name) }
}
