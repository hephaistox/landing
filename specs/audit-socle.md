# Audit de conformité de landing au socle — 11 décembre 2026

Landing au commit `1429b84` (production et la), socle au commit `d89d8fd`. Socles audités : `socle_commun.sysreq` et `socle_web.sysreq`,
199 exigences, une ligne chacune. Non applicables en bloc : `socle_compte.sysreq`, `compte.domain`, `socle_app_installee.sysreq`.
Audit statique (code, pages, workflows) et lectures du site public ; rien n'a été rendu dans un navigateur, aucun envoi de formulaire.

| Verdict | Nombre |
|---|---:|
| Conforme | 99 |
| Partiel | 58 |
| Écart | 8 |
| Dérogation déclarée | 7 |
| Non applicable | 17 |
| Non vérifiable statiquement | 10 |

Confirmés par une seconde vérification sur le site : REQ-SWB-011, REQ-SWB-002, REQ-LAN-001, la redirection de `/fr/`, REQ-LEG-004, REQ-LIV-002.


---

# Audit de conformité de landing au socle commun — lot A (Affichage, Traceurs et services tiers, Accessibilité)

Dépôt audité : `/Users/anthonycaumond/Dev/prod/hephaistox/landing`, branche `la`, commit `1429b84`. Lecture seule.
Référentiel : `socle/socle_commun.sysreq`. 40 exigences : REQ-AFF-001 à 003 et 007 à 014 (11), REQ-TRC-001 à 008 (8), REQ-ACC-001 à 021 (21).

## Méthode et limites

- Pages : les 32 fichiers de `resources/public/{fr,en}/**.html` (16 par langue : les 13 pages de contenu, plus `404.html`, `500.html` et `articles/contact-validated.html`). Chaque contrôle de structure a été passé sur les 32 par un script d'analyse HTML (langue, images, titres, liens, champs, icônes, ressources externes, identifiants en double).
- Contrastes : calculés (formule WCAG) à partir des couleurs réellement déclarées dans `css/custom.css`, `css/home.css`, `css/w3_schools.css`, `css/w3_colors_flat.css`, en clair et en sombre.
- Rapport de la CI : `audit-1429b842….json` existe sur la branche `measures` (daté du 2026-12-11, `allPass: true`). Il couvre 10 pages (les 5 pages principales × 2 langues) × 2 modes : 0 défaut axe-core partout. Il ne couvre pas les 22 autres pages, ni les états de survol, ni le focus, ni les largeurs autres que 1366 px, ni le CLS.
- Site public : 8 requêtes GET. Aucun `Set-Cookie` sur `/`, `/fr/index.html`, `/fr/articles/contacts.html` ; pas d'en-tête `Link` de préchargement. La production (main) diffère de la branche `la` auditée : les preuves « site » ne valent que pour les en-têtes.
- Rien n'a été rendu dans un navigateur : ce qui dépend du rendu (clip d'un contour, hauteur exacte d'un contrôle natif, zoom 200 %, espacements) est signalé « à confirmer au rendu » ou « non vérifiable statiquement ».
- Dérogations de `specs/landing.sysreq` (REQ-LND-002, 014, 018 à 022) : aucune ne porte sur une exigence de ce lot.

## Décompte

| Verdict | Nombre |
|---|---|
| Conforme | 23 |
| Partiel | 10 |
| Écart | 0 |
| Dérogation déclarée | 0 |
| Non applicable | 5 |
| Non vérifiable statiquement | 2 |

