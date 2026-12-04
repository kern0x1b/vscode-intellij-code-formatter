## Formatting

Java files are formatted with `idea-format` (the IntelliJ IDEA formatter); the style is the `.editorconfig` of the repository.

- Format only the lines you changed: `git diff --relative -U0 | idea-format --diff`
- Check without writing: `git diff --relative -U0 | idea-format --check --diff` (prints `file:line`, exit code 1 on differences)
- One file or a line range: `idea-format src/A.java` or `idea-format src/A.java:10-20`
- Never reformat code you did not touch.
