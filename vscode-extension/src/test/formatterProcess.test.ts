import { test } from 'node:test';
import * as assert from 'node:assert';
import { isFormattableFile } from '../languages';
import { buildJavaArguments, describeFailure, JVM_FLAGS, requireExistingCodeStyle, runJava } from '../formatterProcess';

const base = { jarPath: '/ext/idea-format.jar', fileToFormat: '/tmp/x/source.java' };

test('formats the temporary copy and looks up .editorconfig from the real file', () => {
    const args = buildJavaArguments({ ...base, realFilePath: '/work/A.java' });
    assert.deepStrictEqual(args.slice(JVM_FLAGS.length), [
        '-jar', '/ext/idea-format.jar', '--editorconfig-for', '/work/A.java', '--default-style', '/tmp/x/source.java'
    ]);
});

test('an explicit code style replaces --default-style', () => {
    const args = buildJavaArguments({ ...base, codeStylePath: '/style.xml' });
    assert.ok(args.includes('--style') && !args.includes('--default-style'));
    assert.strictEqual(args[args.indexOf('--style') + 1], '/style.xml');
});

test('a range becomes --lines start:end and the file stays last', () => {
    const args = buildJavaArguments({ ...base, range: { startLine: 3, endLine: 9 } });
    assert.strictEqual(args[args.indexOf('--lines') + 1], '3:9');
    assert.strictEqual(args[args.length - 1], base.fileToFormat);
});

test('untitled documents pass no --editorconfig-for', () => {
    assert.ok(!buildJavaArguments(base).includes('--editorconfig-for'));
});

test('a process that cannot start is a failure with its message', async () => {
    const result = await runJava('/definitely/not/java', []);
    assert.notStrictEqual(result.exitCode, 0);
    assert.ok(result.stderr.length > 0);
});

test('a process killed by a signal is a failure, not a success', async () => {
    const result = await runJava(process.execPath, ['-e', 'process.kill(process.pid, "SIGKILL")']);
    assert.notStrictEqual(result.exitCode, 0);
});

test('an empty code style setting means no explicit style', () => {
    assert.strictEqual(requireExistingCodeStyle(undefined, () => false), undefined);
    assert.strictEqual(requireExistingCodeStyle('', () => false), undefined);
});

test('an existing code style file is passed on', () => {
    assert.strictEqual(requireExistingCodeStyle('/style.xml', (file) => file === '/style.xml'), '/style.xml');
});

test('a code style file that does not exist is an error naming the setting and the path', () => {
    assert.throws(() => requireExistingCodeStyle('/missing/style.xml', () => false),
        /intellijFormatter\.codeStylePath.*does not exist: \/missing\/style\.xml/);
});

test('a missing Java executable is reported with the setting to change', () => {
    const message = describeFailure('/opt/java', { exitCode: 1, stderr: 'spawn /opt/java ENOENT' });
    assert.match(message, /Java executable not found: \/opt\/java/);
    assert.match(message, /intellijFormatter\.javaPath/);
});

test('a Java older than 25 is reported as too old', () => {
    const stderr = 'Exception in thread "main" java.lang.UnsupportedClassVersionError: X has been compiled by a more recent version';
    assert.match(describeFailure('java', { exitCode: 1, stderr }), /needs Java 25 or newer/);
});

test('any other failure keeps the formatter message', () => {
    assert.strictEqual(describeFailure('java', { exitCode: 2, stderr: 'syntax error' }), 'syntax error');
    assert.strictEqual(describeFailure('java', { exitCode: 2, stderr: '' }), 'Formatting failed');
});

test('the properties language does not take .editorconfig, .gitconfig or .conf files', () => {
    assert.strictEqual(isFormattableFile('properties', 'app.properties'), true);
    assert.strictEqual(isFormattableFile('properties', '.editorconfig'), false);
    assert.strictEqual(isFormattableFile('properties', '.gitconfig'), false);
    assert.strictEqual(isFormattableFile('java', 'A.java'), true);
    assert.strictEqual(isFormattableFile('kotlin', 'A.kt'), false);
});