## Tableau

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-AFF-001 Choix du mode d'affichage | should | Partiel | Liste Automatique/Clair/Sombre créée par `js/theme.js:20-40`, à côté des liens de langue. Absente de `fr|en/articles/contact-validated.html` (pas de lien `data-lang`, donc `theme.js:22` sort) ; inexistante sans JavaScript ; aucun test. |
| REQ-AFF-002 Mode automatique | should | Conforme | `css/custom.css:3-41` et `css/home.css:22-55` : `prefers-color-scheme` appliqué tant que `html` n'a pas `data-theme` ; `theme.js:13` retire l'attribut en automatique. Audit CI : 0 défaut dans les deux modes émulés. |
| REQ-AFF-003 Lisibilité clair et sombre | should | Partiel | Texte courant ≥ 4,5:1 partout au repos (calculs : pire cas 4,55 orange `#b35900` sur `#f7f8fa` ; 4,58 rouge `#f44336` sur `#1b1d22`). Mais en sombre, au survol d'un lien du menu latéral : texte `#000` sur `#2c2024` = 1,34:1 (`w3_schools.css:139` + `custom.css:106`). Survol des 3 liens de `contacts.html:80-82` en clair : 4,35:1. |
| REQ-AFF-007 Toutes largeurs d'écran | must | Partiel | `html{overflow-x:hidden}` (`w3_schools.css:45`) masque tout débordement au lieu de l'éviter. À 320 px : bouton vidéo tronqué (`fr/articles/rivalis.html:463`, `nowrap` + `overflow:hidden`), bouton « Voir les sites que j'ai réalisés » (`projets.html:163`) plus large que la colonne, cartes `minmax(300px,1fr)` dans 272 px (`home.css:279`). À confirmer au rendu. |
| REQ-AFF-008 Portrait et paysage | must | Conforme | Aucune règle `orientation` dans les CSS/JS ; `manifest.json` sans clé `orientation` ; `viewport` `width=device-width,initial-scale=1` sur les 32 pages. |
| REQ-AFF-009 Utilisation sans pointeur | must | Partiel | Tout est lien, bouton ou champ natif ; lien d'évitement sur 32 pages ; menu au clavier (`js/menu.js`) ; `:focus-visible` à double anneau (`custom.css:289`). Mais `.w3-bar{overflow:hidden}` (`w3_schools.css:73`) rogne ce contour sur les liens de langue (collés aux bords de la barre) ; le focus est perdu après le clic sur le bouton vidéo (`video-consent.js:15`). À confirmer au rendu. |
| REQ-AFF-010 Pas de fonction réservée au survol | must | Conforme | Aucun attribut `title`, aucun `w3-dropdown-hover`, aucun contenu `.w3-text` sous les 3 `w3-tooltip` de `contacts.html:80-82` ; les `:hover` ne changent que l'aspect. Noms des réseaux toujours affichés (`custom.css` `.social-link`). |
| REQ-AFF-011 Taille des cibles | should | Conforme | `.w3-button` : padding 8×16 px, soit ≥ 34 px de haut même en 12 px ; `.home-next` en 1,8 em ; `.print-toggle` ≈ 27 px ; liens dans le texte exemptés (WCAG 2.5.8). Réserve : la liste du mode (`custom.css:400`) fait environ 25 px en-tête d'accueil, hauteur native à mesurer. |
| REQ-AFF-012 Agrandissement du texte | should | Non vérifiable statiquement | Indices favorables : tailles en rem (`custom.css` « font sizes follow the browser »), test `font-sizes-follow-the-browser-test`. Il faudrait un rendu à 200 % (zoom et taille de police du navigateur) sur les 32 pages, en-tête fixe de l'accueil compris. |
| REQ-AFF-013 Mise en page stable | should | Conforme | Les 44 `<img>` des 32 pages ont `width` et `height` (script + `stable-and-resizable-layout-test`) ; cadre vidéo réservé par `padding-bottom:56.25%` (`inline.css` `.st-f53522`). Réserve : le CLS n'est pas mesuré par `tools/audit.mjs` ; la liste du mode est insérée après coup dans l'en-tête. |
| REQ-AFF-014 Police stable | should | Partiel | Texte en polices système (`css/components.css`) : rien à remplacer. Mais les polices d'icônes Font Awesome sont en `font-display: block` (`fontawesome/css/solid.css:17`, `brands.css:17`) et ne sont pas préchargées (aucun `rel="preload"`, aucun en-tête `Link`) : les icônes apparaissent après le premier affichage. |
| REQ-TRC-001 Traceurs autorisés | must | Partiel | Seuls cookies : `lang` (`js/lang.js:15-17`) et `theme` (`js/theme.js:11-14`) ; aucun `Set-Cookie` constaté sur le site ; aucune ressource tierce dans les 32 pages. Mais `sessionStorage` `contact-draft` (`js/contact-form.js:83-96`) est une donnée déposée sur l'appareil hors de la liste de l'exigence. |
| REQ-TRC-002 Mémorisation des préférences | should | Conforme | `theme.js:9-11` et `lang.js:16-17` écrivent le choix (1 an). Réserve : par JavaScript seulement. |
| REQ-TRC-003 Pas de traceur par défaut | must | Conforme | `theme.js:12-14` supprime `theme` en automatique ; `lang.js:13-15` supprime `lang` quand la langue choisie est celle par défaut ; le serveur ne pose aucun cookie (`grep` de `src/`, en-têtes du site). |
| REQ-TRC-004 Contenu du traceur | must | Conforme | Valeurs possibles : `theme=light|dark`, `lang=fr|en` ; aucun identifiant. |
| REQ-TRC-005 Aucune demande de consentement | must | Conforme | Aucun bandeau ni script de consentement dans les 32 pages et les 8 scripts ; seul l'emplacement vidéo demande un clic (REQ-TRC-007). |
| REQ-TRC-006 Avertissement des liens externes | must | Conforme | 221 liens `http(s)` vers d'autres sites sur les 32 pages : 0 sans la classe `external` (flèche ↗) ni sans le texte `ext-note` ; test `external-links-are-announced-test`. Réserves ci-dessous (texte masqué, flèche seule à l'écran, `mailto:`/`tel:` non marqués). |
| REQ-TRC-007 Tiers activés au clic | must | Conforme | `fr/articles/rivalis.html:460-468` : emplacement qui nomme YouTube, dit que cliquer vaut acceptation, liens vers les conditions ; `video-consent.js` ne crée l'iframe qu'au clic ; CSP `frame-src https://www.youtube-nocookie.com` constatée sur le site. Avis Trustpilot et réseaux : simples liens. |
| REQ-TRC-008 Traceur temporaire de connexion | must | Non applicable | Landing n'a ni compte ni connexion : aucun traceur de connexion. |
| REQ-ACC-001 Niveau d'accessibilité | must | Partiel | axe-core : 0 défaut sur 10 pages × 2 modes (rapport CI) ; 22 pages non mesurées ; défauts constatés aux exigences dérivées (AFF-003, 007, 009, ACC-002, 004) ; pas d'audit manuel ; le site se déclare lui-même « partiellement conforme ». |
| REQ-ACC-002 Contraste non textuel | must | Partiel | Bords de champs 4,54:1 (clair) et 4,16:1 (sombre) (`custom.css:201`) ; anneau de focus ≥ 9:1 partout. Mais le chevron « Section suivante » (`home.css:413-419`, `opacity:0.4`) : 2,61:1 sur blanc, 2,59:1 sur bande grise, 2,92:1 en bas du dégradé bleu. |
| REQ-ACC-003 Pas d'information par la couleur seule | must | Conforme | Liens du texte soulignés (`custom.css` « A link inside running text ») ; page courante du menu : bordure, graisse et `aria-current` ; langue courante soulignée (`<u>`) ; erreurs du formulaire en texte. |
| REQ-ACC-004 Alternative textuelle | must | Partiel | 44 images, toutes avec `alt` ; toutes les icônes `<i>` en `aria-hidden` (test). Mais 9 `<svg>` décoratifs sans `aria-hidden` dans `fr/articles/rivalis.html` (lignes 110, 169, 176, 183, 190, 197, 251, 312, 446) ; alternatives pauvres ou en anglais sur des pages françaises. |
| REQ-ACC-005 Nom, rôle et état | must | Conforme | Aucun lien ni bouton sans nom sur 32 pages (script + test) ; bouton du menu : `role="button"`, `aria-expanded`, `aria-controls` (`menu.js`) ; liste du mode nommée (`theme.js:30`) ; `aria-invalid` sur les champs refusés. Réserve : `nav#menu-sidebar` sans `aria-label`. |
| REQ-ACC-006 Annonce des changements | must | Conforme | `contacts.html:114` : `role="status" aria-live="polite"`, rempli par `contact-form.js` `showStatus` sans déplacer le focus (envoi, succès, trop d'envois). |
| REQ-ACC-007 Ordre de lecture et de parcours | must | Conforme | Ordre du DOM : évitement, menu, contenu, pied ; aucun `tabindex` positif (seul `tabindex="-1"` du champ piège). Réserve : langue et mode en `float:right`, parcourus de droite à gauche. |
| REQ-ACC-008 Structure exposée | must | Conforme | 32 pages : un seul `h1`, aucun saut de niveau, une région principale, `nav`, `footer`, listes ; tableau des mesures avec `<th scope="col">` (`build.clj:346`, constaté sur le site). Réserve : tableau de mise en page `fr/articles/rivalis.html:119`. |
| REQ-ACC-009 Étiquette des champs | must | Conforme | `contacts.html:87-104` (fr et en) : 6 `<label for>` visibles en permanence ; l'exemple du téléphone est aussi écrit sous le champ, pas seulement en `placeholder`. |
| REQ-ACC-010 Erreurs de saisie | must | Conforme | `contact-form.js:27-40` : un message par champ, avec la raison et la forme attendue, relié par `aria-describedby`, focus sur le premier champ refusé ; refus du serveur traités de même. |
| REQ-ACC-011 Langue déclarée | must | Conforme | `<html lang>` correct sur les 32 pages ; liens de langue avec `lang` et `hreflang`. Passages étrangers restants : noms propres (« Défenseur des droits », « APICS Basics of Supply Chain Management »), exemptés par WCAG 3.1.2. |
| REQ-ACC-012 Pas de clignotement | must | Conforme | Seule animation répétée : `heartbeat` (`custom.css`), 1,8 s (1,2 s au survol), échelle 0,95-1,1 et opacité 0,85-1 : moins d'une variation par seconde. |
| REQ-ACC-013 Espacement du texte | must | Non vérifiable statiquement | Risque repéré : `.w3-button{white-space:nowrap;overflow:hidden}` (`w3_schools.css:60`) rogne un libellé qui s'allonge ; `.st-ee1b8c{height:2em}`. Il faudrait appliquer les espacements WCAG 1.4.12 dans un navigateur sur les 32 pages. |
| REQ-ACC-014 Gestes simples | must | Non applicable | Aucun glisser ni geste à plusieurs doigts : aucun écouteur `touch`/`pointer`/`drag` dans les 8 scripts. |
| REQ-ACC-015 Authentification accessible | must | Non applicable | Pas de compte ni de connexion pour le visiteur ; la vue réservée de l'exploitant passe par l'invite du navigateur (REQ-LND-015, 018). |
| REQ-ACC-016 Temps limité | must | Non applicable | Aucune action du visiteur n'est limitée dans le temps ; le délai de 8 s de `contact-form.js` borne une requête, pas la saisie. |
| REQ-ACC-017 Médias | must | Non applicable | Landing ne diffuse aucune vidéo propre : la seule vidéo est un témoignage hébergé par YouTube, chargé au clic ; la déclaration d'accessibilité dit que ses sous-titres n'ont pas été vérifiés. |
| REQ-ACC-018 Animations réduites | should | Conforme | `custom.css:373-382` (plus de `heartbeat`, d'animation `w3-animate-*`, de défilement doux) et fin de `home.css` (plus de translation au survol). |
| REQ-ACC-019 Mise en forme lisible | should | Partiel | Aucun texte justifié ; interligne 1,5 (`w3_schools.css` `html,body`) et 1,6 sur l'accueil. Mais la limite de largeur (`custom.css:386`, `.text p, .text li {max-width:80ch}`) ne couvre pas l'accueil, et 80ch vaut plus de 80 caractères réels. |
| REQ-ACC-020 E-mails accessibles | should | Conforme | `src/landing/mail.clj:39` : corps en chaîne de texte, sans partie HTML ; accusé de réception en texte brut avec son lien en clair (`src/landing/endpoints/contact.clj:25-43`). |
| REQ-ACC-021 Déclaration d'accessibilité | should | Conforme | `fr|en/articles/accessibility.html:77-93`, liée depuis le pied de chaque page : niveau visé (AA), état (« partiellement conforme »), défauts connus, signalement par e-mail ou formulaire, recours. Réserve : la liste des défauts ne contient pas ceux relevés ici. |

## Détail des Partiel

### REQ-AFF-001 — Choix du mode d'affichage (should)
- `js/theme.js:21-22` n'insère la liste que s'il existe un lien `a[data-lang]`. `fr/articles/contact-validated.html` et `en/articles/contact-validated.html` n'en ont pas : sur ces 2 pages, le mode ne peut pas être choisi (le mode déjà choisi y reste appliqué).
- La liste est créée par JavaScript : sans JavaScript, aucun choix sur aucune page (le mode automatique fonctionne).
- La liste est masquée en version imprimable (`custom.css:402`), ce qui est voulu.
- Aucun test ne vérifie sa présence.

### REQ-AFF-003 — Lisibilité des modes clair et sombre (should)
Au repos, tous les couples texte/fond calculés tiennent 4,5:1 dans les deux modes. Trois états ne le tiennent pas :
1. **Mode sombre, survol d'un lien du menu latéral** (30 pages : toutes sauf accueil, 404, 500, contact-validated ; par langue) : `.w3-button:hover{color:#000!important;…}` (`w3_schools.css:139`) impose un texte noir, et `#menu-sidebar .w3-bar-item:hover` (`custom.css:106-108`) remplace le fond gris clair de w3 par `rgba(244,67,54,0.08)` sur `#1b1d22`. Résultat : `#000` sur `#2c2024`, 1,34:1. Le libellé disparaît sous la souris. Il manque une couleur de texte dans la règle de survol du menu.
2. **Mode clair, survol de « Linkedin: », « Github: », « Mail: »** (`fr|en/articles/contacts.html:80-82`) : `w3-button` + `w3-hover-opacity` (opacité 0,6) donne `#666` sur `#e0e0e0`, 4,35:1.
3. **Accueil, mode clair** : sous-titre orange `#b35900` sur le halo orange du héros, 4,41:1 au pire point du dégradé (`home.css` `.home-hero`). C'est un titre en grand corps (seuil WCAG 3:1) : hors « texte courant », cité pour mémoire.

Les états de survol ne sont pas vus par axe-core : le rapport CI à 0 défaut ne les couvre pas.

### REQ-AFF-007 — Toutes largeurs d'écran (must)
`html{overflow-x:hidden}` (`w3_schools.css:45`) supprime le défilement horizontal en coupant ce qui dépasse : l'exigence est tenue en apparence, mais un débordement devient une perte de contenu. Débordements déduits du CSS à 320 px (à confirmer au rendu) :
1. `fr/articles/rivalis.html:463` : le bouton de l'emplacement vidéo est un `.w3-button` (`white-space:nowrap; overflow:hidden`, `w3_schools.css:60`). Sa première phrase, « Cliquez pour charger la vidéo, hébergée par YouTube. » (classe `st-b9cf8f`, `inline.css:35`, sans `white-space:normal`, à la différence de la seconde, `st-b1ceb6`, ligne 34), ne passe pas à la ligne : environ 470 px en 18 px, coupée sous 500 px de large environ.
2. `fr|en/articles/projets.html:163` : bouton « Voir les sites que j'ai réalisés → », `nowrap`, environ 320 px pour une colonne d'environ 290 px.
3. `css/home.css:279` : `.home-cards` en `minmax(300px, 1fr)` dans `.home-inner` (padding 24 px, `home.css:67`), soit 272 px utiles à 320 px : les cartes dépassent de 28 px, dont 4 px hors écran (bord droit coupé, texte intact). Sous 348 px de large.

Aucune mesure automatique à 320 px : `tools/audit.mjs` fixe 1366 × 768.

### REQ-AFF-009 — Utilisation sans pointeur (must)
1. Contour de focus rogné : `:focus-visible` dessine un contour de 3 px à 2 px de l'élément (`custom.css:289-293`), donc 5 px à l'extérieur. Les liens de langue sont dans `div.w3-bar`, qui a `overflow:hidden` (`w3_schools.css:73`) et dont ils occupent toute la hauteur : le contour est coupé en haut, en bas et au bord droit ; il n'en reste qu'un trait entre les deux liens. Concerne 28 pages (toutes sauf contact-validated). La liste du mode (marge 8 × 4 px) est rognée de 1 px sur les côtés. À confirmer au rendu.
2. `js/video-consent.js:15` : `box.replaceChildren(iframe)` retire le bouton qui avait le focus sans le donner au lecteur ; le parcours au clavier repart du début de la page.
3. Risque non vérifié (WCAG 2.4.11) : l'en-tête fixe de l'accueil et des pages 404/500 (`#main-header.w3-top`) peut recouvrir l'élément qui reçoit le focus en remontant ; aucun `scroll-padding-top`.
4. `fr|en/articles/projets.html:197` : `target="blank"` (sans tiret bas) ouvre une fenêtre nommée, sans la mention « nouvel onglet » que portent les autres liens.

### REQ-AFF-014 — Police stable à l'affichage (should)
- Le texte utilise les polices du système (`css/components.css`, `ui-sans-serif, system-ui…`) : conforme pour le texte.
- Les icônes viennent de deux polices web, `fa-solid-900.woff2` et `fa-brands-400.woff2`, déclarées en `font-display: block` (`fontawesome/css/solid.css:17`, `fontawesome/css/brands.css:17`), sans préchargement (aucun `<link rel="preload">` dans les 32 pages, aucun en-tête `Link` sur le site). Le moyen que cite l'exigence est le préchargement et `font-display: optional`. En l'état, les icônes s'affichent après le texte ; celles sans `fa-fw` (croix et barres du menu, flèches des boutons, icônes des tuiles de l'accueil) peuvent changer de largeur à l'arrivée de la police.

### REQ-TRC-001 — Traceurs autorisés (must)
- Conforme pour les cookies : deux seulement, `lang` et `theme`, posés par le navigateur sur choix du visiteur ; rien côté serveur.
- `js/contact-form.js:83-96` dépose dans `sessionStorage` la clé `contact-draft` (entreprise, nom, prénom, e-mail, téléphone, message) quand le visiteur recharge une page périmée, et la supprime à la lecture suivante. Au sens du socle (« traceur » = toute donnée lue ou déposée sur l'appareil), ce dépôt n'est ni le traceur de préférences, ni un traceur de connexion, de session ou de tiers : il est hors de la liste de l'exigence. Il sert REQ-CMP-006, reste dans l'onglet et ne suit personne ; il manque soit une dérogation dans `specs/landing.sysreq`, soit une précision du socle.
- Pour mémoire : l'adresse de la vidéo porte un paramètre de partage `si=SIIgyRVyBtEEsETX` (`fr/articles/rivalis.html:460`), transmis à YouTube au clic seulement.

### REQ-ACC-001 — Niveau d'accessibilité (must)
- Preuve positive : axe-core, règles WCAG 2.2 A et AA, 0 défaut sur les 10 pages principales en clair et en sombre (rapport CI du commit audité).
- Non couvert : 22 pages sur 32 ; survol, focus, clavier, 320 px, zoom, espacements ; pas d'audit manuel ni de test aux liseurs d'écran (dérogation REQ-LND-002, qui porte sur REQ-WAC-005, hors lot).
- Défauts constatés dans les exigences dérivées : REQ-AFF-003, 007, 009, REQ-ACC-002, 004 (ci-dessus et ci-dessous). REQ-AFF-012 et REQ-ACC-013 restent à vérifier au rendu.
- Pour mémoire : `css/components.css` met `user-select: none` sur titres, paragraphes et listes hors `.text` (accueil) : le texte de l'accueil ne se sélectionne pas, ce qui gêne la copie vers un outil de traduction ou de lecture.

### REQ-ACC-002 — Contraste des éléments non textuels (must)
- `css/home.css:413-419` : le lien « Section suivante » de l'accueil (4 par langue, `fr|en/index.html:135, 186, 224, 243`) n'est qu'un chevron, affiché avec `opacity: 0.4`. Contraste calculé : 2,61:1 sur blanc (héros et bande « Offre 2 », mode clair), 2,92:1 en bas du dégradé bleu (`#34495e`), 3,16:1 en haut (`#2c3e50`), 3,81:1 en mode sombre. Sous 3:1 en mode clair et en bas des bandes bleues.
- Tenus : bords de champs `#767676` (4,54:1 sur blanc, 4,16:1 sur `#111`), anneau de focus (blanc ou `#111` selon le fond, ≥ 9:1), icônes orange sur bleu (≥ 3,5:1).
- Pour mémoire : le bord vert `#00b67a` du lien Trustpilot est à 2,63:1 sur blanc ; le lien reste identifiable par son texte.

### REQ-ACC-004 — Alternative textuelle (must)
- 9 `<svg>` décoratifs sans `aria-hidden="true"` ni nom dans `fr/articles/rivalis.html` (lignes 110, 169, 176, 183, 190, 197, 251, 312, 446), alors que ceux de l'accueil l'ont. Le test `exposed-to-screen-readers-test` ne contrôle que les `<i>`.
- `fr/articles/who-are-we.html:149` : le lien vers `cv_caumond.pdf` n'a pour nom que l'alternative de l'image, « Resume » (en anglais sur la page française, sans dire que c'est un PDF).
- Alternatives en anglais sur des pages françaises : « Architect », « Development » (`fr/articles/projets.html:103, 140`), « Automaton » (`realisations.html:86`).
- « Portrait anthony » répété sur des portraits décoratifs déjà légendés « Anthony » (`fr|en/index.html:145, 196, 234, 255`) : lu deux fois au lieu d'être ignoré.

### REQ-ACC-019 — Mise en forme lisible (should)
- `css/custom.css:386-389` limite à `80ch` les `p` et `li` sous `.text`. L'accueil (`fr|en/index.html`) n'a pas la classe `.text` : ses paragraphes vont jusqu'à 1 032 px (`.home-inner`, `home.css:67`), soit environ 98 caractères par ligne en 21 px ; par exemple `fr/index.html:175` (92 caractères sur une ligne).
- `ch` est la largeur du chiffre 0, plus large que la moyenne des lettres : `80ch` laisse passer environ 90 à 95 caractères réels par ligne.
- Les textes hors `p` et `li` (cellules, `dd`, `div`) ne sont pas limités.
- Tenu : aucun texte justifié, interligne ≥ 1,5.

## Réserves sur des verdicts Conforme

- **REQ-TRC-006** : l'avertissement en toutes lettres (« site externe ») est masqué à l'écran (`.ext-note`, `custom.css`) ; un voyant n'a que la flèche ↗. Cette flèche est écrite `content: "\2197" / ""` (`custom.css:216`) : un navigateur qui ne connaît pas cette syntaxe ignore la déclaration et n'affiche aucune flèche. Les 16 liens `mailto:` et `tel:` (qui ouvrent une autre application) ne portent aucune marque : à trancher selon la lecture de « autre application ».
- **REQ-TRC-002/003** : la langue « par défaut » retenue est celle du navigateur (`lang.js:4-9`), pas le français ; cohérent avec le serveur (`src/landing/language.cljc`).
- **REQ-TRC-007** : la première phrase du bouton est tronquée sur petit écran (voir REQ-AFF-007) ; la seconde, qui nomme YouTube, passe à la ligne. La version anglaise de la page n'a pas de vidéo.
- **REQ-ACC-005** : `nav#menu-sidebar` n'a pas d'`aria-label` alors que les deux autres `nav` en ont un (26 pages).
- **REQ-ACC-008** : `fr/articles/rivalis.html:119`, tableau icône + question utilisé pour la mise en page, exposé comme tableau de données.
- **REQ-ACC-021** : la déclaration ne liste qu'un défaut (sous-titres de la vidéo) ; ceux de ce rapport sont à y ajouter tant qu'ils ne sont pas corrigés.

---

# Audit de conformité — lot B (landing, hephaistox.fr)

Date : 11 décembre 2026. Version auditée : commit `1429b84` (branche `la`), qui est aussi la version en ligne
(la page Performances servie par https://hephaistox.fr annonce « commit 1429b84 »).

Méthode : lecture du dépôt (32 fichiers HTML : 13 pages indexables par langue, plus 404, 500 et
contact-validated par langue), script de contrôle statique sur les 32 fichiers, une vingtaine de requêtes GET
sur le site public, rapport de mesures de la CI
(`measures/audit-1429b842339a9a4f89613ac82bdab428fbbc8112.json`, présent, daté du 11/12/2026, `allPass: true`,
10 pages principales × clair et sombre). Aucun POST, aucun test ni serveur lancé : le parcours du formulaire
sans JavaScript n'est donc prouvé que par le code.

Chemins relatifs à `/Users/anthonycaumond/Dev/prod/hephaistox/landing/`.

## Synthèse

| Verdict | Nombre |
|---|---|
| Conforme | 25 |
| Partiel | 10 |
| Écart | 1 |
| Dérogation déclarée | 1 |
| Non applicable | 2 |
| Non vérifiable statiquement | 1 |
| **Total** | **40** |

## Tableau

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-LEG-001 Accès aux informations légales | must | Conforme | Liens `articles/legal-notice.html` et `articles/privacy.html` dans le `<footer>` des 32 fichiers (script sur toutes les pages ; source `resources/fragments/footer.fr.html:3`, `footer.en.html`). Liens HTML simples, sans JavaScript ni connexion. |
| REQ-LEG-002 Contenu des mentions légales | must | Conforme | FR `resources/public/fr/articles/legal-notice.html` et EN `en/articles/legal-notice.html` (lignes 6 à 26 de l'article) : dénomination, forme (SASU), capital (1 000 €), siège (30 Rue Wilson, Vichy), SIRET + RCS, TVA, e-mail, téléphone, directeur de la publication, hébergeur (Clever Cloud SAS, adresse, téléphone). Les 12 champs présents dans les deux langues. |
| REQ-LEG-003 Contenu de la politique de confidentialité | must | Partiel | `fr/articles/privacy.html` et `en/…` : responsable et contact, finalité et base légale (formulaire, journaux), données, destinataires, droits (les 6) et moyen, CNIL, date (5 décembre 2026) présents. Manquent : la durée de conservation des journaux du serveur (les 7 jours ne figurent que sur la page Performances) ; la garantie du transfert vers les États-Unis (YouTube : « Même cadre de transfert » ne renvoie à rien). |
| REQ-LEG-004 Liste des traceurs utilisés | must | Partiel | Cookies `lang` et `theme` listés avec finalité et durée (1 an). Non listée : la donnée `contact-draft` déposée dans `sessionStorage` par `resources/public/js/contact-form.js:84-96` (les champs du formulaire, gardés le temps d'un rechargement). Le socle appelle traceur « toute donnée lue ou déposée sur l'appareil » (`socle/socle_commun.sysreq:7`). |
| REQ-LEG-005 Services tiers déclarés | must | Partiel | Clever Cloud et OVHcloud : usage, pays, lien vers leur politique. YouTube : usage, pays (États-Unis), lien, mais la garantie du transfert n'est pas donnée (« Même cadre de transfert » / « Same transfer framework » sans référent, les deux lignes précédentes disant « aucun transfert »). L'usage d'OVH est incomplet : il achemine aussi l'accusé de réception au visiteur (`specs/landing.arch:29`), non dit dans la liste des services tiers. |
| REQ-LEG-006 Information sans acceptation | should | Conforme | « Vous n'avez rien à accepter : elle vous informe. » (privacy FR et EN, 1er paragraphe). Aucune case ni mention d'acceptation dans le formulaire de contact (`fr/articles/contacts.html`, formulaire lu en ligne), ni dans disclaimer et accueil (grep). |
| REQ-LEG-007 Information des changements | should | Non applicable | Landing n'a ni compte ni utilisateur inscrit (`specs/landing.sysreq:11`). |
| REQ-LEG-008 Mention de droit d'auteur | should | Conforme | « Hephaistox © <span class="copyright-year">…</span> » une fois dans chacun des 32 fichiers ; année écrite par le serveur à l'envoi (`src/landing/copyright.clj:19-22`, `src/landing/endpoints/resource.clj:36-48`, pages d'erreur `default_handler.clj:23-30`) ; cache : `Cache-Control: no-cache` constaté et `Last-Modified` porté au 1er janvier (`copyright.clj:24-35`). En ligne : 2026. Remarques : ordre « Hephaistox © 2026 » et non « © 2026 Hephaistox » ; l'année lit l'horloge système (`LocalDate/now`), pas `landing.clock`. |
| REQ-PRF-001 Accès à la page Performances | should | Conforme | Lien « Performances » / « Performance » vers `articles/about-site.html` dans le pied de page des 32 fichiers (script) ; aussi dans le menu latéral. |
| REQ-PRF-002 Engagements présentés | should | Conforme | Page servie en ligne (FR et EN) : « Ni bandeau ni pisteur » (ni consentement, ni profilage, ni mesure tierce), « Données personnelles » (RGPD, hébergement en France), « Accessibilité » (AA WCAG 2.2), « Sobriété », « Sécurité » (HTTPS, serveur), « Tous les écrans ». Les 7 engagements du socle y sont. |
| REQ-PRF-003 Liste des traceurs | should | Partiel | `lang` et `theme` nommés avec le moment du dépôt et renvoi à la politique. La donnée `contact-draft` (sessionStorage, `contact-form.js:84-96`) n'est pas nommée, alors que la page dit ne déposer « que deux cookies ». |
| REQ-PRF-004 Mesures publiées | should | Partiel | Tableau en ligne : poids, JavaScript, EcoIndex, défauts d'accessibilité, avec seuil (en-têtes) et date (« prises le 11 décembre 2026 par la chaîne de déploiement »), identiques au rapport de la CI. Manquent : le seuil de la disponibilité (99,5 %, REQ-EXP-003) à côté de sa valeur ; toute mesure du code utile (REQ-SOB-004). Les mesures ne portent que sur les 5 pages principales par langue (paramètre REQ-LND-012). |
| REQ-PRF-005 Renvoi aux documents de référence | should | Partiel | Renvois présents pour « Ni bandeau ni pisteur » et « Données personnelles » (privacy.html) et « Accessibilité » (accessibility.html). Aucun renvoi depuis « Sobriété », « Sécurité » et « Tous les écrans » (`fr/articles/about-site.html`, sections correspondantes) ; aucun vers les mentions légales. |
| REQ-PRF-006 Écarts déclarés | should | Partiel | Les 7 dérogations de landing.sysreq (REQ-LND-002, 014, 018 à 022) sont dans « Écarts connus ». Mais une seule (la dernière) dit ce qui est prévu pour y remédier ; et la disponibilité affichée, 98,07 %, sous le seuil de 99,5 % du socle (REQ-EXP-003), n'est pas signalée comme engagement non atteint. |
| REQ-PRF-007 Pas de label non obtenu | must | Conforme | « Le site ne se prévaut d'aucun label ni d'aucune certification. » (`fr/articles/about-site.html:109`, EN :110) ; grep « certifi, label, RGAA, ISO » : aucune autre occurrence ; l'accessibilité est dite « partiellement conforme ». |
| REQ-PRF-008 Page exemplaire | should | Conforme (sous réserve) | Aucune ressource d'un autre site dans la page (script : aucun `src`/feuille de style externe ; CSP servie `default-src 'self'`). Poids : au plus 69 Ko non compressés toutes ressources comprises, 8,6 Ko de JavaScript (calcul sur les fichiers). Réserve : la page n'est pas une page principale (`audit.json`), donc son EcoIndex et son nombre de défauts axe ne sont pas mesurés par la chaîne : non vérifiables statiquement. |
| REQ-PRF-009 Couverture d'une mesure | should | Conforme | En ligne : « 98,07 %, mesuré sur 77 % du temps (128 minute(s) d'indisponibilité) », « la vigie… n'a pas tourné pendant 2007 minute(s) », et colonne « Mesure » par jour (« partielle : 22 % »…). Chiffres cohérents : 8 640 − 2 007 = 6 633 min mesurées (77 %), 128 / 6 633 = 1,93 %. |
| REQ-IMP-001 Mode imprimable | should | Conforme | `resources/public/js/printable.js:15-18` pose la classe `printable` ; `resources/public/css/print.css:53-91` masque pied de page, menu, en-têtes, boutons, `[data-video-consent]`, iframes, et force texte #111 sur fond #fff. `id="footer-section"` présent une fois dans les 32 fichiers ; print.css et printable.js chargés par toutes (test `test/unit/landing/static_pages_test.clj:35`). Rendu non observé dans un navigateur. |
| REQ-IMP-002 Impression d'une page | should | Conforme | `print.css:6-51` : mêmes règles sous `@media print`, sans JavaScript ; `custom.css:401` masque le choix du mode d'affichage. |
| REQ-IMP-003 Sortie du mode imprimable | should | Partiel | La commande existe et rétablit l'affichage (`printable.js:11-22`). Mais elle s'imprime quand on imprime depuis le mode imprimable : `html.printable body .print-exit {display: block !important}` (`print.css:97-98`) l'emporte, par sa spécificité, sur `button {display: none !important}` du bloc `@media print` (`print.css:13`), et aucune règle d'impression ne vise `.print-exit`. En `position: fixed`, elle sortirait sur chaque feuille. Déduit de la cascade CSS, à confirmer par un aperçu avant impression. |
| REQ-SOB-001 Pages publiques sans JavaScript | should | Partiel | Contenu entièrement dans le HTML ; menu mobile par `:target` (`custom.css:318-319`, `menu.js` en-tête) ; langue par liens ; formulaire `action="/contact" method="post"` puis redirection vers `contact-validated.html` (`src/landing/endpoints/contact.clj:73-78, 141-142`), non essayé (pas de POST). Contre-exemple : la vidéo de `fr/articles/rivalis.html:460-466` est un `<button>` sans effet sans JavaScript, et aucun lien direct vers la vidéo n'est proposé. Sans JavaScript, un refus du formulaire rend un corps JSON brut (`endpoints/api_error.clj:25-31`). |
| REQ-SOB-002 Poids d'une page | should | Conforme | CI : 52 à 247 Ko sur les 10 pages principales (seuil 500). Les 32 fichiers : majorant statique (HTML + CSS + JS + toutes les images + polices, non compressés) de 51 à 270 Ko. |
| REQ-SOB-003 Poids du JavaScript | should | Conforme | CI : 7 à 16 Ko. Les 32 fichiers : 4,1 à 18,9 Ko non compressés (8,1 Ko compressés au plus, page contact), seuil 50 Ko. |
| REQ-SOB-004 Code chargé utile | should | Écart | Jamais mesuré : ni `tools/audit.mjs`, ni les workflows, ni la page Performances n'en parlent (grep « coverage, couverture, SOB-004 »), et aucun écart n'est déclaré. Estimation statique, favorable au site (une règle compte dès que ses classes, identifiants et balises existent dans la page ; print.css compté) : 30 à 54 % du CSS utilisé selon la page, sous les 70 %. Le chiffre exact demande l'outil de couverture d'un navigateur. |
| REQ-SOB-005 Score d'écoconception | should | Conforme | Rapport de la CI : A sur 9 pages principales, B (74,9) sur `/fr/articles/rivalis.html`, en clair et en sombre ; seuil B. |
| REQ-SOB-006 Ressources statiques en cache | should | Conforme | Constaté en ligne : `Cache-Control: public, max-age=31536000, immutable` pour `/css/custom.c3a19663.css`, `/js/lang.9a7d1c09.js`, `/images/anthony.f1772ac9.webp` ; police à empreinte (`fa-solid-900.d05ed210.woff2` citée par `solid.7bacfa27.css`) ; page : `no-cache` et `304 Not Modified` sur `If-Modified-Since`. Code : `endpoints/resource.clj:16-33`. |
| REQ-DEP-001 Ressources à jour après un déploiement | must | Partiel | Pages en `no-cache` (constaté sur 4 pages), CSS, JS, images, polices et icônes sous un nom à empreinte (`build.clj:18-160`), `/css/custom.css` sans empreinte : 404. Reste : `manifest.json`, cité par chaque page, et les PDF (`cv_caumond.pdf`) sont servis sous un nom stable avec `Cache-Control: public, max-age=600` (constaté ; `resource.clj:33`) : un navigateur peut garder 10 minutes ceux de la version précédente. |
| REQ-DEP-002 Adresses des pages stables | must | Conforme | Les pages gardent leur nom, seules les ressources portent une empreinte (`build.clj:18-36`) ; sitemap en ligne identique à celui du dépôt ; l'historique git ne montre ni renommage ni suppression d'une page sous `fr/` ou `en/` (historique réécrit en décembre 2026 : horizon court). |
| REQ-REF-001 Une adresse par contenu | must | Conforme | Les 26 pages indexables ont `<link rel="canonical">` égal à leur propre adresse `https://hephaistox.fr/<langue>/…` (script) ; adresses lisibles, sans identifiant de session ; `/` redirige (302 constaté) ; 404, 500 et contact-validated sont en `noindex`. |
| REQ-REF-002 Titre et description de chaque page | must | Conforme | 32 fichiers : `<title>` et `meta description` présents, descriptions toutes différentes. Remarque : le titre « Contacts » est le même pour la page FR et la page EN. |
| REQ-REF-003 Structure des titres | should | Conforme | 32 fichiers : un seul `<h1>`, premier titre, et aucun niveau sauté (script ; ex. projets « 1223432334442332 ») ; test `static_pages_test.clj:77`. |
| REQ-REF-004 Plan du site | should | Conforme | `resources/public/sitemap.xml` : 26 adresses = les 26 pages sans `noindex` (comparaison par script, aucun manque ni surplus), avec leurs versions linguistiques ; servi en ligne (200) et cité par `robots.txt`. |
| REQ-REF-005 Pages privées exclues de l'indexation | must | Non applicable | Landing n'a ni compte ni session : aucune page réservée à un utilisateur connecté. (La vue `/stats` répond 404 sans mot de passe, REQ-LND-018 ; `robots.txt` interdit `/api`.) |
| REQ-REF-006 Une adresse par langue | must | Conforme | Adresses `/fr/…` et `/en/…` ; les 32 fichiers déclarent `hreflang` fr, en et x-default (vers fr) pointant les bonnes adresses (script) ; idem dans le sitemap. |
| REQ-REF-007 Aperçu des liens partagés | should | Conforme | Les 26 pages indexables déclarent `og:image` = `https://hephaistox.fr/images/preview/<langue>.png`. En ligne : fr.png 1200 × 630, 289 863 octets ; en.png 1200 × 630, 292 866 octets (≤ 300 Ko, marge de 7 Ko) ; images regardées : l'accueil actuel, dans chaque langue ; adresse stable (`no-cache`) ; captures du 8 décembre 2026 et workflow mensuel `.github/workflows/previews.yml`. Remarque : 404, 500 et contact-validated (noindex) n'ont pas d'`og:image`. |
| REQ-WAC-001 Accès direct au contenu | must | Conforme | 32 fichiers : `<a class="skip-link" href="#…">` premier élément du `<body>`, cible existante (`#article-content`, `#section-container`, `#content`) ; visible au focus (`custom.css:295-307`) ; test `static_pages_test.clj:46-52`. Remarque : sur les pages d'article, la cible `role="main"` commence par l'en-tête (bouton du menu, langues) avant le `<h1>`. |
| REQ-WAC-002 Zoom non bloqué | must | Conforme | 32 fichiers : viewport exactement `width=device-width,initial-scale=1` (script) ; aucun `user-scalable`, `maximum-scale` ni `touch-action` dans les CSS, JS et pages (grep). |
| REQ-WAC-003 Finalité des champs personnels | must | Conforme | Formulaire de contact FR (en ligne) et EN (dépôt) : `autocomplete` = organization, given-name, family-name, email, tel sur les 5 champs personnels ; champ piège en `off`. Seul formulaire du site. |
| REQ-WAC-004 Couleurs imposées par l'utilisateur | should | Non vérifiable statiquement | Une règle existe (`custom.css:208-212` : bordures des boutons et cartes sous `forced-colors: active`), icônes en police, pas d'image de fond porteuse de sens relevée. Il faudrait afficher chaque page en mode couleurs forcées dans un navigateur (ou l'émuler dans `tools/audit.mjs`, qui ne le fait pas). |
| REQ-WAC-005 Liseurs d'écran sur le web | must | Dérogation déclarée (REQ-LND-002) | `specs/landing.sysreq:17-29` ; test de remplacement `static_pages_test.clj:77` ; dit dans la déclaration (`fr/articles/accessibility.html:87`) et sur la page Performances (« Écarts connus »). |

## Détail des Partiel et Écart

### REQ-LEG-003 — Partiel (must)
- Durée de conservation des journaux du serveur absente de la politique (`fr/articles/privacy.html`, section « Les journaux du serveur » ; idem EN). Les 7 jours ne sont écrits que sur la page Performances et dans EXPLOITATION.md.
- Transfert hors Union européenne : YouTube (États-Unis) est signalé, mais sans sa garantie ; « Même cadre de transfert » / « Same transfer framework » suit deux lignes qui disent « aucun transfert hors de l'Union européenne », et ne désigne donc aucun cadre.
- Le reste est présent dans les deux langues : responsable et contact, finalités et bases légales, données, destinataires, 3 ans pour le formulaire, les six droits et l'adresse où les exercer, CNIL, date de mise à jour.

### REQ-LEG-004 — Partiel (must)
- `resources/public/js/contact-form.js:84-96` écrit et relit `sessionStorage["contact-draft"]` (les champs du formulaire, quand la page périmée est rechargée, REQ-CMP-006). Selon le vocabulaire du socle (`socle_commun.sysreq:7`), c'est un traceur ; il n'est pas listé avec sa finalité et sa durée.
- La politique affirme « Ce sont les seuls cookies du site » : exact pour les cookies (`theme.js:5-14`, `lang.js:15-17`, aucun `Set-Cookie` côté serveur), incomplet pour les traceurs.

### REQ-LEG-005 — Partiel (must)
- YouTube : garantie du transfert manquante (voir REQ-LEG-003).
- OVHcloud : la liste dit qu'il « transporte la notification d'un nouveau contact » ; il achemine aussi l'accusé de réception envoyé au visiteur (`specs/landing.arch:29`, `src/landing/endpoints/contact.clj:65-71`).

### REQ-PRF-003 — Partiel (should)
- Même donnée `contact-draft` non nommée sur la page Performances, qui dit « Il ne dépose que deux cookies ».

### REQ-PRF-004 — Partiel (should)
- Disponibilité publiée (98,07 %) sans son seuil visé (99,5 %, REQ-EXP-003).
- REQ-SOB-004 (code utile) n'a ni valeur, ni seuil, ni date.
- Les cellules du tableau n'ont pas d'unité (elle n'est que dans l'en-tête) : remarque de forme.

### REQ-PRF-005 — Partiel (should)
- Trois engagements sur six sans renvoi : « Sobriété », « Sécurité », « Tous les écrans ». Aucun document de référence ne les détaille aujourd'hui parmi les trois que nomme le socle.

### REQ-PRF-006 — Partiel (should)
- Disponibilité 98,07 % du 5 au 10 décembre 2026 (93,30 % le 7), sous 99,5 % : affichée, mais ni dite hors seuil, ni accompagnée d'un remède.
- Six des sept écarts connus n'indiquent pas ce qui est prévu (base non sauvegardée, liseurs d'écran, vue par mot de passe, journaux, compte d'envoi commun, doublon possible) ; seul le dernier le fait (« Nous y travaillons… »).
- Les écarts relevés par cet audit et non déclarés (REQ-SOB-004 notamment) n'y sont pas.

### REQ-IMP-003 — Partiel (should)
- `print.css:97-98` : `html.printable body .print-exit {display: block !important; position: fixed; …}`.
- `print.css:6-21` (`@media print`) masque `button` et `.print-toggle` avec `!important`, mais un sélecteur de spécificité plus faible : la première règle gagne. Quand l'utilisateur imprime depuis le mode imprimable, le bouton « Quitter la version imprimable » est imprimé.
- Correction attendue : une règle `@media print` visant `.print-exit` avec une spécificité au moins égale.

### REQ-SOB-001 — Partiel (should)
- `fr/articles/rivalis.html:460-466` : le bouton « Cliquez pour charger la vidéo » ne fait rien sans JavaScript (`video-consent.js`), et la page n'offre aucun lien vers la vidéo (seulement vers les conditions de YouTube, ligne 468). La page EN n'a pas de vidéo.
- Formulaire : utilisable sans JavaScript d'après le code (non essayé en ligne). Un envoi refusé rend alors `{"message":"invalid request","fields":[…]}` (`api_error.clj:25-31`) et non une page ; près d'une limite de débit, la preuve de calcul demande JavaScript (`contact-form.js:127-128`).

### REQ-SOB-004 — Écart (should)
- Aucune mesure dans la chaîne (`tools/audit.mjs`, workflows), aucun chiffre publié, aucune dérogation.
- Estimation statique par page (FR) : 404 et 500 37 %, contact-validated 30 %, about-site, accessibility, legal-notice, privacy, hephaistox 44 %, disclaimer 43 %, who-are-we 46 %, contacts 49 %, publications et index 50 %, realisations 51 %, projets et rivalis 54 %. Feuilles les moins utilisées : `w3_colors_flat.css` (5 %), `inline.css` (4 à 44 %, commune à toutes les pages), `fontawesome.css` (22 à 32 %), `w3_schools.css` (31 à 61 %).
- Limite : ce calcul n'est pas l'outil de couverture d'un navigateur ; il surestime plutôt l'usage. Le JavaScript n'a pas été estimé.

### REQ-DEP-001 — Partiel (must)
- `Cache-Control: public, max-age=600` constaté sur `https://hephaistox.fr/manifest.json` et `https://hephaistox.fr/cv_caumond.pdf` (aussi sitemap.xml et robots.txt, sans effet pour un visiteur) : `resource.clj:33` ne met en `no-cache` que html, css, js, polices et images.
- Effet : jusqu'à 10 minutes après un déploiement, un navigateur peut réutiliser le manifeste ou un PDF de la version précédente. Portée faible, mais l'exigence dit « dès sa page suivante ».

## Remarques sans effet sur un verdict

- REQ-LEG-002 : le siège est à Vichy et le RCS indiqué est Clermont-Ferrand ; à vérifier sur l'extrait Kbis (hors référentiel).
- REQ-LEG-008 : ordre « Hephaistox © 2026 » ; année lue sur l'horloge système, pas sur `landing.clock`.
- REQ-PRF : la phrase « État au 11 décembre 2026 » est écrite à la main dans `about-site.html` (les mesures, elles, sont injectées par `build.clj:353-367` et `availability.clj`).
- REQ-REF-002 : titre « Contacts » commun aux deux langues.
- REQ-REF-007 : 404, 500 et contact-validated sans `og:image` ; images à 7 Ko du plafond.
- REQ-WAC-001 : la cible du lien d'évitement inclut l'en-tête de page.
- Mentions légales, section « Données personnelles » : ne cite que trois droits, la politique en cite six.

---

# Audit C — Sécurité du serveur, Sécurité web, Journaux et mesure web

Date : 11 décembre 2026. Dépôt `landing`, branche `la`, commit `1429b84`. Audit en lecture seule.

Méthode :
- lecture du code de `landing` et de la bibliothèque `auto_web` ; le checkout local d'`auto_web` est exactement le sha épinglé dans `deps.edn` (`77a505174b28c3c1ad47300baec0ea476e61e238`, arbre propre) : le code lu est celui qui est livré ;
- lecture des sources de http-kit 2.8.1 et de postal 2.0.5 dans `~/.m2` pour deux points (adresse du client, TLS de l'e-mail) ;
- 18 requêtes GET ou HEAD sur https://hephaistox.fr, espacées de 3 secondes ; aucun POST, aucun test lancé, aucun code exécuté.

Conséquence : tout ce qui touche un POST (formulaire, rapport CSP, erreur JavaScript) est jugé sur le code et sur les tests existants, sans constat sur le site. Les tests cités n'ont pas été relancés.

Abréviations de chemins : `aw/` = `/Users/anthonycaumond/Dev/prod/hephaistox/auto_web/auto_web_clj/` ; les autres chemins sont relatifs à `/Users/anthonycaumond/Dev/prod/hephaistox/landing/`.

## Décompte

| Verdict | Nombre |
|---|---|
| Conforme | 26 |
| Partiel | 10 |
| Écart | 1 |
| Dérogation déclarée | 1 |
| Non applicable | 6 |
| Non vérifiable statiquement | 0 |
| Total | 44 |

Deux verdicts Conforme portent sur un dispositif dont je n'ai pas vu le résultat : REQ-SEC-014 (contrôle des vulnérabilités, non relancé) et REQ-SEC-002 (le refus d'un POST en clair n'a pas pu être constaté sur le site).

## Tableau

### Sécurité du serveur (socle_commun.sysreq)

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-SEC-001 Échanges chiffrés | must | Partiel | Site : TLS 1.1 refusé (curl `--tls-max 1.1`, code 35), TLS 1.2 accepté. Base : `sslMode=REQUIRED` (`src/landing/db.clj:26`). E-mail : `:tls true` (`src/landing/mail.clj:19`) n'active que `mail.smtp.starttls.enable` dans postal 2.0.5 (`postal/support.clj:49`), sans `starttls.required` : le chiffrement est facultatif. |
| REQ-SEC-002 Refus des connexions non chiffrées | must | Conforme | `src/landing/handler.clj:160-174` (403 si `X-Forwarded-Proto: http` et méthode d'écriture) ; test `test/unit/landing/handler_test.clj:322-337`. Site : tout GET en HTTP reçoit un 301 du proxy. Le sort d'un POST en clair n'a pas été constaté (POST interdit). |
| REQ-SEC-003 Contrôle d'accès à chaque requête | must | Conforme | Seule donnée non publique : `/stats`. Mot de passe vérifié à chaque requête, en temps constant (`aw/src/auto_web/ops/stats_view.clj:16-30, 128`) ; test `test/unit/landing/stats_test.clj:95`. Site : `GET /stats` répond 401. Le moyen (mot de passe) relève de la dérogation REQ-LND-018. |
| REQ-SEC-004 Validation et coercition des entrées | must | Partiel | `/contact` : schéma fermé et borné (`src/landing/endpoints/contact.clj:145-180`), test `contact_test.clj:221-237`. `/csp-report` et `/js-error` : pas de schéma, champs inconnus ignorés et non refusés (`csp_report.clj:27-46`, `endpoints/stats.clj:27-40`). |
| REQ-SEC-005 Protection contre les injections | must | Conforme | SQL à paramètres liés (`src/landing/db.clj:38-54`), tests `contact_test.clj:74-99`. En-tête `Location` : gabarit du slug (`handler.clj:37-65`), test `handler_test.clj:85`. Fichiers : appartenance à une liste (`published.clj:28-33`). Journaux : une ligne, 200 caractères (`aw/.../ops/security_events.clj:112-115`). |
| REQ-SEC-006 Limites de taille | must | Conforme | Corps 1 Mo et ligne 8 Ko (`src/landing/web_server.clj:34-35`), en-têtes 16 Ko (`handler.clj:254-269`, test `handler_test.clj:488-500`), champs (`contact.clj:153-180`), rapport CSP 8 Ko (`csp_report.clj:12-14, 52`), erreur JavaScript 2 Ko (`endpoints/stats.clj:20, 31`). |
| REQ-SEC-007 Limites de débit par source | must | Partiel | Adresse : IPv4 entière ou /64 en IPv6, hachée et salée (`aw/.../middleware/rate_limits.clj:89-97`), test `aw/test/auto_web/middleware/rate_limits_test.clj:142-144`. Refus 429 avec `Retry-After` (`rate_limits.clj:297-304`), test `limits_test.clj:10-17`. Réserves : niveau empreinte sans /64 et avec résolution de nom ; confiance dans `X-Forwarded-For` non vérifiable. Détail plus bas. |
| REQ-SEC-008 Durée maximale de traitement | should | Partiel | Aucune interruption imposée : `run-server` sans délai (`web_server.clj:31-36`), aucun middleware de durée. Seuls la base (2 s + 3 s, `db.clj:26-31`) et la sonde SMTP (2 s, `endpoints/health.clj:13`) sont bornés. Le ralentissement peut atteindre 8 s, contre 2 s annoncés par REQ-LND-007. Détail plus bas. |
| REQ-SEC-009 Nouvelle session à la connexion | must | Non applicable | Pas de compte ni de session (REQ-LND-001) ; aucun `Set-Cookie` dans les réponses constatées. |
| REQ-SEC-010 Invalidation de la session côté serveur | must | Non applicable | Pas de session. |
| REQ-SEC-011 Erreurs sans détail interne | must | Conforme | `endpoints/api_error.clj:25-44`, `endpoints/default_handler.clj:62-70` ; tests `contact_test.clj:134-148`, `default_handler_test.clj:33-45`. Site : pages 404 et 405 sans trace ni version. Remarques : en-tête `Server: http-kit` sur chaque réponse (nom, sans version) ; `/ping` garde le gestionnaire d'exception par défaut de reitit (`endpoints/ping.clj:28`), qui renverrait la classe Java d'une exception. |
| REQ-SEC-012 Aucun secret exposé | must | Conforme | Aucun secret dans l'arbre suivi (recherche de mots de passe, jetons, clés privées : rien). Secrets lus de l'environnement (`config.clj`, `db.clj:10-14`, `mail.clj:15-18`) ; `.clever.json` ignoré (`.gitignore`). L'historique n'a pas été fouillé pour les secrets. |
| REQ-SEC-021 Valeurs de production hors d'un dépôt public | should | Partiel | Arbre courant propre : adresse de la dans la variable `LA_URL` (`.github/workflows/deploy.yml:81`), limites par `LANDING_LIMITS`. Mais l'historique de `origin/main` contient encore des adresses `app-….cleverapps.io` portant des identifiants d'application Clever. Détail plus bas. |
| REQ-SEC-013 Journal des événements de sécurité | must | Partiel | Journal structuré (`aw/.../ops/security_events.clj:117-151`), test `security_test.clj:29-58`. La source journalisée est falsifiable par le client et plusieurs refus ne sont pas journalisés. Détail plus bas. |
| REQ-SEC-014 Pas de dépendance vulnérable | should | Conforme | `bb vulns` à chaque commit (`.github/workflows/vulnerabilities.yml:41`) et avant la production (`deploy.yml:65`) ; `vulns-ignore.edn` vide. Résultat du contrôle non constaté (rien n'a été lancé). |
| REQ-SEC-015 Limites par cible | must | Partiel | Pas de compte, mais `/stats` est un point d'entrée d'authentification par mot de passe : sa seule limite est par adresse, 10 par minute (`src/landing/limits.clj:58-61`), sans plafond toutes sources confondues. |
| REQ-SEC-016 Limite globale par point d'entrée | should | Partiel | Capacité globale pour `/ping`, `/health`, `/contact`, `/js-error`, `/csp-report` (`limits.clj:42-99`), test `aw/.../rate_limits_test.clj:81`. Aucune pour `/stats`, `/vigie`, `/api` ni les pages. |
| REQ-SEC-017 Ralentissement avant le refus | should | Conforme | Seuil à 80 % et délai croissant jusqu'à 2 s (`aw/.../rate_limits.clj:167, 206-211, 385`), test `rate_limits_test.clj:54`. Remarque : pour une petite limite les seuils se confondent (2 demandes en 6 s : ralentissement et preuve dès la 2e). |
| REQ-SEC-018 Preuve de calcul avant le refus | should | Conforme | Seuil à 90 %, défi signé par le serveur, réponse à usage unique, délai pour un client sans JavaScript (`aw/.../rate_limits.clj:168, 205, 263-291, 361-384`) ; `resources/public/js/proof.js` ; tests `rate_limits_test.clj:108-135, 163`. Réserve : voir « Observations ». |
| REQ-SEC-019 Données de limitation réservées à la sécurité | must | Partiel | Compteurs en mémoire, clés hachées et salées, balayés à la fin de leur fenêtre (`aw/.../rate_limits.clj:79, 89-97, 238-246, 347-349`), test `rate_limits_test.clj:147`. Mais le plafond de l'accusé de réception garde l'adresse e-mail en clair, sans effacement garanti (`contact.clj:50-63`). |
| REQ-SEC-020 Exploitants habilités | must | Dérogation déclarée | REQ-LND-018 (vue réservée ouverte par un mot de passe). |

### Sécurité web (socle_web.sysreq)

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-SWB-001 Redirection vers HTTPS | must | Conforme | Site : `http://hephaistox.fr/fr/articles/contacts.html?x=1` répond 301 vers la même adresse en HTTPS, paramètres gardés (proxy de l'hébergeur). Contrôlé à chaque promotion (`deploy.yml:93-97`). |
| REQ-SWB-002 HTTPS imposé aux visites suivantes | must | Partiel | `Strict-Transport-Security: max-age=31536000` constaté sur hephaistox.fr (`handler.clj:153-154`). Absent de la redirection de `www.hephaistox.fr` (constaté : aucun en-tête de sécurité), donc des sept autres noms du site. Détail plus bas. |
| REQ-SWB-003 Jeton anti-falsification | must | Non applicable | Pas d'utilisateur connecté ; REQ-SWB-016 protège seul les écritures. |
| REQ-SWB-004 Attributs des cookies | must | Conforme | `lang` : `SameSite=Lax; Secure` (`resources/public/js/lang.js:15, 17`) ; `theme` : idem (`resources/public/js/theme.js:11, 14`). Le serveur n'en dépose aucun (aucun `Set-Cookie` constaté ; test `handler_test.clj:249`). Pas de cookie de session. Aucun test n'exécute ces scripts. |
| REQ-SWB-005 Politique de sécurité du contenu | must | Conforme | En-tête constaté sur les pages, 404 comprise : `script-src 'self'`, `style-src 'self'`, cadre YouTube sans cookie seul (`handler.clj:109-115`), test `handler_test.clj:93-119`. Page d'accueil servie : aucun attribut `style=` ni gestionnaire en ligne ; le seul script en ligne est un bloc de données `application/ld+json`. |
| REQ-SWB-006 Données affichées comme du texte | must | Conforme | Vue réservée : tout passe par `esc` (`aw/.../ops/stats_view.clj:32-61`). Scripts : `textContent` seulement (`contact-form.js:45, 78, 109`), aucun `innerHTML`. E-mails en texte brut. |
| REQ-SWB-007 Pas d'affichage dans un cadre | must | Conforme | Constaté : `X-Frame-Options: DENY` et `frame-ancestors 'none'` (`handler.clj:114, 149`). |
| REQ-SWB-008 Scripts et styles servis par l'application | should | Conforme | Tous les `<script src>` et feuilles de style des pages sont locaux (recherche dans `resources/public/fr` et `en` : aucune adresse externe) ; page d'accueil servie : `/js/*.js` seulement. |
| REQ-SWB-009 Pas de jeton dans les adresses ni le stockage | must | Conforme | Aucun jeton d'authentification. `sessionStorage` ne garde que le brouillon du formulaire (`contact-form.js:84-97`) ; mot de passe de `/stats` et jeton de la vigie voyagent en en-tête. |
| REQ-SWB-010 Adresse transmise aux autres sites | should | Conforme | Constaté : `Referrer-Policy: strict-origin-when-cross-origin` (`handler.clj:148`). |
| REQ-SWB-011 Redirections limitées aux adresses autorisées | must | Écart | `wrap-strip-trailing-slash` renvoie dans `Location` le chemin reçu sans son `/` final (`handler.clj:246-250`) : `GET //exemple.org/` donnerait `Location: //exemple.org`, adresse d'un autre site. Lu dans le code, non essayé sur le site. Détail plus bas. |
| REQ-SWB-012 Type des ressources imposé | should | Conforme | Constaté : `X-Content-Type-Options: nosniff` ; `Content-Type: text/javascript` pour `/js/theme.d3877f77.js`, `text/html` pour les pages. Test `handler_test.clj:269-279`. |
| REQ-SWB-013 Fonctions du navigateur désactivées | could | Conforme | Constaté : `Permissions-Policy` (caméra, micro, géolocalisation, paiement, USB… fermés) ; `handler.clj:117-134`, test `handler_test.clj:114`. |
| REQ-SWB-014 Fichiers explicitement publiés | must | Conforme | Constaté : `/.git/config`, `/deps.edn` et `/css` répondent la page 404 ; `/api/swagger.json` 404 en production. `published.clj:28-33`, `endpoints/resource.clj:116` ; test `handler_test.clj:465-473`. |
| REQ-SWB-015 Ouvrir un lien d'e-mail ne déclenche rien | must | Non applicable | Aucun e-mail du site ne porte de lien à jeton : l'accusé de réception est un texte fixe (`contact.clj:25-43`). |
| REQ-SWB-016 Écritures venues d'un autre site refusées | must | Conforme | `Sec-Fetch-Site` puis `Origin` comparé à `Host` (`handler.clj:176-207`) ; test `handler_test.clj:339-365` (cross-site, autre origine, `null`). |
| REQ-SWB-017 Piège à robots | should | Conforme | Champ `check_field` sous `aria-hidden="true"`, `tabindex="-1"`, hors écran (`resources/public/fr/articles/contacts.html:107-109`, `resources/public/css/inline.css:31`) ; refus sans enregistrement (`contact.clj:140-143`) ; test `contact_test.clj:120`. |
| REQ-SWB-018 Envoi d'un formulaire qui n'aboutit pas | should | Conforme | 8 s, une reprise, saisie gardée (le formulaire n'est vidé qu'au succès), message renvoyant à l'e-mail (`contact-form.js:119-147, 189, 202-209`) ; adresse sur la page (`contacts.html:82`). Sans test automatique (`specs/sysreq-gaps.report`). La prémisse « le serveur a répondu avant » n'est pas tenue : voir REQ-SEC-008. |
| REQ-SWB-019 Accusé de réception d'un formulaire public | must | Conforme | Texte fixe, une fois par adresse et par 24 h (`contact.clj:25-71`) ; test `contact_test.clj:239-257`. Réserve : plafond en mémoire, perdu à chaque redémarrage. |

### Journaux et mesure web (socle_web.sysreq)

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-JRW-001 Provenance des visites | should | Conforme | Domaine d'origine seul, par jour (`aw/.../ops/stats.clj:39-49, 88-91`) ; test `stats_test.clj:51-63`. |
| REQ-JRW-002 Violations de la politique de contenu | must | Conforme | Inscrites au journal de sécurité avec directive, ressource et page (`csp_report.clj:48-62`), limitées à 20 par minute et par adresse (`limits.clj:91-99`) ; tests `csp_report_test.clj:17-49`. Réserves : validation partielle (REQ-SEC-004) ; le détail est recoupé à 200 caractères en tout, la page, écrite en dernier, peut disparaître (`aw/.../security_events.clj:112-115, 134`). |
| REQ-JRW-003 Robots comptés à part | should | Conforme | `aw/.../ops/stats.clj:30-37, 87` ; test `stats_test.clj:54`. |
| REQ-JRW-004 Erreurs dans le navigateur | should | Conforme | `resources/public/js/errors.js` (chemin et message, 3 au plus), `endpoints/stats.clj:27-40` ; test `stats_test.clj:65`. |
| REQ-JRW-005 Alerte des erreurs dans le navigateur | should | Conforme | `aw/.../ops/js_errors.clj:38-116`, `src/landing/js_errors.clj` ; test `js_errors_test.clj:26` ; essai dans un vrai navigateur (`.github/workflows/audit.yml:63`). |

## Détail des Partiel et Écart

### REQ-SWB-011 (must) — Écart : redirection vers un autre site

`src/landing/handler.clj:246-250` : pour un GET dont le chemin finit par `/`, le site répond 301 avec, dans `Location`, le chemin reçu privé de ses `/` finaux. Un chemin qui commence par deux barres, `//exemple.org/`, devient `Location: //exemple.org`, qu'un navigateur lit comme l'adresse d'un autre site. Un lien `https://hephaistox.fr//site-malveillant/` enverrait donc le visiteur ailleurs, sous le nom d'Hephaistox.

Je l'ai lu dans le code, pas essayé sur le site : il reste à vérifier que le proxy de l'hébergeur ne réécrit pas ce chemin avant le serveur. Aucun test ne couvre ce cas (`handler_test.clj:382` ne teste qu'un chemin ordinaire). Correction possible : refuser un chemin qui commence par `//`, ou ne rediriger que vers un chemin commençant par une seule barre.

### REQ-SEC-013 (must) — Partiel : source falsifiable, refus non journalisés

1. La source d'un événement est le hachage de `:remote-addr` (`aw/.../ops/security_events.clj:127`). Sous http-kit 2.8.1, `:remote-addr` est la **première** valeur de `X-Forwarded-For` (`org/httpkit/server/HttpRequest.java:60-69`), celle que le client écrit lui-même. Un attaquant qui change cet en-tête à chaque requête apparaît comme autant de sources : la phrase « réparties sur N sources » de l'alerte (`security_events.clj:99-109`) est faussée, et la source du journal n'est pas celle que compte la limite de débit (qui prend la dernière adresse publique, `rate_limits.clj:50-62`).
2. Refus sans événement :
   - écriture en clair refusée 403 (`handler.clj:171-173`) ;
   - corps de plus de 1 Mo et ligne d'en-tête de plus de 8 Ko : http-kit répond 413 ou 414 avant d'appeler le serveur (`org/httpkit/server/HttpServer.java:246-253`), `wrap-security-events` ne les voit pas ;
   - rapport CSP ou erreur JavaScript illisible, refusé 400 (`csp_report.clj:61`, `endpoints/stats.clj:39`) ;
   - preuve de calcul fausse (l'option `:on-proof` n'est pas branchée, `limits.clj:124-132`).

### REQ-SEC-008 (should) — Partiel : aucune interruption, budget dépassé

- Rien n'interrompt une requête trop longue : ni option de http-kit (`web_server.clj:31-36`), ni middleware.
- Le ralentissement près d'une limite n'est pas borné à 2 s : un client sans preuve de calcul attend `max-delay-ms + delay-ms`, jusqu'à 4 s (`aw/.../rate_limits.clj:384`), et deux limiteurs s'enchaînent, empreinte puis adresse (`limits.clj:153-155`) : jusqu'à 8 s. Avec 5 s de base, une demande de contact peut durer 13 s.
- REQ-LND-007 promet « moins de 7 secondes » et « au plus 2 secondes » de ralentissement ; la page abandonne à 8 s (`contact-form.js:122`). La justification de REQ-SWB-018 (« le serveur a répondu, ou abandonné, avant que la page ne retente ») ne tient donc pas dans ce cas.

### REQ-SEC-007 (must) — Partiel : niveau empreinte et confiance dans le proxy

- Le niveau empreinte passe à `source-key` la chaîne « adresse|navigateur|langue » (`rate_limits.clj:64-71, 343`). `InetAddress/getByName` (`rate_limits.clj:94`) ne reconnaît pas une adresse : le /64 n'est pas appliqué à ce niveau (un abonné IPv6 qui change d'adresse dans son préfixe y échappe ; le niveau adresse, cinq fois plus large, le retient).
- Ce même appel, sur une chaîne qui n'est pas une adresse, demande une résolution de nom au système, avec un texte que le client choisit (son `User-Agent`), à chaque requête. Coût et délai non mesurés : à vérifier en exécution, et à éviter en hachant la chaîne directement.
- L'adresse retenue est la dernière adresse publique de `X-Forwarded-For` (`rate_limits.clj:50-62`, tests `limits_test.clj:18-29`, `rate_limits_test.clj:137-141`). C'est juste si le proxy de l'hébergeur ajoute toujours l'adresse qu'il voit en dernier et si le serveur n'est joignable que par lui : je n'ai pas pu le vérifier.
- Écarts déclarés par REQ-LND-011 et non comptés ici : 50 requêtes par seconde par empreinte au lieu de 20, empreinte sans celle de la connexion chiffrée.

### REQ-SWB-002 (must) — Partiel : pas de HSTS sur les autres noms du site

`wrap-canonical-host` et `wrap-strip-trailing-slash` sont placés à l'extérieur de `wrap-security-headers` (`handler.clj:278-288`) : leurs redirections partent sans en-tête de sécurité. Constaté : `HEAD https://www.hephaistox.fr/fr/index.html` répond 301 sans `Strict-Transport-Security`. HSTS vaut par nom et la politique n'a pas `includeSubDomains` : un visiteur qui tape `www.hephaistox.fr`, `hephaistox.com` ou `caumond.fr` n'est jamais tenu à HTTPS pour ce nom. Le commentaire `handler.clj:276` (« every response carries them ») est faux.

Même cause : les réponses 403, 429 et 431 partent sans `nosniff` ni CSP (sans effet pratique, ce sont des textes courts).

### REQ-SEC-001 (must) — Partiel : chiffrement de l'e-mail facultatif

`mail.clj:19` passe `:tls true`, que postal traduit en `mail.smtp.starttls.enable` seul (`postal/support.clj:49`). Si le serveur de mail n'annonce pas STARTTLS (panne, ou interception qui retire l'annonce), JavaMail continue en clair : identifiants du compte et demande de contact transitent alors sans chiffrement. `:starttls.required true` existe dans postal (`support.clj:40`) et n'est pas posé. Le site et la base sont conformes.

### REQ-SEC-004 (must) — Partiel : deux entrées sans schéma

`/csp-report` et `/js-error` lisent du JSON sans schéma : un champ non prévu est ignoré au lieu d'être refusé, les types ne sont pas vérifiés. Exemple : `{"csp-report":"x"}` produit `[nil]` (`csp_report.clj:33-41`), donc une réponse 204 et un événement « directive: null ». Les valeurs gardées sont bien nettoyées et recoupées (test `csp_report_test.clj:44-49`). `/vigie` prend un corps libre, recoupé à 200 caractères, derrière son jeton.

### REQ-SEC-019 (must) — Partiel : adresse e-mail gardée en clair

Le plafond de l'accusé de réception (`contact.clj:50-63`) garde l'adresse e-mail du visiteur en clair en mémoire. Elle n'est effacée qu'à la demande de contact suivante : sans autre demande, elle reste au-delà de 24 heures, jusqu'au redémarrage. L'exigence vise « adresses, empreintes et compteurs servant aux limites » ; si l'on n'y lit que l'adresse IP, ce point devient une simple remarque. Pour l'adresse IP et l'empreinte, le site est conforme.

### REQ-SEC-021 (should) — Partiel : identifiants de l'hébergeur dans l'historique

- `git log origin/main -S"cleverapps.io/"` trouve encore `https://app-e8b6e958-….cleverapps.io/all-kind-of-checks` (retiré par le commit `99bfc28`, fichier `src/landing/admin.cljs`, à côté de l'entrée « Production »), et deux autres adresses `app-….cleverapps.io` dans `79ae1fb`. Ce sont des identifiants d'application Clever, et l'adresse d'un environnement hors production. La réécriture du 5 décembre a visiblement manqué la forme à tirets. Je n'ai pas pu vérifier si ces applications existent encore.
- Les seuils d'alerte sont publiés (`security.clj:10-27`, REQ-LND-010) ; leur remplacement en production par `LANDING_ALERT_THRESHOLDS` n'est pas vérifiable d'ici. Idem pour `LANDING_LIMITS`.
- La difficulté de la preuve (16 bits), le délai maximal (2 s) et les seuils 80 % / 90 % sont fixes dans le code public et en vigueur tels quels.

### REQ-SEC-015 (must) — Partiel : mot de passe de /stats sans plafond toutes sources

`/stats` n'a qu'une limite par adresse, 10 essais par minute (`limits.clj:58-61`). Des essais venus de nombreuses adresses ne sont arrêtés par rien ; seule l'alerte à 10 refus en 10 minutes les signale (`security.clj:26-27`). REQ-LND-018 dit « les essais sont bornés » sans écarter REQ-SEC-015. Si l'on juge l'exigence réservée aux comptes, elle devient non applicable.

### REQ-SEC-016 (should) — Partiel : capacité non déclarée partout

Pas de règle `:scope :global` pour `/stats`, `/vigie` (hors vigie reconnue), `/api` ni les pages et fichiers (`limits.clj:33-104`). L'exigence veut que chaque point d'entrée déclare sa capacité.

## Observations hors verdict

- **Preuve de calcul à deux niveaux** : chaque limiteur signe ses défis avec son propre secret (`rate_limits.clj:337`). Si l'adresse et l'empreinte demandent une preuve en même temps, la preuve acceptée par l'un est refusée par l'autre ; `proof.js` ne recalcule qu'une fois (`proof.js:36-39`) et le formulaire affiche une erreur générique. Cas rare (plus de 270 requêtes par minute et un second envoi en 6 s).
- **REQ-JRN-004 (hors lot)** : rien dans le code n'écrit l'e-mail ou le message d'un visiteur au journal (événements : sorte, source hachée, méthode, chemin, noms de champs). À vérifier en exécution : ce que la bibliothèque `safely` journalise quand l'envoi d'un accusé échoue (`mail.clj:34-45`), l'exception de JavaMail pouvant citer l'adresse du destinataire.
- **`HEAD /`** répond 405 (constaté) : la route n'accepte que GET (`handler.clj:25`).
- **Ralentissement global** : au-delà de 80 % d'une capacité globale, tous les visiteurs sont ralentis (`rate_limits.clj:206`), par exemple après 80 demandes de contact dans l'heure.

---

# Audit de conformité de landing au socle commun — lot D

Lot : Testabilité (REQ-TST-001 à 007), Compatibilité entre versions (REQ-CMP-001 à 009), Journaux et mesure
(REQ-JRN-001 à 013), Exploitation (REQ-EXP-001 à 011). 40 exigences.

Méthode : lecture seule du dépôt `landing` (branche `la`, commit 1429b84) et de la bibliothèque `auto_web` au
sha épinglé 77a5051 (le checkout local est exactement ce sha, sans modification) ; `auto_core` au sha 0182057 ;
bibliothèque `safely` 1.0.0 et `http-kit` lues dans le cache Maven local. Quatre requêtes GET vers
https://hephaistox.fr (`/ping`, `/health`, page Performances, une image). Aucun test ni serveur lancé, aucune
console d'hébergeur consultée.

Chemins : `landing/` = `/Users/anthonycaumond/Dev/prod/hephaistox/landing/`, `auto_web/` =
`/Users/anthonycaumond/Dev/prod/hephaistox/auto_web/auto_web_clj/src/auto_web/`.

## Décompte

| Verdict | Nombre |
|---|---|
| Conforme | 12 |
| Partiel | 14 |
| Écart | 2 |
| Dérogation déclarée | 4 |
| Non applicable | 3 |
| Non vérifiable statiquement | 5 |

## Tableau

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-TST-001 Environnement la séparé | must | **Partiel** | Application et base propres à la : déclaré dans `EXPLOITATION.md:11-14` (non vérifié dans la console). Compte d'envoi partagé : dérogation REQ-LND-020. **Non couvert par la dérogation** : le secret de la vigie est le même pour la production et la (`EXPLOITATION.md:70-71` : une seule variable `VIGIE_REQUEST_TOKEN` côté vigie, comparée à `LANDING_VIGIE_TOKEN` « production et la »). Valeurs réelles des autres secrets (`LANDING_STATS_PASSWORD`, base) : console de l'hébergeur. |
| REQ-TST-002 Pas de données personnelles réelles sur la | must | Non vérifiable statiquement | `EXPLOITATION.md:14` déclare « aucune donnée réelle » ; aucun script de copie de la production dans le dépôt. Mais REQ-LND-020 (`specs/landing.sysreq:233-234`) dit qu'on saisit sur la sa propre adresse : une vraie adresse entre donc dans la base de la. Il faudrait lire la table CONTACTS de la. |
| REQ-TST-003 Aucun envoi réel depuis la | must | Dérogation déclarée | REQ-LND-020 (`specs/landing.sysreq:226-236`) : la envoie les mêmes e-mails que la production. Couvre tout l'écart (notification, accusé, alertes ; destinataire fixe `src/landing/mail.clj:23`). Réserve : rien n'empêche un tiers qui connaît l'adresse de la d'y faire partir un accusé vers une adresse quelconque ; la dérogation suppose qu'« on ne saisit que la sienne ». |
| REQ-TST-004 Services externes simulables | should | **Partiel** | Base : `MYSQL_ADDON_*` (`src/landing/db.clj:10-14`). Mail : `SMTP_HOST`/`SMTP_PORT` (`src/landing/mail.clj:15-16`). **Non remplaçable** : la source de la disponibilité, adresse écrite dans le code (`src/landing/availability.clj:23-26`). Le destinataire des alertes est écrit dans le code (`mail.clj:23`). Pas de test. |
| REQ-TST-005 Horloge réglable sur la | should | **Écart** | `src/landing/clock.clj:5` : `System/currentTimeMillis`, aucun réglage ; l'horloge ne se fixe que par `with-redefs` dans les tests (`test/unit/landing/limits_test.clj:31-39`). Sur la, impossible de fixer ou d'avancer l'heure. Lectures du temps hors `landing.clock` : `copyright.clj:17`, `availability.clj:230`, `db.clj:124` (`now()` de la base), périodes des tâches (`retention.clj:41`, `vigie.clj:71-75`, `stats.clj:117-121`). |
| REQ-TST-006 Valeurs chiffrées réglables | should | **Partiel** | Réglables : limites de débit, seuils d'alerte et leur fenêtre, reprises du mail, conservation, silence vigie, erreurs JS par heure, délais de base (`src/landing/config.clj:7-25` ; tests `security_test.clj:19`, `retention_test.clj:18`). Non réglables : liste détaillée plus bas (16 valeurs). |
| REQ-TST-007 État de santé | should | Conforme | `src/landing/endpoints/health.clj:15-32`, `auto_web/ops/health.clj:30-49` ; test `test/unit/landing/endpoints/health_test.clj:20-32`. Constaté en production : `GET /health` → 200 `{"database":"ok","smtp":"ok"}`. |
| REQ-CMP-001 État conservé en base | must | **Partiel** | Dérogation REQ-LND-021 pour la seule clé d'envoi (`contact.clj:85`). Non couverts : accusés des 24 h (`contact.clj:50`), compteurs de débit (`auto_web/middleware/rate_limits.clj:338-340`), événements de sécurité et heure de la dernière alerte (`auto_web/ops/security_events.clj:31-32`), état des alertes JS (`auto_web/ops/js_errors.clj:99`), dernier pouls et état d'alerte de la vigie (`vigie.clj:31-37`), comptes non encore écrits (`stats.clj:38`). Détail plus bas. |
| REQ-CMP-002 Déploiement sans interruption | must | Non vérifiable statiquement | Côté serveur : arrêt qui laisse finir les requêtes (`server.clj:18-20`, `web_server.clj:39-45`, 6 s alors que REQ-LND-007 dit 7 s), démarrage refusé sans base (`server.clj:22-26`, `db.clj:130-134`). Le remplacement d'instance sans coupure dépend de Clever (nombre d'instances, bascule) : console de l'hébergeur. Aucun test. Indice : la vigie mesure 6 à 12 minutes d'indisponibilité par jour du 8 au 10 décembre (page Performances), cause non établie. |
| REQ-CMP-003 Deux versions sur la même base | must | Conforme | Migrations qui ajoutent seulement, rejouables (`src/landing/db.clj:60-98`, `111-128`) ; test `test/unit/landing/db_test.clj:7-24`. |
| REQ-CMP-004 Lecture des anciens formats | must | Conforme | Le serveur ne relit jamais CONTACTS (INSERT `db.clj:46-54`, DELETE `retention.clj:22`) ; STATS a un seul format (`db.clj:84-92`) ; la colonne MESSAGE est facultative (`db.clj:93-98`). Pas de test propre. |
| REQ-CMP-005 Retour à la version précédente | must | Conforme | Aucune migration ne retire ni ne rétrécit (`db_test.clj:10-14`) ; la version précédente ignore une migration inconnue déjà appliquée (`db.clj:106-109`). Non éprouvé par un vrai retour arrière. |
| REQ-CMP-006 Client d'une version antérieure | should | Conforme | Champ inconnu refusé et nommé (`contact.clj:145-148`, test `contact_test.clj:221-227`) ; la page dit qu'elle est périmée et garde la saisie (`resources/public/js/contact-form.js:82-117`, `174-188`) ; ancien champ `adress` encore lu (`contact.clj:175-176`, test `contact_test.clj:124`). Le script de la page n'a pas de test automatique. |
| REQ-CMP-007 Demande exécutée une seule fois | must | **Partiel** | Clé d'idempotence : `contact.clj:87-99`, `106-111` ; tests `contact_test.clj:169-190`, `192-213`, `215`. Limite déclarée : REQ-LND-021 (redémarrage, seconde instance). Non couvert : sans JavaScript ou sans `crypto.randomUUID`, aucune clé (`contact-form.js:70-73`, `contact.clj:141`, test `contact_test.clj:185`) : deux envois du même formulaire font deux lignes et deux e-mails. |
| REQ-CMP-008 Tâche automatique sans doublon | must | **Partiel** | Sans doublon : purge (DELETE, `retention.clj:22`), écriture des comptes (ajout, `stats.clj:66-68`). Avec doublon ou erreur à plusieurs instances : surveillance de la vigie, alertes de sécurité, alertes JS, accusé de réception (états par instance). Détail plus bas. Aucun test à deux instances. |
| REQ-CMP-009 Action interrompue | must | **Partiel** | L'INSERT est seul et atomique, la clé est rendue s'il échoue (`contact.clj:112-115`, test `contact_test.clj:192-213`). Mais notification et accusé partent dans des `future` en mémoire (`contact.clj:117-128`) : un arrêt après l'INSERT les perd, rien en base ne dit qu'une demande n'a pas été notifiée, rien ne la rejoue. |
| REQ-JRN-001 Journal des actions des utilisateurs connectés | must | Non applicable | Pas de compte ni de connexion (REQ-LND-001, `specs/landing.sysreq:11-12`). |
| REQ-JRN-002 Fréquentation anonyme | must | **Partiel** | Comptes par jour, page, code et temps, sans identifiant : `src/landing/stats.clj:26-55`, `auto_web/ops/stats.clj:69-92` ; test `stats_test.clj:36-63`. Manquent : les refus de débit (429), non comptés (`handler.clj:291-294`) ; `/vigie` compté sous « (inconnu) » (`stats.clj:16-18`) ; `/stats` jamais compté (`stats.clj:57-60`). |
| REQ-JRN-003 Consultations non rattachées aux personnes | must | Conforme | Ni session ni identifiant ; test `stats_test.clj:61`. Réserve : les journaux d'accès de l'hébergeur gardent 7 jours chaque requête avec son origine (`EXPLOITATION.md:41-42`). |
| REQ-JRN-004 Contenu exclu des journaux | must | **Partiel** | Aucun appel de journal n'écrit un champ du formulaire (aucun journal dans `contact.clj`). Mais : contenu du rapport CSP écrit dans le journal (`csp_report.clj:53-60`), en-tête `Origin` (`handler.clj:203`), messages d'exception du serveur de mail journalisés par `safely` (`mail.clj:34-45`), messages d'exception SQL (`api_error.clj:35`). Détail plus bas. |
| REQ-JRN-005 Durée de conservation des journaux | must | Non vérifiable statiquement | Pas de journal des actions. Journal de sécurité = journaux de l'hébergeur, 7 jours selon `EXPLOITATION.md:41-44` ; à constater dans la console Clever. |
| REQ-JRN-006 Usage limité des journaux | must | Conforme | Par absence : aucun code ne relit les journaux (sortie console seule, `resources/log4j2.properties:5-12`) ; aucune publicité ni recommandation dans le dépôt. |
| REQ-JRN-007 Accès aux journaux | must | **Partiel** | Lecture réservée aux membres de l'organisation Clever (`EXPLOITATION.md:45-46`, déclaratif, droits par rôle non documentés). Le traçage de chaque accès n'est établi nulle part et aucune dérogation ne le couvre (REQ-LND-019 ne vise que REQ-JRN-008). |
| REQ-JRN-008 Journaux infalsifiables | must | Dérogation déclarée | REQ-LND-019 (`specs/landing.sysreq:216-224`, `EXPLOITATION.md:47-49`). Couvre tout l'écart. |
| REQ-JRN-009 Droit d'accès à ses traces | must | Non applicable | Pas de compte ; les journaux du site ne portent qu'une empreinte salée oubliée au redémarrage (`auto_web/ops/security_events.clj:28-43`). Réserve : journaux d'accès de l'hébergeur (adresse IP, 7 jours). |
| REQ-JRN-010 Journaux et suppression du compte | must | Non applicable | Pas de compte. |
| REQ-JRN-011 Alerte de sécurité | must | Conforme | `auto_web/ops/security_events.clj:65-72`, `146-151` ; seuils `src/landing/security.clj:10-39` ; test `security_test.clj:12-21`, `29`. Une alerte par heure et par sorte, en mémoire. |
| REQ-JRN-013 Contenu de l'alerte | should | **Partiel** | Nombre, seuil, répartition, part d'une même source, aucune source nommée : `auto_web/ops/security_events.clj:74-110`. Mais la répartition n'a de sens que pour les refus de débit, et la source est calculée sur une adresse que le client choisit. Détail plus bas. Pas de test du texte dans landing. |
| REQ-JRN-012 Consultation de la mesure | should | **Partiel** | Vue réservée de la fréquentation par page et point d'entrée : `auto_web/ops/stats_view.clj:63-95`, `src/landing/endpoints/stats.clj:51-55` ; test `stats_test.clj:95-110`. Les événements de sécurité n'y figurent pas : ils ne se lisent que dans les journaux de l'hébergeur (7 jours) et les alertes ; les refus de débit ne sont pas comptés. |
| REQ-EXP-001 Hébergement dans l'UE | should | Non vérifiable statiquement | Déclaré : zone `par`, mail OVH France (`EXPLOITATION.md:9-20` ; défaut `mail.clj:15`). La zone réelle et la valeur de `SMTP_HOST` en production sont dans la console Clever. |
| REQ-EXP-002 Licence des ressources livrées | must | **Partiel** | `ASSETS.md:9-24`. Absents de la liste : `cv_caumond.pdf`, `apple-touch-icon.png`, `favicon-16x16.png`, `favicon-32x32.png`, `icon-192.png`, `icon-512.png`, `css/w3_schools.css` et `css/w3_colors_flat.css` (W3.CSS, œuvre de tiers). Tout ce que la liste nomme existe. |
| REQ-EXP-003 Disponibilité | should | **Écart** | Mesure publiée sur la page Performances de la production : 98,07 % du 5 au 10 décembre 2026, sur 77 % du temps mesuré, 128 minutes d'indisponibilité ; sous les 99,5 %. Pas encore un mois complet de mesure. |
| REQ-EXP-008 Surveillance indépendante | should | Non vérifiable statiquement | Déclaré : la vigie tourne sur un ordinateur de l'exploitant, hors de Clever (`EXPLOITATION.md:55-56`) ; son code est dans un autre dépôt. Constaté : elle n'a pas tourné 23 % du temps du 5 au 10 décembre. |
| REQ-EXP-009 Sonde de disponibilité | must | Conforme | Contenu fixe, aucune donnée lue : `src/landing/endpoints/ping.clj:9-15` ; limite 3 en 7 s par adresse : `limits.clj:38-46` ; tests `ping_test.clj:6-11`, `limits_test.clj:10-16`. Constaté : `GET /ping` → 200 `pong`. Chaque appel ajoute à un compteur anonyme (REQ-JRN-002). |
| REQ-EXP-010 Surveillance surveillée | should | Conforme | `src/landing/vigie.clj:55-76`, `auto_web/ops/vigie.clj:52-102` ; test `vigie_test.clj:71`. Actif seulement si `LANDING_VIGIE_WATCH=true` (valeur de production : console). |
| REQ-EXP-011 Service de surveillance reconnu par un secret | should | Conforme | Comparaison en temps constant `auto_web/ops/vigie.clj:20-28` ; limites propres `limits.clj:134-156` ; compté à part `auto_web/ops/stats.clj:86` ; tests `vigie_test.clj:19`, `32`. |
| REQ-EXP-004 Sauvegarde | should | Dérogation déclarée | REQ-LND-014 (`specs/landing.sysreq:143-152`, `EXPLOITATION.md:28-37`). Couvre tout l'écart. |
| REQ-EXP-005 Durée de conservation des sauvegardes | must | Dérogation déclarée | REQ-LND-014 : aucune sauvegarde. Réserve : la phrase « aucune copie ne survit à l'effacement d'une demande » oublie l'e-mail de notification, qui reprend tous les champs et que la purge ne touche pas. |
| REQ-EXP-006 Reprise des appels extérieurs | should | **Partiel** | Mail : délai qui double (3, 6, 12, 24, 48 s), ± 50 % aléatoire, 5 reprises (`mail.clj:34-45` ; `safely/core.clj:170-182`, `246-250`). Lecture de la disponibilité : aucune reprise avant le lendemain (`availability.clj:30-44`, `233-239`). Pas de test des reprises. |
| REQ-EXP-007 Pages indépendantes des services externes | should | Conforme | E-mails envoyés hors requête (`contact.clj:117-118`) ; disponibilité relue par une tâche et servie depuis la mémoire (`availability.clj:233-241`, `endpoints/resource.clj:90-118`) ; vidéo chargée au clic. Seul `/health`, qui n'est pas une page, attend le serveur de mail, 2 s au plus (`health.clj:13`, `22-26`). |

## Détail des Partiel et Écart

### REQ-TST-001 — Partiel
- La dérogation REQ-LND-020 n'écarte REQ-TST-001 que « pour l'envoi d'e-mails seulement ».
- `EXPLOITATION.md:70-71` décrit un seul secret côté vigie (`VIGIE_REQUEST_TOKEN`) envoyé à la production et à
  la, comparé à `LANDING_VIGIE_TOKEN` des deux applications : c'est un secret partagé, non déclaré.
- Non vérifié : que les deux applications ont bien des bases, des mots de passe de vue réservée et des
  réglages distincts (console Clever).

### REQ-TST-004 — Partiel
- `src/landing/availability.clj:23-26` : l'adresse de `availability.json` (GitHub) est une constante. Sur la, on
  ne peut ni la remplacer par un service simulé ni tester la panne de cette source sans changer le code.
- `src/landing/mail.clj:19` impose TLS et `mail.clj:31` un compte : un serveur de mail simulé doit offrir
  STARTTLS et une authentification. C'est faisable sans changer le code.
- `mail.clj:23` : le destinataire des notifications et des alertes est une constante.

### REQ-TST-005 — Écart
- `src/landing/clock.clj:1-5` : la docstring dit elle-même que l'horloge se règle « with `with-redefs` » dans
  un test. Aucune variable d'environnement, aucun point d'entrée ne la fixe ni ne l'avance sur la.
- Ce qui passe bien par `landing.clock` : limites de débit (`limits.clj:126,132,144`), clés et accusés
  (`contact.clj:54,91`), événements de sécurité (`security.clj:43`), date d'une demande (`db.clj:48`), purge
  (`retention.clj:20`), comptes (`stats.clj:43,49,88`), erreurs JS (`js_errors.clj:20`), vigie (`vigie.clj:41,69,72`).
- Ce qui n'y passe pas : année du copyright (`copyright.clj:17`, alors que REQ-LEG-008 dit qu'elle se teste
  avec l'horloge réglable), `Last-Modified` de la page Performances (`availability.clj:230`), date des
  migrations (`db.clj:124`), et toutes les périodes de tâches (purge chaque 24 h, vigie et comptes chaque
  minute) qui suivent le temps réel.
- Conséquence : la purge à trois ans, la clé d'une heure, l'accusé de 24 h et les fenêtres d'une heure ou d'un
  jour ne se vérifient pas sur la en un temps raisonnable.

### REQ-TST-006 — Partiel
Réglables par configuration :
- toutes les limites de débit, maximum et fenêtre (`LANDING_LIMITS`, `LANDING_LIMITS_FACTOR` : `limits.clj:115-119`,
  `auto_web/middleware/rate_limits.clj:139-148`), dont 3 en 7 s, 2 en 6 s, 50 par seconde, limites de la vigie ;
- seuils d'alerte et leur fenêtre de 10 minutes (`LANDING_ALERT_THRESHOLDS` : `security.clj:29-39`) ;
- 5 reprises et 3 s de base (`mail.clj:43-45`) ; 3 ans (`retention.clj:15`) ; 5 minutes de silence
  (`vigie.clj:26-29`) ; 50 erreurs JS par heure (`js_errors.clj:13`) ; 2 s et 3 s de la base (`db.clj:30-31`).

Non réglables sans toucher au code :
1. 8 secondes d'attente du formulaire — `resources/public/js/contact-form.js:122`.
2. 1 reprise du formulaire (et 300 ms entre les deux) — `contact-form.js:121`, `145`.
3. 1 Mo de corps et 8 Ko par ligne d'en-tête — `src/landing/web_server.clj:34-35`.
4. 16 Ko d'en-têtes — `src/landing/handler.clj:254-257`.
5. 100, 254 et 2 000 caractères, 7 à 15 chiffres du téléphone — `src/landing/endpoints/contact.clj:153-169`.
6. 1 heure entre deux alertes de sécurité — `auto_web/ops/security_events.clj:16-18` ; landing ne passe pas
   `:alert-every-ms` (`security.clj:41-44`).
7. 1 heure de vie de la clé — `contact.clj:80-83`.
8. 24 heures entre deux accusés — `contact.clj:45-48`.
9. Purge toutes les 24 heures — `retention.clj:41`.
10. 3 erreurs JavaScript par page — `resources/public/js/errors.js:7`.
11. Fenêtre d'une heure et 10 alertes « erreur nouvelle » par heure — `auto_web/ops/js_errors.clj:18-23`.
12. Ralentissement à 80 %, preuve de calcul à 90 %, 2 s de ralentissement — `rate_limits.clj:154-156`, `167-168`
    (`tune-rules` ne prend que `:max` et `:window-ms`).
13. 7 secondes de durée maximale (REQ-LND-007) : somme de deux valeurs réglables et des 2 s du point 12 ;
    6 s laissées aux requêtes à l'arrêt — `web_server.clj:43`.
14. Comptes écrits chaque minute, vigie regardée chaque minute — `stats.clj:117-121`, `vigie.clj:71-75`.
15. ± 50 % de part aléatoire des reprises — `mail.clj:45`.
16. Tailles des rapports (2 048 caractères `endpoints/stats.clj:20`, 8 Ko `csp_report.clj:12-14`), 2 s du
    contrôle de santé (`health.clj:13`), 5 s et 10 s de la lecture de disponibilité (`availability.clj:36,39`).

### REQ-CMP-001 — Partiel
État qui ne vit qu'en mémoire et ce qui arrive au redémarrage ou avec deux instances :

| État | Où | Redémarrage | Deux instances |
|---|---|---|---|
| Clés d'envoi | `contact.clj:85` | demande enregistrée deux fois (déclaré, REQ-LND-021) | idem (déclaré) |
| Accusés des 24 h | `contact.clj:50` | un second accusé part à la même adresse | un par instance |
| Compteurs de débit, sel, secret des preuves | `rate_limits.clj:79`, `337-340` | toutes les fenêtres repartent de zéro, celles d'un jour comprises ; une preuve en cours est refusée | chaque instance compte à part : limites multipliées |
| Événements de sécurité, dernière alerte | `security_events.clj:31-32` | compte remis à zéro ; nouvelle alerte possible dans l'heure | seuils atteints par instance, alertes en double |
| Erreurs JS vues | `js_errors.clj:99` | reconstruit depuis la base (`src/landing/js_errors.clj:17`) ; la fenêtre « nombreuses » est perdue | une erreur nouvelle peut être signalée par chaque instance dans la minute qui précède l'écriture |
| Dernier pouls, alerte en cours | `vigie.clj:31-37` | délai complet redonné ; le « retour » d'une vigie signalée muette n'est plus annoncé, ou l'alerte part une seconde fois | voir REQ-CMP-008 |
| Comptes non écrits | `stats.clj:38` | écrits à l'arrêt propre (`stats.clj:122-123`) ; une minute au plus perdue à l'arrêt brutal | sans effet, les écritures s'ajoutent |
| Bilan de disponibilité | `availability.clj:199-205` | relu au démarrage : c'est un cache | sans effet |

Seule la première ligne est déclarée. Aucun test n'arrête un serveur.

### REQ-CMP-007 — Partiel
- La clé vient du script de la page (`contact-form.js:66-74`). Un formulaire envoyé sans JavaScript n'en a
  pas : le serveur en tire une au hasard (`contact.clj:141`), donc chaque envoi est une demande. Le test
  `contact_test.clj:185` fixe ce comportement.
- Une reprise qui arrive pendant que la première tentative écrit encore reçoit la confirmation sans attendre
  le résultat (`contact.clj:111`) ; si la première échoue ensuite, la page a annoncé un succès. Le cas est
  écarté par les délais (réponse en moins de 7 s, reprise à 8 s), pas par le code.
- Redémarrage ou seconde instance : déclaré (REQ-LND-021).

### REQ-CMP-008 — Partiel
- Purge : un DELETE borné par une date, sans effet s'il est répété (`retention.clj:22`).
- Comptes : chaque instance ajoute les siens (`stats.clj:66-68`), sans doublon.
- Surveillance de la vigie : le pouls arrive à une seule instance, l'autre garde un `last-beat` ancien
  (`vigie.clj:31-35`) et alerte à tort après 5 minutes ; lors d'un vrai silence, chaque instance alerte.
- Alertes de sécurité et alertes JS : un état par instance (`security.clj:41`, `js_errors.clj:15`), donc une
  alerte par instance.
- Accusé de réception : plafond par instance (`contact.clj:50`).
- Notification : en cas de panne entre l'envoi et sa confirmation, `safely` renvoie le message
  (`mail.clj:34-45`) ; rien ne lève le doute auprès du serveur de mail.
- Le nombre d'instances en production n'est pas vérifiable ici ; deux versions tournent ensemble pendant un
  déploiement.

### REQ-CMP-009 — Partiel
- `contact.clj:112-128` : INSERT, puis deux `future`. Les reprises durent jusqu'à environ 93 s (3+6+12+24+48),
  en mémoire. L'arrêt du serveur (`server.clj:19-20`) attend 6 s les requêtes, pas ces envois.
- Après les 5 reprises, l'exception se perd dans le `future` : seule la ligne d'avertissement de `safely`
  reste, 7 jours, dans les journaux de l'hébergeur.
- La table CONTACTS n'a pas de colonne « notifiée » (`db.clj:75-83`) : l'exploitant, qui ne lit pas la base
  (REQ-LND-014 fait de l'e-mail la trace de référence), n'apprend pas qu'une demande l'attend.
- Les données restent cohérentes ; c'est l'action qui n'est ni menée à son terme ni annulée.

### REQ-JRN-002 — Partiel
- `src/landing/handler.clj:291-294` : le comptage est sous les limites de débit ; une requête refusée (429)
  n'est comptée ni comme requête ni comme code de réponse.
- `src/landing/stats.clj:16-18` : `/vigie` n'est pas dans les points d'entrée ; ses appels, un par minute, vont
  sous « (inconnu) » avec ce que demandent les scanners.
- `stats.clj:57-60` : `/stats` n'est jamais compté.
- Le nom d'un compteur d'erreur JavaScript reprend 150 caractères d'un message que n'importe qui peut
  fabriquer (`auto_web/ops/js_errors.clj:118-126`) : du texte libre entre en base.

### REQ-JRN-004 — Partiel
Chaque appel de journal a été lu (`grep core-log/|println` sur `landing/src` et `auto_web_clj/src`).
- Rapport CSP : `src/landing/endpoints/csp_report.clj:53-60` écrit dans le journal la directive, l'adresse
  bloquée et l'adresse de la page, tirées du corps de la requête et coupées à 200 caractères. C'est du contenu
  de requête, que n'importe qui peut fabriquer, et une adresse de page peut porter un jeton. Le test
  `csp_report_test.clj:44-50` ne vérifie que l'absence de saut de ligne et la longueur.
- Écriture d'un autre site : `src/landing/handler.clj:203` journalise l'en-tête `Origin`.
- Mail : `safely` journalise par défaut chaque échec avec le message de l'exception et sa trace
  (`safely/core.clj:33-35`, `276-289`), et `mail.clj:34-45` ne le coupe pas. Un refus du serveur de mail cite en
  général l'adresse du destinataire : pour l'accusé de réception, c'est l'adresse saisie par le visiteur. Non
  constaté à l'exécution.
- Erreurs de base : `endpoints/api_error.clj:35` et `endpoints/default_handler.clj:66` journalisent
  l'exception ; un message MySQL peut citer une valeur refusée. Non constaté à l'exécution.
- Conformes : événement de sécurité (sorte, empreinte, méthode, chemin sans paramètres, `security_events.clj:136-145`),
  champs refusés nommés sans leur valeur (`api_error.clj:27`), purge (un nombre), santé (`ops/health.clj:19`).
- À corriger dans la documentation : `TESTING.org` (C1) attend dans le journal une ligne « Nouveau contact … »
  que le code n'écrit pas.

### REQ-JRN-007 — Partiel
- `EXPLOITATION.md:45-46` : accès par les membres de l'organisation Clever, « la documentation ne détaille pas
  les droits par rôle ».
- Rien dans le dépôt n'établit que la lecture des journaux est tracée. L'en-tête d'`EXPLOITATION.md:3-4` cite
  REQ-JRN-007 sans traiter ce point. Aucune dérogation.

### REQ-JRN-012 — Partiel
- La vue `/stats` montre pages, origines, robots, vigie, temps, codes de réponse et erreurs JS
  (`auto_web/ops/stats_view.clj:81-94`). Aucun tableau des événements de sécurité.
- Les codes de réponse en donnent une image partielle (400, 403, 413), sans les refus de débit (voir
  REQ-JRN-002).
- Les événements eux-mêmes ne se lisent que dans les journaux de l'hébergeur, 7 jours.

### REQ-JRN-013 — Partiel
- Présents : nombre, fenêtre, seuil (`security_events.clj:88-96`), part d'une même source (`99-109`), aucune
  source nommée (`110`).
- Répartition « par règle ou point d'entrée » (`81-84`, `97-98`) : elle regroupe par `detail`. Ce détail est
  la règle pour un refus de débit (`limits.clj:111-113`) ; il est absent pour le champ piège
  (`contact.clj:143`), le mot de passe refusé (`endpoints/stats.clj:54`) et la requête trop grosse
  (`security_events.clj:160`) : une seule ligne « (sans précision) », le point d'entrée n'est pas donné. Pour
  une violation CSP, le détail commence par un numéro qui change à chaque rapport (`csp_report.clj:56-57`) :
  chaque événement fait sa propre ligne, la répartition ne regroupe rien, et l'alerte recopie du contenu de
  requête.
- Source : `security_events.clj:127` prend `(:remote-addr req)`. Sous http-kit, c'est la première adresse de
  `X-Forwarded-For` (vérifié dans `HttpRequest.class` de http-kit 2.8.1), que le client écrit lui-même. Les
  limites de débit prennent la dernière adresse publique (`rate_limits.clj:50-62`). Un attaquant peut donc
  paraître venir de mille sources, ou d'une seule : la « part venue d'une même source » n'est pas fiable.
- Aucun test du texte de l'alerte dans `test/unit/landing`.

### REQ-EXP-002 — Partiel
Fichiers livrés absents d'`ASSETS.md` :
- `resources/public/cv_caumond.pdf` (les deux certificats y sont, pas le CV) ;
- `resources/public/apple-touch-icon.png`, `favicon-16x16.png`, `favicon-32x32.png`, `icon-192.png`,
  `icon-512.png` (seul `favicon.ico` est nommé) ;
- `resources/public/css/w3_schools.css`, `css/w3_colors_flat.css` : W3.CSS 5.01 et un extrait de
  normalize.css, œuvres de tiers, sans provenance ni licence dans le dépôt.

Réciproque : chaque fichier nommé par `ASSETS.md` existe. Imprécision : les `.webp` ne sont annoncés que pour
les photos (`ASSETS.md:20`), alors que les illustrations et les logos en ont aussi.

Hors lot mais lié (REQ-LIV-002, cité par la justification) : des originaux qu'aucune page ne référence sont
publiés, par exemple `images/architect.png` (200 en production), `development.png`, `optimisation.png`,
`resume.jpg`, `logo/*.png`, `realisations/*.png` et `*.jpg`, `rivalis/etude_apports.png` ; les pages affichent
leurs `.webp`.

### REQ-EXP-003 — Écart
- Page Performances de la production, lue le 11 décembre 2026 : « du 5 décembre 2026 au 10 décembre 2026 :
  98,07 %, mesuré sur 77 % du temps (128 minute(s) d'indisponibilité) », dont 97 minutes le 7 décembre.
- Sous la cible de 99,5 %. La mesure ne couvre que 6 jours et la vigie n'a pas tourné 2 007 minutes : la mesure
  mensuelle demandée n'existe pas encore.
- `EXPLOITATION.md:60-61` dit que la page reprend la mesure « au build » ; le code la relit au démarrage puis
  chaque jour (`availability.clj:233-239`).

### REQ-EXP-006 — Partiel
- Mail : conforme sur les trois points. Le délai suit `base × 2^n` (`safely/core.clj:170-182`), avec ± 50 %
  aléatoire, limite de 5 reprises réglable. Toute erreur est retentée, passagère ou non.
- Disponibilité : `availability.clj:30-44` rend `nil` au premier échec ; la tâche ne relit que 24 heures plus
  tard (`availability.clj:233-239`). Une panne passagère de la source au démarrage laisse la page sur « pas
  encore publiée » un jour entier.
- La base n'est volontairement pas retentée par le serveur (REQ-CTC-008) : hors champ.
- Aucun test n'exerce les reprises.

---

# Audit E — Livraison, Chaîne de déploiement, Mises à jour, Code, Langues et adresses

Dépôt : `/Users/anthonycaumond/Dev/prod/hephaistox/landing`, branche `la`, tête `1429b84` (= tête de `main`, constaté par `gh api .../branches`).
Audit en lecture seule, le 11 décembre 2026. Rien n'a été exécuté du code du dépôt (ni `bb`, ni `clojure`, ni tests, ni serveur).

Sources des preuves :
- fichiers du dépôt (fichier:ligne) ;
- `gh` en lecture (rulesets, branches, exécutions de workflows, journal de « Commit validation » 48770727243, rapport d'audit de la branche `measures`) ;
- 28 requêtes GET sur https://hephaistox.fr (aucun POST) ;
- le jar local `target/landing.jar`, **daté du 9 décembre 2026 06:23, donc plus ancien que la tête** (deps.edn a été ré-épinglé le 10, les pages ont changé le 11). Son contenu vaut comme indice, pas comme image exacte de ce qui tourne. Il n'a pas été reconstruit.
- les dépôts frères `auto_web` (au sha épinglé `77a5051`) et `auto_build` (au sha épinglé `9e073c0`) pour ce que font `bb deps` et `bb gha`.

Bilan : 35 exigences — 13 Conforme, 14 Partiel, 4 Écart, 1 Dérogation déclarée, 2 Non vérifiable statiquement, 1 Non applicable.

## Tableau

| Exigence | Priorité | Verdict | Preuve ou écart constaté |
|---|---|---|---|
| REQ-LIV-001 Pas de sources ni de fichiers de développement | must | **Partiel** | Aucune source de landing dans le jar (0 entrée `landing/*.clj`, `env/`, `.map`, test ; build.clj:376-378 ne copie que `resources/`). Mais le jar contient `fragments/*.html` (6 fichiers, sources de construction des pages, lues par aucun code de `src/`), 72 `.java`, `leiningen/hooks/clj_stacktrace_test.clj`, des README/CONTRIBUTING `.md`, 12 `.proto`. |
| REQ-LIV-002 Pas d'asset inutilisé | must | **Écart** | 11 images de `resources/public` ne sont citées par aucune page, feuille de style ni script (1,7 Mo), et sont dans le jar. Liste plus bas. Aucun contrôle automatique. |
| REQ-LIV-003 Pas de dépendance de développement | must | **Écart** | Le jar embarque des bibliothèques qu'aucun `require` de landing, auto_web ou auto_core n'appelle : clj-http et tout Apache HttpClient, sente, ring-devel (ns-tracker, clj-stacktrace), reitit-frontend/-dev/-schema/-spec, test.check, tools.namespace, deep-diff, etc. Seules deux exclusions existent (deps.edn:72, 79). |
| REQ-LIV-004 Pas de fonction de test en production | must | Conforme | Swagger servi seulement si `LANDING_API_DOCS=true` (handler.clj:75-80, 95-96) ; en production `GET /api/api-docs/` répond 404 (constaté). L'horloge ne se règle que par `with-redefs` dans les tests (clock.clj:1-5). Réserve : repose sur l'absence d'une variable chez l'hébergeur, que la chaîne ne vérifie pas (voir REQ-CHD-013). |
| REQ-CHD-001 Déploiement par la chaîne seulement | must | **Non vérifiable statiquement** | Le déploiement est fait par Clever Cloud à chaque push (clevercloud/build.sh:3, jar.json) ; rien dans le dépôt n'empêche un `clever deploy` ou un redémarrage sur un autre commit à la main. Il faudrait le journal d'activité des deux applications Clever (chaque déploiement rattaché à un push git) et leur liaison au dépôt GitHub. Indice favorable : la page Performances en ligne affiche le commit `1429b84`, tête de main. |
| REQ-CHD-002 Tests réussis | must | **Dérogation déclarée** (REQ-LND-022) | Production : Deploy exige une « Commit validation » réussie sur le commit (deploy.yml:41-51), et les mesures ne sont publiées qu'après le test de bout en bout (audit.yml:60-63, deploy.yml:70-75). La : déployée avant la fin des tests, ce que REQ-LND-022 déclare (landing.sysreq:249-258). La dérogation couvre tout l'écart de cette exigence, mais pas le même défaut sur REQ-CHD-003 et REQ-CHD-010. |
| REQ-CHD-003 Contenu livré contrôlé | must | **Partiel** | `check-jar!` contrôle bien le jar réel et fait échouer la construction (build.clj:175-214, 401), mais par une liste de 6 motifs interdits seulement. Les dépendances inutiles, les `.java`, `fragments/` et les assets orphelins passent. Les failles sont cherchées dans deps.edn, pas dans le jar, et ne bloquent pas la. |
| REQ-CHD-004 Contrôle d'accessibilité automatique | should | Conforme | tools/audit.mjs:79-80 boucle sur `light` puis `dark`, sur les 10 pages d'audit.json ; défauts comptés par niveau A/AA (audit.mjs:90-97). Rapport de `1429b84` sur la branche `measures` : 20 résultats, `byLevel` présent, 0 défaut. Lancé à chaque push (audit.yml:6-7). |
| REQ-CHD-005 Mesure de la sobriété | should | **Partiel** | Poids (500 Ko), JavaScript (50 Ko) et EcoIndex (B) sont mesurés sur chaque page principale (audit.mjs:98-101, audit.json:7). La part de code utile (70 %, REQ-SOB-004) n'est mesurée nulle part. |
| REQ-CHD-006 Mesures livrées avec la version | should | **Partiel** | En production la page Performances porte commit, date, seuils et mesures (constaté : « commit 1429b84, 11 décembre 2026 », 5 pages). Manquent la mesure du code utile, et les mesures de la sur la (construite avant la fin de l'audit). La lecture du rapport à la construction n'est tentée qu'une fois (build.clj:233-243). |
| REQ-CHD-007 La avant la production | must | **Partiel** | Même chaîne et santé de la vérifiée (deploy.yml:76-88). Mais l'étape « The la app runs the head of la » ne lit que le statut de `/health` : elle ne compare aucun commit, et `/health` n'en expose pas (health.clj:28-38). Rien ne prouve que la tourne sur le commit promu. |
| REQ-CHD-008 Une branche par environnement | must | **Non vérifiable statiquement** | La branche que chaque application Clever déploie se règle chez l'hébergeur. Le dépôt le documente (EXPLOITATION.md:11-12, landing.arch:335) sans pouvoir le prouver. Il faudrait la configuration des deux applications Clever. |
| REQ-CHD-009 main ne reçoit que ce qui est passé par la | must | Conforme | Ruleset « Main » actif : `update`, `non_fast_forward`, `deletion`, `required_linear_history`, seul contournement `DeployKey` (`gh api .../rulesets/7301936`). Le job `main-came-through-la` signale l'anomalie (deploy.yml:118-135) : en échec le 10/12 sur `4a57bd4` (PR #227 fusionnée sur main), en succès le 11/12 sur `1429b84`. Réserve : le non-déploiement repose sur le ruleset, réglage hors dépôt. |
| REQ-CHD-013 Réglages tenus hors du dépôt vérifiés | should | **Partiel** | Seul « Force HTTPS » est constaté avant de promouvoir (deploy.yml:89-98). Ne le sont pas : le ruleset de main, la branche déployée par chaque application, l'absence de `LANDING_API_DOCS` en production, les limites de débit tenues chez Clever, `CC_PRE_BUILD_HOOK`, la version de Java. |
| REQ-CHD-010 Liens sortants vérifiés | must | **Partiel** | Production : `bb links` rejoué sur le commit promu (deploy.yml:66-69), reprises, 429 et redirections permanentes traités (links.bb:63-99) ; une promotion a bien été refusée pour un lien (exécution 48770199352). La : déployée sans attendre Links, sans dérogation. |
| REQ-CHD-011 Téléchargements qui résistent aux refus passagers | must | **Partiel** | Reprise et autre source pour Maven Central seulement (deps.edn:90-91, build.sh:28-33, commit_validation.yml:80-89). Une seule source, ou aucune reprise, pour Clojars, les dépôts git, la CLI Clojure, npm, les outils installés par setup-clojure, apt, OSV.dev et le rapport de mesures. Détail plus bas. |
| REQ-CHD-012 Outils de la chaîne à version fixée | must | **Écart** | Dérive constatée : « Commit validation » installe `shadow-cljs@3.6.0` par `npx` alors que package-lock.json fixe 3.5.15 (journal 48770727243). Non fixés non plus : Node, npm, Chrome, l'image `ubuntu-latest`, fd-find, ImageMagick, quatre actions par étiquette majeure, Java et la CLI Clojure chez Clever. Liste plus bas. |
| REQ-MAJ-001 Mise à jour des dépendances | must | **Partiel** | Couverts : Maven et git par antq, pins Hephaistox vers leur main, auto-build dans bb.edn, npm et actions par Dependabot, outils épinglés des workflows et de build.sh. Non couverts : Font Awesome 6.7.2 livré dans le dépôt, les fichiers copiés d'auto-web (ext_src.edn), et les outils sans version fixée. |
| REQ-MAJ-002 Mises à jour proposées chaque semaine | must | **Partiel** | Dependabot hebdomadaire constaté (PR #206, #207). La mise à jour Clojure du lundi (dependencies.yml:9-10) n'a encore jamais tourné sur planification (0 exécution `schedule`) et échouera probablement dès qu'elle modifie un workflow. |
| REQ-MAJ-003 Correctifs de sécurité proposés automatiquement | must | **Partiel** | Activés pour npm et les actions (`dependabot_security_updates: enabled`). Rien ne propose de correctif pour les dépendances Clojure/Maven, celles du jar : `bb vulns` échoue sans rien proposer. |
| REQ-MAJ-004 Failles cherchées à chaque changement | must | **Partiel** | À chaque push (vulnerabilities.yml:6-8), échec dès la première alerte, toutes gravités (vulns.bb:46-58). Périmètre : Maven de l'alias `:env-prod` et npm. Hors périmètre : les autres alias, bb.edn, les dépendances git, les actions. |
| REQ-MAJ-005 Mise à jour vérifiée avant d'être fusionnée | must | Conforme | dependabot_merge.yml:38-42 n'avance la que si « Commit validation », Audit (qui construit et contrôle le jar) et Vulnerabilities ont réussi sur le commit même. Réserve : l'audit enregistre les seuils sans échouer (audit.mjs:113). |
| REQ-MAJ-006 Mise à jour validée fusionnée sur la | must | Conforme | PR #206 et #207 de Dependabot fusionnées sur la par `app/github-actions` (5 et 7 décembre) ; la avancée par avance rapide, jamais main (dependabot_merge.yml:46-50). Le chemin `deps/weekly` n'a pas encore été observé. |
| REQ-COD-001 Code sans historique des modifications | must | **Écart** | Dates de constat dans 5 workflows et links-ignore.edn, code mis en commentaire et « is removed » dans env/dev/env.cljc, « the former one » dans contact.clj:171. Liste plus bas. |
| REQ-LAN-001 Langue servie à l'arrivée | must | **Partiel** | Cookie, puis Accept-Language, puis fr : constaté sur le site. Défaut : le code de région est pris pour une langue (language.cljc:47) ; `Accept-Language: de-FR,en;q=0.8` renvoie vers `/fr/index.html` au lieu de `/en/` (constaté). |
| REQ-LAN-002 Adresse sans langue | must | Conforme | `/` → 302 `/fr/index.html` ; avec `Accept-Language: en` → `/en/index.html` ; `/index.html` → 302 `/fr/index.html` ; `/articles/rivalis.html` avec `en` → `/en/articles/rivalis.html` (constatés). handler.clj:21-35, tests handler_test.clj:26-58, 168-180. |
| REQ-LAN-003 Anciennes adresses redirigées | must | Conforme | `/articles/rivalis` → 301 `/fr/articles/rivalis.html` (constaté) ; handler.clj:47-65, tests handler_test.clj:63-91, 182-195. Réserve : la liste des adresses passées du site n'est pas vérifiable ici. |
| REQ-LAN-004 Une seule forme d'adresse | must | Conforme | `/fr/articles/rivalis.html/?a=1&b=2` → 301 sans barre, paramètres gardés ; `https://www.hephaistox.fr/fr/index.html?x=1` → 301 `https://hephaistox.fr/fr/index.html?x=1` ; `http://` → 301 `https://` (constatés). handler.clj:209-252, tests handler_test.clj:382, 501-516. Les 6 autres noms de domaine ne sont prouvés que par le test. Remarque : `/fr/` → 301 `/fr` → 404. |
| REQ-LAN-005 Redirection sans injection | must | **Partiel** | Liste fermée sur `/articles/<nom>` : `/articles/foo%0d%0aX-Inj:1` → 404 (constaté ; handler.clj:37-65). Aucune liste fermée sur les deux autres redirections : `/fr/foo%0d%0aX-Inj:1/` → 301 `Location: /fr/foo%0d%0aX-Inj:1` (constaté). Pas d'en-tête injecté, la séquence reste encodée. |
| REQ-LAN-006 Page introuvable dans sa langue | must | Conforme | `/fr/nope-xyz` → 404 ; `/en/nope-xyz` → 404, `<html lang="en">`, même avec `Accept-Language: fr` ; `/nope-xyz` avec `en` → 404 en anglais (constatés). handler.clj:67-73, tests handler_test.clj:121-130, 281-299. |
| REQ-LAN-007 Erreur interne dans sa langue | must | Conforme | web_server.clj:50-65 journalise puis appelle `exception-response` (default_handler.clj:62-70) : page statique 500 de la langue, sans détail. Tests default_handler_test.clj:33-43. Non provoquée sur le site. |
| REQ-LAN-008 Méthode ou format refusé | should | Conforme | `GET /contact` → 405, page courte en anglais avec `Accept-Language: en`, `<meta name="robots" content="noindex">` (constaté). default_handler.clj:76-123, tests handler_test.clj:301-320. Le 406 n'est prouvé que par le code. |
| REQ-LAN-009 Éléments communs à toutes les pages | should | Conforme | En-tête, menu et pied de page viennent de `resources/fragments/*.{fr,en}.html`, injectés par scripts/fragments.bb. Vérifié sur les 32 pages : aucun écart entre une page et ses fragments. Réserve : aucun contrôle de la chaîne ne le garantit (`bb update-website` n'est que dans `bb bp`, bb.edn:9). |
| REQ-LAN-010 Icône de l'application | should | Conforme | `/favicon.ico` → 200 `image/x-icon` ; les 32 pages déclarent 16 × 16, 32 × 32, 180 × 180 et le manifeste ; `apple-touch-icon.png` est RGB sans transparence ; manifest.json donne 192 et 512 (constaté). Tests handler_test.clj:409-426. Le logo n'existe qu'en PNG/WebP : la clause vectorielle ne s'applique pas. |
| REQ-LAN-011 État visible dans l'onglet | should | **Non applicable** | Aucune page ne suit un état changeant : la disponibilité de la page Performances est une mesure rafraîchie une fois par jour, et `/stats` montre des totaux par jour. |

## Détail des Écarts

### REQ-LIV-002 — assets inutilisés (must)
Onze fichiers de `resources/public` dont le nom n'apparaît dans aucun `.html`, `.css`, `.js`, `.json`, `.xml` de `resources/` ni dans `src/` ; les pages citent leur version `.webp` :

- `images/architect.png` (26 Ko)
- `images/development.png` (223 Ko)
- `images/optimisation.png` (383 Ko)
- `images/resume.jpg` (26 Ko)
- `images/logo/henrri.png` (33 Ko)
- `images/logo/rivalis.png` (27 Ko)
- `images/realisations/automaton.png` (276 Ko)
- `images/realisations/box63.jpg` (115 Ko)
- `images/realisations/escaliers-blues.jpg` (210 Ko)
- `images/realisations/himalaya.jpg` (219 Ko)
- `images/rivalis/etude_apports.png` (210 Ko)

Les onze sont dans le jar du 9 décembre, donc publiés (published_files.edn est fait de tout `public/`, build.clj:384-388). ASSETS.md les présente comme sources des `.webp` et pose lui-même la règle « une ressource qu'aucune page n'utilise plus est retirée du dépôt ».

`robots.txt` et `ms50059387.txt` ne sont cités par aucune page mais sont lus à leur adresse par des robots : pas des orphelins.

À noter aussi : l'empreinte garde l'original de chaque image à côté de sa copie (build.clj:23-25, 112), si bien que chaque image citée est deux fois dans le jar (`optimisation.webp` et `optimisation.1a400919.webp`). C'est voulu pour `favicon.ico` et les `og:image`, pas nécessaire pour les autres.

### REQ-LIV-003 — dépendances inutiles à l'exécution (must)
Bibliothèques présentes dans le jar (métadonnées `META-INF/maven` et `META-INF/leiningen`) sans aucun `require` dans `landing/src`, `landing/env/prod`, `auto_web/auto_web_clj/src`, `auto_web/auto_web_cljc/src`, `auto_core/src` :

- clj-http, avec httpclient, httpasyncclient, httpclient-cache, httpcore-nio, httpmime, commons-codec, commons-logging : tiré par `auto_web_clj/deps.edn` au sha épinglé ;
- com.taoensso/sente : tiré par `auto_web_cljc/deps.edn` ;
- ring-devel, ns-tracker, clj-stacktrace : tirés par le paquet `ring/ring` ;
- reitit-frontend, reitit-dev, reitit-schema, reitit-spec, reitit-sieppari, reitit-http, reitit-interceptors, prismatic/schema, spec-tools : tirés par le paquet `metosin/reitit` complet ;
- org.clojure/test.check, tools.namespace, java.classpath, tools.cli, lambdaisland/deep-diff, expound, puget, fipp ;
- ring-swagger-ui (12 fichiers) : ne sert que sur la, livré aussi en production.

Limites de la preuve : le jar date du 9 décembre ; l'usage est jugé par recherche de `require`, pas par exécution ; `auto_core` est lu dans le dépôt frère, pas à son sha épinglé. `auto_web` est bien au sha épinglé.

### REQ-CHD-012 — outils sans version fixée (must)
Fixés : Java 21.0.13 sur GitHub, CLI Clojure 1.12.8.1686, babashka 1.13.231, clj-kondo 2026.12.07, zprint 1.3.0, antq 2.11.1276, tools.build et test-runner par sha, auto-build par sha, axe-core par package-lock.json avec `npm ci` (audit.yml:42), setup-clojure et check-git-status-action par sha.

Non fixés :
1. **shadow-cljs dans « Commit validation »** : aucun `npm ci` dans commit_validation.yml ; `bb gha` lance `npx shadow-cljs`, qui télécharge la dernière version. Journal du 11 décembre : « npm warn exec The following package was not found and will be installed: shadow-cljs@3.6.0 », contre 3.5.15 dans package-lock.json et deps.edn:32.
2. **Node, npm, npx** : aucun `setup-node`, ni `.nvmrc`, ni `engines`. Ce sont ceux de l'image.
3. **Chrome** de l'audit et des aperçus : celui de l'image (audit.mjs:43-46, previews.sh:15-21).
4. **Image des runners** : `ubuntu-latest` dans les 9 workflows (le journal montre ubuntu-26.04, version 20261129.15.1).
5. **fd-find** (commit_validation.yml:59-62, dependencies.yml:38-41), **ImageMagick et fonts-inter** (previews.yml:29) : `apt-get install` sans version.
6. **Actions par étiquette majeure flottante** : `actions/checkout@v7`, `actions/setup-java@v6`, `actions/upload-artifact@v7`, `peter-evans/create-pull-request@v8`. `actions/cache@v6.1.0` est une étiquette précise, mais déplaçable.
7. **Java chez Clever** : « Clever Cloud provides Java » (build.sh:5), aucune version dans le dépôt. Le jar de la production est donc compilé par un Java que le dépôt ne fixe pas, peut-être différent du 21.0.13 des contrôles.
8. **CLI Clojure chez Clever** : la version fixée n'est installée que si aucun `clojure` n'est déjà présent (build.sh:16) ; sinon celui de l'image sert, quelle que soit sa version.

### REQ-COD-001 — historique dans le code (must)
Occurrences franches :
- `.github/workflows/commit_validation.yml:32`, `audit.yml:21`, `vulnerabilities.yml:20`, `links.yml:17`, `deploy.yml:32` : « (both refused requests with 429 on 2026-12-05) », date de constat.
- `links-ignore.edn:7` : « (2026-12-05, every attempt) », date de constat.
- `env/dev/env.cljc:3-4` : `#_(:require [ring.middleware.reload ...])`, code mis en commentaire.
- `env/dev/env.cljc:17-18` : « wrap-reload is removed from the list as my current workflow is… » et `#_[wrap-reload {:dirs "src"}]`.
- `src/landing/endpoints/contact.clj:171-172` : « the former one, « adress » labelled « Adresse », could be filled by… ». Le champ `adress` encore accepté relève de la compatibilité, mais le commentaire raconte l'ancien état.

Cas limites, à trancher :
- `specs/landing.sysreq:146` et `:222` : « décidée par l'exploitant le 5 décembre 2026 ». Date d'une décision de dérogation, pas d'une modification.
- `specs/sysreq-gaps.report:16` : « Identifiants réservés, jamais réattribués : REQ-CTC-004, 005, 010, 012… », trace d'exigences retirées.
- `.github/workflows/dependencies.yml:3-4` (« Taken from auto-web's, but… ») et `specs/landing.arch:312` (« repris d'auto-web ») : provenance.

Non visés : les noms `legacy-articles-route`, `legacy-slug-re` et les formes `lang=:fr` (language.cljc:55-56), le format `report-uri` (csp_report.clj:28) : adresses et formats que le site accepte encore. « Until the jar is built by the CI (#226) » (build.sh:8) et « À lever quand… » (landing.sysreq:254) parlent de l'avenir.

Recherché sans résultat : code commenté dans les pages, le JavaScript et le CSS ; TODO/FIXME ; noms en `v2`, `new`, `old` ; journal en tête de fichier.

## Détail des Partiels

### REQ-LIV-001 (must)
Conforme pour l'essentiel : sources de landing, tests, cartes de sources, ClojureScript, configuration de linter sont absents, par construction et par contrôle (build.clj:183-191, 399-400).
Restent dans le jar du 9 décembre :
- `fragments/footer.*.html`, `header.*.html`, `left-menu.*.html` : `resources/` est copié en entier (build.clj:377) alors que ces fichiers ne servent qu'à `bb update-website` ;
- 72 fichiers `.java` de bibliothèques (`reitit/Trie.java`, `jsonista/jackson/*.java`…) ;
- `leiningen/hooks/clj_stacktrace_test.clj`, `CONTRIBUTING.md`, `README`, 48 `.md`, `google/protobuf/*.proto`, `auto_web/js/proof.js` en double de `public/js/proof.js`.
Les `.clj` et `.cljc` des bibliothèques (659 fichiers) sont en partie chargés tels quels à l'exécution : non comptés.

### REQ-CHD-003 (must)
Ce qui est réellement contrôlé sur le jar : 5 entrées obligatoires et 6 motifs interdits (source de landing, ClojureScript et compilateur Closure, `clj-kondo.exports`, `.map`, `.DS_Store`, documents bureautiques). Un échec arrête la construction chez Clever, donc le déploiement, sur la comme en production.
Ce qui n'est que supposé :
- l'absence de tests : vraie par construction (`test/` hors du chemin), aucun motif ne la garde ;
- l'absence de dépendances inutiles : aucune liste de ce qui est admis, voir REQ-LIV-003 ;
- l'absence d'assets inutilisés : aucun contrôle, voir REQ-LIV-002 ;
- `.java`, `fragments/`, `.md` : aucun motif.
Failles : `bb vulns` interroge OSV.dev sur la résolution de deps.edn (vulns.bb:20-28), la même base que le jar mais pas le jar. En production le contrôle est rejoué le jour de la promotion (deploy.yml:62-65). Sur la, Clever déploie avant la fin de Vulnerabilities, et REQ-LND-022 ne déroge qu'à REQ-CHD-002.
Le contrôle n'a aucun test (`jar-problems` n'apparaît pas dans `test/`).

### REQ-CHD-005 et REQ-CHD-006 (should)
- Mesurés sur les 10 pages, dans les deux modes : Ko transférés, Ko de JavaScript, requêtes, éléments, score et note EcoIndex.
- Jamais mesuré : la part de code JavaScript et CSS utilisée (70 %). audit.mjs n'active pas la couverture du navigateur, audit.json:7 n'a pas ce seuil, la page Performances n'a pas cette colonne.
- La page publie les valeurs du mode clair seulement pour la sobriété (build.clj:323) ; les défauts d'accessibilité y sont donnés en total par mode, le détail par niveau reste dans le rapport.
- Sur la, la page dit « pas encore publiées » : Clever construit au push, avant la fin de l'audit.
- La lecture du rapport à la construction n'est tentée qu'une fois, délai 5 s, et la construction continue sans (build.clj:233-243) : un refus passager de raw.githubusercontent.com livrerait la production sans ses mesures, alors que Deploy a vérifié leur existence.
- Les mesures sont prises sur un jar construit par le workflow, pas sur celui que Clever construit.

### REQ-CHD-007 (must)
deploy.yml:76-88 : le titre de l'étape et specs/landing.arch:322-323 (« si la ne tourne pas sur ce commit ») annoncent une vérification du commit qui n'existe pas. L'étape fait `curl "$la/health"` et n'exige que le statut 200.
Conséquences : si la construction de la échoue chez Clever, ou n'est pas finie, la continue de répondre 200 sur le commit précédent et la promotion passe. Le 11 décembre, la a été poussée à 10:56:40Z et promue à 11:10:32Z : rien dans l'exécution 48770595650 n'établit quel commit tournait sur la.
Il manque une adresse de la qui donne son commit (Clever fournit `COMMIT_ID`, déjà lu par build.clj:228), comparée à `$SHA`.

### REQ-CHD-013 (should)
Vérifié avant promotion : la redirection HTTP vers HTTPS (deploy.yml:89-98).
Réglages hors dépôt dont dépend une exigence « must », non vérifiés :
- ruleset « Main » (REQ-CHD-009) ;
- branche déployée par chaque application Clever et déploiement automatique (REQ-CHD-001, 008) ;
- absence de `LANDING_API_DOCS` en production (REQ-LIV-004) ;
- `LANDING_LIMITS` et `LANDING_LIMITS_FACTOR` de la production (limites de débit) ;
- `CC_PRE_BUILD_HOOK` et la version de Java chez Clever.

### REQ-CHD-010 (must)
Production conforme. Restent :
- la reçoit chaque push avant la fin de Links, sans dérogation déclarée (REQ-LND-022 ne nomme que REQ-CHD-002) ;
- `bb links` lit les sources `resources/public/**.{html,css,js}` (links.bb:51), pas le contenu du jar ;
- l'adresse `https://raw.githubusercontent.com/hephaistox/vigie-mesures/main/availability.json`, lue par le serveur (availability.clj:26), n'est pas dans le périmètre ;
- links-ignore.edn:6-7 déclare `defenseurdesdroits.fr` pour un délai dépassé depuis les runners, alors que REQ-LND-013 (landing.sysreq:133-141) ne nomme que LinkedIn, Trustpilot et Academia, « et seulement ceux-là ».

### REQ-CHD-011 (must)
| Téléchargement | Reprise | Autre source |
|---|---|---|
| Maven Central | oui : construction relancée 3 fois, 30 puis 60 s (build.sh:28-33) ; tests relancés 3 fois (commit_validation.yml:80-89) | oui : miroir Google puis Central (deps.edn:90-91), cache des workflows |
| Clojars (reitit, malli, http-kit…) | par les mêmes boucles | non, hors le cache |
| Dépôts git (auto-web, auto-build, tools.build, test-runner) | par les mêmes boucles | non, hors le cache |
| CLI Clojure chez Clever | oui, mais à délai constant de 10 s, pas croissant (build.sh:20) | non |
| CLI Clojure, babashka, clj-kondo, zprint, Java sur GitHub | non (setup-clojure, setup-java) | non |
| npm (`npm ci` de l'audit, `npx shadow-cljs` des tests) | celle de npm par défaut ; la boucle des tests ne reconnaît que les messages de Maven (commit_validation.yml:84) | non, pas de cache |
| apt (fd-find, ImageMagick) | non | non |
| Actions GitHub | hors de portée de la chaîne | non |
| OSV.dev (`bb vulns`) | non (vulns.bb:33, 44) | non |
| Rapport de mesures (build.clj:233-243, deploy.yml:73) | non, une seule tentative | non |

Les workflows Vulnerabilities, Links, Deploy et deps_check lancent `bb` sans boucle de reprise ; deps_check.yml et dependencies.yml n'ont pas de cache.

### REQ-MAJ-001 (must)
`bb deps` (bb.edn:54-60, auto_build `maintenance/upgrade`) : pins Hephaistox sur leur main, antq sur toutes les dépendances Clojure de tous les alias, shadow-cljs npm aligné, versions d'outils des workflows et de `CLOJURE_VERSION`. Dependabot : npm et actions (dependabot.yml:7-27).
Hors de toute mise à jour :
- Font Awesome Free 6.7.2, copié dans `resources/public/fontawesome` et `assets/fontawesome` (ASSETS.md) ;
- les fichiers copiés d'auto-web et d'auto-build par `bb copy` (ext_src.edn : commit_validation.yml, tools/audit.mjs, tools/js-error-e2e.mjs, proof.js, deps_check.yml, .zprintrc), que `bb deps` ne recopie pas ;
- la version majeure de Java, laissée à une décision ;
- les outils sans version fixée de REQ-CHD-012, qui n'ont rien à mettre à jour.

### REQ-MAJ-002 (must)
- Dependabot : hebdomadaire le lundi, constaté (commits `865c10e` du 5 décembre et `8c9838e` du 7 décembre).
- « Dependencies » : planifié le lundi 05:00 UTC, mais le workflow sous cette forme date du 9 décembre. `gh api .../dependencies.yml/runs` : 32 exécutions, toutes `push`, aucune `schedule` ni `workflow_dispatch`. La première est attendue le lundi 14 décembre.
- Risque à constater ce jour-là : `bb deps` réécrit les versions d'outils dans `.github/workflows/*.yml`, puis `peter-evans/create-pull-request` pousse avec le jeton du workflow, qui n'a pas le droit de modifier un workflow. dependabot_merge.yml:48-49 décrit cette même limite. La proposition échouerait chaque semaine où un outil a une nouvelle version.

### REQ-MAJ-003 (must)
- npm et actions : `dependabot_security_updates` activé, `automated-security-fixes` `enabled: true` (`gh api`). Réserve : une mise à jour de sécurité de Dependabot vise la branche par défaut (main), pas `target-branch: la` ; dependabot_merge.yml:43 ne cherche que les PR vers la, et main refuse toute mise à jour. Le correctif serait proposé mais ne suivrait pas le chemin automatique.
- Clojure et Maven : Dependabot ne lit pas deps.edn. `bb vulns` fait échouer le push et la promotion, sans proposer de changement ; antq ne passe que le lundi et ne monte pas les dépendances transitives, épinglées à la main (deps.edn:57-66).

### REQ-MAJ-004 (must)
Cherché : les dépendances Maven de `:env-prod` (vulns.bb:23) et tous les paquets de package-lock.json (`npm audit`, vulns.bb:55).
Pas cherché : les dépendances Maven des alias `:cljs-deps`, `:test-clj`, `:build`, `:antq`, `:codox` ; auto-build et ses dépendances (bb.edn) ; les dépendances git, ignorées faute de version Maven (vulns.bb:26) ; les actions GitHub.

### REQ-LAN-001 (must)
language.cljc:47 : `(?i)\b(fr|en)\b` cherche `fr` ou `en` n'importe où dans Accept-Language, code de région compris.
Constaté : `Accept-Language: de-FR,en;q=0.8` → `Location: /fr/index.html`, alors que la première langue du site demandée est l'anglais. Les poids `q` sont ignorés, `q=0` compris. Aucun test ne couvre ce cas (language_test.clj:22-28).

### REQ-LAN-005 (must)
- `/articles/<nom>` : liste fermée `^[A-Za-z0-9._-]+$`, 404 sinon (handler.clj:37-65), test handler_test.clj:85-91, constaté sur le site.
- Barre oblique finale (handler.clj:246-250) et nom de domaine (handler.clj:230-231) : chemin et paramètres recopiés dans `Location` sans liste fermée.
Constaté : `/fr/foo%0d%0aX-Inj:1/` → 301, `Location: /fr/foo%0d%0aX-Inj:1`. La séquence reste encodée, aucun en-tête n'est injecté ; la sûreté tient au fait que le serveur donne l'adresse brute, pas à une liste fermée comme l'exigence le demande.

## Remarques hors verdict
- specs/sysreq-gaps.report:36-37 garde REQ-CHD-009 en « écart ouvert, à constater à la première promotion » : la promotion du 11 décembre (exécution 48770595650) l'a constaté.
- Le 10 décembre, `4a57bd4` est arrivé sur main sans passer par la (PR #227) : signalé par Deploy (exécution 48531281877). Le ruleset n'interdisait pas encore les mises à jour ; s'il a été déployé en production ne se vérifie pas ici.
- REQ-LAN-004 : `/fr/` est redirigé définitivement vers `/fr`, qui répond 404.
- REQ-LAN-003 : `/articles/<nom>` redirige en 301 vers une langue choisie selon le visiteur, et même pour un nom qui n'existe pas ; les paramètres de l'adresse ne sont pas conservés.
