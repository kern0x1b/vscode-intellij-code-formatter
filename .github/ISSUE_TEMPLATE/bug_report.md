---
name: Bug report
about: The output differs from IntelliJ IDEA, a crash, or a wrong exit code
labels: bug
---

**Where it happens**
Command line / VS Code extension / agent hook / git pre-commit

**Input**
The smallest file or snippet that reproduces it.

**Style**
The `.editorconfig` section or the code style XML in use (only the relevant keys).

**Command or setting**
e.g. `idea-format --check --diff`, or the `intellijFormatter.*` settings.

**Expected output**
What IntelliJ IDEA itself produces for the same file and style.

**Actual output**
What this formatter produced, with the error message and exit code if it failed.

**Environment**
- Version (`idea-format --version`, or the extension version):
- Java version (`java -version`):
- OS:
- VS Code version (extension only):
