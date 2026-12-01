#!/usr/bin/env bash
# Screeno — désinstallation sous Linux : arrête le service, enlève le service, le raccourci Ctrl+Alt+S,
# le démarrage de secours, l'entrée de menu et le dossier ~/.local/share/screeno (clé et téléphones appairés compris).
# Les paquets nodejs et ffmpeg ne sont pas désinstallés (d'autres programmes peuvent les utiliser).
set -euo pipefail

DATA="${XDG_DATA_HOME:-$HOME/.local/share}"
CONF="${XDG_CONFIG_HOME:-$HOME/.config}"
DEST="$DATA/screeno"
UNITE="$CONF/systemd/user/screeno.service"
AUTOSTART="$CONF/autostart/screeno.desktop"
MENU="$DATA/applications/screeno.desktop"
XFCE_CANAL="xfce4-keyboard-shortcuts"
XFCE_PROP='/commands/custom/<Primary><Alt>s'

dire() { printf '%s\n' "$*"; }
echec() { printf 'Erreur : %s\n' "$*" >&2; exit 1; }

[ "$(id -u)" -ne 0 ] || echec "ne lancez pas ce script en root."

if systemctl --user show-environment >/dev/null 2>&1; then
  systemctl --user disable --now screeno.service >/dev/null 2>&1 || true
fi
# Instance lancée sans systemd (démarrage de secours) : on n'arrête que celle qui vient de notre dossier.
pkill -f "$DEST/server.js" >/dev/null 2>&1 || true

rm -f "$UNITE" "$AUTOSTART" "$MENU"
if systemctl --user show-environment >/dev/null 2>&1; then systemctl --user daemon-reload >/dev/null 2>&1 || true; fi
if command -v xfconf-query >/dev/null 2>&1; then
  xfconf-query -c "$XFCE_CANAL" -p "$XFCE_PROP" -r >/dev/null 2>&1 || true
fi

# Suppression du dossier : seulement s'il porte bien le nom attendu et contient server.js.
case "$DEST" in
  */screeno) ;;
  *) echec "dossier inattendu : $DEST" ;;
esac
if [ -d "$DEST" ]; then
  [ -f "$DEST/server.js" ] || echec "$DEST ne ressemble pas à une installation de Screeno : rien n'est supprimé."
  rm -rf -- "$DEST"
fi

dire "Screeno est désinstallé (service, raccourci Ctrl+Alt+S, démarrage automatique, dossier et clé supprimés)."
