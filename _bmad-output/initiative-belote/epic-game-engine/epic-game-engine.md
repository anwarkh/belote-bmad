---
type: epic
title: "Moteur de contrée testé"
parent: initiative-belote
covers: [CAP-4, CAP-5]
after: []
assignee: ""
risk: medium
---

# Moteur de contrée testé

## Description

Le paquet `belote.domain` arbitre une partie complète de contrée selon les règles maison du PRD (FR-1 à FR-17) : donne, enchères avec contre, surcontre et capot, jeu de la carte, belote-rebelote, décompte et fin de partie à 1000 points. Le moteur est pur (AD-2) : `decide(GameState, Action, Rng)` et `viewFor(GameState, Seat)`, sans IO ni horloge, avec un aléa reproductible dérivé de la graine de la donne (AD-12). Il est le seul juge de la légalité, livrée dans `PlayerView.legalActions`, et il fournit l'action `AutoPlay` dont l'epic 3 se sert pour le chrono (AD-14). L'epic porte CAP-4 et CAP-5. La ligne AutoPlay est une fondation demandée par l'epic 3 dans le découpage de l'initiative.

## Outcome

Pour l'auteur, l'epic 3 branche un moteur déjà juste et prouvé au lieu de déboguer les règles en partie réelle. Le signal est celui de CAP-4 et CAP-5 : chaque règle de clôture des enchères, chaque cas de coupe et chaque ligne du barème a un test automatisé qui passe (NFR-12).

## Requirements

- E1 (CAP-4) : cartes et donne. 32 cartes, ordre et valeur à l'atout et hors atout de la belote standard, 8 cartes par joueur (FR-1). Premier donneur tiré au hasard, rotation N→W→S→E du donneur, de la parole et du jeu, nouveau donneur après une redistribution, mélange à chaque donne (FR-2). Graine par donne et `Rng` dérivé de `(graine, compteur)` (AD-12). Codes de cartes et de sièges des conventions.
- E2 (CAP-4) : enchères. Valeurs de 90 à 180 par 10, capot au-dessus, ordre de parole, reprise de parole après une nouvelle enchère (FR-3). Capot annonçable tant qu'aucun contre n'est posé (FR-4). Contre et surcontre (FR-5). Les quatre règles de clôture et la redistribution (FR-6).
- E3 (CAP-4) : jeu de la carte. Entame (FR-7), fournir, couper, surcouper, pisser, se défausser (FR-8), monter à l'atout (FR-9), refus de toute carte illégale (FR-10). Plis, dix de der, fin de donne après le huitième pli.
- E4 (CAP-4) : belote-rebelote. Déclaration par le joueur en posant le roi ou la dame d'atout, 20 points seulement si les deux déclarations sont faites, jamais de déclaration automatique (FR-11).
- E5 (CAP-5) : décompte d'une donne. Points de plis et arrondi séparé (FR-12), réussite du contrat (FR-13), barème et ses priorités (FR-14), belote dans le décompte (FR-15).
- E6 (CAP-5) : enchaînement des donnes et fin de partie. Score cumulé, victoire à 1000 points, égalité exacte qui ajoute une donne (FR-16). Détail du décompte et score cumulé dans la vue de chaque joueur (FR-17).
- E7 (CAP-4, AD-2, AD-6) : vues. `viewFor` ne livre que la main de son siège, sans graine, mains adverses ni état du `Rng`. `legalActions` est la seule source de légalité, et `decide` rejette par un `Rejected(code)` toute action qui n'y figure pas. `recent` porte la part de jeu de ce qui vient de se passer : dernier pli complet, dernier coup avec `auto`, belote annoncée, dernier décompte.
- E8 (fondation, AD-14, FR-19, FR-20) : l'action `AutoPlay(seat, reason ∈ {timeout, forced, absent})`. Pendant les enchères, elle passe. Pendant le jeu, elle pose une carte légale tirée par le `Rng`. Une carte seule jouable est signalée `forced`, sauf le roi ou la dame d'atout quand une déclaration est possible. Le moteur ne s'enchaîne jamais lui-même : le chrono et l'envoi appartiennent à l'epic 3.

## Done when

