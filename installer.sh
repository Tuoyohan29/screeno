#!/usr/bin/env bash
# Screeno — installation sur Linux (Kali, Xfce/X11).
#   git clone https://github.com/Tuoyohan29/screeno && cd screeno && ./installer.sh
# Ce que fait ce script (tout reste dans votre dossier personnel ; sudo n'est utilisé que pour apt) :
#   1. vérifie nodejs (≥ 18) et ffmpeg, et les installe avec apt s'ils manquent (grim aussi si la session est Wayland) ;
#   2. copie le serveur dans ~/.local/share/screeno (la clé et les téléphones appairés sont conservés d'une installation à l'autre) ;
#   3. crée le service systemd utilisateur screeno.service (+ ~/.config/autostart/screeno.desktop en secours) ;
#   4. crée le raccourci Xfce Ctrl+Alt+S (fenêtre d'appairage de 2 minutes) ;
#   5. lance Screeno.
set -euo pipefail

SRC="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DATA="${XDG_DATA_HOME:-$HOME/.local/share}"
CONF="${XDG_CONFIG_HOME:-$HOME/.config}"
DEST="$DATA/screeno"
UNITE_DOSSIER="$CONF/systemd/user"
UNITE="$UNITE_DOSSIER/screeno.service"
AUTOSTART="$CONF/autostart/screeno.desktop"
MENU="$DATA/applications/screeno.desktop"
XFCE_CANAL="xfce4-keyboard-shortcuts"
XFCE_PROP='/commands/custom/<Primary><Alt>s'

dire() { printf '%s\n' "$*"; }
echec() { printf 'Erreur : %s\n' "$*" >&2; exit 1; }

[ "$(uname -s)" = "Linux" ] || echec "ce script est pour Linux (sous Windows, utilisez Screeno.exe)."
[ "$(id -u)" -ne 0 ] || echec "ne lancez pas ce script en root : Screeno s'installe dans votre dossier personnel (sudo est demandé seulement pour apt)."
[ -f "$SRC/pc/server.js" ] && [ -f "$SRC/pc/plateforme.js" ] || echec "pc/server.js introuvable : lancez ./installer.sh depuis le dossier cloné de Screeno."

# --- 1. Dépendances ---
node_ok() { command -v node >/dev/null 2>&1 && node -e 'process.exit(parseInt(process.versions.node, 10) >= 18 ? 0 : 1)'; }
manque=()
node_ok || manque+=(nodejs)
command -v ffmpeg >/dev/null 2>&1 || manque+=(ffmpeg)
if [ "${XDG_SESSION_TYPE:-}" = "wayland" ] && ! command -v grim >/dev/null 2>&1; then manque+=(grim); fi
if [ "${#manque[@]}" -gt 0 ]; then
  command -v apt-get >/dev/null 2>&1 || echec "il manque : ${manque[*]}. Installez-les avec le gestionnaire de paquets de votre distribution, puis relancez."
  dire "Paquets manquants : ${manque[*]} — installation avec apt (mot de passe sudo demandé)."
  sudo apt-get install -y "${manque[@]}" || { dire "Échec : mise à jour de la liste des paquets puis nouvel essai."; sudo apt-get update && sudo apt-get install -y "${manque[@]}"; }
  node_ok || echec "Node.js 18 ou plus est nécessaire (version trouvée : $(node -v 2>/dev/null || echo aucune))."
fi
NODE="$(command -v node)"
dire "Node.js $(node -v) et ffmpeg sont présents."

systemd_utilisateur() { systemctl --user show-environment >/dev/null 2>&1; }
if systemd_utilisateur; then SYSTEMD=1; else SYSTEMD=0; fi

# --- 2. Fichiers ---
if [ "$SYSTEMD" = 1 ]; then systemctl --user stop screeno.service >/dev/null 2>&1 || true; fi
mkdir -p "$DEST"
chmod 700 "$DEST"
install -m 644 "$SRC/pc/server.js" "$SRC/pc/plateforme.js" "$DEST/"

