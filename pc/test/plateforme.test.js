'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { decouperJpeg, interfacesUsbLinux, environnementEcran, choisirCapture } = require('../plateforme');

// Fausse image JPEG : FFD8, contenu (FF00 = octet FF « bourré », sans FFD9), FFD9.
const jpeg = (n, taille = 50) => Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), Buffer.alloc(taille, n), Buffer.from([0xff, 0x00, 0x11]), Buffer.from([0xff, 0xd9])]);

test('decouperJpeg : images entières dans un seul morceau', () => {
  const p = decouperJpeg();
  const a = jpeg(1), b = jpeg(2), c = jpeg(3);
  const sortie = p(Buffer.concat([a, b, c]));
  assert.equal(sortie.length, 3);
  assert.ok(sortie[0].equals(a) && sortie[1].equals(b) && sortie[2].equals(c));
});

test('decouperJpeg : flux coupé en morceaux de 7 octets', () => {
  const p = decouperJpeg();
  const images = [jpeg(1, 200), jpeg(2, 333), jpeg(3, 10)];
  const flux = Buffer.concat(images);
  const sortie = [];
  for (let i = 0; i < flux.length; i += 7) sortie.push(...p(flux.subarray(i, i + 7)));
  assert.equal(sortie.length, 3);
  images.forEach((img, i) => assert.ok(sortie[i].equals(img), 'image ' + i));
});

test('decouperJpeg : marqueur FFD8 ou FFD9 coupé entre deux morceaux', () => {
  const p = decouperJpeg();
  const a = jpeg(9);
  assert.deepEqual(p(a.subarray(0, 1)), []);            // FF seul
  assert.deepEqual(p(a.subarray(1, a.length - 1)), []); // D8 … FF
  const sortie = p(a.subarray(a.length - 1));           // D9
  assert.equal(sortie.length, 1);
  assert.ok(sortie[0].equals(a));
});

test('decouperJpeg : octets parasites avant la première image et entre deux images', () => {
  const p = decouperJpeg();
  const a = jpeg(4), b = jpeg(5);
  const sortie = p(Buffer.concat([Buffer.from('bruit ffmpeg'), a, Buffer.from([1, 2, 3]), b]));
  assert.equal(sortie.length, 2);
  assert.ok(sortie[0].equals(a) && sortie[1].equals(b));
});

test('decouperJpeg : image incomplète gardée en attente, puis complétée', () => {
  const p = decouperJpeg();
  const a = jpeg(6, 100);
  assert.deepEqual(p(a.subarray(0, 60)), []);
  const sortie = p(a.subarray(60));
  assert.equal(sortie.length, 1);
  assert.ok(sortie[0].equals(a));
});

test('decouperJpeg : une image sans fin qui dépasse la taille maximale est abandonnée', () => {
  const p = decouperJpeg(100);
  assert.deepEqual(p(Buffer.concat([Buffer.from([0xff, 0xd8]), Buffer.alloc(500, 1)])), []);
  const b = jpeg(7);
  const sortie = p(b);
  assert.equal(sortie.length, 1);
  assert.ok(sortie[0].equals(b));
});

test('decouperJpeg : l\'image rendue ne partage pas le tampon (modification sans effet sur la suite)', () => {
  const p = decouperJpeg();
  const a = jpeg(1), b = jpeg(2);
  const [x] = p(a);
  x.fill(0);
  const [y] = p(b);
  assert.ok(y.equals(b));
});

// --- Interfaces USB sous Linux (données simulées) ---
const pilotes = {
  enx0a1b2c3d4e5f: 'rndis_host',   // téléphone Android en modem USB (nom construit sur la MAC)
  usb0: 'rndis_host',
  enx00e04c680001: 'r8152',        // clé USB-Ethernet : un vrai réseau
  eth0: 'e1000e',
  wlan0: 'iwlwifi',
  eth1: 'cdc_ncm',                 // modem USB renommé
};
const piloteDe = (n) => pilotes[n] || null;

test('interfacesUsbLinux : retient usb*, rndis*, enx* de téléphone, pilote cdc_ncm', () => {
  const noms = ['lo', 'eth0', 'wlan0', 'docker0', 'veth123', 'virbr0', 'br-abcd', 'tun0', 'usb0', 'rndis0', 'enx0a1b2c3d4e5f', 'eth1'];
  assert.deepEqual(interfacesUsbLinux(noms, piloteDe), ['usb0', 'rndis0', 'enx0a1b2c3d4e5f', 'eth1']);
});

