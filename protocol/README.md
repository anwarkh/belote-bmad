# Protocole — fixtures canoniques

Contrat partagé entre le serveur (`server/`), le client (`client/`) et, plus tard, les robots (AD-6).
Chaque fichier de `fixtures/` est un exemple canonique d'un message. Les tests Java et TypeScript
relisent ces fichiers depuis le disque : il n'existe aucune copie. **Un message absent des fixtures n'existe pas.**

Tous les messages sont des objets JSON `{ "type": "...", ... }` échangés sur la WebSocket `/ws`.
Les identifiants du protocole sont en anglais.

## Messages

| Fixture | Sens | Forme |
| --- | --- | --- |
| `hello.json` | client → serveur | `{ type: "hello", pseudo, sessionToken?, watchSeats: Seat[] }` — sans jeton (première visite) |
| `hello-with-token.json` | client → serveur | `hello` présentant un `sessionToken` déjà émis |
| `ping.json` | client ↔ serveur | `{ type: "ping" }` — battement (AD-9), aucune réponse attendue |
| `welcome.json` | serveur → client | `{ type: "welcome", sessionToken, tableId? }` — ici sans `tableId` : la session n'est assise nulle part |
| `welcome-seated.json` | serveur → client | `welcome` d'une session assise : `tableId` nomme sa table (entrée 7) |
| `rejected.json` | serveur → client | `{ type: "rejected", cmdId?, code, tableId? }` — `cmdId` est absent quand le message refusé n'en portait pas (ex. `hello`) ; `tableId` n'accompagne que `ALREADY_SEATED` (entrée 7) |
| `rejected-pseudo-taken.json` | serveur → client | `rejected` d'un `hello` dont le pseudo est déjà tenu par une autre session (`PSEUDO_TAKEN`) |

- `Seat` vaut `"N" | "E" | "S" | "W"`.
- `sessionToken` est une chaîne opaque aléatoire en base64url, sans remplissage (AD-7).
- `code` est en `SCREAMING_SNAKE`. Codes définis à ce stade :
  - `BAD_MESSAGE` : JSON illisible, `type` inconnu, message autre que `ping` avant `hello`, ou second `hello` ;
  - `PSEUDO_TAKEN` : le pseudo du `hello` est tenu par une autre session (comparaison sans casse, espaces de bord retirés).

## Sessions et présence (story 5)

- **Premier message :** tout message autre que `ping` avant `hello` reçoit `rejected BAD_MESSAGE`, de même qu'un
  second `hello` sur la même connexion. Après un `rejected PSEUDO_TAKEN`, la connexion reste ouverte et un nouveau
  `hello` est permis.
- **Jeton connu :** il l'emporte. La session garde son propre pseudo, celui du `hello` est ignoré, et `welcome` renvoie
  le même jeton. Plusieurs connexions d'une même session peuvent coexister.
- **Jeton inconnu** (par exemple après un redémarrage) : si le pseudo est libre, la session est recréée avec ce jeton ;
  sinon `rejected PSEUDO_TAKEN`. Sans jeton, un pseudo libre reçoit un jeton neuf.
- **Pseudos :** comparés sans casse, en forme Unicode NFC, après retrait des espaces de bord ; la session garde le pseudo tel que saisi
  (sans ces espaces). Un pseudo vide reçoit `rejected BAD_MESSAGE`.
- **Battement :** le serveur envoie `ping` toutes les 1 s. Une connexion silencieuse 4 s est fermée par le serveur.
- **Expiration :** une session sans connexion vivante expire après 60 s (`SESSION_TTL_MS`) et libère son pseudo.
  Une reconnexion avec le jeton avant l'échéance annule l'expiration.
- **Frontière réseau :** la poignée de main est refusée (403) si l'en-tête `Origin` est absent ou si son hôte n'est pas
  `PUBLIC_HOST`. Un message texte de plus de 4 096 caractères ferme la connexion avec le code 1009.

## Tables (epic 3, entrée 1)

