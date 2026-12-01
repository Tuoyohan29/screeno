// Fabrique livrables/Screeno.exe : Node SEA (server.js + page.html, capture.ps1 et plateforme.js embarqués), sans fenêtre console.
// Usage : cd pc/construction && npm install && node construire-exe.js
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { execFileSync } = require('child_process');

const pc = path.resolve(__dirname, '..');
const sortieDir = path.resolve(pc, '..', 'livrables');
const tmp = path.join(__dirname, 'tmp');
fs.mkdirSync(tmp, { recursive: true });
fs.mkdirSync(sortieDir, { recursive: true });

const config = path.join(tmp, 'sea-config.json');
const blob = path.join(tmp, 'screeno.blob');
fs.writeFileSync(config, JSON.stringify({
  main: path.join(pc, 'server.js'),
  output: blob,
  disableExperimentalSEAWarning: true,
  assets: { 'page.html': path.join(pc, 'page.html'), 'capture.ps1': path.join(pc, 'capture.ps1'), 'plateforme.js': path.join(pc, 'plateforme.js') },
}));
execFileSync(process.execPath, ['--experimental-sea-config', config], { stdio: 'inherit' });

const exe = path.join(tmp, 'Screeno.exe');
fs.copyFileSync(process.execPath, exe);
const postject = path.join(__dirname, 'node_modules', 'postject', 'dist', 'cli.js');
execFileSync(process.execPath, [postject, exe, 'NODE_SEA_BLOB', blob, '--sentinel-fuse', 'NODE_SEA_FUSE_fce680ab2cc467b6e072b8b5df1996b2'], { stdio: 'inherit' });

// Sous-système « Windows GUI » (2) au lieu de « console » (3) : aucune fenêtre noire au double-clic.
const b = fs.readFileSync(exe);
const pe = b.readUInt32LE(0x3c);
if (b.toString('latin1', pe, pe + 4) !== 'PE\0\0') throw new Error('en-tête PE introuvable');
const off = pe + 24 + 68; // OptionalHeader + 68 = Subsystem
b.writeUInt16LE(2, off);
fs.writeFileSync(exe, b);

const dest = path.join(sortieDir, 'Screeno.exe');
fs.copyFileSync(exe, dest);
const sha = crypto.createHash('sha256').update(fs.readFileSync(dest)).digest('hex');
fs.writeFileSync(dest + '.sha256', `${sha}  Screeno.exe\n`);
console.log('OK', dest, fs.statSync(dest).size, 'octets', sha);
