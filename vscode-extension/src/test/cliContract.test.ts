import { test } from 'node:test';
import * as assert from 'node:assert';
import * as fs from 'fs';
import * as path from 'path';
import { JVM_FLAGS } from '../formatterProcess';

// out/test/cliContract.test.js -> repository root
const repositoryRoot = path.resolve(__dirname, '..', '..', '..');
const flagPairs = (text: string): string[] =>
    [...text.matchAll(/(--add-opens)[\s"',\\]+([\w.]+\/[\w.]+=ALL-UNNAMED)/g)].map((match) => `${match[1]} ${match[2]}`).sort();

test('the extension passes the same JVM flags as the CLI script and the Gradle build', () => {
    const expected = flagPairs(JVM_FLAGS.join(' '));
    assert.ok(expected.length > 0);
    for (const file of ['cli/scripts/idea-format', 'cli/build.gradle.kts']) {
        const text = fs.readFileSync(path.join(repositoryRoot, file), 'utf8');
        assert.deepStrictEqual(flagPairs(text), expected, file);
    }
});

test('the extension version is the formatter version in gradle.properties', () => {
    const gradleVersion = /^version=(.+)$/m.exec(fs.readFileSync(path.join(repositoryRoot, 'gradle.properties'), 'utf8'));
    const extensionVersion = JSON.parse(fs.readFileSync(path.join(repositoryRoot, 'vscode-extension', 'package.json'), 'utf8')).version;
    assert.strictEqual(gradleVersion?.[1].trim(), extensionVersion);
});

test('the Claude Code plugin and its marketplace entry carry the same version', () => {
    const gradleVersion = /^version=(.+)$/m.exec(fs.readFileSync(path.join(repositoryRoot, 'gradle.properties'), 'utf8'))?.[1].trim();
    const plugin = JSON.parse(fs.readFileSync(path.join(repositoryRoot, 'agents', '.claude-plugin', 'plugin.json'), 'utf8'));
    const marketplace = JSON.parse(fs.readFileSync(path.join(repositoryRoot, '.claude-plugin', 'marketplace.json'), 'utf8'));
    assert.strictEqual(plugin.version, gradleVersion);
    assert.deepStrictEqual(marketplace.plugins.map((entry: { version: string }) => entry.version), [gradleVersion]);
});