| Fixture | Sens | Forme |
| --- | --- | --- |
| `create-table.json` | client → serveur | `{ type: "createTable", cmdId }` — le créateur est assis en N (entrée 6) |
| `table-created.json` | serveur → client | `{ type: "tableCreated", cmdId, tableId }` — le client va sur `/t/{tableId}` |
| `open-table.json` | client → serveur | `{ type: "openTable", cmdId, tableId }` — la connexion suit la table et reçoit sa `tableView` |
| `take-seat.json` | client → serveur | `{ type: "takeSeat", cmdId, tableId, seat }` |
| `set-ready.json` | client → serveur | `{ type: "setReady", cmdId, tableId, seat }` — Prêt ; la partie démarre quand les 4 sièges sont pris et prêts |
| `place-bid.json` | client → serveur | `{ type: "placeBid", cmdId, tableId, seat, value, trump }` — `value` de 90 à 180, ou 250 pour le capot |
| `pass.json` | client → serveur | `{ type: "pass", cmdId, tableId, seat }` |
| `play-card.json` | client → serveur | `{ type: "playCard", cmdId, tableId, seat, card, declaration? }` — ici sans annonce |
| `table-view-watcher.json` | serveur → client | `tableView` d'une session sans siège : ni `seat` ni `game` |
| `table-view-bidding.json` | serveur → client | `tableView` d'un siège pendant les enchères |
| `table-view-playing.json` | serveur → client | `tableView` d'un siège pendant le jeu de la carte |
| `table-view-pause-trick.json` | serveur → client | `tableView` d'un siège juste après le 8ᵉ pli : `phase: "DEAL_OVER"`, `pause: "trick"`, le 8ᵉ pli dans `recent.lastTrick`, `recent.dealResult` et `score` (entrée 3) |
| `table-view-pause-deal-score.json` | serveur → client | la même donne, pendant l'affichage du décompte : `pause: "dealScore"` (entrée 3) |
| `table-view-game-over.json` | serveur → client | `tableView` d'une partie terminée, après ses deux pauses : `phase: "GAME_OVER"`, sans `pause` (entrée 3) |
| `table-view-auto-played.json` | serveur → client | `tableView` juste après un coup joué par la table : `recent.lastMove.auto: true` (entrée 2) |
| `rejected-<code>.json` | serveur → client | `{ type: "rejected", cmdId, code }`, un fichier par code ci-dessous ; `rejected-already-seated.json` porte aussi `tableId` (entrée 7) |

- **Commandes :** toute commande de table porte `cmdId` (choisi par le client) ; les commandes d'un siège portent aussi
  `tableId` et `seat` (AD-13). Elles ne sont acceptées qu'après `welcome`, sinon `rejected BAD_MESSAGE`, de même
  qu'un champ manquant ou un code de carte invalide (sans `cmdId`). Un refus ne change rien.
- **`tableView` :** `{ type, tableId, version, seat?, seats: [{ seat, pseudo?, ready }] ×4, game? }`. Une connexion suit
  au plus une table. La session assise à un siège reçoit la vue de ce siège sur chacune de ses connexions ; les autres
  reçoivent la vue sans siège. Après chaque changement, chaque connexion reçoit une vue complète de `version`
  supérieure ; le client ne remplace sa vue que si la `version` est strictement supérieure (AD-6).
