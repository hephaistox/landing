# Audit de conformité de landing au socle — 2026-12-03

Socle au commit `19ed775` (submodule `socle/`). Socles applicables : `socle_commun.sysreq`, `socle_web.sysreq`.
Non applicables : `socle_compte.sysreq` et `compte.domain` (pas de comptes), `socle_app_installee.sysreq` (application web).
Audit statique du dépôt (code, HTML, CSS, `build.clj`, `target/landing.jar` du 18 oct.) : rien n'a été rendu dans un navigateur,
et la configuration de la console Clever Cloud n'est pas visible.

Les écarts sont repris en user stories (colonne « Story »), une issue GitHub par story, label `socle` :
US-001 = #164 … US-038 = #201 (US-n = #(163 + n)). Les stories ne sont plus dans `landing.prd` depuis le
4 décembre 2026 : les issues les portent, et les FEAT-nnn de ce tableau renvoient à l'historique git.

## Synthèse

| Statut          | Nombre |
|-----------------|-------:|
| Conforme        |     30 |
| Partiel         |     43 |
| Écart           |     62 |
| Non vérifiable  |     14 |
| Non applicable  |     15 |
| **Total**       |    164 |

## Écarts et conformités partielles

| Exigence | Prio. | Statut | Écart constaté | Story |
|---|---|---|---|---|
| AFF-001 | should | Écart | Aucun sélecteur clair / sombre / auto, seulement `prefers-color-scheme` (`css/custom.css:7-20`) | US-027 |
| AFF-002 | should | Partiel | agora2 n'a pas de mode sombre (`agora2/css/agora.css`) | US-027 |
| AFF-003 | should | Écart | Orange sur blanc et blanc sur orange 2,2:1, libellés gris 2,7:1, titres du menu 3,0:1 | US-019 |
| AFF-007 | must | Partiel | Pied de page des articles en `height:10em` fixe, déborde sur mobile | US-020 |
| AFF-009 | must | Écart | Burger en `<i onclick>` non focusable ; `outline:0` (`w3_schools.css:64,67`) ; pas de `:focus-visible` | US-017 |
| AFF-010 | must | Écart | Noms des réseaux sociaux du pied de page visibles seulement au survol | US-018 |
| AFF-012 | should | Partiel | Tailles en px `!important` (`w3_schools.css:132-133`) | US-020 |
| AFF-013 | should | Partiel | Logo de l'accueil et 35 `<img>` d'articles sans `width`/`height` | US-020 |
| AFF-014 | should | Partiel | Polices d'icônes `font-display:block` sans préchargement | US-020 |
| TRC-002 | should | Partiel | Pas de mode d'affichage à mémoriser | US-027 |
| TRC-003 | must | Écart | `lang=fr` écrit quand on choisit la langue par défaut ; `wrap-add-language` (auto_web) dépose `lang` sans choix | US-016 |
| TRC-006 | must | Écart | 172 liens externes sans avertissement, dont des `target=_blank` non annoncés | US-021 |
| TRC-007 | must | Partiel | Le bouton vidéo ne dit pas qu'il accepte les conditions YouTube | US-022 |
| SEC-001 | must | Partiel | JDBC sans `sslMode` obligatoire (`db.clj:12`) | US-007 |
| SEC-002 | must | Écart | HTTP clair accepté ; rien sur `X-Forwarded-Proto` (`web_server.clj:31`) | US-007 |
| SEC-004 | must | Partiel | Schémas malli ouverts et sans longueur max (`contact.clj:108-114`) | US-008 |
| SEC-006 | must | Partiel | Corps 8 Mo (défaut http-kit) au lieu de 1 Mo ; aucune limite par champ | US-008 |
| SEC-007 | must | Partiel | Une fenêtre, par IP seulement, sans `Retry-After` ; IP prise dans `X-Forwarded-For`, donc falsifiable | US-009 |
| SEC-008 | should | Écart | Pas de délai max ; INSERT réessayé jusqu'à environ 90 s (`contact.clj:76-80`) | US-008, US-012 |
| SEC-011 | must | Partiel | Le middleware d'exception reitit renvoie schéma, valeur et classe Java | US-010 |
| SEC-013 | must | Partiel | Seuls les 429 sont journalisés, par `println` | US-011 |
| SEC-014 | should | Écart | Aucun audit CVE (antq ne montre que les versions périmées) | US-002 |
| SEC-016 | should | Écart | Aucune capacité globale | US-009 |
| SEC-017 | should | Écart | Pas de ralentissement avant refus | US-009 |
| SEC-018 | should | Écart | Pas de preuve de calcul | US-009 |
| SEC-019 | must | Écart | Toutes les IP en mémoire écrites en clair sur stdout chaque minute (`auto_web rate_limit.clj:31-36`) | US-009 |
| SEC-020 | must | Écart | `/all-kind-of-checks`, `/check-url`, `/w3c-validate`, `/api` publics ; ACAO `*` | US-001 |
| TST-001 | must | Écart | Seulement dev et prod, pas de recette | US-003 |
| TST-003 | must | Partiel | Tout environnement qui a `GMAIL_*` envoie de vrais e-mails | US-003 |
| TST-004 | should | Écart | Hôte DB, SMTP et W3C codés en dur ; `MYSQL_ADDON_HOST` ignoré | US-033 |
| TST-005 | should | Écart | `Instant/now` et `now()` SQL appelés directement | US-033 |
| TST-006 | should | Écart | Limites, délais et essais codés en dur | US-033 |
| TST-007 | should | Partiel | `/ping` ne teste ni MySQL ni SMTP | US-033 |
| LEG-001 | must | Partiel | Pas de lien légal sur agora2, `contact-validated`, page de diagnostic | US-023 |
| LEG-002 | must | Écart | Capital et téléphone absents ; « Hephaistox » contre « SASU CAUMOND » ; `mailto` de l'hébergeur cassé | US-023 |
| LEG-003 | must | Écart | Base légale, durées, transferts hors UE, droits, CNIL et date absents ; liste de données fausse | US-024 |
| LEG-004 | must | Écart | Le cookie `lang` n'est ni nommé ni daté | US-024 |
| LEG-005 | must | Partiel | Services tiers sans pays, sans transfert hors UE, Trustpilot absent | US-024 |
| LEG-006 | should | Écart | « en visitant notre site… vous acceptez expressément » (`privacy.html:69`) | US-024 |
| LEG-008 | should | Partiel | « © 2026 » écrit en dur ; absent de `contact-validated` | US-023 |
| CMP-006 | should | Partiel | Un 400 donne un message générique, sans proposer de recharger | US-014 |
| CMP-007 | must | Écart | Pas de clé d'idempotence ; le JS abandonne à 8 s et renvoie alors que le serveur peut traiter environ 90 s | US-012 |
| CMP-008 | must | Partiel | E-mail réessayé sans dédoublonnage | US-012 |
| CMP-009 | must | Partiel | E-mail envoyé avant l'INSERT | US-012 |
| ACC-001 | must | Écart | Plusieurs critères A et AA non tenus (voir AFF et ACC) | FEAT-007, FEAT-008 |
| ACC-002 | must | Écart | Bords des champs à 1,6:1, focus supprimé | US-017, US-019 |
| ACC-003 | must | Écart | Liens sans soulignement, de la même couleur que le texte | US-019 |
| ACC-004 | must | Partiel | Icônes décoratives sans `aria-hidden`, icônes sociales sans alternative | US-018 |
| ACC-005 | must | Écart | Burger et croix sans nom ; boutons de langue sans état | US-017, US-018 |
| ACC-008 | must | Partiel | Pas de `<main>` ni de `<nav>` ; 5 `<h1>` sur l'accueil ; aucun `<h1>` dans la politique | US-018 |
| ACC-010 | must | Partiel | Erreurs en bulles éphémères ; 400 serveur générique | US-014 |
| ACC-011 | must | Partiel | Boutons « en » et « fr » sans attribut `lang` | US-018 |
| ACC-013 | must | Partiel | Pied de page en hauteur fixe | US-020 |
| ACC-018 | should | Partiel | `heartbeat`, `w3-animate-*` et défilement doux non coupés sous `reduce` | US-020 |
| ACC-019 | should | Partiel | Lignes de plus de 100 caractères | US-020 |
| ACC-021 | should | Écart | Aucune déclaration d'accessibilité | US-026 |
| PRF-001 | should | Partiel | « À propos de ce site » liée seulement depuis le menu des articles | US-025 |
| PRF-002 | should | Écart | Engagements vie privée, RGPD, UE, accessibilité et sécurité absents | US-025 |
| PRF-003 | should | Écart | Traceurs non listés | US-024, US-025 |
| PRF-004 | should | Écart | Poids affirmé sans mesure ni date ; mention de bibliothèques archivées | US-025 |
| PRF-005 | should | Écart | Aucun renvoi aux documents | US-025 |
| PRF-006 | should | Écart | Aucun écart déclaré | US-025 |
| PRF-008 | should | Partiel | Aucun seuil publié | US-025 |
| LIV-001 | must | Écart | `.clj`/`.cljs`/`.cljc` dans le jar (`build.clj:126`), source maps, `cv_caumond.docx` | US-005 |
| LIV-002 | must | Écart | Une vingtaine d'images inutilisées, `goog/demos` | US-005 |
| LIV-003 | must | Écart | Closure, compilateur et REPL cljs, `goog/testing` livrés (jar de 69 Mo) | US-005 |
| LIV-004 | must | Écart | Outils de diagnostic exposés en prod | US-001 |
| CHD-001 | must | Partiel | Clever déploie sans attendre la CI | US-002 |
| CHD-002 | must | Écart | `build.sh` ne lance aucun test | US-002 |
| CHD-003 | must | Écart | Ni contrôle du jar ni audit de vulnérabilités | US-002 |
| CHD-004 | should | Écart | Aucun contrôle d'accessibilité | US-004 |
| CHD-005 | should | Écart | Aucune mesure de sobriété | US-004 |
| CHD-006 | should | Écart | Aucun résultat livré avec la version | US-004 |
| CHD-007 | must | Écart | Pas de recette ; la prod reconstruit depuis les sources | US-003 |
| COD-001 | must | Écart | `check_url.clj:21`, bloc commenté de `realisations.html:129-140`, commentaires du workflow | US-035 |
| JRN-002 | must | Écart | Aucun comptage par page ni par point d'entrée | US-032 |
| JRN-011 | must | Écart | Aucune alerte, journaux non structurés | US-011 |
| JRN-012 | should | Écart | Aucune vue de mesure | US-032 |
| EXP-001 | should | Partiel | Région non déclarée ; les données du formulaire passent par Gmail (États-Unis) | US-036 |
| EXP-002 | must | Partiel | Pas de licence pour Plus Jakarta Sans ; photos et logos sans provenance | US-037 |
| EXP-006 | should | Partiel | INSERT non idempotent rejoué | US-012 |
| EXP-007 | should | Partiel | POST /contact attend les retries de l'INSERT | US-012 |
| IMP-001 | should | Écart | Pas de mode imprimable activable | US-028 |
| IMP-002 | should | Partiel | Bandeaux blancs invisibles à l'impression, boutons imprimés, 4 pages sans `print.css` | US-028 |
| IMP-003 | should | Écart | Pas de sortie du mode imprimable | US-028 |
| SOB-001 | should | Partiel | Langue et menu mobile inutilisables sans JS | US-017 |
| SOB-002 | should | Écart | Accueil ≈ 736 Ko, rivalis ≈ 959 Ko, réalisations ≈ 1,5 Mo | US-029 |
| SOB-003 | should | Partiel | Page de diagnostic : 144 Ko de JS compressé | US-029 |
| SOB-004 | should | Écart | Font Awesome complet (83 Ko) pour environ 200 classes utilisées | US-029 |
| DEP-001 | must | Partiel | Images, polices et favicon `immutable` sans empreinte | US-030 |
| REF-001 | must | Partiel | Aucun `rel=canonical` ; `/x/` et `/x` répondent tous deux ; `og:url` erroné | US-031 |
| REF-002 | must | Partiel | Même titre en FR et EN sur l'accueil ; descriptions qui recopient le titre | US-031 |
| REF-003 | should | Écart | Plusieurs `<h1>` (11 sur rivalis) ; aucun dans la politique | US-018 |
| SWB-003 | must | Écart | POST /contact sans jeton anti-falsification | US-013 |
| SWB-004 | must | Écart | Cookie `lang` sans `Secure` ni `SameSite` | US-016 |
| SWB-005 | must | Écart | CSP en report-only, `unsafe-inline`, `onclick` inline | US-015 |
| SWB-013 | could | Écart | Pas de `Permissions-Policy` | US-015 |
| SWB-014 | must | Partiel | Tout `public/**` du classpath est servi (`manifest.edn` exposé) | US-006 |
| WAC-001 | must | Écart | Pas de lien d'évitement | US-017 |
| WAC-003 | must | Écart | Pas d'`autocomplete` sur le formulaire | US-014 |
| WAC-004 | should | Partiel | Aucune règle `forced-colors` | US-019 |
| JRW-001 | should | Écart | Provenance des visites non comptée | US-032 |
| JRW-002 | must | Écart | Pas de `report-uri` CSP | US-015 |
| JRW-003 | should | Écart | Robots non comptés | US-032 |
| JRW-004 | should | Écart | Erreurs JS non remontées | US-032 |

