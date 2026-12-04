---
type: epic
title: "Une partie à quatre de bout en bout"
parent: initiative-belote
covers: [CAP-1, CAP-3, CAP-6, CAP-9]
after: []
assignee: ""
risk: high
---

# Une partie à quatre de bout en bout

## Description

Quatre amis jouent une partie de contrée complète, jusqu'à 1000 points, sur l'application déployée. Chacun entre avec un pseudo, rejoint la table par le lien partagé, choisit son siège et se déclare prêt. Le `TableActor` branche le moteur de l'epic 2 sur la table, le protocole et le client. Le chrono et le jeu automatique empêchent toute partie de rester bloquée. L'epic porte CAP-1, CAP-3 (sans les invitations), CAP-6 et CAP-9. Il écrit aussi l'instantané de la table, que l'epic 4 relira.

## Outcome

Pour des amis à distance, une partie va au bout sur l'URL publique, depuis un téléphone comme depuis un ordinateur. Le signal est celui de CAP-1, CAP-3, CAP-6 et CAP-9 : une partie complète jouée à quatre, ou par une seule personne en mode test, sans qu'aucun tour ne dépasse 15 s.

## Requirements

- E1 (CAP-1) : le joueur saisit un pseudo, sans compte. Un pseudo déjà connecté est refusé. Le navigateur garde le pseudo (FR-28, FR-29, FR-30 ; AD-7). Il remplace le pseudo provisoire de l'epic 1.
- E2 (CAP-1) : un joueur qui recharge la page retrouve son siège, sa main et la même partie que les autres (FR-29, NFR-3 ; AD-7, AD-13 `watchSeats`).
- E3 (CAP-3) : un joueur crée une table, s'y assoit et obtient le lien `/t/{tableId}`. Celui qui ouvre le lien saisit son pseudo s'il n'en a pas, puis arrive à la table. Une table complète ou disparue renvoie à l'accueil avec un message (FR-33, FR-34 ; AD-8 : registre des tables dans le lobby, une session assise à une seule table, routage des commandes).
- E4 (CAP-3) : chaque joueur choisit son siège en cliquant, et les sièges face à face forment une équipe. Avant le début, on peut changer de siège ou quitter la table. Le bouton Prêt démarre la partie quand les quatre joueurs sont prêts, et changer de siège annule Prêt. La table disparaît quand plus personne n'y est assis (FR-36, FR-37, FR-46 première clause).
- E5 (CAP-4, CAP-5 à l'écran) : la partie se joue à l'écran, avec les seules actions de `legalActions` : enchères avec contre, surcontre et capot, jeu de la carte, belote-rebelote. Le pli complet reste visible 1,5 s et le détail du décompte 5 s. Le score est cumulé jusqu'à la fin à 1000 (FR-1 à FR-17 par le moteur, FR-17 ; AD-5, AD-6). Points de la rétro de l'epic 2 : contrat `DEAL_OVER` → `nextDeal` (A9), code de refus d'une déclaration non offerte (A8), belote déclarée visible dans la vue (A12).
- E6 (CAP-6) : un chrono de 15 s, visible par les quatre joueurs, court pour chaque siège qui a la parole, y compris les deux sièges après un contre. À échéance, `AutoPlay(timeout)` joue. Un coup seul possible part tout de suite (`forced`), passe forcée comprise, sauf l'exception belote. Un coup automatique est signalé aux quatre (FR-18, FR-19, FR-20 ; AD-5, AD-14 ; `precisions-regles.md`).
- E7 (CAP-6) : une table dont les quatre sièges sont absents est annulée et disparaît (FR-47 ; `precisions-regles.md`, ligne CAP-6).
- E8 (CAP-9) : le mode test est demandé à la création par un paramètre caché. Une seule personne y occupe les quatre sièges, depuis un écran en changeant de siège ou depuis quatre onglets. Les règles, le chrono et le décompte s'appliquent. La table n'apparaît dans aucune liste, et le compteur la classe en test (FR-42 ; AD-10, AD-13).
- E9 (fondation de CAP-12, AD-3, AD-14) : `TableState = { GameState, SeatState[4], version }` est encodé avec `schemaVersion` et enregistré dans SQLite à chaque changement, avant la diffusion. `started` et `finished` sont comptés dans la même transaction, et le lobby compte `created` à la création. Au démarrage, les instantanés sont purgés tant que l'epic 4 ne les relit pas. L'instantané est supprimé avec la table (NFR-11). La relecture est hors de cet epic.

## Done when

1. Sur l'URL de production, quatre personnes sur quatre appareils, dont un téléphone de 360 px de large, entrent avec un pseudo, se retrouvent par le lien, choisissent leurs sièges, se déclarent prêtes et jouent une partie jusqu'à 1000 points (CAP-3, E5, NFR-4).
2. Un pseudo déjà connecté est refusé. Un joueur qui recharge la page en pleine donne revient à son siège avec sa main, et les quatre joueurs voient le même état (CAP-1, NFR-3).
3. Des tests du `TableActor`, avec horloge et planificateur manuels, montrent qu'aucun tour ne dépasse 15 s, qu'un coup seul possible part tout de suite, qu'un coup automatique est signalé, et qu'une table dont les quatre sièges sont absents est annulée (CAP-6, FR-47).
4. Une personne seule joue une partie complète en mode test, depuis un écran puis depuis quatre onglets, et le compteur la classe en test (CAP-9).
5. Un test montre que chaque changement de `TableState` est dans l'instantané avant sa diffusion, et que l'instantané disparaît avec la table (AD-3).
6. Tous les tests passent dans le build de l'image redéployée par `deploy.sh`.

## Boundaries

Cet epic suit la frontière de la table : `TableActor`, les routes de table du lobby, le protocole de table et les écrans de jeu. Ce qu'il ne fait pas :
- le lobby visible, la présence et la liste des tables (FR-31, FR-32), ni les invitations (FR-35) : epic 6. Après le pseudo, l'accueil propose seulement de créer une table ;
- la pause de reconnexion, la grâce après redémarrage, la relecture des instantanés, la validation des états restaurés, le redémarrage sur échec (AD-4, AD-11) et l'annulation quand plus personne n'est connecté (FR-27) : epic 4 ;
- le signalement d'inactivité et le remplacement (FR-21, FR-24, FR-26) : epic 6 ;
- la revanche et la série (FR-38 à FR-41) : epic 7 ;
- les robots : epic 5.

Le hors-périmètre de jeu est celui de la spec.

## References

- parent — _bmad-output/initiative-belote/initiative-belote.md, Boundaries (chemin de démonstration)
- spec — _bmad-output/initiative-belote/spec-belote-contree/spec-belote-contree.md, CAP-1, CAP-3, CAP-6, CAP-9, et `precisions-regles.md`
- prd — _bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md, §2.1 FR-28 à FR-30, §2.2 FR-33 à FR-37 et FR-46, §2.4 FR-18 à FR-20 et FR-47, §2.5 FR-42
- constraint — même PRD, NFR-1, NFR-3 à NFR-6, NFR-11
- architecture — _bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md, AD-1, AD-3, AD-5 à AD-8, AD-10, AD-13 à AD-15, Consistency Conventions, diagramme de séquence `playCard`
- retro — _bmad-output/initiative-belote/epic-game-engine/epic-game-engine-retrospective.md, A8, A9, A12, action 7

## Notes

- Decision: les invitations (FR-35) passent à l'epic 6, avec le lobby (FR-31, FR-32) et le remplacement. Dans l'epic 3, on forme une table seulement par le lien. Le succès de CAP-3 « par le lien, le lobby ou une invitation » est atteint à la fin de l'epic 6 (2026-12-04).
- Decision: l'epic 3 écrit l'instantané de la table, mais ne le relit pas. La relecture au démarrage, la validation des états restaurés (rétro A6/E1/E2) et le redémarrage sur échec (AD-11) vont à l'epic 4, qui porte CAP-12 (2026-12-04).
- Decision: aucun document UX. Chaque story d'écran choisit sa mise en page pendant le build, dans les limites de NFR-4 à NFR-6, et l'auteur la valide à l'œil sur son téléphone (2026-12-04).
- Decision: le tracer bullet est une vraie table jouée depuis quatre onglets. On ne passe pas par une table en mode test (2026-12-04).
- Decision: une seule piste. Toutes les entrées touchent `Messages.java`, `protocol.ts`, les fixtures, `GameWebSocketHandler` et le `TableActor`. Les entrées prêtes se prennent dans l'ordre du fichier, jamais deux à la fois (2026-12-04).
- Decision: l'entrée 1 est le tracer bullet. Le chrono (2), le plus risqué, la suit. L'instantané (8) vient après toutes les causes de fin et de disparition (3, 5, 6). Le mode test (9) vient en dernier. Aucune suite de bout en bout en clôture : les robots de l'epic 5 la portent, avec la mesure de NFR-1 (2026-12-04).
- Decision: pour FR-47, un siège compte comme absent après 3 coups automatiques d'affilée, au chrono ou pendant une déconnexion. Les coups forcés ne comptent pas, et un coup joué remet le compte à zéro (2026-12-04).
- Decision: l'epic 3 n'attend pas la 2.8. Le périmètre de la 2.8 se fixe à son démarrage selon l'état de l'epic 3, et on ne la lance jamais en même temps qu'une entrée de l'epic 3 (2026-12-04).
- Source conflict: AD-14 — « seul `reason = timeout` compte pour l'inactivité de FR-21 » vs FR-47, qui compte aussi les coups `absent`, joués pendant une déconnexion. Ce sont deux compteurs différents. AD-14 n'est pas faux, mais aucune AD ne porte FR-47. Decision: amender AD-14 avec `bmad-architecture` avant l'entrée 5 (2026-12-04). Résolu le 2026-12-04 : AD-14 porte FR-47 avec un compteur d'absence distinct.
- Waits on epic-platform because: `Actor<M>`, `Timing`, le `LobbyActor` des sessions, `connection.ts` et le store client, les stores SQLite (1.4 à 1.7). Le Done when n°1 et le n°6 attendent le déploiement (1.3).
- Waits on epic-game-engine because: `decide`, `viewFor`, `legalActions`, `nextDeal` et `AutoPlay`, avec la passe forcée (2.1 à 2.7, 2.9).
