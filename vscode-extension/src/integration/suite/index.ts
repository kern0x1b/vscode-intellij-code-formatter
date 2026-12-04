import * as fs from 'fs';
import * as path from 'path';
import Mocha from 'mocha';

/** Entry point VS Code calls inside the extension host: runs every *.test.js next to this file. */
export function run(): Promise<void> {
    const mocha = new Mocha({ ui: 'tdd', color: true, timeout: 60000 });
    for (const file of fs.readdirSync(__dirname).filter((name) => name.endsWith('.test.js'))) {
        mocha.addFile(path.join(__dirname, file));
    }
    return new Promise((resolve, reject) => {
        mocha.run((failures) => (failures > 0 ? reject(new Error(`${failures} integration tests failed`)) : resolve()));
    });
}
