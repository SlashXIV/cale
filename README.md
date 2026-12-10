# Cale

Gestionnaire de fichiers Android natif (Kotlin / Jetpack Compose sur `foundation`, sans Material 3), hors ligne par construction et sans service Google.

- **Stockage local rapide** : parcours via Java NIO2 (`NOFOLLOW_LINKS`), tri naturel français, mémorisation du tri et de la vue par dossier, troncature au milieu préservant l’extension.
- **Tableau de bord clair** : jauge de stockage segmentée, détection des volumes montés, favoris épinglés.
- **Accessibilité & contraste vérifiés** : palettes *Cale nuit* (défaut) et *Pierre de quai* testées automatiquement en WCAG 2.2 (AAA / AA) et daltonisme (Machado 2009 OKLab).
- **Vie privée** : aucune permission `INTERNET`, aucun traceur, aucun compte.

## Compilation

```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew testDebugUnitTest :core:domain:test checkHardcodedUiText lintDebug assembleDebug
```
