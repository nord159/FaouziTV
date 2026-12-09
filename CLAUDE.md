# FaouziTV — guide pour les sessions Claude

Lis ce fichier en entier avant de toucher au code. Il évite de redemander à Faouzi ce qu'il a déjà expliqué.

## Le projet

- Lecteur IPTV **personnel** de Faouzi pour sa **Fire TV Stick 4K** (Fire OS, Android, télécommande uniquement).
- Un seul compte **Xtream Codes**, serveur en `http://` (pas de https). Les identifiants sont saisis dans l'app
  (clavier ou QR code depuis le téléphone) et restent sur l'appareil. **Jamais d'identifiant dans le dépôt** : il est public.
- Stack : Kotlin, Jetpack Compose avec **Material 3 mobile** (`androidx.compose.material3`), Media3 / ExoPlayer
  (+ HLS), décodeur FFmpeg précompilé de Jellyfin (`org.jellyfin.media3:media3-ffmpeg-decoder`) pour DTS, TrueHD…,
  OkHttp, Coil, `org.json` / `android.util.JsonReader`.
- **Pas de `androidx.tv.material3`** sans l'accord explicite de Faouzi.
- minSdk 22, targetSdk 34, compileSdk 35, Java/Kotlin 17. Interface 100 % en français.

## Choix de design (ne pas changer sans demander à Faouzi)

- **TV en direct style TiviMate** : groupes | chaînes | aperçu vidéo **avec le son** + guide, favoris en tête,
  zapping ↑/↓ en plein écran, EPG du fournisseur (`get_short_epg`). En plein écran : ← = chaîne précédente,
  → = liste des chaînes, OK = infos, Menu = favori / qualité.
- **Films et séries style Netflix** : ajouts récents d'abord, rangées *Continuer à regarder*, *Favoris* (Ma liste),
  *Ajouts récents*, puis une rangée par catégorie / genre. Bannière en haut.
- **Démarrage sur la dernière chaîne regardée** (`UserStore.lastLiveChannel`, relue dans `MainActivity`).
  Conséquence : si le lecteur Direct plante, l'app plante **à chaque lancement** et la mise à jour in-app devient
  impossible (il faut réinstaller par Downloader). Toute modif du Direct ou de R8 doit être prudente.
- Onglets : Accueil, Séries, Films, Ma liste, Direct, Recherche, Réglages. **Pas d'onglet Enfants** (retiré à sa demande).
- Titres asiatiques (japonais, coréens, chinois, animes) mis en avant **seulement** s'ils sont dans un Top France.

## Choix de NORDINE (copie nord159/FaouziTV)

