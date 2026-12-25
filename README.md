# Badge NFC

Application Android légitime pour lire et programmer ses propres cartes/tags
NFC 13,56 MHz. Aucun serveur, aucun compte, aucune donnée envoyée
(Internet uniquement pour vérifier les mises à jour GitHub).

## Fonctions
- Lecture : UID, technologies, ATQA/SAK, type (MIFARE Classic/Ultralight,
  ISO-DEP, NDEF), capacité, inscriptible/verrouillé, contenu NDEF décodé.
- Écriture sur tag vierge/inscriptible : texte, URL, Wi-Fi (SSID + mot de
  passe), contact vCard. Confirmation avant écriture.
- Copie du contenu NDEF **non protégé** d'un tag vers un tag vierge.
- Verrouillage lecture seule optionnel, avec avertissement : **irréversible**.
- Historique local (50 entrées max), effaçable.
- Mise à jour via GitHub Releases.

## Limites (volontaires)
- Aucun contournement de mot de passe, aucune tentative de clé, aucun
  clonage de badge protégé : une carte protégée est signalée et laissée
  intacte. Copier/modifier un badge d'accès exige l'autorisation du
  propriétaire/administrateur, qui doit enregistrer le nouveau badge.
- NFC téléphone = 13,56 MHz uniquement. Les badges de porte 125 kHz
  (très fréquents) sont incompatibles ; il faut un lecteur adapté sur PC.
- L'UID d'un tag vierge standard n'est pas modifiable.

## Build
`bash scripts/build-apk.sh` (aapt2 + javac + d8, sans Gradle).
Clé de signature dans `signing/` (gitignorée, jamais publiée, à sauvegarder).
Tests : `bash scripts/run-tests.sh`.
