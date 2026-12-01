#!/usr/bin/env node
// Screeno (secours) — diffuse l'écran du PC vers le téléphone branché en modem USB.
// Sans dépendance. Écoute seulement sur les cartes réseau USB (modem du téléphone), avec une clé dans le lien.
// Option : au démarrage et à chaque branchement du téléphone, envoie le lien à l'utilisateur par un module externe (SCREENO_TELEGRAM_MODULE).
// Usage : node server.js   (port 4910 ; SCREENO_PORT pour changer)
// Appairage de l'appli sans Telegram : POST /appairer, fenêtre ouverte par Ctrl+Alt+S (relance).
const http = require('http');
const os = require('os');
const path = require('path');
const fs = require('fs');
const crypto = require('crypto');
const { spawn, execFile } = require('child_process');

const PORT = Number(process.env.SCREENO_PORT) || 4910;
// --- Mode exe unique (Node SEA) : installation / désinstallation ---
// Screeno.exe lancé hors du dossier d'installation = installation. Dans le dossier d'installation = serveur.
// Options : --installer-dans <dossier> (essai : tout reste dans ce dossier, y compris les raccourcis),
//           --pas-de-demarrage (pas de raccourci Démarrage, pas de lancement, pas de message), --desinstaller, --serveur.
const SEA = (() => { try { return require('node:sea').isSea(); } catch { return false; } })();
const BASE = SEA ? path.dirname(process.execPath) : __dirname;
const ARGS = process.argv.slice(SEA ? 1 : 2);
const WINDOWS = process.platform === 'win32';
const LINUX = process.platform === 'linux';
// Fonctions propres à la plateforme (plateforme.js). Dans l'exe SEA, require ne lit pas les fichiers : le module est une ressource embarquée.
const P = (() => {
  if (!SEA) return require('./plateforme');
  const m = { exports: {} };
  new Function('module', 'exports', require('node:sea').getAsset('plateforme.js', 'utf8'))(m, m.exports);
  return m.exports;
})();
const opt = (n) => { const i = ARGS.indexOf(n); return i >= 0 && ARGS[i + 1] && !ARGS[i + 1].startsWith('--') ? ARGS[i + 1] : null; };
const DOSSIER_ESSAI = opt('--installer-dans');
const DOSSIER_INSTALL = path.resolve(DOSSIER_ESSAI || path.join(process.env.LOCALAPPDATA || os.homedir(), 'Screeno'));
const NOM_EXE = 'Screeno.exe';
function ps(script, env) {
  return require('child_process').execFileSync('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', script],
    { windowsHide: true, timeout: 60000, env: { ...process.env, ...env }, encoding: 'utf8' }).trim();
}
function arreterInstalle(exe) { // arrête les Screeno.exe lancés depuis ce chemin précis (jamais les autres, jamais soi-même)
  try { ps("Get-CimInstance Win32_Process | Where-Object { $_.ExecutablePath -eq $env:SC_EXE -and $_.ProcessId -ne [int]$env:SC_MOI } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }", { SC_EXE: exe, SC_MOI: String(process.pid) }); } catch {}
}
function dossiersRaccourcis() {
  if (DOSSIER_ESSAI) return { bureau: path.join(DOSSIER_INSTALL, 'Bureau'), demarrage: path.join(DOSSIER_INSTALL, 'Demarrage') };
  return { bureau: ps("[Environment]::GetFolderPath('Desktop')"), demarrage: ps("[Environment]::GetFolderPath('Startup')") };
}
function installer() {
  const exe = path.join(DOSSIER_INSTALL, NOM_EXE);
  const sansDemarrage = ARGS.includes('--pas-de-demarrage');
  fs.mkdirSync(DOSSIER_INSTALL, { recursive: true });
  if (path.resolve(process.execPath).toLowerCase() !== exe.toLowerCase()) { arreterInstalle(exe); fs.copyFileSync(process.execPath, exe); }
  const d = dossiersRaccourcis();
  fs.mkdirSync(d.bureau, { recursive: true });
  const lnkBureau = path.join(d.bureau, 'Screeno.lnk'), lnkDemarrage = path.join(d.demarrage, 'Screeno.lnk');
  let script = "$s = New-Object -ComObject WScript.Shell; $l = $s.CreateShortcut($env:SC_LNK_B); $l.TargetPath = $env:SC_EXE; $l.WorkingDirectory = $env:SC_DIR; $l.Hotkey = 'CTRL+ALT+S'; $l.WindowStyle = 7; $l.Description = 'Screeno : voir l ecran du PC sur le telephone'; $l.Save();";
  if (!sansDemarrage) { fs.mkdirSync(d.demarrage, { recursive: true }); script += " $l = $s.CreateShortcut($env:SC_LNK_D); $l.TargetPath = $env:SC_EXE; $l.WorkingDirectory = $env:SC_DIR; $l.WindowStyle = 7; $l.Save();"; }
  ps(script, { SC_EXE: exe, SC_DIR: DOSSIER_INSTALL, SC_LNK_B: lnkBureau, SC_LNK_D: lnkDemarrage });
  if (!sansDemarrage) {
    spawn(exe, ['--serveur'], { detached: true, stdio: 'ignore', windowsHide: true }).unref();
    spawn('powershell.exe', ['-NoProfile', '-Command', "Add-Type -AssemblyName System.Windows.Forms; [void][System.Windows.Forms.MessageBox]::Show('Screeno est installé. Il démarre avec Windows. Pour appairer un téléphone : branchez-le en modem USB, puis appuyez sur Ctrl+Alt+S (ou double-cliquez le raccourci Screeno du Bureau) et ouvrez l appli.', 'Screeno')"], { detached: true, stdio: 'ignore', windowsHide: true }).unref();
  }
  process.exit(0);
}
function desinstaller() {
  const exe = path.join(DOSSIER_INSTALL, NOM_EXE);
  arreterInstalle(exe);
  const d = dossiersRaccourcis();
  for (const f of [path.join(d.bureau, 'Screeno.lnk'), path.join(d.demarrage, 'Screeno.lnk')]) { try { fs.unlinkSync(f); } catch {} }
  if (DOSSIER_ESSAI) { for (const x of [d.bureau, d.demarrage]) { try { fs.rmdirSync(x); } catch {} } }
  const chezSoi = path.resolve(process.execPath).toLowerCase().startsWith(DOSSIER_INSTALL.toLowerCase() + path.sep);
  if (chezSoi) { // on ne peut pas effacer son propre exe : un petit cmd caché le fait après notre sortie
    spawn('cmd.exe', ['/d', '/s', '/c', '"ping -n 3 127.0.0.1 >nul & rmdir /s /q "' + DOSSIER_INSTALL + '""'], { detached: true, stdio: 'ignore', windowsHide: true, windowsVerbatimArguments: true }).unref();
  } else { try { fs.rmSync(DOSSIER_INSTALL, { recursive: true, force: true }); } catch {} }
  process.exit(0);
}
if (ARGS.includes('--desinstaller') && WINDOWS) desinstaller(); // Linux : ./desinstaller.sh
else if (WINDOWS && SEA &&!ARGS.includes('--serveur') && path.resolve(BASE).toLowerCase() !== DOSSIER_INSTALL.toLowerCase()) installer();

