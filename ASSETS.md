# Provenance et licence des ressources livrées

Toute police, image, icône, feuille de style tierce ou document servi par le site figure ici, avec sa
provenance et le droit qui permet de l'utiliser (socle:REQ-EXP-002). Une ressource qu'on ajoute s'ajoute à
ce tableau ; une ressource qu'aucune page n'utilise plus est retirée de `resources/public` (socle:REQ-LIV-002) : un
test refuse un fichier publié que rien ne cite, et un fichier livré que ce document ne nomme pas
(`test/unit/landing/delivered_files_test.clj`).

Les originaux qui servent à produire une image livrée (le `.png` ou le `.jpg` d'un `.webp`) sont gardés dans
`assets/images/`, sous le même chemin : ils ne sont ni publiés ni mis dans le jar.

## Polices, icônes et feuilles de style de tiers

| Fichiers | Provenance | Licence |
|---|---|---|
| `resources/public/fontawesome/**`, `assets/fontawesome/**` | Font Awesome Free 7.3.1 : la version complète dans `assets/` (non publiée), réduite aux icônes utilisées dans `resources/public/` par `scripts/fa_subset.py` | Icônes CC BY 4.0, polices SIL OFL 1.1, code MIT ; l'attribution figure en tête de chaque CSS |
| `resources/public/css/w3_schools.css`, `resources/public/css/w3_colors_flat.css` | W3.CSS 5.01 (14 mars 2025) de Jan Egil et Børge Refsnes, w3schools.com, et sa palette « flat » ; `w3_schools.css` reprend un extrait de normalize.css de Nicolas Gallagher et Jonathan Neal | W3.CSS : libre d'usage, sans licence à demander (w3schools.com/w3css) ; normalize.css : MIT ; les auteurs sont nommés en tête de chaque fichier |

Le texte utilise les polices du système : le site ne livre aucune autre police.

Mise à jour (socle:REQ-MAJ-001) : `package.json` nomme `@fortawesome/fontawesome-free` à la version livrée, pour que
Dependabot en propose les nouvelles versions ; un test échoue tant que la copie livrée n'est pas celle que
`package.json` demande. Pour la mettre à jour : remplacer `assets/fontawesome` par la nouvelle version, puis
`python3 scripts/fa_subset.py`. W3.CSS n'est publié dans aucun registre : sa version se vérifie à la main sur
w3schools.com/w3css, à chaque mise à jour de Font Awesome.

## Images et documents

| Fichiers | Provenance | Droit d'usage |
|---|---|---|
| `resources/public/certificat_togaf.pdf`, `resources/public/certificat_apics.pdf` | Certificats d'Anthony Caumond : TOGAF 9 Foundation (The Open Group, 2019), APICS Basics of Supply Chain Management (2009, avec l'attestation de formation de MGCM) | Documents de l'éditeur, publiés par lui pour prouver ses certifications |
| `resources/public/cv_caumond.pdf` | Curriculum vitæ d'Anthony Caumond, produit à partir de `docs/cv_caumond.docx` | Propriété de l'éditeur |
| `resources/public/images/anthony.*`, `resources/public/images/mati.*`, `resources/public/images/resume.*` | Photos d'Anthony Caumond et aperçu de son CV | Propriété de l'éditeur |
| `resources/public/images/architect.*`, `resources/public/images/development.*`, `resources/public/images/optimisation.*`, `resources/public/images/rivalis/**` | Illustrations d'Hephaistox | Propriété de l'éditeur |
| `resources/public/images/logos/**`, `resources/public/images/preview/**` | Marque Hephaistox et aperçus des liens partagés (produits par `scripts/previews.sh`) | Propriété de l'éditeur |
| `resources/public/favicon.ico`, `resources/public/favicon-16x16.png`, `resources/public/favicon-32x32.png`, `resources/public/apple-touch-icon.png`, `resources/public/icon-192.png`, `resources/public/icon-512.png` | Icônes du site, tirées du logo Hephaistox | Propriété de l'éditeur |
| `resources/public/images/realisations/**` | Captures et visuels des sites réalisés par Hephaistox | Propriété de l'éditeur |
| `resources/public/images/logo/**` | Logos de Rivalis et de Henrri, cités sur la page de l'offre Rivalis | Marques de leurs titulaires, utilisées pour désigner leurs produits |

## Démonstrateurs

Copiés tels quels du webjar qu'auto-sim publie (`com.github.hephaistox/demo-montecarlo`, sous `public/demos/`) :
`bb demos <version>` le remplace par le jar joint à la release `demo-montecarlo-v<version>` d'auto-sim, sans
jeton, et met à jour la version ci-dessous.

| Fichiers | Provenance | Licence |
|---|---|---|
| `resources/public/demos/montecarlo/js/**` | Démonstrateur Monte-Carlo d'auto-sim, version 0.1.4-SNAPSHOT : son code et celui des bibliothèques qu'il embarque, dont React | auto-sim : AGPL 3.0, propriété de l'éditeur ; React : MIT |
| `resources/public/demos/montecarlo/voice/**` | Voix du récit, produite par Piper dans auto-sim (`bb voice`) | Voix SIWIS (CC BY 4.0) en français et LJ Speech (domaine public) en anglais ; le crédit figure dans le démonstrateur |