- **`game` :** `{ hand, phase, dealer, toAct, turnRemainingMs?, pause?, bids, doubler?, contract?, currentTrick?, recent, declarations, score, legalActions }`.
  - `hand` : la main du siège seulement, en codes carte (`JH`). Aucune autre main, ni graine, ni état de l'aléa.
  - `phase` : `BIDDING | PLAYING | DEAL_OVER | GAME_OVER` ; `trump` : `S | H | D | C`.
  - `bids` : `[{ seat, value, trump }]` ; `contract` : `{ taker, value, trump, level: SIMPLE | DOUBLED | REDOUBLED }`.
  - `currentTrick` et `recent.lastTrick` : `{ leader, plays: [{ seat, card }] }`.
  - `turnRemainingMs` : `{ [seat]: ms }`, le temps restant du chrono de chaque siège de `toAct`, en millisecondes
    entières, au moment où la vue est construite. Absent quand `toAct` est vide (`DEAL_OVER`, `GAME_OVER`).
  - `pause` : `"trick" | "dealScore"`, la pause d'affichage en cours après le 8ᵉ pli (entrée 3). Absent sinon ; jamais
    avec `turnRemainingMs`.
  - `recent` : `{ lastTrick?, lastMove?: { seat, action, auto }, belote?: { seat, declaration }, dealResult? }`.
  - `dealResult` : `{ contract, made, line, ns, ew }`, où `ns`/`ew` valent `{ cardPoints, rounded, belote, points }`.
  - `recent.belote` : la dernière belote ou rebelote de la donne seulement ; `declarations` les tient toutes (entrée 4).
  - `legalActions` et `lastMove.action` : `{ kind: "bid", value, trump } | { kind: "pass" } | { kind: "double" } |
    { kind: "redouble" } | { kind: "playCard", card, declaration? }`. Chaque bouton du client est la traduction
    directe d'une action légale (entrée 4, ci-dessous).
- **Codes de refus des tables :**
  - `UNKNOWN_TABLE` : aucune table ne porte ce `tableId`, ou elle vient de fermer (entrée 6) ;
  - `TABLE_FULL` : `openTable` d'une table dont les quatre sièges sont tenus par d'autres sessions (entrée 6) ;
  - `SEAT_TAKEN` : le siège est déjà pris ;
  - `ALREADY_SEATED` : la session est déjà assise, à cette table ou à une autre ; le refus nomme sa table dans
    `tableId` (entrée 7) ;
  - `NOT_YOUR_SEAT` : le siège n'est pas lié à la session ;
  - `GAME_STARTED` : Prêt, changement de siège ou départ alors que la partie a commencé ;
  - `NO_GAME` : action de jeu avant le début de la partie ;
  - `PAUSED` : action pendant une pause d'affichage après le 8ᵉ pli (entrée 3). Ce n'est pas une erreur du joueur :
    le client n'affiche aucun texte ;
  - codes du moteur : `NOT_YOUR_TURN`, `ILLEGAL_BID`, `ILLEGAL_CARD`, `ILLEGAL_DECLARATION` (entrée 4),
    `WRONG_PHASE` (action hors de sa phase, par exemple une carte pendant les enchères), `GAME_OVER` (action une fois
    la partie terminée).

## Chrono et jeu automatique (epic 3, entrée 2)

- **Chrono :** chaque siège de `toAct` a son propre chrono de 15 s (`TURN_MS`), y compris les deux sièges de l'équipe
  contrée après un contre. Un siège qui entre dans `toAct`, ou qui vient de jouer et y reste (il remporte le pli),
  repart pour 15 s. Un siège qui reste dans `toAct` pendant que son partenaire parle garde son échéance.
- **Temps restants :** le serveur seul tient le temps (AD-5). La vue ne porte que `turnRemainingMs`, jamais une date ;
  le client décompte à partir de la réception de la vue et ne s'en sert que pour l'affichage.
- **Dépassement :** à l'échéance, la table joue pour le siège : un passe pendant les enchères, une carte légale sans
  annonce pendant le jeu. La vue suivante porte `recent.lastMove.auto: true`.
- **Coup forcé :** un siège qui n'a qu'une action légale est joué aussitôt, sans attendre son chrono : la seule carte
  jouable, ou le passe après un capot. Ce n'est pas le cas d'un roi ou d'une dame d'atout seul jouable quand la belote
  ou la rebelote peut être annoncée avec : le joueur garde son chrono. Chaque coup automatique est un changement à part
  entière, avec sa `version` et sa vue.
- **Après le 8ᵉ pli :** aucun chrono pendant les pauses d'affichage (entrée 3, ci-dessous).

## Enchaînement des donnes (epic 3, entrée 3)

- **Plis 1 à 7 :** aucune pause. Le pli complet passe dans `recent.lastTrick`, et le client l'affiche dans une zone
  « Dernier pli » à côté du pli en cours jusqu'au pli complet suivant. Le siège qui entame peut jouer aussitôt ; son
  chrono de 15 s part avec la vue du pli complet.
