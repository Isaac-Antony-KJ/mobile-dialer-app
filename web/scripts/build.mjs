// Builds the deployable web bundle in ./dist:
//   - esbuild: capacitor-bridge.ts → dist/capacitor.js (classic IIFE script)
//   - copy:    index.html + manifest.webmanifest → dist/
// Run via `npm run build`. Idempotent — safe to run repeatedly.
import { build } from 'esbuild';
import { fileURLToPath } from 'url';
import path from 'path';
import fs from 'fs';

const root = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const dist = path.join(root, 'dist');
fs.mkdirSync(dist, { recursive: true });

await build({
  entryPoints: [path.join(root, 'capacitor-bridge.ts')],
  bundle: true,
  format: 'iife',
  platform: 'browser',
  target: ['es2020'],
  minify: true,
  sourcemap: false,
  outfile: path.join(dist, 'capacitor.js')
});

for (const f of ['index.html', 'manifest.webmanifest']) {
  fs.copyFileSync(path.join(root, f), path.join(dist, f));
  console.log('copied ' + f + ' → dist/');
}

console.log('wrote dist/capacitor.js');
