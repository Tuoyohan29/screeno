# Screeno

> **A broken screen should never stop a developer.**

**Voir l'écran d'un PC sur un téléphone Android, en direct, par le câble USB.**

Screeno sert quand l'écran d'un PC est cassé, éteint ou absent : on branche le téléphone en **modem USB**, l'appli Android trouve le PC toute seule et affiche son écran, avec zoom et déplacement. Rien ne passe par Internet ni par le Wi-Fi.

Screeno ne fait **que** retransmettre l'écran (lecture seule : pas de clavier ni de souris à distance).

```
 PC Windows ou Linux                          Téléphone Android
┌──────────────────────┐   câble USB        ┌─────────────────────────┐
│ pc/server.js (Node)  │◄──modem USB───────►│ appli Screeno (Kotlin)  │
│ capture l'écran      │  HTTP, port 4910   │ trouve le PC, affiche   │
│ diffuse en MJPEG     │                    │ le flux, zoom           │
└──────────────────────┘                    └─────────────────────────┘
```

## Contenu

| Dossier | Rôle |
|---|---|
| `pc/` | Serveur PC : Node.js sans dépendance. Windows : `capture.ps1` (PowerShell). Linux : `ffmpeg` (X11) ou `grim` (Wayland). Tests : `cd pc && node --test`. |
| `installer.sh`, `desinstaller.sh` | Installation / désinstallation sous Linux (Kali, Xfce). |
| `android/` | Appli Android (Kotlin, une activité, aucune bibliothèque externe, minSdk 26, paquet `ci.socaf.screeno`). |

## Installer

### 0. Le plus simple : Installer sur le PC

Pour le public : **un seul fichier**, `Screeno.exe` (onglet **Releases** du dépôt GitHub, empreinte dans `Screeno.exe.sha256`). Il ne demande ni Node.js, ni Telegram, ni compte.