- **Après le 8ᵉ pli**, la table tient deux pauses d'affichage (AD-5), chacune annoncée par `game.pause` :
  1. la vue qui accepte la dernière carte porte `phase: "DEAL_OVER"` (ou `"GAME_OVER"`) et `pause: "trick"` ; le
     8ᵉ pli est dans `recent.lastTrick`, le décompte dans `recent.dealResult`, le score cumulé dans `score` ;
  2. 1,5 s plus tard (`TRICK_DISPLAY_MS`), une vue de `version` supérieure porte `pause: "dealScore"` ;
  3. 5 s plus tard (`DEAL_SCORE_DISPLAY_MS`), une nouvelle vue : en `DEAL_OVER`, la donne suivante, sans `pause`, en
     `BIDDING` avec le donneur suivant, le score et `recent.dealResult` conservés, et le chrono du premier à parler ;
     en `GAME_OVER`, la même partie sans `pause`, et plus rien ensuite : ni chrono ni donne.
- **Pendant une pause :** aucun chrono ni coup automatique ; toute action d'un siège reçoit `rejected PAUSED`, sans
  changement. Une partie terminée, hors pause, refuse les actions avec `GAME_OVER`.
- **Fin de partie :** c'est le moteur qui la décide (FR-16). Une égalité exacte à 1000 ou plus laisse la donne en
  `DEAL_OVER` : une donne de plus est jouée, comme toute autre.

## Contre, surcontre et belote (epic 3, entrée 4)

| Fixture | Sens | Forme |
| --- | --- | --- |
| `double.json` | client → serveur | `{ type: "double", cmdId, tableId, seat }` — contrer la dernière enchère |
| `redouble.json` | client → serveur | `{ type: "redouble", cmdId, tableId, seat }` — surcontrer ; les enchères se ferment aussitôt |
| `play-card-belote.json` | client → serveur | `playCard` avec `declaration: "BELOTE"` (ou `"REBELOTE"`) |
| `rejected-illegal-declaration.json` | serveur → client | `rejected ILLEGAL_DECLARATION` |
| `table-view-double-offered.json` | serveur → client | un défenseur après l'enchère adverse : `{ kind: "double" }` parmi ses actions légales |
| `table-view-doubled.json` | serveur → client | après le contre : `doubler`, les deux sièges de l'équipe contrée dans `toAct`, chacun avec `pass` et `redouble` |
| `table-view-belote.json` | serveur → client | après la belote : `lastMove` porte l'annonce, `declarations` la tient, la dame d'atout est offerte nue et avec `REBELOTE` |
| `table-view-rebelote.json` | serveur → client | après la rebelote, vue d'un autre siège : `declarations` tient les deux, dans l'ordre |

- **Toutes les actions sur le fil :** `double`, `redouble` et `playCard` avec `declaration` sont des commandes et des
  actions légales comme les autres. Un roi ou une dame d'atout qui peut être annoncé figure deux fois dans
  `legalActions` : nu, et avec son annonce. Le client montre la carte (jouée nue) et un bouton à part (annoncée).
- **`declaration`** : `"BELOTE" | "REBELOTE"`, absent pour une carte jouée sans annonce. Une autre valeur reçoit
  `rejected BAD_MESSAGE`, sans `cmdId`.
- **`declarations`** : `[{ seat, declaration }]`, toutes les annonces de la donne, dans l'ordre ; toujours présent, `[]`
  sans annonce, remis à `[]` à chaque nouvelle donne. Les annonces sont publiques (FR-11) : chaque siège les voit.
- **`ILLEGAL_DECLARATION`** : une carte légale envoyée avec une annonce qui n'est pas offerte avec elle. Une carte
  illégale reste `ILLEGAL_CARD`, annonce ou pas. Un contre ou un surcontre non offert est `ILLEGAL_BID` pendant les enchères, `WRONG_PHASE`
  pendant le jeu.
