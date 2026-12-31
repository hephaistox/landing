# Provenance et licence des ressources livrées

Toute police, image, icône, feuille de style tierce ou document servi par le site figure ici, avec sa
provenance et le droit qui permet de l'utiliser (socle:REQ-EXP-002). Une ressource qu'on ajoute s'ajoute à
ce tableau ; une ressource qu'aucune page n'utilise plus est retirée de `resources/public` (socle:REQ-LIV-002) : un
test refuse un fichier publié que rien ne cite (`test/unit/landing/delivered_files_test.clj`), et `bb resources` un
fichier livré que ce document ne nomme pas par son chemin complet.

Les originaux qui servent à produire une image livrée (le `.png` ou le `.jpg` d'un `.webp`) sont gardés dans
`tools/images/`, sous le même chemin : ils ne sont ni publiés ni mis dans le jar.

## Polices, icônes et feuilles de style de tiers

| Fichiers | Provenance | Licence |
|---|---|---|
| `resources/public/fontawesome/css/brands.css`, `resources/public/fontawesome/css/fontawesome.css`, `resources/public/fontawesome/css/solid.css`, `resources/public/fontawesome/webfonts/fa-brands-400.woff2`, `resources/public/fontawesome/webfonts/fa-solid-900.woff2`,  | Font Awesome Free 7.3.1 : la version complète est le paquet npm `@fortawesome/fontawesome-free`, réduite aux icônes utilisées dans `resources/public/` par `tools/fa_subset.py` | Icônes CC BY 4.0, polices SIL OFL 1.1, code MIT ; l'attribution figure en tête de chaque CSS |
| `resources/public/css/w3_schools.css` | W3.CSS 5.01 (14 mars 2025) de Jan Egil et Børge Refsnes, w3schools.com, et sa palette « flat », réduits aux règles que le site utilise (un test refuse les autres) ; `w3_schools.css` reprend un extrait de normalize.css de Nicolas Gallagher et Jonathan Neal | W3.CSS : libre d'usage, sans licence à demander (w3schools.com/w3css) ; normalize.css : MIT ; les auteurs sont nommés en tête de chaque fichier |

Le texte utilise les polices du système : le site ne livre aucune autre police.

Mise à jour (socle:REQ-MAJ-001) : `package.json` nomme `@fortawesome/fontawesome-free` à la version livrée, pour que
Dependabot en propose les nouvelles versions ; un test échoue tant que la copie livrée n'est pas celle que
`package.json` demande. Pour la mettre à jour : `npm ci`, puis
`python3 tools/fa_subset.py`. W3.CSS n'est publié dans aucun registre : sa version se vérifie à la main sur
w3schools.com/w3css, à chaque mise à jour de Font Awesome.

## Images et documents

| Fichiers | Provenance | Droit d'usage |
|---|---|---|
| `resources/public/certificat_togaf.pdf`, `resources/public/certificat_apics.pdf` | Certificats d'Anthony Caumond : TOGAF 9 Foundation (The Open Group, 2019), APICS Basics of Supply Chain Management (2009, avec l'attestation de formation de MGCM) | Documents de l'éditeur, publiés par lui pour prouver ses certifications |
| `resources/public/cv_caumond.pdf` | Curriculum vitæ d'Anthony Caumond, produit à partir de `docs/cv_caumond.docx` | Propriété de l'éditeur |
| `resources/public/images/anthony.jpeg`, `resources/public/images/anthony.webp`, `resources/public/images/resume.webp` | Photos d'Anthony Caumond et aperçu de son CV | Propriété de l'éditeur |
| `resources/public/images/mati.jpeg`, `resources/public/images/mati.webp` | Portrait de Mati Mazurczak, photo prise par Mati Mazurczak | Utilisée avec l'accord de Mati Mazurczak (dit par l'éditeur le 24 décembre 2026) ; pas de licence libre |
| `resources/public/images/architect.webp`, `resources/public/images/development.webp`, `resources/public/images/optimisation.webp`, `resources/public/images/rivalis/etude_apports.webp` | Illustrations d'Hephaistox | Propriété de l'éditeur |
| `resources/public/images/logos/hephaistox_logo.png`, `resources/public/images/logos/hephaistox_logo.webp`, `resources/public/images/preview/en.png`, `resources/public/images/preview/fr.png`, `resources/public/images/preview/montecarlo-en.png`, `resources/public/images/preview/montecarlo-fr.png`, `resources/public/images/preview/montecarlo-pl.png`, `resources/public/images/preview/pl.png` | Marque Hephaistox et aperçus des liens partagés (produits par `tools/previews.sh`) | Propriété de l'éditeur |
| `resources/public/favicon.ico`, `resources/public/favicon-16x16.png`, `resources/public/favicon-32x32.png`, `resources/public/apple-touch-icon.png`, `resources/public/icon-192.png`, `resources/public/icon-512.png` | Icônes du site, tirées du logo Hephaistox | Propriété de l'éditeur |
| `resources/public/images/realisations/agora.en.svg`, `resources/public/images/realisations/agora.fr.svg`, `resources/public/images/realisations/agora.pl.svg`, `resources/public/images/realisations/automaton.webp`, `resources/public/images/realisations/box63.webp`, `resources/public/images/realisations/escaliers-blues.webp`, `resources/public/images/realisations/himalaya.webp`, `resources/public/images/realisations/montecarlo.webp` | Captures et visuels des sites réalisés par Hephaistox | Propriété de l'éditeur |
| `resources/public/images/logo/henrri.webp`, `resources/public/images/logo/rivalis.webp` | Logos de Rivalis et de Henrri, cités sur la page de l'offre Rivalis | Marques de leurs titulaires, utilisées pour désigner leurs produits |