- Barre du haut (« grandes icônes ») : Accueil, Séries, Films, **Enfants**, **Mangas**, **Fennecs**, **Docs** (`data/DocThemes.kt`, HomeScope.DOCS), Ma liste, Direct, raccourcis **Netflix / Disney+ / YouTube / Deezer** (OK = lance l'appli, `ui/Apps.kt`), Recherche, Réglages.
- **Enfants** : dessins animés par studio (`assets/studios.txt`, `data/Studios.kt` : titre FR / VO + année), autres dessins animés, séries animées, en famille.
- **Mangas** : catégories manga / anime du fournisseur (+ animation asiatique), séries, films, Studio Ghibli.
  YouTube ne se lit pas dans une autre app sur TV : on lance l'app officielle, Retour ramène dans FaouziTV.
- **Fennecs** (`data/FennecsData.kt` pur + testé, `data/Fennecs.kt` suivi, `ui/FennecsTab.kt`, `assets/fennecs.txt`) :
  joueurs algériens (liste + drapeau « Algeria » de la source), buts / passes en alerte à l'écran, fiche et note
  **estimée** après le match. Source gratuite ESPN (`site.api.espn.com`, sans compte). FotMob exige une signature
  secrète : ne pas la contourner. Anti-spoiler : pas d'alerte et score caché pour le match regardé (titre du guide).
- **Pas de porno** (le reste, même interdit aux -16 / -18, reste) : catégories `Tags.isAdult` et titres `Tags.isAdultTitle` retirés au chargement du catalogue (direct, films, séries, recherche).
- **Pause du direct** (plein écran) : ⏯ = pause, la suite est enregistrée en TS dans `cacheDir/timeshift.ts`
  (`player/Timeshift.kt`, max 2 Go), ⏯ = reprise en différé, ⏩ = retour au direct. Changer de chaîne = retour au direct.

## Architecture (`app/src/main/java/com/faouzi/tv/`)

- `FaouziApp.kt` : `Application`. Crée `UserStore`, `Catalog`, `LivePlayback` (lecteur Direct partagé), le chargeur
  d'images Coil et le journal de plantage (`crash.txt`, nettoyé des identifiants par `util/Privacy`).
- `data/` : tout ce qui touche aux données.
  - `XtreamApi.kt` : appels `player_api.php`, URLs de lecture, parsing JSON du fournisseur (listes en streaming
    avec `JsonReader`, détails avec `org.json`). `parseInput` accepte serveur seul, `host:port` ou lien `get.php`.
  - `Models.kt` : `Category`, `LiveChannel`, `VodItem`, `Episode`, `SeriesInfo`, `MovieInfo`, `EpgEntry`, `Credentials`.
  - `Catalog.kt` (+ `CatalogCache.kt`) : catalogue en mémoire, cache disque (JSON + binaire), index de recherche,
    tri des chaînes FR (numéro TNT puis thème), variantes HD/FHD d'une chaîne.
  - `Home.kt` : construction des rangées Netflix (hors fil principal, mise en cache par onglet).
  - `Tags.kt` : langues / genres / titres nettoyés déduits des noms de catégories du fournisseur.
  - `TopCharts.kt` : Top 10 (fichier `top10.json` publié chaque matin sur la branche `top10`).
  - `UserStore.kt` : préférences, favoris, progression, historique (SharedPreferences + JSON).
  - `Sync.kt` : synchro entre deux Fire TV via un Gist GitHub privé.
- `player/` : `Players.kt` (fabrique ExoPlayer, buffers, FFmpeg), `LivePlayback.kt` (Direct : reconnexion, bascule
  TS ↔ HLS, version de secours de la chaîne, relance si l'image fige), `NightMode.kt`.
- `ui/` : Compose. `Nav.kt` (pile d'écrans maison + `FocusMemory` par écran / onglet), `MainActivity.kt`
  (touches globales, démarrage), `MainScreen.kt` (onglets, accueil Netflix, recherche, réglages), `LiveScreens.kt`,
  `DetailScreens.kt`, `PlayerScreen.kt`, `SetupScreens.kt`, `Components.kt` (cartes, boutons, `Modifier.remembered`).
- `update/Updater.kt` : lit `releases/latest` du dépôt, télécharge l'APK et lance l'installation.
- `util/` : fonctions pures et testables (recherche tolérante, tri des chaînes, garde-fou catalogue, erreurs
  fournisseur, langue, fréquence d'image, anonymisation, formulaire téléphone).
- Tests unitaires : `app/src/test/java/com/faouzi/tv/` (JUnit 4, vrai `org.json` ajouté en `testImplementation`).

## Build, Release et mise à jour

- Pas de SDK Android dans les sessions cloud (dl.google.com bloqué) : **on ne compile que dans GitHub Actions**.
  Pousse sur une branche `claude/...` : la CI compile et lance les tests sans publier, l'APK est en artefact.
- `.github/workflows/build.yml` : `./gradlew testReleaseUnitTest assembleRelease`. Un test rouge bloque l'APK.
- **Chaque push sur `main` = une Release `v1.0.<run_number>`** (le numéro de run sert de `versionCode`) avec
  `FaouziTV.apk`. L'app de Faouzi la détecte et s'installe par-dessus. Le **message du commit** devient les notes
  de version : il doit être clair, en français, compréhensible par Faouzi.
- Lien d'installation (Downloader) : `https://github.com/faouzibabylone/faouzitv/releases/latest/download/FaouziTV.apk`
- Les fichiers `.md` et le Top 10 (`top10.yml`, `.github/scripts/`) ne déclenchent pas de build.

## Signature

- Clé `signing/release.jks` (PKCS12, alias `faouzitv`) **commitée, chiffrée par le secret GitHub `KEYSTORE_PASSWORD`**
  (même mot de passe pour le magasin et la clé). Créée par la CI au premier build signé (v1.0.4).
- Empreinte SHA-256 du certificat : `82:60:0F:2C:B5:8F:02:11:6A:39:B3:41:88:29:3A:EE:B3:51:7B:82:4D:AD:7E:6C:01:3E:58:A4:3B:CA:5B:01`.
  La CI vérifie cette empreinte sur chaque APK signé et bloque la Release si elle diffère.
- **Ne jamais régénérer, remplacer ni supprimer cette clé** : une autre clé = mises à jour impossibles par-dessus
  l'app installée (il faudrait désinstaller et tout reconfigurer). La CI ne génère plus jamais de clé : sans clé ou
  sans secret, pas de Release sur `main` (APK de debug seulement sur les branches).
- Option prévue : la même clé dans un secret `KEYSTORE_B64` (base64 du fichier) ; s'il existe, la CI l'utilise
  à la place du fichier du dépôt. Changer le mot de passe (`keytool -storepasswd` / `-keypasswd`) garde la même clé.
- Les sessions Claude ne peuvent pas écrire les secrets GitHub : c'est Faouzi qui le fait.

## R8 / minification

- Historique : R8 activé en v1.0.43 → le lecteur Direct plantait au lancement → retiré en v1.0.45.
- Si R8 est actif : garder `-dontobfuscate`, le code de l'app, FFmpeg (JNI) et `androidx.media3.**`.
  Vérifier le Direct sur la Fire TV juste après la Release.

## Règles de travail (Faouzi)

1. Une fonction ou une correction **par commit**, message en **français**, clair : il sert de notes de version.
2. Ne jamais pousser du code qui ne compile pas ou qui casse les tests (vérifier la CI sur la branche avant `main`).
3. Ne pas changer ses choix de design sans lui demander.
4. Règle par défaut : **ne pas publier (push / merge sur `main`) sans son « go » explicite**, sauf s'il a dit
   autrement pour la tâche en cours.
5. Après chaque étape, lui dire en 2-3 phrases simples ce qu'il doit tester sur la Fire Stick.
6. Faouzi écrit en français informel : réponses courtes, étapes numérotées, noms des menus en anglais
   entre parenthèses (Fire TV en anglais : *Settings › My Fire TV › Developer Options*…).
7. Navigation à la télécommande uniquement : tout élément doit être atteignable au D-pad, avec un focus visible,
   et le bouton Retour doit ramener sur l'élément d'où on vient.

## Copie du projet (fork) pour quelqu'un d'autre

- Guide complet : `COPIE.md` (à donner à son Claude).
- L'app pointe automatiquement vers le dépôt qui la compile (`GITHUB_REPOSITORY` → `BuildConfig.UPDATE_REPO` :
  mises à jour, Top 10, signalement de plantage). Rien à modifier dans le code.
- Clé : secret `KEYSTORE_PASSWORD` (12 caractères min.), puis Actions › « Créer ma clé de signature » une seule fois
  (refusé sur le dépôt d'origine). Il écrit `signing/release.jks` et `signing/release.sha256`, que `build.yml` vérifie.
- Sur un fork : activer Actions, Issues (signalement de plantage) et lancer « Top 10 » une fois à la main.
