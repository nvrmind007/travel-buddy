// Makes a THROW-AWAY signing key pair for UI tests: tests/tmp/test-private.pk8 and prints the public key (base64 X.509).
// Use the dashboard with  ?emulator=1&pub=<that public key>  and load tests/tmp/test-private.pk8 in the browser.
import { webcrypto } from 'node:crypto';
import { writeFileSync, mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const dir = join(dirname(fileURLToPath(import.meta.url)), 'tmp');
mkdirSync(dir, { recursive: true });
const kp = await webcrypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
writeFileSync(join(dir, 'test-private.pk8'), Buffer.from(await webcrypto.subtle.exportKey('pkcs8', kp.privateKey)));
const pub = Buffer.from(await webcrypto.subtle.exportKey('spki', kp.publicKey)).toString('base64');
writeFileSync(join(dir, 'test-public.b64'), pub);
console.log(pub);