1. Télécharger `Screeno.exe` et double-cliquer dessus (aucune fenêtre ne s'ouvre ; un seul message confirme l'installation).
2. Ce premier lancement **installe** Screeno : copie dans `%LOCALAPPDATA%Screeno`, raccourci dans le dossier **Démarrage** de Windows (Screeno démarre avec le PC), raccourci **Screeno** sur le **Bureau** avec la touche **Ctrl+Alt+S** (ouvre la fenêtre d'appairage de 2 minutes), puis Screeno se lance. Le fichier téléchargé peut ensuite être supprimé.
3. Brancher le téléphone en modem USB et ouvrir l'appli (appairage automatique, voir plus bas).

Options en ligne de commande : `Screeno.exe --desinstaller` (arrête Screeno, enlève raccourcis et dossier, clé comprise) · `--installer-dans <dossier>` (essai : tout, raccourcis compris, reste dans ce dossier) · `--pas-de-demarrage` (ni raccourci Démarrage, ni lancement, ni message) · `--serveur` (lance le serveur directement).
Fabriquer l'exe : `cd pc/construction && npm install && node construire-exe.js` (Node ≥ 20 ; exe SEA de ~90 Mo, `capture.ps1` embarqué). Il n'est pas signé : Windows SmartScreen peut demander « Exécuter quand même ».

### 0 bis. Installer sur Linux / Kali

```
git clone https://github.com/Tuoyohan29/screeno
cd screeno
./installer.sh
```

Le script installe `nodejs` et `ffmpeg` avec apt s'ils manquent (sudo seulement pour apt), copie Screeno dans `~/.local/share/screeno`, crée le service systemd utilisateur `screeno.service` (démarre à l'ouverture de session) et le raccourci Xfce **Ctrl+Alt+S** (fenêtre d'appairage de 2 minutes), lance Screeno puis affiche « Screeno est installé ». `./desinstaller.sh` enlève tout, clé comprise. Prévu pour Xfce/X11 (capture `ffmpeg x11grab`) ; en session Wayland, `grim` est utilisé (compositeurs wlroots seulement). Voir aussi les limites ci-dessous.

### 1. Le PC (Windows), à partir des sources
Prérequis : [Node.js](https://nodejs.org) (≥ 18) et Windows PowerShell (présent par défaut).

```
cd pc
node server.js
```

Au premier lancement, une **clé** de 24 caractères est créée dans `pc/cle.txt` ; elle reste la même après un redémarrage. Pour lancer sans fenêtre : double-clic sur `pc/lancer-screeno.vbs` (on peut en mettre un raccourci dans le dossier Démarrage de Windows pour que Screeno démarre avec le PC).

Variables d'environnement (facultatives) :

| Variable | Effet |
|---|---|
| `SCREENO_PORT` | Port d'écoute (défaut `4910`) |
| `SCREENO_NOM` | Nom du PC affiché dans l'appli (défaut : nom de la machine) |
| `SCREENO_TELEGRAM=non` | Désactive l'envoi facultatif du lien sur Telegram (sans effet si le module est absent : il est alors désactivé sans erreur) |
| `SCREENO_TELEGRAM_MODULE` | Option : chemin d'un module qui exporte `envoyer(texte, options)` pour envoyer le lien. **Jamais nécessaire** : l'appli s'appaire seule |
| `SCREENO_DONNEES` | Dossier des fichiers d'état (`cle.txt`, `telephones.json`, journal…), défaut `pc/` |

### 2. Le téléphone (Android 8.0 ou plus)
Installer l'APK (`screeno-<version>.apk`, onglet **Releases**), en autorisant « sources inconnues » si Android le demande. Ou le construire soi-même :

```
cd android
./gradlew assembleDebug          # Windows : gradlew.bat assembleDebug
# APK : android/app/build/outputs/apk/debug/app-debug.apk
```

Prérequis du build : JDK 17 ou plus, SDK Android (plateforme 34, build-tools 34.0.0), chemin dans `android/local.properties` (`sdk.dir=...`, fichier non versionné). Sur une machine à peu de mémoire, `gradle.properties` limite déjà Gradle à 1 Go.

## Utiliser

1. Brancher le téléphone au PC par USB.
2. Sur le téléphone : **Réglages › Connexions › Point d'accès mobile et modem › Modem USB** (activer).
3. Lancer `node server.js` sur le PC (ou laisser le démarrage automatique le faire).
4. **Première fois seulement (appairage, automatique)** : rien à faire sur le téléphone. Au premier PC trouvé, l'appli demande sa clé au PC (`POST /appairer`) et la garde. Le PC accepte le **premier téléphone** qui se présente ; ensuite sa fenêtre d'appairage se ferme.
   - **Ajouter un autre téléphone** (ou ré-appairer après une réinstallation) : sur le PC, appuyer sur **Ctrl+Alt+S** (relance de Screeno), puis ouvrir l'appli sur le téléphone **dans les 2 minutes**. Si la fenêtre est fermée, l'appli affiche « Sur le PC, appuyez sur Ctrl+Alt+S puis réessayez dans les 2 minutes. »
   - Les téléphones appairés sont notés dans `pc/telephones.json` (non versionné) ; tant que cette liste est vide, la fenêtre reste ouverte. Tous ont la même clé : pour en révoquer un, changer la clé (voir Sécurité).
5. Ouvrir Screeno : un écran de chargement, puis (au tout premier lancement seulement) trois étapes illustrées (brancher, activer le Modem USB, voir l'écran). Ensuite **si un seul PC est trouvé, son écran s'ouvre tout de suite**, en plein écran paysage, sans liste ni clic. S'il y en a plusieurs, l'appli propose **« Choisissez votre PC »** avec une carte par PC : toucher celui voulu. Le bouton **?** ouvre l'aide ; « Modem USB pas activé ? » montre le chemin exact dans Android (Samsung et autres) et ouvre les réglages.
   - **Zoom** : pincer à deux doigts. **Déplacer** : glisser. **Double tap** : zoom / retour à l'écran entier.
   - Une barre discrète en haut (quitter, nom du PC et force du lien, zoom − / +, aide) se cache après 3 secondes et revient au toucher. À la première ouverture, une aide montre les trois gestes.
   - L'écran du téléphone reste allumé. Retour ou ✕ : retour à la recherche.
   - Si le câble est débranché puis rebranché, l'appli affiche « On se reconnecte… » sur la dernière image floutée et se reconnecte toute seule (même si l'adresse du PC a changé).
6. Si la détection automatique échoue, saisir `IP:port` dans « Connexion manuelle (secours) », en bas de l'aide (bouton **?**) (l'adresse du PC est dans le journal du serveur : `Cartes USB : …`).

Le **plan de secours** sans appli reste possible : ouvrir le lien `http://<ip>:4910/?k=<clé>` dans le navigateur du téléphone.

## Comment ça marche (protocole PC ↔ appli)

- `GET /presence` — sans clé, uniquement par la carte USB → `{"app":"screeno","version":1,"nom":"<nom du PC>","port":4910,"appairage":true|false}` (`appairage` = fenêtre d'appairage ouverte). L'appli balaye le réseau de la carte du modem USB (`rndis*`, `ncm*`, `usb*`, /24) sur le port 4910, en parallèle, et garde les réponses `screeno`.
- `POST /appairer` — sans clé, uniquement par la carte USB, corps `{"telephone":"<modèle>"}`. Fenêtre ouverte → `200 {"cle":"<24 hexa>","nom":"<PC>"}` et le téléphone est inscrit dans `telephones.json`. Fenêtre fermée → `403 {"erreur":"appairage-ferme","aide":"…"}`. La fenêtre est ouverte tant qu'aucun téléphone n'est appairé, puis 120 s après chaque relance (Ctrl+Alt+S : la 2e instance écrit `pc/appairage-ouvert`) et se referme après un appairage.
- `GET /flux` — en-tête `Authorization: Bearer <clé>` (ou `?k=<clé>`) → `multipart/x-mixed-replace; boundary=img`, chaque partie `image/jpeg` avec `Content-Length` (≈ 7 images/s, curseur entouré en rouge).
- `GET /image.jpg` — la dernière image (même clé).
- Sans clé ou avec une mauvaise clé : `401`.

## Sécurité

- Le serveur **n'accepte que les connexions arrivant par une carte réseau USB** (modem du téléphone) : l'écran ne sort jamais par le Wi-Fi ou le réseau local. Les autres connexions sont coupées sans réponse.
- Le flux demande la **clé** (24 caractères hexadécimaux aléatoires, `pc/cle.txt`, lisible seulement du PC). Ne la partagez pas et ne la publiez pas : elle est exclue de git.
- Le trafic est en HTTP clair, mais il reste sur le câble USB entre le PC et le téléphone.
- L'écran entier est visible, y compris les mots de passe tapés à l'écran : n'utilisez Screeno que sur un téléphone de confiance.
- Pour changer la clé : arrêter le serveur, supprimer `pc/cle.txt`, relancer, puis ré-appairer (Ctrl+Alt+S, appli ouverte).
- L'APK de debug est signé avec la clé de debug Android ; une version diffusée publiquement doit être signée par le mainteneur.

## Limites connues

- Serveur PC : Windows (capture via PowerShell / .NET) et Linux (X11 avec `ffmpeg`, Wayland avec `grim` sur les compositeurs wlroots ; GNOME et KDE sous Wayland ne sont pas pris en charge : ouvrir une session X11). Pas de macOS. Sous Linux, le curseur est dessiné par ffmpeg (pas entouré de rouge).
- Pas de son, pas de contrôle à distance.
- Si le PC a plusieurs écrans, tout le bureau virtuel est diffusé.

## Licence

MIT — voir `LICENSE`.
