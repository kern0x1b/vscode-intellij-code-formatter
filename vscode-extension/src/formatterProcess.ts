import * as cp from 'child_process';

/** Keep in sync with cli/scripts/idea-format and runtimeJvmFlags in cli/build.gradle.kts (src/test/cliContract.test.ts checks it). */
export const JVM_FLAGS: readonly string[] = [
    '--add-opens', 'java.base/java.lang=ALL-UNNAMED',
    '--add-opens', 'java.base/java.lang.reflect=ALL-UNNAMED',
    '--add-opens', 'java.base/java.io=ALL-UNNAMED',
    '--add-opens', 'java.base/java.util=ALL-UNNAMED',
    '--add-opens', 'java.base/java.util.concurrent=ALL-UNNAMED',
    '--add-opens', 'java.desktop/sun.awt=ALL-UNNAMED',
    '--add-opens', 'java.desktop/java.awt=ALL-UNNAMED',
    '--add-opens', 'java.desktop/javax.swing=ALL-UNNAMED',
    '-Djava.awt.headless=true'
];

export interface LineRange {
    /** 1-based, inclusive. */
    startLine: number;
    endLine: number;
}

export interface FormatRequest {
    jarPath: string;
    /** The file the CLI formats in place: the editor formats a temporary copy of the document. */
    fileToFormat: string;
    /** Real path of the document, so `.editorconfig` files next to it are found; absent for untitled documents. */
    realFilePath?: string;
    /** Existing IntelliJ code style XML; without it the CLI is told to use its defaults. */
    codeStylePath?: string;
    range?: LineRange;
}

export function buildJavaArguments(request: FormatRequest): string[] {
    const args = [...JVM_FLAGS, '-jar', request.jarPath];
    if (request.realFilePath) {
        args.push('--editorconfig-for', request.realFilePath);
    }
    if (request.codeStylePath) {
        args.push('--style', request.codeStylePath);
    } else {
        // The CLI refuses to format without a style; this applies only when no .editorconfig section matches.
        args.push('--default-style');
    }
    if (request.range) {
        args.push('--lines', `${request.range.startLine}:${request.range.endLine}`);
    }
    args.push(request.fileToFormat);
    return args;
}

export interface ProcessResult {
    exitCode: number;
    stderr: string;
}

export function runJava(javaPath: string, args: readonly string[]): Promise<ProcessResult> {
    return new Promise((resolve) => {
        const process = cp.spawn(javaPath, args);
        let stderr = '';
        process.stderr.on('data', (data) => {
            stderr += data.toString();
        });
        // `code` is null when the JVM was killed by a signal: that is a failure, not a success.
        process.on('close', (code) => resolve({ exitCode: code ?? 1, stderr }));
        process.on('error', (error) => resolve({ exitCode: 1, stderr: error.message }));
    });
}