const DONNEES = process.env.SCREENO_DONNEES || BASE; // dossier des fichiers d'état (cle, telephones, lien…)
const FICHIER_CLE = path.join(DONNEES, 'cle.txt');
// Clé persistante : créée au premier lancement, gardée sur le PC (cle.txt), donc la même après un redémarrage.
function chargerCle() {
  try { const k = fs.readFileSync(FICHIER_CLE, 'utf8').trim(); if (/^[a-f0-9]{24}$/.test(k)) return k; } catch {}
  const k = crypto.randomBytes(12).toString('hex');
  fs.writeFileSync(FICHIER_CLE, k + '\n', { mode: 0o600 });
  return k;
}
const CLE = chargerCle();
const NOM = process.env.SCREENO_NOM || os.hostname();
const LOG = path.join(DONNEES, 'screeno.log');
const log = (...a) => { const l = `${new Date().toISOString()} ${a.join(' ')}`; try { console.log(l); } catch {} try { fs.appendFileSync(LOG, l + '\n'); } catch {} };

// Envoi du lien sur Telegram : option, jamais nécessaire (l'appli s'appaire seule par /appairer).
// SCREENO_TELEGRAM=non le coupe ; SCREENO_TELEGRAM_MODULE = chemin d'un module exportant envoyer(texte, options).
// Sans SCREENO_TELEGRAM_MODULE ou module introuvable = Telegram désactivé, sans erreur.
let telegram = null;
if (process.env.SCREENO_TELEGRAM !== 'non' && process.env.SCREENO_TELEGRAM_MODULE) {
  try { telegram = require(process.env.SCREENO_TELEGRAM_MODULE); } catch { if (!SEA) log('Telegram : option absente, désactivé'); }
}

