// One-off helper that vendored the Firebase JS SDK (v10.14.1) and the MIT qrcode-generator into ../vendor.
// Run only if you want to refresh them: node cloud/admin/tests/fetch-vendor.mjs
import { writeFileSync, mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const V = '10.14.1';
const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'vendor');
mkdirSync(out, { recursive: true });
for (const f of ['app', 'auth', 'firestore']) {
  const r = await fetch(`https://www.gstatic.com/firebasejs/${V}/firebase-${f}.js`);
  let t = await r.text();
  t = t.split(`https://www.gstatic.com/firebasejs/${V}/firebase-app.js`).join('./firebase-app.js');
  writeFileSync(join(out, `firebase-${f}.js`), t);
}
const q = await (await fetch('https://cdn.jsdelivr.net/npm/qrcode-generator@1.4.4/qrcode.js')).text();
writeFileSync(join(out, 'qrcode.js'), q + '\nexport default qrcode;\n');
console.log('vendored');
