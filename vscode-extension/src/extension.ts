import * as vscode from 'vscode';
import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';
import { buildJavaArguments, describeFailure, LineRange, requireExistingCodeStyle, runJava } from './formatterProcess';
import { FILE_EXTENSION_BY_LANGUAGE, isFormattableFile, isSupportedLanguage, SUPPORTED_LANGUAGES } from './languages';

const BUNDLED_JAR = path.join('formatter', 'idea-format.jar');

let outputChannel: vscode.OutputChannel;

export function activate(context: vscode.ExtensionContext) {
    outputChannel = vscode.window.createOutputChannel('IntelliJ Formatter');
    const provider = new IntelliJFormattingProvider(context.extensionPath);

    for (const language of SUPPORTED_LANGUAGES) {
        context.subscriptions.push(
            vscode.languages.registerDocumentFormattingEditProvider({ language }, provider),
            vscode.languages.registerDocumentRangeFormattingEditProvider({ language }, provider)
        );
    }

    // The commands run this extension's provider itself: the generic editor.action.formatDocument would run
    // whichever formatter is the default for the language.
    context.subscriptions.push(
        vscode.commands.registerCommand('intellijFormatter.formatDocument', async () => {
            const editor = vscode.window.activeTextEditor;
            if (!editor || !requireEnabled(editor.document.languageId)) {
                return;
            }
            await applyEdits(editor, () => provider.provideDocumentFormattingEdits(editor.document));
        }),
        vscode.commands.registerCommand('intellijFormatter.formatSelection', async () => {
            const editor = vscode.window.activeTextEditor;
            if (!editor || !requireEnabled(editor.document.languageId)) {
                return;
            }
            if (editor.selection.isEmpty) {
                vscode.window.showWarningMessage('IntelliJ Formatter: select the lines to format first.');
                return;
            }
            await applyEdits(editor, () => provider.provideDocumentRangeFormattingEdits(editor.document, editor.selection));
        })
    );

    outputChannel.appendLine('IntelliJ Formatter extension activated');
}

export function deactivate() {
    outputChannel?.dispose();
}

function getConfig(): vscode.WorkspaceConfiguration {
    return vscode.workspace.getConfiguration('intellijFormatter');
}

/** For the commands: says why nothing happens when the formatter is off for the language. */
function requireEnabled(languageId: string): boolean {
    if (isLanguageEnabled(languageId)) {
        return true;
    }
    vscode.window.showWarningMessage(`IntelliJ Formatter is disabled or does not support ${languageId} files.`);
    return false;
}

/**
 * Runs the provider and applies its edits, unless the document changed while the formatter was running:
 * the edits describe the text that was sent to it.
 */
async function applyEdits(editor: vscode.TextEditor, compute: () => Promise<vscode.TextEdit[] | null>): Promise<void> {
    const version = editor.document.version;
    const edits = await compute();
    if (editor.document.version !== version) {
        vscode.window.showWarningMessage('IntelliJ Formatter: the document changed while it was being formatted; run the command again.');
        return;
    }
    if (edits && edits.length > 0) {
        await editor.edit((builder) => edits.forEach((edit) => builder.replace(edit.range, edit.newText)));
    }
}

function isLanguageEnabled(languageId: string): boolean {
    const config = getConfig();
    return config.get<boolean>('enabled', true)
        && isSupportedLanguage(languageId)
        && config.get<boolean>(`languages.${languageId}`, true);
}

class IntelliJFormattingProvider implements
    vscode.DocumentFormattingEditProvider,
    vscode.DocumentRangeFormattingEditProvider {

    constructor(private readonly extensionPath: string) {}

    provideDocumentFormattingEdits(document: vscode.TextDocument): Promise<vscode.TextEdit[] | null> {
        return this.provideEdits(document);
    }

    provideDocumentRangeFormattingEdits(document: vscode.TextDocument, range: vscode.Range): Promise<vscode.TextEdit[] | null> {
        // a selection that ends at the start of a line does not include that line
        const lastLine = range.end.character === 0 && range.end.line > range.start.line ? range.end.line - 1 : range.end.line;
        return this.provideEdits(document, { startLine: range.start.line + 1, endLine: lastLine + 1 });
    }

    private async provideEdits(document: vscode.TextDocument, range?: LineRange): Promise<vscode.TextEdit[] | null> {
        if (!isLanguageEnabled(document.languageId) || !isFormattableFile(document.languageId, document.fileName)) {
            return null;
        }
        try {
            const original = document.getText();
            const formatted = await this.format(document, original, range);
            if (formatted === original) {
                return null;
            }
            const wholeDocument = new vscode.Range(document.positionAt(0), document.positionAt(original.length));
            return [vscode.TextEdit.replace(wholeDocument, formatted)];
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error);
            outputChannel.appendLine(`Error: ${message}`);
            vscode.window.showErrorMessage(`IntelliJ Formatter: ${message}`);
            return null;
        }
    }

    private async format(document: vscode.TextDocument, code: string, range?: LineRange): Promise<string> {
        const config = getConfig();
        const jarPath = path.join(this.extensionPath, BUNDLED_JAR);
        if (!fs.existsSync(jarPath)) {
            throw new Error('Formatter JAR not found. Please reinstall the extension.');
        }
        const configuredStyle = config.get<string>('codeStylePath');
        const workspaceFolder = vscode.workspace.getWorkspaceFolder(document.uri)?.uri.fsPath;
        // a relative path (shared .vscode/settings.json) is relative to the workspace folder of the document
        const codeStylePath = requireExistingCodeStyle(
            configuredStyle && workspaceFolder ? path.resolve(workspaceFolder, configuredStyle) : configuredStyle, fs.existsSync);

        // The CLI formats files in place: give it a private temporary copy and read the result back.
        const tempDirectory = fs.mkdtempSync(path.join(os.tmpdir(), 'intellij-format-'));
        const tempFile = path.join(tempDirectory, `source${FILE_EXTENSION_BY_LANGUAGE[document.languageId]}`);
        try {
            fs.writeFileSync(tempFile, code, 'utf8');
            const args = buildJavaArguments({
                jarPath,
                fileToFormat: tempFile,
                realFilePath: document.uri.scheme === 'file' ? document.uri.fsPath : undefined,
                codeStylePath,
                range
            });
            const javaPath = config.get<string>('javaPath') || 'java';
            const result = await runJava(javaPath, args);
            if (result.exitCode !== 0) {
                throw new Error(describeFailure(javaPath, result));
            }
            return fs.readFileSync(tempFile, 'utf8');
        } finally {
            fs.rmSync(tempDirectory, { recursive: true, force: true });
        }
    }
}
