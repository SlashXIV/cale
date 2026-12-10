# Cale

Gestionnaire de fichiers Android natif en Kotlin et Jetpack Compose (`compose.foundation`, sans Material 3), conçu pour être **100 % hors ligne**, rapide sur écran 144 Hz et lisible en toutes conditions.

- **Zéro service Google**, **zéro pisteurs**, **aucune permission `INTERNET`**.
- Cible Android 8 à 17 (API 26 → 37), calibré pour le Xiaomi 15T Pro (HyperOS 4, 144 Hz, sans root).
- Direction artistique *La cale et le manifeste de cargaison* : thème sombre par défaut **Cale nuit** (accent lichen `#A6DC50`, acier `#5AC2EE`) et thème clair **Pierre de quai**, tous deux vérifiés en contraste WCAG 2.2 et daltonisme (Machado 2009, ΔE ≥ 8).

## Fonctionnalités

### Navigation et affichage
- **Accueil stockage** : jauge segmentée par catégorie, volumes montés, racines USB/SAF, raccourci Corbeille, outils rapides et dossiers favoris.
- **Explorateur local NIO2** : vue liste ou grille, tri naturel français mémorisé par dossier, troncature milieu préservant les extensions composées (`.tar.gz`, `.dng`), filtre instantané et recherche récursive (`NOFOLLOW_LINKS`).
- **Multi-onglets persistés** entre les sessions (DataStore).
- **Sélection multiple et sélection glissée** (`En main`) avec compteur et poids total en chiffres tabulaires.
- **Miniatures asynchrones** (cache mémoire + cache disque vrai LRU avec écriture atomique et PNG si transparence) : images, RAW, vidéos, PDF, icônes APK et icônes d’applications propriétaires dans `Android/data` & `obb`.

### Opérations, archives et sécurité
- **Moteur d’opérations atomiques** : déplacement O(1) même volume, copie tamponnée 256 Ko via fichier temporaire `.cale_part`, contrôle d’espace libre `StatFs`, préservation des horodatages, résolution interactive de conflits (dossiers et fichiers séparés), service de premier plan (`dataSync` + `onTimeout()`), réindexation `MediaStore`.
- **Corbeille réversible par volume** (`.CaleTrash` + `.nomedia` + métadonnées `.meta/*.json`, purge automatique à 30 jours, bandeau non modal *Annuler* et écran Corbeille dédié).
- **Archives complètes en dossiers** (pur JVM FOSS via `commons-compress`, `xz`, `junrar`) : navigation et extraction sélective ou complète pour ZIP, TAR, TAR.GZ/BZ2/XZ, GZ/BZ2/XZ, 7z et RAR4, avec garde anti-*Zip Slip* et résolution de conflits.
- **USB OTG et SAF** (`DocumentsContract` direct) : montage persistant de dossiers/clés USB, transfert récursif de dossiers SAF ↔ local avec nettoyage en cas d’annulation.

### Outils avancés
- **Pesée de cale** : analyseur d’espace disque en agrégation streaming (faible empreinte mémoire), barres proportionnelles et navigation drill-down.
- **Double panneau et comparaison (Diff)** : deux panneaux indépendants, synchronisation inter-panneaux et vue *Différences* avec résolution de conflits.
- **Détecteur de doublons exacts** : pipeline 3 passes (taille → pré-empreinte 64 Ko → SHA-256 complet) et sélection sécurisée (*Garder récents / anciens*) conservant toujours au moins un exemplaire.
- **Renommage par lots** : rechercher/remplacer (+ Regex), préfixe/suffixe, numérotation, casse, aperçu temps réel, détection de collisions et exécution en deux passes avec rollback.
- **Empreintes et inspecteur APK** : MD5, SHA-1, SHA-256, SHA-512, CRC32 avec comparaison collée ; lecture de paquet APK (version, SDK min/cible, signature SHA-256, permissions déclarées).
- **Visionneuse intégrée** : texte, code, Markdown et JSON (formatage à la demande, numéros de ligne tabulaires, recherche interne, retour à la ligne).
- **Passerelle Shizuku** (`:core:shizuku`) : accès sans root à `Android/data` et `Android/obb` via `IUserService` AIDL (compatible Shizuku et Shizuku Fork).
- **Verrouillage biométrique des fichiers cachés** (`androidx.biometric`) avec reverrouillage automatique en arrière-plan et au démarrage à froid.
- **`DocumentsProvider` sortant** : expose le stockage interne de Cale aux autres applications Android via le sélecteur système (sans exposer les fichiers cachés ni permettre la suppression de la racine).

## Architecture

```
cale/
├── app/               # Point d’entrée, Navigation, FileOperationService, CaleDocumentsProvider, Baseline Profile
├── core/
│   ├── domain/        # Modèles et logique pure JVM (tri naturel, conflits, Zip Slip, renommage, diff, doublons)
│   ├── data/          # DataStore Preferences (thème, onglets, favoris, racines SAF, tri par dossier)
│   ├── fs/            # NIO2, moteur d’opérations, corbeille, archives, SAF, miniatures, inspection
│   ├── shizuku/       # Service utilisateur AIDL et passerelle Shizuku (Android/data & obb)
│   └── ui/            # Système de design sans Material 3 (palettes, typographie, icônes, composants, tests contraste)
└── feature/
    ├── home/          # Accueil stockage, volumes, SAF, raccourcis outils et favoris
    ├── browser/       # Explorateur, Corbeille, Pesée de cale, Visionneuse, Double panneau, Doublons
    └── settings/      # Apparence, ambiance, fichiers cachés + biométrie, état Shizuku
```

## Compilation et vérification locale

Prérequis : JDK 21 (ex. JBR d’Android Studio) et Android SDK (API 37).

```bash
# Tests unitaires JVM & Compose, contrôle des textes en dur, lint et APK debug + release
./gradlew testDebugUnitTest :core:domain:test checkHardcodedUiText lintDebug assembleDebug assembleRelease
```

L’APK release minifié avec R8 et Baseline Profile est généré dans `app/build/outputs/apk/release/`.

## Licence

Projet personnel hors ligne, basé exclusivement sur des bibliothèques open source (Apache-2.0 / MIT / BSD).
