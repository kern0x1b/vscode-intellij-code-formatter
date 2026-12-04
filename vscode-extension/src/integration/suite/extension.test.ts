import * as assert from 'assert';
import * as path from 'path';
import * as vscode from 'vscode';

const EXTENSION_ID = 'OleksandrHavrysh.intellij-formatter';
const workspaceRoot = path.resolve(__dirname, '..', '..', '..', 'test-fixtures', 'workspace');
const sampleFile = path.join(workspaceRoot, 'src', 'Sample.java');

const SAMPLE_FORMATTED_BY_EDITORCONFIG = [
    'class Sample {',
    '  void first() {',
    '    int a = 1;',
    '  }',
    '',
    '  void second() {',
    '    int b = 2;',
    '  }',
    '}',
    ''
].join('\n');

function requiredEnvironment(name: string): string {
    const value = process.env[name];
    if (!value) {
        throw new Error(`${name} is not set: point it at a Java 25+ executable (see src/integration/runTests.ts)`);
    }
    return value;
}

async function setSetting(key: string, value: string | undefined): Promise<void> {
    await vscode.workspace.getConfiguration('intellijFormatter').update(key, value, vscode.ConfigurationTarget.Global);
}

/** Applies edits to a text the way the editor does (all edits refer to the original text). */
function applyEdits(document: vscode.TextDocument, edits: readonly vscode.TextEdit[]): string {
    let text = document.getText();
    const byPositionDescending = [...edits].sort((a, b) => document.offsetAt(b.range.start) - document.offsetAt(a.range.start));
    for (const edit of byPositionDescending) {
        text = text.slice(0, document.offsetAt(edit.range.start)) + edit.newText + text.slice(document.offsetAt(edit.range.end));
    }
    return text;
}

async function formatDocument(document: vscode.TextDocument): Promise<string> {
    const edits = await vscode.commands.executeCommand<vscode.TextEdit[] | undefined>(
        'vscode.executeFormatDocumentProvider', document.uri, { tabSize: 4, insertSpaces: true });
    return applyEdits(document, edits ?? []);
}

suite('IntelliJ Formatter in VS Code', () => {
    const shownErrors: string[] = [];
    const originalShowErrorMessage = vscode.window.showErrorMessage;

    suiteSetup(async () => {
        await vscode.extensions.getExtension(EXTENSION_ID)?.activate();
        await setSetting('javaPath', requiredEnvironment('IDEA_FORMAT_TEST_JAVA'));
        // The extension reports errors as a popup; capture the text instead of showing it.
        (vscode.window as { showErrorMessage: unknown }).showErrorMessage = (message: string) => {
            shownErrors.push(message);
            return Promise.resolve(undefined);
        };
    });

    suiteTeardown(async () => {
        (vscode.window as { showErrorMessage: unknown }).showErrorMessage = originalShowErrorMessage;
        await setSetting('javaPath', undefined);
    });

    setup(() => {
        shownErrors.length = 0;
    });

    teardown(async () => {
        await setSetting('javaPath', requiredEnvironment('IDEA_FORMAT_TEST_JAVA'));
        await setSetting('codeStylePath', undefined);
    });

    test('the extension is installed and activates', async () => {
        const extension = vscode.extensions.getExtension(EXTENSION_ID);
        assert.ok(extension, `extension ${EXTENSION_ID} is not loaded`);
        await extension.activate();
        assert.strictEqual(extension.isActive, true);
    });

    test('formats a Java file by the .editorconfig next to the real file', async () => {
        const document = await vscode.workspace.openTextDocument(sampleFile);
        assert.strictEqual(await formatDocument(document), SAMPLE_FORMATTED_BY_EDITORCONFIG);
        assert.deepStrictEqual(shownErrors, []);
    });

    test('formats only the requested range', async () => {
        const document = await vscode.workspace.openTextDocument(sampleFile);
        const firstMethod = new vscode.Range(1, 0, 3, document.lineAt(3).text.length);
        const edits = await vscode.commands.executeCommand<vscode.TextEdit[] | undefined>(
            'vscode.executeFormatRangeProvider', document.uri, firstMethod, { tabSize: 4, insertSpaces: true });
        const result = applyEdits(document, edits ?? []);
        const secondMethodAsWritten = document.getText().split('\n').slice(5).join('\n');
        assert.ok(result.includes('  void first() {\n    int a = 1;\n  }'), `first method is not formatted:\n${result}`);
        assert.ok(result.endsWith(secondMethodAsWritten), `second method was touched:\n${result}`);
        assert.deepStrictEqual(shownErrors, []);
    });

    test('a range ending at the start of a line does not include that line', async () => {
        const document = await vscode.workspace.openTextDocument(sampleFile);
        const throughFirstBody = new vscode.Range(1, 0, 3, 0);
        const edits = await vscode.commands.executeCommand<vscode.TextEdit[] | undefined>(
            'vscode.executeFormatRangeProvider', document.uri, throughFirstBody, { tabSize: 4, insertSpaces: true });
        const result = applyEdits(document, edits ?? []);
        assert.ok(result.includes('  void first() {\n    int a = 1;\n'), `lines 2-3 are not formatted:\n${result}`);
        assert.strictEqual(result.split('\n')[3], document.getText().split('\n')[3], 'line 4 was touched');
        assert.deepStrictEqual(shownErrors, []);
    });

    test('formats an unsaved document with the default style', async () => {
        const document = await vscode.workspace.openTextDocument({ language: 'java', content: 'class A {\nvoid f(){int a=1;}\n}\n' });
        assert.ok(document.isUntitled);
        assert.strictEqual(await formatDocument(document), 'class A {\n    void f() {\n        int a = 1;\n    }\n}\n');
        assert.deepStrictEqual(shownErrors, []);
    });

    test('a Java executable that does not exist is reported', async () => {
        await setSetting('javaPath', path.join(workspaceRoot, 'no-such-java'));
        const document = await vscode.workspace.openTextDocument(sampleFile);
        assert.strictEqual(await formatDocument(document), document.getText());
        assert.strictEqual(shownErrors.length, 1);
        assert.match(shownErrors[0], /Java executable not found.*intellijFormatter\.javaPath/);
    });

    test('a Java older than 25 is reported', async function () {
        const oldJava = process.env.IDEA_FORMAT_TEST_OLD_JAVA;
        if (!oldJava) {
            this.skip();
        }
        await setSetting('javaPath', oldJava);
        const document = await vscode.workspace.openTextDocument(sampleFile);
        assert.strictEqual(await formatDocument(document), document.getText());
        assert.strictEqual(shownErrors.length, 1);
        assert.match(shownErrors[0], /needs Java 25 or newer/);
    });

    test('a code style path that does not exist is an error, not the default style', async () => {
        await setSetting('codeStylePath', path.join(workspaceRoot, 'no-such-style.xml'));
        const document = await vscode.workspace.openTextDocument(sampleFile);
        assert.strictEqual(await formatDocument(document), document.getText());
        assert.strictEqual(shownErrors.length, 1);
        assert.match(shownErrors[0], /intellijFormatter\.codeStylePath points to a file that does not exist/);
    });
});
