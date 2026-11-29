---
epic: epic-game-engine
date: 2026-11-29
verdict: rejected
criteria: declared
headless: false
---

# Rétrospective — epic 2, Moteur de contrée testé

## Epic summary

- **Epic :** `epic-game-engine` (epic 2), dossier `_bmad-output/initiative-belote/epic-game-engine/`.
- **Entrées :** 2.1 à 2.7 en `done` ; **2.8 Refactor sweep en `planned`** (attend 1.3). L'auteur a accepté de faire la rétro avec la 2.8 ouverte (2026-11-29). Aucune entrée n'est restée en `built`.
- **Plages par plan** (historique linéaire, aucun merge) :

| Entrée | Plan | Plage | Commits |
|---|---|---|---|
| 2.1 | story-tracer-bullet-cartes-donne-et-encheres-simples-plan.md | a54b830..49a692a | 8d21744, 49a692a |
| 2.2 | story-contre-surcontre-et-capot-plan.md | 49a692a..8fdbcae | 670f6e6, fc6f0bf, 8fdbcae |
| 2.3 | story-jeu-de-la-carte-plis-et-obligations-plan.md | 8fdbcae..048c11f | 7ff4d71, 62fd070, 048c11f (plan 2.4) |
| 2.4 | story-belote-rebelote-plan.md | 048c11f..017057f | 82948c7, 017057f |
| 2.5 | story-decompte-d-une-donne-plan.md | 017057f..6d10c86 | 30fa430, 6d10c86 |
| 2.6 | story-enchainement-des-donnes-et-fin-de-partie-plan.md | 6d10c86..b61e79d | af2089f, b61e79d |
| 2.7 | story-autoplay-et-proprietes-du-moteur-plan.md | b61e79d..HEAD (inférée, HEAD = 22b7754) | 3dec032, 22b7754 |

- **Preuves disponibles :** fichier d'epic (Done when déclaré), exigences E1 à E8, entrées de `tickets.toml`, 7 plans avec journal de revue et résultat de vérification, commits, sortie de `git_evidence.py` par plage, diff complet `a54b830..HEAD -- server` (4 780 lignes).
- **Preuves absentes :** aucun fichier de story (aucune entrée tirée) ; aucun `deferred-work.md` ; aucune rétrospective précédente (l'epic 1 n'est pas terminé) ; pas de journaux de session pour 2.1 à 2.6 (seule la session de 2.7 est connue). L'analyse des leçons de processus se limite donc aux plans et à leurs journaux de revue.

## Findings

Revue de diff : `bmad-review` sur le diff complet de l'epic, lentilles adversarial (A), edge-case-hunter (E) et verification-gap (V), en sous-agents. Chaque constat a été revérifié sur la source avant d'être retenu. Dispositions : **fix** (action en 2.8), **defer** (entrée de l'epic 3), **spec** (réconciliation proposée), **question** (décision de l'auteur), **accept** (écart accepté, à ne plus signaler).

### Vues agrégées (calculées en ligne, sans sous-agent)