## Non vérifiables depuis le dépôt

SWB-001 (« force HTTPS » Clever), TST-002 (pas de recette), CMP-002, CMP-003, CMP-005 (schéma hors dépôt), JRN-005, JRN-007, JRN-008,
EXP-003, EXP-004, EXP-005 (configuration Clever), SOB-005 (EcoIndex non mesuré), WAC-005 (pas de test au liseur d'écran),
ACC-017 (sous-titres de la vidéo YouTube). Les stories US-003, US-004, US-007, US-018, US-034 et US-036 les rendent vérifiables.
Aussi non vérifiés au rendu : le TLS du proxy Clever (SEC-001), la taille des cibles (AFF-011).

## Conformes

TRC-001, TRC-004, TRC-005, SEC-003, SEC-005, SEC-012, CMP-001, AFF-008, AFF-011 (probable), ACC-006, ACC-007, ACC-009, ACC-012,
PRF-007, JRN-003, JRN-004, JRN-006, SOB-006, DEP-002, REF-004, REF-006, SWB-002, SWB-006, SWB-007, SWB-008, SWB-009, SWB-010,
SWB-011, SWB-012, WAC-002.

## Non applicables (pas de comptes ni de connexion)

TRC-008, SEC-009, SEC-010, SEC-015, LEG-007, CMP-004, ACC-014, ACC-015, ACC-016, ACC-020, JRN-001, JRN-009, JRN-010,
REF-005, SWB-015.

## Recoupements avec les issues existantes de landing

Relecture des 160 issues (ouvertes et fermées) le 2026-12-03 : **aucun doublon strict**. Il y a quatre recoupements partiels.

| Issue | État | Recoupement | Décision |
|---|---|---|---|
| #81 Auto-deploy via GitHub Actions, déploiement conditionné à la CI | fermée | AC-002-01 : conditionner le déploiement à la CI. #81 l'avait livré, mais le déploiement actuel (Clever reconstruit à chaque push, `clevercloud/build.sh`) ne l'est plus. | US-002 rétablit ce que #81 avait livré, à citer dans la story |
| #14 Endpoint securization | fermée, 2 cases non cochées | Case « Logging and monitoring » = US-011 (journal des événements de sécurité). Case « reCAPTCHA » ≈ preuve de calcul (US-009 AC-009-04). Un captcha tiers ne passerait pas REQ-TRC-007 et REQ-SWB-008 : il faut une preuve de calcul servie par l'application. | US-011 et US-009 reprennent ces deux cases |
| #145 RGPD, étendre la politique de confidentialité à Agora | ouverte | Même page (`privacy.html`) que US-024, mais pour Agora (comptes, OAuth), aujourd'hui retiré du routage | Pas de doublon. Faire US-024 maintenant ; #145 complétera la page quand Agora reviendra |
| #150 RGPD, résidus après effacement (point 1 : rétention des sauvegardes Clever) | ouverte | AC-036-03 : documenter la sauvegarde MySQL et sa durée de conservation | Pas de doublon. US-036 documente la rétention ; #150 en tire la conséquence pour l'effacement des comptes Agora |

Les autres issues ouvertes (#142, #143, #151, #152 RGPD Agora ; #66, #68, #69 SEO Agora ; #74 à #77 acceptation ;
#91, #127, #149, #5) portent sur Agora ou sur le contenu, hors du périmètre de cet audit. Les issues RGPD d'Agora
relèveront de `socle_compte.sysreq` quand Agora, avec ses comptes, reviendra dans landing.
