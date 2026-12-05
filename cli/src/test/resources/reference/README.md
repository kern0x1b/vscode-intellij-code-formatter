# Reference fixtures

Expected outputs produced by IntelliJ IDEA itself, taken unchanged from the formatter tests of
[JetBrains/intellij-community](https://github.com/JetBrains/intellij-community) at tag `idea/263.8311.190`
(`java/java-tests/testSrc/com/intellij/java/psi/formatter/java` and `java/java-tests/testData/psi/formatter/java`,
Apache License 2.0, Copyright JetBrains s.r.o.).

- `default/<test>/before.java` -> `after.java`: tests that run on IntelliJ's default code style
  (`JavaFormatterTest`, `JavaFormatterSpaceTest`).
- `kotlin/<name>/before.kt` -> `after.kt`: Kotlin files of
  [Kotlin/kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) (Apache License 2.0, Copyright JetBrains s.r.o.
  and contributors), with the output of IntelliJ IDEA 263.8311.190 (`format.sh -allowDefaults`).
- `editorconfig/<test>/`: tests that change settings in code. The same settings are written as `ij_java_*`
  keys in the `.editorconfig` next to the files, so these also check the `.editorconfig` -> code style mapping.