test('interfacesUsbLinux : refuse une clé USB-Ethernet (enx* avec pilote réseau ordinaire)', () => {
  assert.deepEqual(interfacesUsbLinux(['enx00e04c680001', 'eth0'], piloteDe), []);
});

test('interfacesUsbLinux : enx* au pilote inconnu retenue, eth0 au pilote inconnu refusée', () => {
  assert.deepEqual(interfacesUsbLinux(['enx112233445566', 'eth9'], () => null), ['enx112233445566']);
});

test('interfacesUsbLinux : sans fonction de pilote, seuls les noms usb*/rndis*/enx* passent', () => {
  assert.deepEqual(interfacesUsbLinux(['lo', 'eth0', 'wlp3s0', 'usb1', 'rndis0', 'enxaabbccddeeff']), ['usb1', 'rndis0', 'enxaabbccddeeff']);
});

test('interfacesUsbLinux : jamais de boucle locale, conteneur ou machine virtuelle, même au pilote USB', () => {
  const tout = () => 'rndis_host';
  assert.deepEqual(interfacesUsbLinux(['lo', 'docker0', 'vboxnet0', 'vmnet8', 'wlan0'], tout), []);
});

// --- Écran Linux ---
test('environnementEcran : service systemd sans DISPLAY, session X11', () => {
  const env = environnementEcran({ HOME: '/home/k' }, { x11: ['X0'], wayland: [] }, (c) => c === '/home/k/.Xauthority', '/home/k', 1000);
  assert.equal(env.DISPLAY, ':0');
  assert.equal(env.XAUTHORITY, '/home/k/.Xauthority');
  assert.equal(env.WAYLAND_DISPLAY, undefined);
});

test('environnementEcran : ne change rien à ce qui est déjà défini', () => {
  const env = environnementEcran({ DISPLAY: ':1', XAUTHORITY: '/x', WAYLAND_DISPLAY: 'wayland-9' }, { x11: ['X0'], wayland: ['wayland-0'] }, () => true, '/h', 1);
  assert.equal(env.DISPLAY, ':1');
  assert.equal(env.XAUTHORITY, '/x');
  assert.equal(env.WAYLAND_DISPLAY, 'wayland-9');
});

test('environnementEcran : session Wayland (socket wayland-0, plus Xwayland)', () => {
  const env = environnementEcran({}, { x11: ['X0'], wayland: ['wayland-0', 'wayland-0.lock'] }, () => false, '/h', 1);
  assert.equal(env.WAYLAND_DISPLAY, 'wayland-0');
});

test('environnementEcran : XDG_SESSION_TYPE=x11 ignore un socket wayland périmé', () => {
  const env = environnementEcran({ XDG_SESSION_TYPE: 'x11' }, { x11: ['X1'], wayland: ['wayland-0'] }, () => false, '/h', 1);
  assert.equal(env.WAYLAND_DISPLAY, undefined);
  assert.equal(env.DISPLAY, ':1');
});

test('choisirCapture : Windows = PowerShell', () => {
  assert.equal(choisirCapture('win32', {}).type, 'powershell');
});

test('choisirCapture : Linux X11 = ffmpeg x11grab, curseur dessiné, mjpeg sur stdout', () => {
  const c = choisirCapture('linux', { DISPLAY: ':0' });
  assert.equal(c.type, 'ffmpeg');
  assert.equal(c.commande, 'ffmpeg');
  const a = c.args.join(' ');
  assert.match(a, /-f x11grab -draw_mouse 1 -framerate 7 -i :0 /);
  assert.match(a, /-f image2pipe -vcodec mjpeg -q:v 6 -$/);
});

test('choisirCapture : Linux Wayland = grim', () => {
  const c = choisirCapture('linux', { WAYLAND_DISPLAY: 'wayland-0', DISPLAY: ':0' });
  assert.equal(c.type, 'grim');
  assert.deepEqual(c.args.slice(0, 2), ['-t', 'jpeg']);
});

test('choisirCapture : session X11 explicite l\'emporte sur un WAYLAND_DISPLAY résiduel', () => {
  assert.equal(choisirCapture('linux', { WAYLAND_DISPLAY: 'wayland-0', XDG_SESSION_TYPE: 'x11', DISPLAY: ':0' }).type, 'ffmpeg');
});

test('choisirCapture : sans écran graphique ou plateforme inconnue = message clair', () => {
  const a = choisirCapture('linux', {});
  assert.equal(a.type, 'aucun');
  assert.match(a.erreur, /DISPLAY/);
  assert.equal(choisirCapture('darwin', {}).type, 'aucun');
});