// --- Appairage : « premier téléphone de confiance » + fenêtre d'appairage ---
// Fenêtre ouverte = aucun téléphone appairé, ou moins de 120 s après une relance (Ctrl+Alt+S) : la 2e instance écrit appairage-ouvert.
const FICHIER_TELEPHONES = path.join(DONNEES, 'telephones.json');
const FICHIER_OUVERT = path.join(DONNEES, 'appairage-ouvert');
const FENETRE_MS = 120000;
function telephones() {
  try { const t = JSON.parse(fs.readFileSync(FICHIER_TELEPHONES, 'utf8')); if (Array.isArray(t)) return t; } catch {}
  return [];
}
function fenetreOuverte() {
  if (telephones().length === 0) return true;
  try { const t = Date.parse(fs.readFileSync(FICHIER_OUVERT, 'utf8').trim()); return Number.isFinite(t) && Date.now() - t >= 0 && Date.now() - t < FENETRE_MS; } catch { return false; }
}
function ajouterTelephone(nom) {
  const liste = telephones().filter((t) => t.nom !== nom);
  liste.push({ nom, depuis: new Date().toISOString() });
  fs.writeFileSync(FICHIER_TELEPHONES, JSON.stringify(liste, null, 2) + '\n');
  try { fs.unlinkSync(FICHIER_OUVERT); } catch {} // un appairage par ouverture de fenêtre
}
const AIDE_FERME = 'Sur le PC, appuyez sur Ctrl+Alt+S puis réessayez dans les 2 minutes.';
function json(res, code, obj) {
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(obj));
}
function lireCorps(req, cb) {
  let t = '', fini = false;
  req.on('data', (d) => { t += d; if (t.length > 2000 && !fini) { fini = true; cb(null); req.destroy(); } });
  req.on('end', () => { if (!fini) { fini = true; try { cb(JSON.parse(t || '{}')); } catch { cb(null); } } });
  req.on('error', () => { if (!fini) { fini = true; cb(null); } });
}

// --- Cartes USB (modem du téléphone) ---
let ipsUsb = new Set();
function piloteLinux(nom) { // nom du pilote noyau de l'interface (rndis_host, cdc_ncm…), null si inconnu
  try { return path.basename(fs.readlinkSync(`/sys/class/net/${nom}/device/driver`)); } catch { return null; }
}
function cartesUsb() {
  if (LINUX) return Promise.resolve(P.interfacesUsbLinux(Object.keys(os.networkInterfaces()), piloteLinux));
  if (!WINDOWS) return Promise.resolve(null);
  return new Promise((ok) => {
    execFile('wmic', ['nic', 'where', 'NetEnabled=true', 'get', 'NetConnectionID,Description', '/format:csv'], { windowsHide: true, timeout: 15000 }, (err, sortie) => {
      if (err) return ok(null);
      const noms = [];
      for (const l of String(sortie).split(/\r?\n/)) {
        const [, desc, nom] = l.split(',');
        if (desc && nom && /NDIS|USB|Tether|Android|Mobile|Modem/i.test(desc) && !/VirtualBox|VMware|Hyper-V/i.test(desc)) noms.push(nom.trim());
      }
      ok(noms);
    });
  });
}
async function rafraichir() {
  const noms = await cartesUsb();
  if (!noms) return;
  const ifs = os.networkInterfaces();
  const nouv = new Set();
  for (const n of noms) for (const a of ifs[n] || []) if (a.family === 'IPv4' && !a.internal && !a.address.startsWith('169.254')) nouv.add(a.address);
  const change = [...nouv].some((ip) => !ipsUsb.has(ip));
  if (nouv.size !== ipsUsb.size || change) {
    log('Cartes USB :', [...nouv].join(', ') || 'aucune');
    ipsUsb = nouv;
    if (nouv.size && change) annoncer();
  }
}
function liens() { return [...ipsUsb].map((ip) => `http://${ip}:${PORT}/?k=${CLE}`); }
const LIEN = path.join(DONNEES, 'lien.txt');
function annoncer() {
  const l = liens();
  log('Lien :', l.join(' '));
  try { fs.writeFileSync(LIEN, l.join(String.fromCharCode(10))); } catch {}
  if (telegram) telegram.envoyer(`Screeno : PC prêt. Ouvrez sur le téléphone (câble USB, modem USB actif) :\n${l.join('\n')}`, { de: 'Screeno' })
    .then(() => log('Lien envoyé sur Telegram')).catch((e) => log('Telegram :', e.message));
}

