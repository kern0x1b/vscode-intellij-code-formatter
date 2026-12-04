import { test } from 'node:test';
import * as assert from 'node:assert';
import { buildJavaArguments, JVM_FLAGS, runJava } from '../formatterProcess';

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
