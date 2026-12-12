# Rapport de livraison — Sedad Exporter 0.3.0

## Périmètre

Mise à jour effective de `SedadExporter-0.2-source.zip`. La capture IMG_0430.png indique que l'historique affiche des cartes dépliables (pas de changement de page) et confirme les libellés du transfert. Elle ne révèle pas les identifiants d'accessibilité ni les classes, les limites du conteneur ou les actions réellement exposées.

## Modifications

- `HistoryNavigation.kt` : représentation immuable de l'arbre accessible, isolation des cartes, validation des libellés observés, qualification manuelle, automate ouverture/enregistrement/fermeture/défilement avec vérification de transition et recouvrement.
- `SedadAccessibilityService.kt` : observation de l'arbre, filtrage, qualification et intégration de l'automate ; unique appel à `performAction` après relecture de la fenêtre. Traitement manuel des cartes isolées ; OCR limité aux écrans de détail autonomes reconnus.
- `TransactionParser.kt` : Numéro, Origine, Numéro origine, signe et espaces de montants. Libellés anciens maintenus.
- `CaptureSession.kt`, `MainActivity.kt` : modes manuel, qualification et automatique, consentement explicite, état de qualification et reprise.
- Configuration d'accessibilité : `flagReportViewIds`, sans permission de gestes. Version 0.3.0 (code 3). Base SQLite version 1 et format CSV inchangés.
- `NavigationChecks.kt` : scénarios synthétiques et protections. Tests du noyau 0.2 conservés. Workflow de compilation Android conservé.

## Tests réellement exécutés

`tools/test-core.sh` : 32 groupes de tests PASS (16 existants, 16 nouveaux), compilation Kotlin JVM réussie. Les nouveaux tests couvrent le parsing du format observé avec données fictives, la devise séparée, l'isolation, les écrans sensibles, les cartes inconnues, la qualification manuelle, les identifiants manquants ou changés, la séquence d'actions, l'écriture non confirmée, la mauvaise carte, le filtre modifié, les en-têtes identiques, le délai dépassé, le recouvrement absent et 100 transactions fictives parcourues sans doublon dans un simulateur de pages. Les journaux figurent dans `preuves/`.

`tools/check-static.py` : PASS (XML bien formés, restriction package, absence de gestes et d'action globale, point unique d'action contrôlé, OCR de fenêtre conditionnel). Ce contrôle ne constitue pas une preuve de comportement Android ni une analyse exhaustive de sécurité.

## Non exécuté / blocages

- SDK Android, Gradle et appareil TECNO indisponibles : aucune compilation Android, aucun lint Android, aucun test instrumenté ni APK généré. Le code d'intégration Android reste à compiler.
- Aucun arbre d'accessibilité réel de Sedad reçu. Les identifiants du simulateur sont fictifs, ne figurent pas dans le code de production et ne prouvent pas que Sedad expose des identifiants exploitables. Le mode automatique est conçu pour être activé seulement après la démonstration locale décrite dans le README.
- Le scanner actuel exige le format exact de l'historique observé (libellés français, type Transfert, filtre visible, liste d'enfants directs isolables, en-tête actionnable distinct, en-têtes uniques). Il peut refuser une autre disposition, un autre type d'opération ou une carte partiellement visible. Si les identifiants sont absents, aucun clic automatique. Un défilement sans recouvrement est refusé, même s'il serait valide en pratique. Cette restriction privilégie l'absence de perte silencieuse et d'action bancaire non vérifiée.
- Les transactions dont les en-têtes sont identiques ne sont pas fusionnées ; le parcours automatique s'arrête, traitement manuel nécessaire. Les 14 champs doivent être renseignés avant fermeture automatique. La fin de l'historique n'est pas garantie. Reprise par redémarrage du parcours et déduplication, pas de checkpoint persistant de position.
- OCR arabe non pris en charge par ML Kit latin. OCR historique dépliable non activé : capture globale de la liste trop ambiguë. Parseur arabe des détails autonomes maintenu.

## Qualification sur téléphone avant exploitation

1. Compiler par CI ou SDK local, vérifier le manifeste fusionné et les permissions, installer sur appareil de test.
2. Vérifier la version Sedad 3.0.4, les identifiants/classes de la liste et de l'en-tête et la présence des actions d'accessibilité attendues ; qualifier par démonstration manuelle. Si cette étape échoue, conserver le mode manuel et adapter le scanner sur la base d'un arbre réel expurgé des données privées.
3. Sur une petite période d'historique, vérifier que chaque clic déplie/replie uniquement la carte correspondante et qu'aucun autre bouton n'est utilisé. Vérifier le comportement en cas de filtre modifié, sortie de Sedad, écran verrouillé, champ absent, deux en-têtes identiques et défilement sans recouvrement.
4. Comparer les références, montants signés, dates, commissions et statuts avec l'historique réel ; contrôler l'exhaustivité et les doublons manuellement. Tester la reprise sans perte et l'export SAF/Excel. Vérifier l'absence de capture sensible, de réseau et de contournement des protections sur l'APK.

**Verdict : noyau JVM qualifié sur fixtures, intégration Android non qualifiée. Livraison de sources 0.3.0, pas d'APK et pas d'autorisation de production.**


## Correctif compilation CI2 — 12 décembre 2026

- Reproduction RED : l'ancien `accessibility_description` échoue au nouveau contrôle statique pour apostrophe non échappée. GREEN : `l\'utilisateur` passe. Ce contrôle ne remplace pas le compilateur Android.
- Préservation du correctif SDK précédent : `packages: platform-tools`. Installation explicite des Build Tools 34.0.0 (défaut AGP 8.7) et 35.0.0 (inspection).
- Deux appels de setters Android explicites et séparation de la méthode OCR API 34 avec annotation RequiresApi ; aucun changement fonctionnel voulu.
- Workflow : précontrôle source, Gradle --continue --stacktrace, diagnostics en cas d'échec, vérification de signature de l'APK avant publication. Aucun test/lint neutralisé.
- Tests exécutés : contrôle RED/GREEN, YAML parsé, 32 groupes JVM PASS (100 transactions fictives).
- Compilation Android non exécutée : Gradle, SDK et AAPT2 absents ; téléchargements impossibles (DNS). Le prochain build GitHub Actions reste nécessaire. Les sources, données, package, navigation et schéma CSV sont conservés.