# Démarrage (service, autostart) : ne fait rien si Screeno tourne déjà, sinon le lance par systemd, sinon directement.
cat > "$DEST/demarrer.sh" <<EOF
#!/bin/sh
# Lancé par ~/.config/autostart/screeno.desktop : démarre Screeno s'il ne tourne pas déjà.
systemctl --user is-active --quiet screeno.service 2>/dev/null && exit 0
systemctl --user start screeno.service 2>/dev/null && exit 0
cd "$DEST" && exec "$NODE" "$DEST/server.js"
EOF
# Raccourci Ctrl+Alt+S : (re)lancer Screeno = ouvrir la fenêtre d'appairage de 2 minutes (la 2e instance écrit « appairage-ouvert »).
cat > "$DEST/appairer.sh" <<EOF
#!/bin/sh
# Ctrl+Alt+S : ouvre la fenêtre d'appairage de 2 minutes.
systemctl --user start screeno.service 2>/dev/null
sleep 2
cd "$DEST" && exec "$NODE" "$DEST/server.js"
EOF
chmod 755 "$DEST/demarrer.sh" "$DEST/appairer.sh"

# --- 3. Service systemd utilisateur + démarrage de secours + entrée de menu ---
mkdir -p "$UNITE_DOSSIER" "$(dirname "$AUTOSTART")" "$(dirname "$MENU")"
cat > "$UNITE" <<EOF
[Unit]
Description=Screeno : l'écran du PC sur le téléphone, par câble USB

[Service]
Type=simple
ExecStart="$NODE" "$DEST/server.js"
WorkingDirectory=$DEST
Restart=on-failure
RestartSec=3

[Install]
WantedBy=default.target
EOF
cat > "$AUTOSTART" <<EOF
[Desktop Entry]
Type=Application
Name=Screeno
Comment=Démarrage de Screeno (secours si le service systemd n'a pas démarré)
Exec="$DEST/demarrer.sh"
Terminal=false
NoDisplay=true
X-GNOME-Autostart-enabled=true
EOF
cat > "$MENU" <<EOF
[Desktop Entry]
Type=Application
Name=Screeno (appairer un téléphone)
Comment=Ouvre la fenêtre d'appairage de 2 minutes (comme Ctrl+Alt+S)
Exec="$DEST/appairer.sh"
Icon=video-display
Terminal=false
Categories=Utility;
EOF

# --- 4. Raccourci Ctrl+Alt+S (Xfce) ---
RACCOURCI="non"
if command -v xfconf-query >/dev/null 2>&1; then
  xfconf-query -c "$XFCE_CANAL" -p "$XFCE_PROP" -r >/dev/null 2>&1 || true
  if xfconf-query -c "$XFCE_CANAL" -n -t string -p "$XFCE_PROP" -s "\"$DEST/appairer.sh\"" >/dev/null 2>&1; then
    xfconf-query -c "$XFCE_CANAL" -n -t bool -p /commands/custom/override -s true >/dev/null 2>&1 || true
    RACCOURCI="oui"
  fi
fi

# --- 5. Lancement ---
LANCE="non"
if [ "$SYSTEMD" = 1 ]; then
  systemctl --user import-environment DISPLAY XAUTHORITY WAYLAND_DISPLAY XDG_SESSION_TYPE >/dev/null 2>&1 || true
  systemctl --user daemon-reload
  systemctl --user enable screeno.service >/dev/null 2>&1 || true
  systemctl --user restart screeno.service || true
  sleep 2
  if systemctl --user is-active --quiet screeno.service; then LANCE="oui"; fi
else
  dire "systemd utilisateur indisponible dans cette session : lancement direct (le démarrage automatique passera par ~/.config/autostart)."
  setsid nohup "$DEST/demarrer.sh" >/dev/null 2>&1 < /dev/null &
  sleep 2
  LANCE="oui"
fi

if [ "$LANCE" != "oui" ]; then
  dire "Screeno est copié mais ne s'est pas lancé. Voir : journalctl --user -u screeno.service -n 30"
  exit 1
fi
dire ""
dire "Screeno est installé."
dire "  Dossier : $DEST"
dire "  Service : systemctl --user status screeno.service"
if [ "$RACCOURCI" = "oui" ]; then
  dire "  Raccourci : Ctrl+Alt+S (fenêtre d'appairage de 2 minutes)"
else
  dire "  Raccourci Ctrl+Alt+S non créé (Xfce non détecté) : lancez « $DEST/appairer.sh » depuis le menu Screeno ou associez-le à une touche."
fi
dire "Pour appairer un téléphone : branchez-le en câble USB, activez le « Modem USB » (partage de connexion USB), appuyez sur Ctrl+Alt+S puis ouvrez l'appli Screeno."
dire "Désinstaller : ./desinstaller.sh"
