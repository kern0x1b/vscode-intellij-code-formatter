import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';
import { downloadAndUnzipVSCode, runTests } from '@vscode/test-electron';

/**
 * Starts a real VS Code, loads this extension into it and runs the Mocha suite in suite/ inside its extension host.
 *
 * Environment:
 *   IDEA_FORMAT_TEST_JAVA      required: path of a Java 25+ executable the extension is told to use
 *   IDEA_FORMAT_TEST_OLD_JAVA  optional: path of a Java older than 25, enables the "Java too old" test
 *   VSCODE_TEST_CACHE          where VS Code is downloaded (default: .vscode-test in the extension folder)
 *   VSCODE_TEST_VERSION        VS Code version to download (default: stable)
 */
async function main(): Promise<void> {
    const extensionRoot = path.resolve(__dirname, '..', '..');
    const cachePath = process.env.VSCODE_TEST_CACHE ?? path.join(extensionRoot, '.vscode-test');
    const profileDirectory = fs.mkdtempSync(path.join(os.tmpdir(), 'idea-format-vscode-'));
    try {
        const vscodeExecutablePath = await downloadAndUnzipVSCode({
            cachePath,
            version: process.env.VSCODE_TEST_VERSION ?? 'stable'
        });
        await runTests({
            vscodeExecutablePath,
            extensionDevelopmentPath: extensionRoot,
            extensionTestsPath: path.join(__dirname, 'suite', 'index'),
            launchArgs: [
                path.join(extensionRoot, 'test-fixtures', 'workspace'),
                '--user-data-dir', path.join(profileDirectory, 'user-data'),
                '--extensions-dir', path.join(profileDirectory, 'extensions'),
                '--disable-extensions',
                '--disable-workspace-trust'
            ]
        });
    } finally {
        fs.rmSync(profileDirectory, { recursive: true, force: true });
    }
}

main().catch((error) => {
    console.error(error);
    process.exit(1);
});
