// Tiny static server for the dashboard. No dependencies.   node serve.mjs [port]
// Serves this folder on http://localhost:5173 (127.0.0.1 only). /config.json falls back to ../config.json and /HANDOVER.md to ../HANDOVER.md.
import { createServer } from 'node:http';
import { readFile, stat } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, join, normalize, extname, sep } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const parent = join(here, '..');
const port = Number(process.argv[2] || process.env.PORT || 5173);
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.json': 'application/json', '.png': 'image/png', '.md': 'text/plain; charset=utf-8', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
const PARENT_FILES = new Set(['/config.json', '/HANDOVER.md']);

async function find(urlPath) {
  const clean = normalize(decodeURIComponent(urlPath)).replace(/\\/g, '/');
  if (clean.includes('..')) return null;
  const rel = clean === '/' ? '/index.html' : clean;
  const p = join(here, rel);
  if (!p.startsWith(here + sep)) return null;
  if (rel.startsWith('/tests/') || rel.startsWith('/screenshots/') || rel.startsWith('/node_modules/')) return null;
  try { if ((await stat(p)).isFile()) return p; } catch { /* fall through */ }
  if (PARENT_FILES.has(rel)) { const q = join(parent, rel); try { if ((await stat(q)).isFile()) return q; } catch { /* none */ } }
  return null;
}

createServer(async (req, res) => {
  try {
    const f = await find(new URL(req.url, 'http://x').pathname);
    if (!f) { res.writeHead(404, { 'Content-Type': 'text/plain' }); return res.end('Not found'); }
    res.writeHead(200, { 'Content-Type': TYPES[extname(f)] || 'application/octet-stream', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' });
    res.end(await readFile(f));
  } catch { res.writeHead(400); res.end('Bad request'); }
}).listen(port, '127.0.0.1', () => console.log('XPLORE Admin is running at http://localhost:' + port + '/  (Ctrl+C to stop)'));