// --- Capture : PowerShell (Windows), ffmpeg x11grab ou grim (Linux) ; active seulement s'il y a des spectateurs ---
// Dans l'exe, capture.ps1 est embarqué : on l'écrit à côté de l'exe (avec BOM pour PowerShell 5.1).
function fichierCapture() {
  if (!SEA) return path.join(__dirname, 'capture.ps1');
  const f = path.join(DONNEES, 'capture.ps1');
  fs.writeFileSync(f, '﻿' + require('node:sea').getAsset('capture.ps1', 'utf8'));
  return f;
}
let capture = null, derniere = null, arretPrevu = null, erreurCapture = null, dernierDepart = 0;
const spectateurs = new Set();
function surImage(img) { derniere = img; for (const r of spectateurs) envoyerImage(r, img); }
// Fin d'une capture (quelle que soit la plateforme) : relance dans 1 s s'il y a des spectateurs, 5 s si elle vient de tomber en panne.
function finCapture(moi, code) {
  if (capture !== moi) return;
  log('Capture arrêtée, code', code); capture = null;
  if (spectateurs.size) setTimeout(demarrerCapture, Date.now() - dernierDepart < 3000 ? 5000 : 1000);
}
function captureWindows() {
  const p = spawn('powershell.exe', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', fichierCapture()], { windowsHide: true });
  let tampon = Buffer.alloc(0);
  p.stdout.on('data', (d) => {
    tampon = Buffer.concat([tampon, d]);
    while (tampon.length >= 4) {
      const n = tampon.readInt32LE(0);
      if (n <= 0 || n > 50e6) { tampon = Buffer.alloc(0); break; }
      if (tampon.length < 4 + n) break;
      const img = tampon.subarray(4, 4 + n); tampon = tampon.subarray(4 + n);
      surImage(img);
    }
  });
  p.stderr.on('data', (d) => log('capture.ps1 :', String(d).trim().slice(0, 300)));
  p.on('exit', (c) => finCapture(p, c));
  return p;
}
// Linux X11 : ffmpeg x11grab écrit un flux mjpeg sur sa sortie ; on le découpe sur les marqueurs JPEG.
function captureFfmpeg(choix, env) {
  const p = spawn(choix.commande, choix.args, { env, stdio: ['ignore', 'pipe', 'pipe'] });
  const pousser = P.decouperJpeg();
  p.stdout.on('data', (d) => { for (const img of pousser(d)) surImage(img); });
  p.stderr.on('data', (d) => log('ffmpeg :', String(d).trim().slice(0, 300)));
  p.on('error', (e) => { erreurCapture = e.code === 'ENOENT' ? 'ffmpeg est introuvable : installez-le (sudo apt install ffmpeg).' : 'ffmpeg : ' + e.message; log(erreurCapture); finCapture(p, e.code || 'erreur'); });
  p.on('exit', (c) => finCapture(p, c));
  return p;
}
// Linux Wayland : grim (une image JPEG par appel), en boucle à ~7 images/s.
function captureGrim(choix, env) {
  let fini = false, courant = null, echecs = 0;
  const moi = { kill() { fini = true; if (courant) courant.kill(); finCapture(moi, 0); } };
  const echec = (msg) => { fini = true; erreurCapture = msg; log(msg); finCapture(moi, 1); };
  const tour = () => {
    if (fini) return;
    const t0 = Date.now(), morceaux = [];
    const p = courant = spawn(choix.commande, choix.args, { env, stdio: ['ignore', 'pipe', 'pipe'] });
    p.stdout.on('data', (d) => morceaux.push(d));
    p.stderr.on('data', (d) => log('grim :', String(d).trim().slice(0, 300)));
    p.on('error', (e) => echec(e.code === 'ENOENT' ? 'grim est introuvable : installez-le (sudo apt install grim) ou ouvrez une session X11.' : 'grim : ' + e.message));
    p.on('close', (code) => {
      if (fini || courant !== p) return;
      if (code === 0 && morceaux.length) { echecs = 0; surImage(Buffer.concat(morceaux)); }
      else if (++echecs >= 3) return echec('grim ne peut pas capturer cet écran (Wayland sans wlr-screencopy, ex. GNOME ou KDE) : ouvrez une session X11.');
      setTimeout(tour, Math.max(30, 140 - (Date.now() - t0)));
    });
  };
  setImmediate(tour); // après l'affectation de `capture`, pour que finCapture reconnaisse cette capture
  return moi;
}
function environnementLinux() {
  const ls = (d) => { try { return fs.readdirSync(d); } catch { return []; } };
  const uid = process.getuid ? process.getuid() : 0;
  const run = process.env.XDG_RUNTIME_DIR || `/run/user/${uid}`;
  return P.environnementEcran(process.env, { x11: ls('/tmp/.X11-unix'), wayland: ls(run) }, fs.existsSync, os.homedir(), uid);
}
function demarrerCapture() {
  if (arretPrevu) { clearTimeout(arretPrevu); arretPrevu = null; }
  if (capture) return;
  const env = LINUX ? environnementLinux() : process.env;
  const choix = P.choisirCapture(process.platform, env);
  if (choix.type === 'aucun') { erreurCapture = choix.erreur; log('Capture impossible :', choix.erreur); return; }
  log('Capture : démarrage (' + choix.type + ')');
  erreurCapture = null; dernierDepart = Date.now();
  capture = choix.type === 'powershell' ? captureWindows() : choix.type === 'ffmpeg' ? captureFfmpeg(choix, env) : captureGrim(choix, env);
}
function arreterCaptureSiPersonne() {
  if (spectateurs.size || arretPrevu) return;
  arretPrevu = setTimeout(() => { arretPrevu = null; if (!spectateurs.size && capture) { capture.kill(); } }, 10000);
}
function envoyerImage(res, img) {
  if (res.writableNeedDrain) return; // téléphone en retard : on saute l'image
  res.write(`--img\r\nContent-Type: image/jpeg\r\nContent-Length: ${img.length}\r\n\r\n`);
  res.write(img); res.write('\r\n');
}

// --- Page du téléphone ---
// Page autonome (page.html : CSS, JS, SVG et polices en base64, aucune ressource externe).
// Lue une fois au démarrage ; dans l'exe SEA c'est une ressource embarquée. __NOM__ et __LIEN_APPLI__ sont remplacés à chaque envoi.
const PAGE_MODELE = SEA ? require('node:sea').getAsset('page.html', 'utf8') : fs.readFileSync(path.join(__dirname, 'page.html'), 'utf8');
const echapperHtml = (t) => String(t).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
const page = (ip) => {
  const lien = `intent://${ip}:${PORT}/?k=${CLE}#Intent;scheme=screeno;package=ci.socaf.screeno;end`;
  return PAGE_MODELE.split('__LIEN_APPLI__').join(echapperHtml(lien)).split('__NOM__').join(echapperHtml(NOM));
};

function surCarteUsb(req) {
  return ipsUsb.has(String(req.socket.localAddress || '').replace(/^::ffff:/, ''));
}
function egal(a, b) {
  const x = Buffer.from(String(a)), y = Buffer.from(String(b));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}
// Clé acceptée : en-tête Authorization: Bearer <clé>, paramètre ?k=<clé>, ou cookie posé par la page web.
function cleValide(req, u) {
  const bearer = /^Bearer\s+([a-f0-9]+)\s*$/i.exec(req.headers.authorization || '');
  const cookie = /(?:^|;\s*)screeno=([a-f0-9]+)/.exec(req.headers.cookie || '');
  return [bearer && bearer[1], u.searchParams.get('k'), cookie && cookie[1]].some((c) => c && egal(c, CLE));
}

http.createServer((req, res) => {
  // Hors carte USB : on coupe sans répondre. Sur la carte USB : /presence est libre, le reste demande la clé.
  if (!surCarteUsb(req)) { res.socket.destroy(); return; }
  const u = new URL(req.url, 'http://x');
  if (u.pathname === '/presence') return json(res, 200, { app: 'screeno', version: 1, nom: NOM, port: PORT, appairage: fenetreOuverte() });
  if (u.pathname === '/appairer') {
    if (req.method !== 'POST') { res.writeHead(405, { Allow: 'POST' }); return res.end(); }
    return lireCorps(req, (corps) => {
      if (!corps || typeof corps.telephone !== 'string' || !corps.telephone.trim()) return json(res, 400, { erreur: 'requete-invalide' });
      if (!fenetreOuverte()) { log('Appairage refusé (fenêtre fermée)'); return json(res, 403, { erreur: 'appairage-ferme', aide: AIDE_FERME }); }
      const nom = corps.telephone.replace(/[^\w .\-+]/g, '').trim().slice(0, 60) || 'telephone';
      try { ajouterTelephone(nom); } catch (e) { log('telephones.json :', e.message); return json(res, 500, { erreur: 'ecriture-impossible' }); }
      log('Téléphone appairé :', nom);
      json(res, 200, { cle: CLE, nom: NOM });
    });
  }
  if (!cleValide(req, u)) { res.writeHead(401, { 'Content-Type': 'text/plain; charset=utf-8', 'WWW-Authenticate': 'Bearer' }); return res.end('Clé Screeno absente ou fausse.'); }
  if (u.pathname === '/') {
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store',
      'Set-Cookie': `screeno=${CLE}; HttpOnly; SameSite=Strict; Path=/` });
    return res.end(page(String(req.socket.localAddress).replace(/^::ffff:/, '')));
  }
  if (u.pathname === '/flux') {
    res.writeHead(200, { 'Content-Type': 'multipart/x-mixed-replace; boundary=img', 'Cache-Control': 'no-store', Connection: 'close' });
    spectateurs.add(res); log('Spectateur +', req.socket.remoteAddress, '(', spectateurs.size, ')');
    demarrerCapture();
    if (derniere) envoyerImage(res, derniere);
    req.on('close', () => { spectateurs.delete(res); log('Spectateur -', '(', spectateurs.size, ')'); arreterCaptureSiPersonne(); });
    return;
  }
  if (u.pathname === '/image.jpg') {
    if (!derniere) { demarrerCapture(); arreterCaptureSiPersonne(); res.writeHead(503, { 'Content-Type': 'text/plain; charset=utf-8' }); return res.end(erreurCapture || 'Capture en cours de démarrage, rechargez.'); }
    res.writeHead(200, { 'Content-Type': 'image/jpeg', 'Cache-Control': 'no-store' });
    return res.end(derniere);
  }
  res.writeHead(404); res.end();
}).listen(PORT, '0.0.0.0', () => {
  log(`Screeno écoute sur le port ${PORT}`);
  rafraichir();
  setInterval(rafraichir, 10000);
}).on('error', (e) => {
  // Déjà lancé (raccourci Ctrl+Alt+S ou démarrage alors que Screeno tourne) : on ouvre la fenêtre d'appairage (120 s)
  // lue par la 1re instance, puis on renvoie le lien sur Telegram si l'option existe.
  if (e.code === 'EADDRINUSE') {
    try { fs.writeFileSync(FICHIER_OUVERT, new Date().toISOString() + '\n'); log("Déjà en marche : fenêtre d'appairage ouverte 2 minutes"); } catch (x) { log('appairage-ouvert :', x.message); }
    if (!telegram) process.exit(0);
    let l = ''; try { l = fs.readFileSync(LIEN, 'utf8').trim(); } catch {}
    log('Déjà en marche, renvoi du lien');
    return telegram.envoyer(l ? 'Screeno tourne déjà. Lien :' + String.fromCharCode(10) + l : 'Screeno tourne déjà, mais aucun téléphone USB vu : activez le modem USB.', { de: 'Screeno' })
      .catch((x) => log('Telegram :', x.message)).finally(() => process.exit(0));
  }
  log('Erreur serveur :', e.message); process.exit(1);
});