## Démonstrateurs

Copiés tels quels du webjar qu'auto-sim publie (`com.github.hephaistox/demo-montecarlo`, sous `public/demos/`) :
`bb demos <version>` le remplace par le jar joint à la release `demo-montecarlo-v<version>` d'auto-sim, sans
jeton, et met à jour la version ci-dessous.

| Fichiers | Provenance | Licence |
|---|---|---|
| `resources/public/demos/montecarlo/js/montecarlo.js` | Démonstrateur Monte-Carlo d'auto-sim, version 0.2.0-rc.1 : son code et celui des bibliothèques qu'il embarque, dont React | auto-sim : AGPL 3.0, propriété de l'éditeur ; React : MIT |
| `resources/public/demos/montecarlo/voice/`, fichiers nommés plus bas | Voix du récit, produite par Piper dans auto-sim (`bb voice`) | Voix SIWIS (CC BY 4.0) en français, LJ Speech (domaine public) en anglais, MC Speech (CC0) en polonais ; le crédit figure dans le démonstrateur |

Les enregistrements de la voix, un par texte du récit, par langue et par niveau :

- `resources/public/demos/montecarlo/voice/en/discovery/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/circle.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/confidence.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/controls.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/convergence.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/counter.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/decimals.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/idea.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/industry.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/question.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/red-point.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/square.mp3`
- `resources/public/demos/montecarlo/voice/en/discovery/table-help.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/circle.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/confidence.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/controls.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/convergence.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/counter.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/decimals.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/idea.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/industry.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/question.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/red-point.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/square.mp3`
- `resources/public/demos/montecarlo/voice/en/expert/table-help.mp3`
- `resources/public/demos/montecarlo/voice/en/school/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/en/school/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/en/school/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/en/school/circle.mp3`
- `resources/public/demos/montecarlo/voice/en/school/confidence.mp3`
- `resources/public/demos/montecarlo/voice/en/school/controls.mp3`
- `resources/public/demos/montecarlo/voice/en/school/convergence.mp3`
- `resources/public/demos/montecarlo/voice/en/school/counter.mp3`
- `resources/public/demos/montecarlo/voice/en/school/decimals.mp3`
- `resources/public/demos/montecarlo/voice/en/school/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/en/school/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/en/school/idea.mp3`
- `resources/public/demos/montecarlo/voice/en/school/industry.mp3`
- `resources/public/demos/montecarlo/voice/en/school/question.mp3`
- `resources/public/demos/montecarlo/voice/en/school/red-point.mp3`
- `resources/public/demos/montecarlo/voice/en/school/square.mp3`
- `resources/public/demos/montecarlo/voice/en/school/table-help.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/circle.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/confidence.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/controls.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/convergence.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/counter.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/decimals.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/idea.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/industry.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/question.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/red-point.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/square.mp3`
- `resources/public/demos/montecarlo/voice/fr/discovery/table-help.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/circle.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/confidence.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/controls.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/convergence.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/counter.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/decimals.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/idea.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/industry.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/question.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/red-point.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/square.mp3`
- `resources/public/demos/montecarlo/voice/fr/expert/table-help.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/circle.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/confidence.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/controls.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/convergence.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/counter.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/decimals.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/idea.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/industry.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/question.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/red-point.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/square.mp3`
- `resources/public/demos/montecarlo/voice/fr/school/table-help.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/circle.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/confidence.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/controls.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/convergence.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/counter.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/decimals.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/idea.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/industry.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/question.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/red-point.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/square.mp3`
- `resources/public/demos/montecarlo/voice/pl/discovery/table-help.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/circle.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/confidence.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/controls.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/convergence.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/counter.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/decimals.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/idea.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/industry.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/question.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/red-point.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/square.mp3`
- `resources/public/demos/montecarlo/voice/pl/expert/table-help.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/all-digits.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/by-hand.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/chart-help.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/circle.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/confidence.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/controls.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/convergence.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/counter.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/decimals.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/few-draws.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/first-draw.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/idea.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/industry.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/question.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/red-point.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/square.mp3`
- `resources/public/demos/montecarlo/voice/pl/school/table-help.mp3`
