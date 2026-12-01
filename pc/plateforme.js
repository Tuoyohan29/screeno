'use strict';
// Screeno — fonctions pures propres à la plateforme (Windows / Linux), sans effet de bord ni dépendance.
// Testées par `node --test` (pc/test). Dans Screeno.exe, ce fichier est embarqué comme ressource et chargé par server.js.

const SOI = Buffer.from([0xff, 0xd8]); // début d'image JPEG
const EOI = Buffer.from([0xff, 0xd9]); // fin d'image JPEG

// Découpe un flux d'octets (sortie de ffmpeg en mjpeg) en images JPEG complètes, sur les marqueurs FFD8 … FFD9.
// Renvoie une fonction `pousser(morceau)` qui rend la liste des images complétées par ce morceau.
// Les octets avant un FFD8 sont jetés ; une image qui dépasse `max` octets sans fin est abandonnée.
function decouperJpeg(max = 30e6) {
  let tampon = Buffer.alloc(0);
  return function pousser(morceau) {
    tampon = tampon.length ? Buffer.concat([tampon, morceau]) : Buffer.from(morceau);
    const images = [];
    for (;;) {
      const debut = tampon.indexOf(SOI);
      if (debut < 0) { // pas de début : on ne garde que le dernier octet s'il est 0xFF (marqueur coupé entre deux morceaux)
        tampon = tampon.length && tampon[tampon.length - 1] === 0xff ? tampon.subarray(tampon.length - 1) : Buffer.alloc(0);
        break;
      }
      const fin = tampon.indexOf(EOI, debut + 2);
      if (fin < 0) {
        tampon = tampon.length - debut > max ? Buffer.alloc(0) : tampon.subarray(debut);
        break;
      }
      images.push(Buffer.from(tampon.subarray(debut, fin + 2)));
      tampon = tampon.subarray(fin + 2);
    }
    return images;
  };
}

// --- Cartes USB sous Linux (modem USB d'un téléphone Android) ---
// Pilotes noyau d'un partage de connexion USB : rndis_host (Android classique), cdc_ncm, cdc_ether.
const PILOTES_USB = new Set(['rndis_host', 'cdc_ncm', 'cdc_ether']);
// Interfaces jamais retenues : boucle locale, conteneurs, machines virtuelles, Wi-Fi, VPN, ponts.
const EXCLUES = /^(lo$|docker|veth|br-|br\d|virbr|vbox|vmnet|tun\d|tap\d|wl|wg\d|tailscale|zt|dummy|bond|ifb|sit\d|ip6tnl|gre|erspan)/i;

// noms : noms des interfaces ; piloteDe(nom) : nom du pilote noyau (basename de /sys/class/net/<nom>/device/driver) ou null.
//  - usb* et rndis* : retenues ;
//  - enx* (nom construit sur l'adresse MAC des cartes USB) : retenues si le pilote est inconnu ou un pilote de partage USB
//    (une clé USB-Ethernet de type r8152 ou asix donne aussi un enx* : elle est refusée, c'est un vrai réseau) ;
//  - toute autre interface : retenue seulement si son pilote est un pilote de partage USB (interface renommée).
function interfacesUsbLinux(noms, piloteDe = () => null) {
  const retenues = [];
  for (const nom of noms) {
    if (EXCLUES.test(nom)) continue;
    const pilote = piloteDe(nom) || null;
    const usb = pilote !== null && PILOTES_USB.has(pilote);
    if (/^(usb|rndis)/i.test(nom)) retenues.push(nom);
    else if (/^enx/i.test(nom)) { if (pilote === null || usb) retenues.push(nom); }
    else if (usb) retenues.push(nom);
  }
  return retenues;
}

// --- Écran sous Linux : retrouver la session graphique quand Screeno tourne en service systemd (sans DISPLAY) ---
// env : variables d'environnement ; sockets : { x11: ['X0', ...] (contenu de /tmp/.X11-unix), wayland: ['wayland-0', ...] (dans XDG_RUNTIME_DIR) } ;
// existe(chemin) : le fichier existe ? ; maison : dossier personnel ; uid : numéro d'utilisateur.
function environnementEcran(env, sockets = {}, existe = () => false, maison = '', uid = 0) {
  const sortie = { ...env };
  const wl = (sockets.wayland || []).filter((s) => /^wayland-\d+$/.test(s)).sort()[0];
  if (!sortie.WAYLAND_DISPLAY && sortie.XDG_SESSION_TYPE !== 'x11' && wl) sortie.WAYLAND_DISPLAY = wl;
  const x = (sockets.x11 || []).filter((s) => /^X\d+$/.test(s)).sort()[0];
  if (!sortie.DISPLAY && x) sortie.DISPLAY = ':' + x.slice(1);
  if (!sortie.XAUTHORITY) {
    const candidats = [maison && maison + '/.Xauthority', `/run/user/${uid}/gdm/Xauthority`].filter(Boolean);
    const trouve = candidats.find((c) => existe(c));
    if (trouve) sortie.XAUTHORITY = trouve;
  }
  return sortie;
}

const IMAGES_PAR_SECONDE = 7;
// Choisit comment capturer l'écran. env : environnement déjà complété par environnementEcran() sous Linux.
//  - { type: 'powershell' }                    Windows : capture.ps1
//  - { type: 'ffmpeg', commande, args }        Linux X11 : ffmpeg x11grab → mjpeg sur la sortie standard
//  - { type: 'grim', commande, args }          Linux Wayland : grim en boucle (une image JPEG par appel)
//  - { type: 'aucun', erreur }                 message clair pour l'utilisateur
function choisirCapture(plateforme, env) {
  if (plateforme === 'win32') return { type: 'powershell' };
  if (plateforme !== 'linux') return { type: 'aucun', erreur: `Plateforme non prise en charge : ${plateforme} (Windows et Linux seulement).` };
  if (env.WAYLAND_DISPLAY && env.XDG_SESSION_TYPE !== 'x11') {
    return { type: 'grim', commande: 'grim', args: ['-t', 'jpeg', '-q', '60', '-'] };
  }
  if (env.DISPLAY) {
    return { type: 'ffmpeg', commande: 'ffmpeg', args: [
      '-nostdin', '-loglevel', 'error',
      '-f', 'x11grab', '-draw_mouse', '1', '-framerate', String(IMAGES_PAR_SECONDE), '-i', env.DISPLAY,
      '-pix_fmt', 'yuvj420p', '-f', 'image2pipe', '-vcodec', 'mjpeg', '-q:v', '6', '-',
    ] };
  }
  return { type: 'aucun', erreur: 'Aucun écran graphique trouvé (ni DISPLAY ni WAYLAND_DISPLAY) : Screeno doit tourner dans la session graphique de l\'utilisateur.' };
}

module.exports = { decouperJpeg, interfacesUsbLinux, environnementEcran, choisirCapture, PILOTES_USB, IMAGES_PAR_SECONDE };
