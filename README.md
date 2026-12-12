# Sedad Exporter 0.3.0 — candidat à la qualification Android

Package `mr.sedad.exporter`. Cible de qualification : Sedad `mr.digi.sedad` 3.0.4, TECNO Spark 20 Pro 5G, Android 14. Mise à jour du projet 0.2 : même base SQLite (version 1), mêmes 16 colonnes CSV, même package. Aucun effacement automatique.

## Compilation et installation

Installer JDK 17, Gradle 8.9, SDK Android 35 et Build Tools 35.0.0 sur Mac/PC, ou ouvrir le projet dans Android Studio (AGP 8.7.3, Kotlin 2.0.21). Les téléchargements de dépendances sont nécessaires à la compilation, pas à l'extraction locale. Le projet ne contient pas de Gradle Wrapper.

```sh
gradle --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

APK attendu : `app/build/outputs/apk/debug/app-debug.apk`. Le workflow `.github/workflows/android.yml` réalise cette compilation, contrôle les permissions et publie l'APK dans les artefacts GitHub Actions si exécuté avec succès. Aucune donnée bancaire ne doit être déposée sur GitHub. Aucun APK n'est fourni : SDK/Gradle indisponibles dans l'environnement de cette livraison. Ne pas désinstaller la version précédente si elle contient des données ; la mise à jour requiert une signature compatible.

Tests JVM indépendants d'Android : `./tools/test-core.sh` (Kotlin CLI + JDK). Contrôles source : `python3 tools/check-static.py`. Les tests instrumentés SQLite existants sont à lancer uniquement sur un émulateur dédié sans données réelles (`gradle :app:connectedDebugAndroidTest`), car ils effacent la base de test.

## Activation et qualification locale

1. Installer l'APK compilé et validé. Dans Exporter, appuyer sur « Activer le service » et autoriser manuellement son service dans les paramètres Android officiels. Ne contourner aucune protection.
2. Ouvrir Sedad et se connecter manuellement. Aller dans Historique, choisir les dates, fermer toutes les cartes. Choisir pour la qualification une période assez longue pour que le défilement soit possible. Ne pas modifier le filtre pendant une session.
3. Revenir dans Exporter, appuyer sur « Qualifier la navigation (sans clic automatique) », confirmer. Sedad est rouvert. Laisser l'historique fermé visible au moins deux secondes. Ouvrir manuellement une carte Transfert avec tous les détails accessibles, attendre deux secondes, la refermer, attendre, puis défiler légèrement vers le bas en laissant au moins une carte commune aux deux vues. Attendre. Revenir dans Exporter et vérifier l'état de qualification.
4. La qualification n'effectue aucun clic et ne sauvegarde aucune transaction. Elle exige des identifiants de ressources Android du package Sedad, des classes cohérentes, une cible cliquable isolée correspondant exactement à l'en-tête, un conteneur de liste défilable, et les transitions manuelles attendues. Ces identifiants ne sont pas visibles dans la capture fournie : ils ne sont ni supposés ni codés en dur. Le profil acquis reste en mémoire, est perdu à la déconnexion du service ou à la fermeture du processus. Si Sedad expose une interface incompatible (identifiants absents, contenu fusionné, autre type de transaction, écran partiellement accessible), le mode automatique reste bloqué. La qualification locale n'est pas une validation indépendante de l'APK.
5. Après qualification, revenir manuellement au début de la période à exporter dans Sedad et fermer toutes les cartes. Revenir dans Exporter et appuyer sur « Démarrer l'extraction automatique », puis confirmer. Le mode ouvre une carte, attend ses 14 champs complets, enregistre dans SQLite, attend la confirmation de l'écriture, referme la carte et passe à la suivante. Après les cartes visibles, il demande un défilement vers l'avant et exige un recouvrement vérifiable entre les pages. Aucune action sur les dates, les onglets, la copie de référence ou les boutons bancaires.
6. Pour arrêter, quitter Sedad ou revenir dans Exporter. Les données enregistrées sont conservées. Pour reprendre, fermer les cartes et redémarrer le mode automatique ; reprendre depuis le début de la période permet la déduplication par référence. Il n'existe pas de signet persistant de position ni de reprise exactement à la dernière carte après redémarrage.
7. Si la structure n'est pas reconnue, si deux en-têtes sont identiques, si un champ est absent, si la vue change, si une transition ne se confirme pas sous cinq secondes ou si le recouvrement est insuffisant, l'automatisation s'arrête. Le refus d'un défilement ou l'absence d'action vers l'avant est un indice de fin, pas une preuve d'exhaustivité. Vérifier manuellement la dernière page et le nombre de transactions.
8. « Démarrer l'extraction manuelle » reste disponible. Ouvrir chaque carte : le service tente d'isoler chaque carte dans une liste reconnue, sans mélanger les données des autres cartes. Le mode de détail autonome 0.2 reste présent. Si la structure d'accessibilité ne permet pas cette isolation, rien n'est enregistré. OCR manuel 0.2 conservé uniquement sur un écran de détail autonome reconnu ; la capture de l'historique entier est refusée pour éviter les mélanges. ML Kit latin local ne reconnaît pas l'écriture arabe. Les textes arabes accessibles dans les détails autonomes restent pris en charge par le parseur.
9. « Consulter les transactions » : vérifier et corriger les données ; « Exporter CSV » : choisir un dossier local via SAF ; « Partager CSV » : partage manuel uniquement. « Effacer les données » supprime la base, les exports temporaires et les anciennes captures 0.1. Les CSV déjà exportés ailleurs ne sont pas effacés.

## Règles de données

- Format réel observé sur la capture : Transfert, date/heure, montant signé MRU, Numéro, Origine, Numéro origine, Bénéficiaire, Numéro bénéficiaire, Commission, TOF, TTE, Statut. La référence réelle et les noms/téléphones de la capture ne figurent pas dans les fixtures de test.
- Le parseur conserve la date originale et normalise les dates ISO. Les montants explicitement signés conservent leur signe. Les valeurs inconnues restent vides ; jamais inventées. Le texte brut reste isolé par carte.
- Le rapprochement en base utilise la référence unique et l'absence de conflit. Les conflits sont conservés pour vérification. Les en-têtes (type, date, heure, montant) ne servent qu'au parcours, jamais à fusionner des transactions. En cas d'en-têtes identiques, arrêter le mode automatique et traiter manuellement.
- CSV UTF-8 BOM, séparateur `;`, 16 colonnes, guillemets échappés et neutralisation des formules Excel. Pour conserver références et numéros, importer comme texte dans Excel. Stockage privé, sauvegarde Android désactivée ; pas de réseau applicatif. Les exports partagés/SAF sortent de l'espace privé à la demande de l'utilisateur.

## Limites de sécurité et de validation

Un seul point d'appel `performAction` autorise les clics sur l'en-tête qualifié ou le défilement du conteneur qualifié. Pas de coordonnées, pas de geste simulé, pas de retour Android automatique, pas de capture plein écran. Avant l'action : contrôle de version, du package, de la fenêtre active, des identifiants, du contexte, des cartes et du filtre. Une transition Android peut cependant survenir entre deux vérifications ; les tests sur appareil restent indispensables. Le sondage de premier plan est nominalement de 200 ms, pas une garantie temps réel. Le manifeste fusionné et la permission INTERNET doivent être vérifiés sur l'APK réel. OCR de fenêtre seulement pour le détail autonome reconnu, jamais pour une fenêtre protégée ; pas de contournement. Voir RAPPORT.md.
