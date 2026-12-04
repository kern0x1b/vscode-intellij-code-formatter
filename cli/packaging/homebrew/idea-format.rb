# Formula for the Homebrew tap (a separate repository named homebrew-<tap>, file Formula/idea-format.rb).
# On every release replace `url` and `sha256` (the zeros are a placeholder); the real value is published
# next to the archive as idea-format-<version>.tar.gz.sha256. See ../README.md.
class IdeaFormat < Formula
  desc "IntelliJ IDEA code formatter for Java, XML, HTML, JSON, YAML, properties"
  homepage "https://github.com/kern0x1b/vscode-intellij-code-formatter"
  url "https://github.com/kern0x1b/vscode-intellij-code-formatter/releases/download/v2026.3.1/idea-format-2026.3.1.tar.gz"
  sha256 "0000000000000000000000000000000000000000000000000000000000000000"
  license "MIT"

  depends_on "openjdk@25"

  def install
    libexec.install "libexec/idea-format.jar"
    (libexec/"bin").install "bin/idea-format"
    (bin/"idea-format").write_env_script libexec/"bin/idea-format",
                                         IDEA_FORMAT_JAR:       libexec/"idea-format.jar",
                                         IDEA_FORMAT_JAVA_HOME: Language::Java.java_home("25")
  end

  test do
    (testpath/".editorconfig").write <<~EOS
      root = true

      [*]
      indent_style = space
      indent_size = 4
    EOS
    (testpath/"A.java").write "class A{int x;}\n"
    assert_match "formatting differs", shell_output("#{bin}/idea-format --check A.java", 1)
    system bin/"idea-format", "A.java"
    assert_equal "class A {\n    int x;\n}\n", (testpath/"A.java").read
  end
end