- **Contre :** après le contre, les deux sièges de l'équipe contrée sont dans `toAct`, chacun avec son chrono ; chacun
  peut passer ou surcontrer. Le jeu automatique ne contre, ne surcontre ni n'annonce jamais.

## Sièges avant la partie (epic 3, entrée 6)

| Fixture | Sens | Forme |
| --- | --- | --- |
| `change-seat.json` | client → serveur | `{ type: "changeSeat", cmdId, tableId, seat, to }` — passer de `seat` au siège libre `to` |
| `leave-table.json` | client → serveur | `{ type: "leaveTable", cmdId, tableId, seat }` — quitter la table |
| `table-exit-left.json` | serveur → client | `{ type: "tableExit", tableId, reason: "LEFT" }` — la session de cette connexion a quitté la table |
| `table-exit-closed.json` | serveur → client | `tableExit` avec `reason: "CLOSED"` — la table a fermé, son dernier joueur assis parti |
| `table-exit-cancelled.json` | serveur → client | `tableExit` avec `reason: "CANCELLED"` — la table a annulé la partie, plus personne ne jouait (entrée 5) |
| `rejected-table-full.json` | serveur → client | `rejected TABLE_FULL` d'un `openTable` |

- **Le créateur s'assoit :** `createTable` assoit aussitôt la session créatrice en N, pas prête. Toute table a donc
  quelqu'un d'assis dès sa naissance. Une session déjà assise à une table (ou en train de s'y asseoir) reçoit
  `rejected ALREADY_SEATED`, et aucune table n'est créée.
- **Une session, une table, un siège :** `takeSeat` d'une session déjà assise, à cette table ou à une autre, reçoit
  `ALREADY_SEATED`. Seule exception : plusieurs sièges à sa propre table de test (entrée 9).
- **Changer de siège :** avant la partie seulement. Le siège quitté devient libre, `to` est lié à la session avec
  `ready: false`, et chaque connexion reçoit une vue de `version` supérieure. `to` pris : `SEAT_TAKEN` ; partie
  commencée : `GAME_STARTED` ; `seat` non lié à la session : `NOT_YOUR_SEAT`.
- **Quitter :** avant la partie seulement (`GAME_STARTED` sinon ; `NOT_YOUR_SEAT` si le siège n'est pas le sien). Le
  siège devient libre ; les autres gardent leur Prêt. Chaque connexion de la session qui part reçoit
  `tableExit LEFT` et ne suit plus la table. La session est libérée : elle peut s'asseoir ailleurs ou créer une table.
- **Fermeture :** quand le dernier joueur assis part, il reçoit `tableExit LEFT`, toute autre connexion qui suivait la
  table `tableExit CLOSED`, puis la table disparaît : tout message qui l'atteint encore reçoit `UNKNOWN_TABLE`.
- **`tableExit`** veut dire « vous n'êtes plus à cette table », quelle qu'en soit la cause : le client revient à
  l'accueil avec un message. `reason` vaut `LEFT | CLOSED | CANCELLED`.
- **Annulation (entrée 5, FR-47) :** la table compte, pour chaque siège, les coups qu'elle a joués pour lui d'affilée :
  un dépassement de chrono en ajoute un, un coup forcé ne change rien, un coup du joueur remet le compte à zéro. Ce
  compte n'est jamais sur le fil. Quand les quatre sièges en sont à 3, la table annule la partie : le coup qui y mène
  n'est pas diffusé, chaque connexion qui suivait la table, assise ou non, reçoit `tableExit CANCELLED`, les sessions
  assises sont libérées et la table disparaît comme à la fermeture (`UNKNOWN_TABLE` ensuite). Le client revient à
  l'accueil : « La partie a été annulée : plus personne ne jouait. ».
- **Lien refusé :** `openTable` d'une table pleine d'autres sessions reçoit `TABLE_FULL` (une session assise à sa
  table pleine la rouvre normalement) ; d'une table inconnue, `UNKNOWN_TABLE`. Dans les deux cas le client revient à
  l'accueil : « Cette table est complète. » ou « Cette table n'existe pas ou plus. ».

## Retour au siège (epic 3, entrée 7)

| Fixture | Sens | Forme |
| --- | --- | --- |
| `welcome-seated.json` | serveur → client | `{ type: "welcome", sessionToken, tableId }` — la session est assise à `tableId` |
| `rejected-already-seated.json` | serveur → client | `{ type: "rejected", cmdId, code: "ALREADY_SEATED", tableId }` |

- **Le siège suit le jeton (AD-7) :** une session assise qui revient sur une nouvelle connexion, `hello` avec son jeton
  puis `openTable`, retrouve la vue de son siège à la `version` courante, avec sa main. Les autres connexions ne
  reçoivent rien de neuf.
- **`welcome.tableId`** nomme la table où la session est assise, ou réservée le temps d'un `takeSeat` en cours. Il est
  absent pour une session assise nulle part ou neuve. Un jeton inconnu recréé (après expiration) garde la table que ce
  jeton tenait encore.
- **`ALREADY_SEATED`** (`createTable` ou `takeSeat` d'une session déjà assise) porte `tableId`, la table que la
  session tient déjà.
- **Côté client :** le client retient cette table. L'accueil propose alors « Retourner à votre table » (vers
  `/t/{tableId}`) à la place de « Créer une table ». Un `tableExit` de cette table l'oublie. Une table retenue qui a
  disparu mène au chemin `UNKNOWN_TABLE` habituel : retour à l'accueil avec le message.
- **Hors périmètre :** pas de déduplication par `cmdId` (AD-14), pas de pause de reconnexion ni de présence par
  siège (epic 4).

## Mode test (epic 3, entrée 9)

| Fixture | Sens | Forme |
| --- | --- | --- |
| `create-table-test.json` | client → serveur | `{ type: "createTable", cmdId, test: true }` — crée une table de test (FR-42) |
| `table-view-test.json` | serveur → client | `tableView` d'une table de test : `test: true` ; ici une seule session tient les quatre sièges |

- **`createTable.test`** : optionnel ; `true` crée une table de test, absent (ou `false`) une table réelle. Une table
  reste de test ou réelle pour toujours. Le client ne l'envoie que depuis l'adresse cachée `/?test` : rien dans
  l'interface n'y mène.
- **`tableView.test`** : `true` sur toute vue d'une table de test, assise ou non ; absent pour une table réelle.
- **Plusieurs sièges :** à une table de test, une session déjà assise peut prendre d'autres sièges libres par
  `takeSeat` (le client n'y propose pas `changeSeat` : on ajoute un siège par `takeSeat`, on le libère par
  `leaveTable`) ; elle reçoit une vue par siège tenu sur chacune de ses connexions. Une session assise nulle part s'y
  assoit comme à une table réelle. À une table réelle, ou à une autre table, `ALREADY_SEATED` reste la règle : une
  session tient au plus une table (AD-8).
- **Quitter un siège parmi plusieurs :** `leaveTable` libère ce siège seulement ; la session reste à la table avec ses
  autres sièges et ses connexions, sans `tableExit`. Le départ du dernier siège est un départ ordinaire
  (`tableExit LEFT`, fermeture si la table est vide). Une session qui expire avant la partie libère tous ses sièges.
- **`hello.watchSeats`** : une connexion dont le `hello` porte des sièges reçoit la vue de chaque siège tenu par sa
  session parmi eux ; quand sa session n'en tient aucun (pas encore, ou plus), elle reçoit la vue sans siège. `[]`
  veut dire toutes les vues, comme avant. C'est la table qui choisit, seule à savoir quels sièges la session tient.
  Le client l'envoie depuis `/t/{tableId}?seat=E` (N, E, S ou W), lu au chargement. Un onglet `?seat=E` voit donc
  la table avant que E soit pris, et apprend que E est libéré.
- **Compteurs (AD-10) :** `created`, `started` et `finished` d'une table de test sont comptés `kind = test`.
- Règles, chrono, jeu automatique, absence (FR-47) et décompte sont ceux d'une partie réelle.
