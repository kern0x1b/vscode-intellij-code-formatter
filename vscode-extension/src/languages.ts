/** VS Code language ids the formatter handles, with the file extension its CLI needs to pick the language. */
export const FILE_EXTENSION_BY_LANGUAGE: Readonly<Record<string, string>> = {
    java: '.java',
    xml: '.xml',
    html: '.html',
    json: '.json',
    yaml: '.yaml',
    properties: '.properties'
};

export const SUPPORTED_LANGUAGES: readonly string[] = Object.keys(FILE_EXTENSION_BY_LANGUAGE);

export function isSupportedLanguage(languageId: string): boolean {
    return Object.prototype.hasOwnProperty.call(FILE_EXTENSION_BY_LANGUAGE, languageId);
}
