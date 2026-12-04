import { test } from 'node:test';
import * as assert from 'node:assert';
import { FILE_EXTENSION_BY_LANGUAGE, isSupportedLanguage, SUPPORTED_LANGUAGES } from '../languages';

test('Kotlin, Groovy and Gradle are not offered: the formatter cannot format them', () => {
    for (const language of ['kotlin', 'groovy', 'gradle', 'gradle-kotlin-dsl']) {
        assert.strictEqual(isSupportedLanguage(language), false, language);
    }
});

test('every supported language has a file extension', () => {
    assert.deepStrictEqual([...SUPPORTED_LANGUAGES], ['java', 'xml', 'html', 'json', 'yaml', 'properties']);
    for (const language of SUPPORTED_LANGUAGES) {
        assert.match(FILE_EXTENSION_BY_LANGUAGE[language], /^\.\w+$/);
    }
});

test('inherited object keys are not languages', () => {
    assert.strictEqual(isSupportedLanguage('toString'), false);
});
