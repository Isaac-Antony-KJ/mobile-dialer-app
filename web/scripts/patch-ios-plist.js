#!/usr/bin/env node
/* Idempotently add LSApplicationQueriesSchemes=[tel] to the Capacitor iOS
   Info.plist so `tel:` links can reach the native Phone app.
   The app folder name comes from appName ("Queue Dialer" → "App" is the
   generated Xcode target) — locate it dynamically so the script works on
   fresh machines and in the GitHub Actions build alike. */
'use strict';
const fs = require('fs');
const path = require('path');

const iosRoot = path.join(__dirname, '..', 'ios');
const candidates = fs.existsSync(iosRoot)
  ? fs.readdirSync(iosRoot, { withFileTypes: true })
      .filter(d => d.isDirectory())
      .map(d => path.join(iosRoot, d.name, 'Info.plist'))
      .concat(path.join(iosRoot, 'App', 'App', 'Info.plist'))
  : [];
const plist = candidates.find(p => fs.existsSync(p));
if (!plist) {
  console.error('Info.plist not found under ios/ (run `npx cap add ios` first)');
  process.exit(1);
}

let s = fs.readFileSync(plist, 'utf8');
if (s.includes('LSApplicationQueriesSchemes')) {
  console.log('LSApplicationQueriesSchemes already present — no change: ' + plist);
  process.exit(0);
}

const block =
  '    <key>LSApplicationQueriesSchemes</key>\n' +
  '    <array>\n' +
  '        <string>tel</string>\n' +
  '    </array>\n';

const idx = s.lastIndexOf('</dict>');
if (idx === -1) {
  console.error('Could not find closing </dict> in ' + plist);
  process.exit(1);
}
s = s.slice(0, idx) + block + s.slice(idx);
fs.writeFileSync(plist, s);
console.log('Added LSApplicationQueriesSchemes=[tel] to ' + plist);