1. Chaque règle de FR-1 à FR-11 a son test JUnit. À partir de FR-3, il montre que `decide` accepte l'action légale et rejette l'action illégale avec son code. Chaque règle de clôture des enchères (FR-6) et chaque cas de coupe (FR-8, FR-9) a son test (CAP-4, NFR-12).
2. Chaque ligne du barème (FR-14), chaque règle de priorité et chaque règle de belote (FR-15) a un test JUnit qui passe (CAP-5, NFR-12).
3. Sur des donnes tirées au hasard, un test montre que `legalActions` est exactement l'ensemble des actions de joueur que `decide` accepte (`AutoPlay` n'en fait pas partie), et qu'aucune vue ne contient la graine ni une main adverse.
4. Une partie aux enchères tirées au hasard parmi `legalActions` et aux cartes jouées par `AutoPlay` va jusqu'à 1000 points, et la même graine la rejoue à l'identique (AD-12). Une suite de donnes entièrement en `AutoPlay` redistribue sans fin et sans erreur, le donneur tournant à chaque fois.
5. Tous les tests passent dans le build de l'image déployée en production.

## Boundaries

Cet epic suit la frontière du domaine : le seul paquet `belote.domain`, pur. Il n'écrit ni `TableActor`, ni chrono, ni sérialisation JSON, ni fixture de protocole, ni écran : l'epic 3 branche le moteur sur la table, le protocole et le client. Le hors-périmètre de jeu est celui de la spec : générale, sans-atout, tout-atout et annonces.

## References

- parent — _bmad-output/initiative-belote/initiative-belote.md, Notes (moteur en epic séparé)
- spec — _bmad-output/initiative-belote/spec-belote-contree/spec-belote-contree.md, CAP-4, CAP-5, Non-goals
- prd — _bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md, §2.3 FR-1 à FR-17, FR-19, FR-20, §8 glossaire
- constraint — même PRD, NFR-12
- architecture — _bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md, Design Paradigm, AD-2, AD-6 (vues, information cachée), AD-12, AD-14 (AutoPlay), Consistency Conventions (glossaire, sièges, cartes, tests)

## Notes

- Decision: le moteur reste un epic séparé de la partie à quatre. Sa fin se vérifie par « tous les tests passent dans l'image déployée » (initiative, 2026-11-21).
- Decision: l'entrée 1 est le tracer bullet. Elle pose `decide`, `viewFor`, `legalActions`, `newGame(seed)`, les codes de refus et le constructeur d'état de test, que toutes les entrées suivantes étendent. Le contre, le surcontre et le capot (entrée 2), la story la moins sûre, viennent juste après (2026-11-22).
- Decision: une seule piste dans l'ordre, car toutes les entrées touchent `belote.domain` (2026-11-22).
- Decision: le refactor sweep (entrée 8) est retenu. Aucune suite de bout en bout n'est prévue en clôture : les robots de l'epic 5 la portent, comme pour l'epic 1 (2026-11-22).
- Decision: la rebelote est toujours proposée au joueur qui pose la seconde carte de la paire roi-dame d'atout, même s'il n'a pas déclaré la belote ou si la première carte est partie en automatique. Elle ne rapporte alors rien (FR-11), mais elle bloque le jeu forcé de FR-20 sur cette carte (2026-11-22).
- Decision: le capot est le plafond des enchères. Une fois qu'il est annoncé, il ne reste plus qu'à passer, et aucun capot dans une autre couleur n'est possible (2026-11-22).
- Decision: tant que l'égalité au-delà de 1000 reste exacte, on joue une donne de plus (FR-16, lecture littérale) (2026-11-22).
- Decision: AutoPlay passe toujours pendant les enchères (FR-19). Le moteur redistribue normalement une donne entièrement automatique. L'arrêt d'une partie que personne ne joue est une règle de table, hors de cet epic : la partie est annulée quand les quatre sièges sont absents (2026-11-22).
- Decision: l'entrée 9 est ajoutée avant le refactor sweep, qui l'attend aussi. Elle applique les précisions FR-20/FR-19 (passe forcée) et FR-6/FR-17 (pas de dernier coup après une redistribution) et ferme les trous de tests de la rétrospective (actions 1 et 2). Elle n'attend pas la 1.3 (2026-11-29).
- Source conflict: CAP-6 success — « une partie où aucun joueur n'agit va quand même jusqu'à 1000 points, uniquement par jeu automatique » vs FR-19 + FR-6 (le passe automatique redistribue sans fin) et la décision de l'auteur (partie annulée quand les quatre sièges sont absents). À corriger dans la spec par `bmad-spec`, puis à porter par l'epic qui livre FR-21.
- Waits on epic-platform because: le squelette serveur, le test de couches et le build de l'image (entrées 1.2 et 1.4) ; le Done when n°5 attend aussi le déploiement (1.3).
