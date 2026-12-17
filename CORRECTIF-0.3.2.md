# Sedad Exporter 0.3.2 — Correctif du stockage (candidat à qualifier)

## Diagnostic
La base utilisée est l'archive 0.3-ci2 suivie des correctifs 0.3.1-distribution et 0.3.1-kvm-fix, appliqués sans conflit. La version précédente appelait `execSQL("PRAGMA secure_delete=ON")` à l'ouverture. Ce PRAGMA renvoie une valeur, alors que le contrat de execSQL exclut les ordres SQL qui renvoient des données. Une exception à ce niveau pouvait empêcher toute consultation. Les exceptions étaient masquées par « Action impossible. Vérifiez les autorisations et l’espace disponible. ». La cause exacte sur le TECNO reste à confirmer, car le message précédent ne permettait pas de l'identifier.

Documentation Android : https://developer.android.com/reference/android/database/sqlite/SQLiteDatabase#execSQL(java.lang.String)
Documentation du remplacement : https://developer.android.com/reference/android/database/sqlite/SQLiteStatement#simpleQueryForLong()

## Corrections
- Exécuter et vérifier le PRAGMA au moyen d'une requête scalaire. La base conserve le nom transactions.db, la version de schéma 1 et les tables existantes. Le WAL est explicitement désactivé pour garder la configuration de sécurité cohérente sur la connexion.
- Conserver les données si SQLite signale une corruption, sans demander au gestionnaire par défaut de supprimer automatiquement le fichier.
- Vérifier l'ouverture en écriture avant d'armer la collecte ; maintenir les informations de service visibles en cas d'erreur ; éviter les répétitions d'ouverture en échec chaque seconde.
- Bouton Diagnostic du stockage : contrôle de la lecture, de l'ouverture en écriture, du réglage secure_delete et de l'intégrité SQLite, sans ajouter ni supprimer de transaction. Il ne réalise pas un test d'écriture sur l'historique réel.
- Codes d'erreur explicites (DB-OPEN, DB-CONFIG, DB-FULL, DB-CORRUPT, DB-READONLY, DB-LOCK, DB-IO, DB-DATA, DB-SQL, SYS-ACCESS, FILE-IO, APP-ERROR). Aucune donnée bancaire ni message d'exception brut divulgué par ce diagnostic.
- Consultation vide : message normal, pas une erreur. Export vérifié avant le choix du fichier. Les erreurs de correction, de suppression et de collecte sont également signalées.
- Version 0.3.2, code 5. Package mr.sedad.exporter, clé de signature permanente, manifeste et permissions inchangés. Aucun changement au parseur, au périmètre de lecture, aux actions de navigation ou à l'OCR.

## Installer le correctif dans le dépôt existant (Mac)
Placer le fichier SedadExporter-0.3.2-stockage.patch dans Downloads. Dans le dossier du dépôt, utiliser :

```bash
git status --short
git apply --check ~/Downloads/SedadExporter-0.3.2-stockage.patch &&
git apply ~/Downloads/SedadExporter-0.3.2-stockage.patch
```

Si git status indique des modifications non validées ou si git apply --check échoue, ne pas forcer l'application. Conserver le fichier et transmettre le message d'erreur.
Si les deux commandes d'application réussissent :

```bash
git diff --check
git add .
git commit -m "fix: SQLite storage and Android 14 functional qualification"
git push
```

Sur GitHub, Actions > Sedad Exporter - APK release qualifie > Run workflow > main.
Ne pas modifier les secrets ou la clé de signature. Le workflow doit réussir **intégralement**, y compris Test SQLite and signed APK on Android 14, avant de télécharger Artifacts > SedadExporter-release-0.3.2. L'APK debug INTERNE n'est pas destiné à être installé sur le téléphone. Aucun ADB nécessaire côté utilisateur ; les commandes ADB du workflow s'exécutent sur un émulateur jetable, sans Sedad bancaire installé.

Installer SedadExporter-0.3.2.apk sur la version 0.3.1 existante, avec la même signature, comme mise à jour. **Ne pas désinstaller l'ancien APK, effacer les données ni désactiver les protections du téléphone.** Si Android refuse la mise à jour, conserver l'installation actuelle et transmettre le message exact.

## Recette sur le TECNO (Sedad 3.0.4)
1. Ouvrir Sedad Exporter : vérifier 0.3.2 et « Stockage : opérationnel ».
2. Cliquer Diagnostic du stockage. Le résultat attendu est « Base privée SQLite ouverte en écriture ; lecture et intégrité contrôlées » et le nombre réel de transactions. Si le test échoue, communiquer seulement le code d'erreur affiché (sans données bancaires).
3. Fermer puis cliquer Consulter les transactions. Si la base est vide, le message normal doit être « Aucune transaction enregistrée. » ; sinon la liste doit s'afficher.
4. Avec le service activé, ouvrir Sedad et se connecter manuellement, ouvrir l'historique. Revenir dans Exporter, cliquer Démarrer l'extraction manuelle, puis ouvrir un détail de transaction dans Sedad ; patienter quelques secondes. Ne jamais ouvrir un écran de paiement/validation pour ce test.
5. Revenir dans Exporter, confirmer l'augmentation du compteur puis consulter et vérifier la transaction. Exporter CSV et contrôler le nombre de lignes. Effectuer un deuxième essai sur la même référence, vérifier la déduplication.
6. Fermer et rouvrir Exporter ; les lignes enregistrées doivent rester présentes. Ne pas utiliser Effacer les données pour ce test.

## Qualification réelle disponible
- Application, sans conflit, des deux patches antérieurs sur la base 0.3-ci2 : réussie.
- Contrôles statiques des XML, permissions déclarées, garde-fous de navigation et ressources : réussis.
- Tests Python de vérification des métadonnées de distribution : 14/14 réussis (fixtures, pas un APK).
- Tests Python des garde-fous de qualification : 7/7 réussis (fixtures, pas des résultats Android).
- SQLite hôte non Android : requête PRAGMA renvoyant 1, création du schéma v1, persistance de 100 lignes fictives, intégrité quick_check : réussis.
- Validation syntaxique YAML et scripts bash, puis git diff --check et application sur une reconstruction propre : réussies.
- Tests ajoutés dans le workflow : 5 tests instrumentés de stockage (base neuve, 100 lignes fictives et export, conservation v1, conservation d'une base corrompue, codes sans données sensibles) et contrôle réel de l'interface de l'APK signé sur émulateur Android 14 (compteurs, diagnostic, consultation vide et réinstallation). Le workflow refuse la publication en cas d'échec, de test manquant ou ignoré. Ces tests sont **non exécutés ici**.
- Gradle, lint, compilation APK et émulateur indisponibles dans l'environnement courant (gradle absent, aucun SDK Android) ; le workflow GitHub doit encore les exécuter. Aucun APK n'a été généré ou signé ici.
- Extraction sur Sedad 3.0.4, test sur TECNO et export des transactions réelles : non exécutés.

**Verdict : candidat corrigé, NON QUALIFIÉ Android jusqu'à la réussite du nouveau workflow.** Le diagnostic initial sur le téléphone et l'extraction réelle restent à confirmer ; ne pas prétendre avoir testé Sedad avec les fixtures.
