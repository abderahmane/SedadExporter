# Sedad Exporter 0.3.1 — Distribution signée

Base : 0.3.0 CI2. Aucun changement Kotlin, XML, permissions ou collecte. VersionCode 4. Le workflow debug reste interne. La release se lance manuellement sur la branche par défaut. Aucune clé générée automatiquement par la CI.

## 1. Appliquer le patch depuis le dépôt CI2

```bash
git apply --check ~/Downloads/SedadExporter-0.3.1-distribution.patch &&
git apply ~/Downloads/SedadExporter-0.3.1-distribution.patch &&
git add .github/workflows app/build.gradle.kts tools DISTRIBUTION.md &&
git commit -m "build: stable signed release and Android 14 install gate" &&
git push
```

## 2. Créer une clé permanente sur le Mac (une seule fois)
JDK 17 recommandé. Installer GitHub CLI (`brew install gh`), puis `gh auth login`. Depuis le dépôt, vérifier `gh repo view`. Ne jamais publier la clé ou son mot de passe, ni les transmettre dans une conversation.

```bash
mkdir -p "$HOME/.sedad-signing"
chmod 700 "$HOME/.sedad-signing"
```

Uniquement si le fichier n'existe pas encore et si aucune clé release n'existe :

```bash
keytool -genkeypair -v -storetype PKCS12 \
  -keystore "$HOME/.sedad-signing/sedad-release.p12" \
  -alias sedad-release -keyalg RSA -keysize 3072 -validity 10000
chmod 600 "$HOME/.sedad-signing/sedad-release.p12"
```

Saisir un mot de passe fort à l'invite. Conserver le fichier et son mot de passe pour toutes les versions. Faire une sauvegarde sécurisée hors du dépôt. Si une clé release existe déjà, la réutiliser et adapter son alias au besoin. Ne pas régénérer la clé après un échec CI.

## 3. Configurer GitHub une seule fois
Depuis le bon dépôt :

```bash
base64 < "$HOME/.sedad-signing/sedad-release.p12" | tr -d '\n' | gh secret set SEDAD_KEYSTORE_B64
gh secret set SEDAD_KEYSTORE_PASSWORD
```

Saisir le mot de passe PKCS12 dans l'invite masquée de la deuxième commande. Puis obtenir l'empreinte du certificat :

```bash
keytool -list -v -storetype PKCS12 \
  -keystore "$HOME/.sedad-signing/sedad-release.p12" -alias sedad-release
```

Copier l'empreinte SHA256 du certificat sans les deux-points (64 caractères hexadécimaux). Dans GitHub : Settings > Secrets and variables > Actions > Variables > New repository variable. Nom : `SEDAD_CERT_SHA256`. Valeur : empreinte sans deux-points. Cette variable non secrète bloque la distribution si la clé est accidentellement remplacée. Les deux secrets et la variable doivent appartenir au même dépôt. Limiter les personnes pouvant modifier la branche et le workflow.

## 4. Générer l'APK
GitHub Actions > **Sedad Exporter - APK release qualifie** > Run workflow, branche par défaut. Tests unitaires et lint debug/release, compilation, alignement, signature, contrôle certificat, package, version, minSdk, drapeaux debug/test, absence permission Internet, contenu ZIP et ABI. Installation sur émulateur Android 14 x86_64, lancement de MainActivity et vérification du processus et de l'activité au premier plan, réinstallation du même fichier et relancement. Publication de l'APK seulement après réussite. En cas d'échec, consulter les diagnostics.

Après succès, télécharger `SedadExporter-release-0.3.1` dans Artifacts, décompresser et transférer `SedadExporter-0.3.1.apk`. Vérifier si besoin le SHA-256 sur Mac (`shasum -a 256 SedadExporter-0.3.1.apk`) avec SHA256SUMS.txt. Ne pas utiliser l'artefact debug INTERNE. Ne pas désactiver Play Protect ni contourner les restrictions système.

Si une ancienne application **Sedad Exporter** est déjà installée avec une autre clé, Android refusera normalement la mise à jour. Exporter ses données avant une éventuelle désinstallation, uniquement avec accord explicite. Ne jamais désinstaller Sedad bancaire. La migration sans perte n'est pas garantie si les clés diffèrent. Si l'APK échoue sur le TECNO, relever le motif exact avec `adb install -r ~/Downloads/SedadExporter-0.3.1.apk` sur le Mac. Aucun `-t` ni option de contournement. Si un blocage de sécurité est indiqué, ne pas le contourner.

## 5. Limites
Le contrôleur APK est testé sur fixtures synthétiques. SDK Android et Gradle indisponibles dans l'environnement de préparation : compilation release, lint, signature réelle et émulateur restent à exécuter sur GitHub. Aucun APK n'est livré. Le test x86_64 ne couvre pas le TECNO ARM64/HiOS ni la collecte Sedad. Le contrôle ABI est statique. La réinstallation du même APK ne prouve pas une migration de 0.3.0. Le motif du refus d'installation actuel reste inconnu. Pour chaque prochaine version, augmenter versionCode, mettre à jour versionName et valeurs attendues/nom d'artefact dans les scripts et workflow, conserver la clé et les contrôles.