| # | Constat | Source | Disposition |
|---|---|---|---|
| G1 | **Architecture :** aucune dépendance de `belote.domain` hors `java.*`, et aucun code hors du domaine ne l'importe encore. La pureté (AD-2) tient sur tout l'epic. | `grep import` sur `server/src/main/java/belote/domain/*.java` ; `LayeringTest` vert | accept (constat positif) |
| G2 | **Croissance :** `Engine.java` (454 lignes) a été modifié par les 7 entrées (+157, +65, +100, +30, +4, +41, +57 net). Il reste découpé en sections (enchères, jeu, donne, AutoPlay), mais c'est le fichier qui grossit à chaque entrée. `PlaySweepTest.java` (513 lignes) a été touché par 5 entrées. | `git_evidence.py` par plage ; taille actuelle | fix (2.8 : évaluer un découpage d'`Engine` et de `PlaySweepTest`) |
| G3 | **Duplication :** `GameState` a 15 composants positionnels, et 11 appels `new GameState(` les recopient tous : 6 dans `Engine`, et 5 dans les tests (`AutoPlayTest.markedAuto`, `GameEndTest:255,259`, `GameStates:212,219`), qui réécrivent leurs propres copies « avec un champ changé ». Chaque nouveau champ (déclarations en 2.4, score en 2.5 et 2.6) a obligé à toucher tous ces appels. | `Engine.java:273,280,387,401,407,451` ; tests cités | fix (2.8 : des méthodes `with…` sur `GameState`, réutilisées par les tests) |
| G4 | **Écart de conventions :** deux fois, des lignes de plus de 120 caractères ont été corrigées en revue (2.3 n°1, 2.7 n°3). Rien ne fait respecter cette limite automatiquement. | journaux de revue des plans 2.3 et 2.7 | fix (2.8 : un contrôle de longueur de ligne dans le build, ou accepter la correction en revue) |
| G5 | **Spec et réalisation :** la décision « une équipe preneuse qui fait les 8 plis réussit toujours son contrat, même à 170 ou 180, contré ou surcontré » (auteur, 2026-11-29) n'existe que dans la Javadoc de `Scoring` et dans le plan 2.5. Lu à la lettre, le PRD FR-13 dit l'inverse (162 < 180, donc chute), et `precisions-regles.md` ne la mentionne pas. FR-13 dit aussi « le preneur », alors que le moteur raisonne par équipe. Recoupe A1. | `Scoring.java:7-19` ; PRD FR-13 ; `precisions-regles.md` | spec |
| G6 | **Spec et réalisation :** la note « Source conflict » de l'epic (CAP-6, « une partie sans joueur va à 1000 ») n'est plus à jour : la spec est déjà corrigée (CAP-6 success, ligne CAP-6 de `precisions-regles.md`). Seule reste la question ouverte « table que personne ne joue », à trancher avant l'inception de l'epic 3. | `epic-game-engine.md`, Notes ; `spec-belote-contree.md:44,104` | question (et mise à jour de la note à la clôture de l'epic) |

### Revue de diff, frontières entre entrées

| # | Constat | Source | Disposition |
|---|---|---|---|
| V1 | **Frontière 2.1/2.6 :** aucun test ne vérifie que le score cumulé survit à une redistribution après quatre passes en cours de partie. Tous les tests de redistribution partent de `newGame` (0/0). `GameEndTest.theLastResultSurvivesARedealOfTheNextDeal` part de 400/260 mais ne vérifie pas le score, et les parties aléatoires ne redistribuent presque jamais (1 passe sur environ 46 actions). Une régression qui remettrait le score à zéro passerait inaperçue. | `Engine.pass` (redistribution) ; `GameEndTest` (test de redistribution) ; `DealTest`, `AutoPlayTest`, `PlaySweepTest` | fix (2.8 : ajouter une assertion sur le score) |
| V2 | **FR-8 :** le cas « je ne peux pas fournir, et mon partenaire est maître parce qu'il a coupé » n'a aucun test. `CardPlayTest:56` rend le partenaire maître avec un `AS` à la couleur. Si l'ordre des deux contrôles de `legalCards` s'inversait, le joueur devrait surcouper son propre partenaire, sans qu'aucun test n'échoue. Le Done when 1 demande un test pour chaque cas de coupe. | `Engine.legalCards` ; `CardPlayTest.java:56-112` | fix (2.8) |
| A4 | **Frontière 2.4/2.7 :** aucun test n'enchaîne de vrais `decide` à travers les chemins mixtes pour lesquels la règle de la rebelote existe : (a) l'AutoPlay pose la première carte de la paire, puis le joueur déclare la rebelote (0 point, jeu forcé bloqué) ; (b) le joueur déclare la belote, puis l'AutoPlay pose la seconde carte (20 points perdus). Les parties aléatoires sont séparées : l'une ne joue jamais en automatique, l'autre ne déclare jamais. | `PlaySweepTest` (deux balayages de parties) ; `AutoPlayTest` (cas de la rebelote) | fix (2.8 : deux scénarios et un balayage mixte) |
| A5 / E4 | **Frontière 2.1/2.6/2.7 :** après une redistribution, `recent.lastMove` est la quatrième passe de la donne abandonnée (marquée `auto` si c'en était une), alors que `nextDeal` laisse `lastMove` vide. Le début d'une donne a donc deux formes, et la Javadoc de `Recent` ne décrit que le cas de `nextDeal`. | `Engine.apply` et `Engine.pass` ; `Recent.java:13-14` ; test « quatre passes auto » de `AutoPlayTest` | fix (2.8 : choisir vider ou documenter, puis tester) |
| A3 | Dans les parties aléatoires, `choose` tire une action d'enchère uniformément parmi environ 46. Presque toutes les enchères montent donc à 170, 180 ou au capot, et rien ne vérifie quelles lignes du barème ont été atteintes. La vérification de comportement ci-dessous le confirme : avec ce tirage, une partie se joue en deux donnes, deux capots chutés. | `PlaySweepTest` (méthode `choose`) | fix (2.8 : pondérer la passe et vérifier que chaque `Line` est atteinte) |
| A6 / E1 / E2 | `GameState` et `Contract` acceptent des états que le moteur ne construit jamais : `PLAYING` sans contrat, plusieurs sièges dans `toAct` pendant le jeu, `toAct` différent du siège qui doit jouer, tailles de main incohérentes, capot contré. Le moteur y lève alors `NoSuchElementException` ou attribue une carte au mauvais siège (`Trick.with` suit `nextSeat`). Rien de tout cela n'est atteignable aujourd'hui, mais l'epic 3 restaurera des états depuis des instantanés (AD-3, AD-12). | `GameState.java` (constructeur compact) ; `Contract.java` ; `Engine.playCard` | defer (epic 3 : valider à la frontière de restauration) |
| A9 | En `DEAL_OVER`, toute action, y compris un AutoPlay déclenché par un chrono au moment même où tombe la huitième carte, reçoit `NOT_YOUR_TURN`, le code d'une erreur de joueur. Aucun prédicat ne dit que la table doit appeler `nextDeal`. | `Engine.rejectCode` ; `Engine.autoPlay` | defer (epic 3 : contrat de `TableActor`) |
| A10 | `forcedSeat` est toujours vide pendant les enchères, même quand la seule action légale est de passer (après un capot adverse). Chaque siège attend alors 15 s, soit jusqu'à 45 s de table morte. Cela suit FR-20 à la lettre (« une seule carte légale »), mais aucune décision n'est écrite, et `severalLegalCardsOrBiddingAreNotForced` fige ce comportement. | `Engine.forcedSeat` ; test `AutoPlayTest` (cas non forcés) | question |
| A8 | Une carte légale envoyée avec une déclaration non offerte reçoit `ILLEGAL_CARD`, comme une carte illégale. | `Engine.rejectCode` ; `RejectCode.java` | defer (epic 3 : protocole et messages du client) |
| A12 | La vue ne porte que la dernière déclaration (`recent.belote`). Une fois la rebelote posée, aucun siège ne sait plus si la belote avait été déclarée, c'est-à-dire si les 20 points comptent, avant le décompte. | `Recent.java:9-10` ; `PlayerView.java` | defer (epic 3 : affichage de la belote) |
| A11 | `Scoring.score(GameState)` lève une exception en `GAME_OVER`, alors que l'état final contient la donne jouée. | `Scoring.java:38-41` | fix (2.8, ligne directe) |
| A13 | Deux constantes indépendantes pour le même fait (`Engine.CARDS_PER_HAND` et `GameState.TRICKS_PER_DEAL`), et `hasPlayed` suppose sans le dire qu'un siège ne joue qu'une carte par pli. | `Engine.java:42` ; `GameState.java:56` ; `Engine.hasPlayed` | fix (2.8, mineur) |
| A2 | L'oracle du barème de `PlaySweepTest.assertDealResult` reprend la logique de `Scoring` (`made = allTricks \|\| reached`). Il copierait donc une erreur au lieu de l'attraper. Le barème reste couvert par les 23 tests à chiffres littéraux de `ScoringTest`. | `PlaySweepTest` (`assertDealResult`) ; `ScoringTest` | accept |
| A7 | La main de la vue garde l'ordre du mélange, et les graines suivantes viennent du flux SplitMix64 de la donne. En théorie, cet ordre laisse fuir de l'information sur la graine. Remonter à la graine demanderait d'inverser des tirages réduits modulo de petites bornes sur 64 bits, ce qui est hors de portée dans un jeu entre amis. L'affichage trié revient au client. | `Engine.deal` ; `Engine.viewFor` ; `Rng.java` | accept (noter pour le client : trier la main à l'affichage) |
| E3 | La surcharge de test `Scoring.score(...)` ne vérifie pas toutes les incohérences de chiffres bruts. | `Scoring.java:57-73` | accept (aide de test, aucun chemin du moteur) |

### Leçons de processus (à partir des plans)

- **P1.** Le même type de constat revient dans 2.2, 2.3, 2.4, 2.5 et 2.6 : « garde manquante pour un état que le moteur n'atteint jamais ». Il est rejeté à chaque fois, sauf une fois en 2.6. Aucune convention n'est écrite : chaque revue le redécouvre (2.2 n°2 et 3, 2.3 n°3, 2.4 n°4, 2.5 n°4, 2.6 n°1).
- **P2.** Toutes les revues ont été `quick` (`review_source: pinned`), y compris pour les entrées à risque élevé (2.2, 2.3, 2.5). Les trous trouvés ici (V1, V2, A4) sont aux frontières entre entrées, là où une revue par entrée ne regarde pas.
- **P3.** Deux décisions de règle prises en cours de build (FR-5 en 2.2, et en 2.5 la règle « tous les plis = réussi ») ont été traitées différemment. La première est entrée dans `precisions-regles.md`, la seconde non (G5).

## Behavior verification

Le moteur n'a pas encore de point d'entrée à l'exécution : l'epic 3 le branche sur la table. Un programme jetable, `Drive.java` dans le scratchpad et compilé contre `server/target/classes`, a joué des parties entières comme le fera la table : enchères tirées parmi `legalActions`, chaque carte jouée en `AutoPlay` (`FORCED` quand `forcedSeat` le dit, `TIMEOUT` sinon) et `nextDeal` entre les donnes.

- **Graine 7, enchères uniformes :** 2 donnes, deux capots chutés (`CAPOT_FAILED`, 500 à EW), 1 redistribution, puis `GAME_OVER` sur EW à 0/1000. Deux exécutions donnent une sortie identique. Recoupe A3.
- **Graine 11, enchères plafonnées à 130 :** 8 donnes, 3 redistributions, 99 coups `FORCED` et 157 `TIMEOUT`, lignes `SIMPLE_FAILED`, `DOUBLED_FAILED` et `SIMPLE_MADE` (E 130 pique, NS 20 et EW 150). Fin en `GAME_OVER` sur EW à 340/1110.
- **Graine 23 :** 6 donnes, lignes `SIMPLE_MADE`, `SIMPLE_FAILED`, `REDOUBLED_FAILED` (640) et `DOUBLED_FAILED`. Fin en `GAME_OVER` sur EW à 300/1300.
- **Dans tous les cas :** après la fin, la vue a `legalActions` vide et le score final, et un `AutoPlay` reçoit `Rejected[GAME_OVER]`. Aucun refus inattendu pendant les parties.

Non exercé : le moteur dans le serveur déployé (attend 1.3 et l'epic 3).

## Previous-retro follow-through

Rien à vérifier : il n'existe aucun fichier de rétrospective précédente. L'epic 1 est l'epic qui précède, mais il n'est pas terminé (1.1, 1.3 et 1.8 restent ouvertes) et n'a pas de rétro.

## Action items

Toutes les actions sont **proposées, pas appliquées**. Aucune ligne de code ni de spec n'a été modifiée par cette rétro.

| # | Action | Origine | Responsable |
|---|---|---|---|
| 1 | Dans le refactor sweep 2.8, ajouter les tests manquants aux frontières : le score qui survit à une redistribution en cours de partie, le cas FR-8 du partenaire maître par coupe, et les deux scénarios belote/rebelote mixtes avec un balayage mixte. | V1, V2, A4 | build de la 2.8 (`bmad-build`) |
| 2 | Dans la 2.8, choisir le `recent.lastMove` après une redistribution (vider, ou documenter que c'est la passe qui l'a causée), puis le tester. | A5 / E4 | auteur (choix), puis build de la 2.8 |
| 3 | Dans la 2.8, pondérer les enchères des parties aléatoires et vérifier que chaque `DealResult.Line` est atteinte. | A3 | build de la 2.8 |
| 4 | Dans la 2.8, ajouter des méthodes `with…` sur `GameState` pour les 11 recopies, évaluer un découpage d'`Engine` et de `PlaySweepTest`, accepter `GAME_OVER` dans `Scoring.score`, et unifier les deux constantes de 8. | G2, G3, A11, A13 | build de la 2.8 |
| 5 | Réconcilier la spec : ajouter à `precisions-regles.md` la ligne FR-13/FR-14 « l'équipe preneuse qui fait les 8 plis réussit toujours son contrat, quel qu'en soit le niveau ; preneur s'entend de son équipe » (auteur, 2026-11-29), ou corriger FR-13. | G5, A1, P3 | auteur, avec `bmad-spec` |
| 6 | Trancher : la seule passe possible pendant les enchères (après un capot) est-elle jouée tout de suite comme un coup forcé, ou attend-elle le chrono ? Écrire la décision sous FR-20 dans `precisions-regles.md`. | A10 | auteur, avant l'inception de l'epic 3 |
| 7 | Porter en entrées de l'epic 3 : valider les états restaurés depuis un instantané (A6/E1/E2), le contrat `DEAL_OVER` → `nextDeal` et son code de refus (A9), un code pour une déclaration non offerte (A8), et la belote visible dans la vue (A12). | A6, E1, E2, A8, A9, A12 | inception de l'epic 3 (`bmad-ticket`) |
| 8 | Écrire une convention pour arrêter le cycle des revues sur ce point : les records du domaine ne valident que les invariants bon marché, et les états construits hors du moteur sont validés à la frontière de restauration (epic 3). | P1 | auteur (règle à ajouter à `AGENTS.md` avec `bmad-project-context`) |
| 9 | Pour les entrées à risque élevé de l'epic 3, envisager une revue `thorough`, ou une revue à la frontière avec l'entrée précédente. | P2 | auteur (réglage de `bmad-build`) |
| 10 | À la clôture de l'epic, mettre à jour la note « Source conflict » de l'epic (CAP-6), qui n'est plus d'actualité. | G6 | auteur, avec `bmad-ticket` |

## Acceptance verdict

**Machine : rejected.** Décision humaine : aucune pour l'instant, donc l'epic est enregistré comme *non accepté*.

Critères déclarés (Done when de `epic-game-engine.md`) :

1. **Tests FR-1 à FR-11 : presque tenu.** Chaque règle a ses tests, refus compris, et chaque règle de clôture a le sien. Il manque le cas de coupe « partenaire maître par coupe » (V2), alors que le critère demande chaque cas.
2. **Barème, priorités et belote : tenu.** `ScoringTest` (23 tests) couvre chaque ligne de FR-14, chaque priorité et chaque règle de FR-15 avec des chiffres littéraux.
3. **`legalActions` égale l'ensemble accepté par `decide`, et aucune vue ne contient la graine ni une main adverse : tenu.** C'est `assertCandidates` et `assertViews` dans `PlaySweepTest`, sur les parties joueurs et AutoPlay. A7 est accepté.
4. **Partie jusqu'à 1000 en AutoPlay rejouée à l'identique, redistributions sans fin : tenu.** C'est `wholeAutoPlayedGamesEndWithAWinnerAndReplay`, `allAutoDealsRedealWithTheDealerTurningEachTime`, et la vérification de comportement ci-dessus.
5. **Tests verts dans le build de l'image déployée en production : pas tenu.** L'image se construit localement avec les tests (plans 2.1 à 2.7), mais il n'y a pas encore de production : la 1.3 n'est pas faite.

Raisons du rejet : l'entrée **2.8** n'est pas finie (`pending_tickets` = [2.8]), le critère 5 n'est pas tenu, et le critère 1 a un trou (V2). Aucun constat bloquant sur le comportement du moteur : la vérification de comportement et les trois lentilles n'ont trouvé aucune règle mal appliquée. Les actions 1 à 4 se placent naturellement dans la 2.8, qui fermerait aussi le critère 1. Une fois la 1.3 et la 2.8 faites, une rétro reprise sur ce document pourra rendre **accepted** ou **accepted-with-open-items**, selon les entrées reportées à l'epic 3.

## Open questions

- **Passe forcée aux enchères (action 6) :** la seule passe possible est-elle jouée tout de suite, ou attend-elle le chrono ? La réponse change `forcedSeat` et le rythme de la table de l'epic 3.
- **`lastMove` après une redistribution (action 2) :** faut-il le vider ou garder la passe ? Ce choix compte pour le compteur de coups automatiques d'affilée de FR-21 dans l'epic 3.
- **Table que personne ne joue (G6) :** la question ouverte de la spec (socle ou FR-21) est à trancher avant l'inception de l'epic 3.
- **Revue des diffs de 2.1 à 2.6 :** elle n'a eu accès à aucun journal de session. Les raisons des détours pris en cours de build ne sont connues que par les plans.
