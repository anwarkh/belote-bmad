---
name: 'Belote contrée en ligne'
type: architecture-spine
purpose: build-substrate
altitude: initiative
paradigm: 'monolithe modulaire hexagonal, noyau fonctionnel + un acteur par table'
scope: 'MVP complet : moteur de jeu, lobby et tables, rythme et absences, outils de test, déploiement'
status: final
created: '2026-11-21'
updated: '2026-12-04'
binds: [FR-1..FR-47, NFR-1..NFR-12]
sources:
  - _bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md
  - _bmad-output/initiative-belote/brief-belote-contree/brief-belote-contree.md
  - _bmad-output/initiative-belote/brief-belote-contree/addendum.md
companions: []
---

# Architecture Spine — Belote contrée en ligne

## Design Paradigm

Monolithe modulaire **hexagonal** dans un seul processus Java. Le cœur est un **noyau fonctionnel** : le moteur de règles est pur. Autour, la couche application fait tourner **un acteur par table** et un acteur de lobby. Les adaptateurs relient ces acteurs au monde extérieur.

| Couche | Paquet Java | Contient | Interdit |
| --- | --- | --- | --- |
| Domaine | `belote.domain` | moteur : cartes, enchères, jeu de la carte, décompte, `viewFor` | Spring, IO, horloge, aléa non injecté, threads |
| Application | `belote.app` | `Actor<M>`, `LobbyActor`, `TableActor`, `TableState`/`SeatState`, minuteurs, ports (`SnapshotStore`, `CounterStore`, `Clock`) | WebSocket, JDBC, JSON |
| Adaptateurs | `belote.adapters.ws`, `.http`, `.sqlite` | WebSocket et présence, `/admin`, `/health`, fichiers statiques, persistance SQLite | logique de règles |

```mermaid
graph LR
  ws[adapters.ws] --> app[app]
  http[adapters.http] --> app
  sqlite[adapters.sqlite] --> app
  app --> domain[domain]
  client[client React] -. protocole JSON .-> ws
  robots[robots Node] -. protocole JSON .-> ws
```

Les dépendances vont vers l'intérieur uniquement. Le domaine ne dépend de rien.

## Invariants & Rules

Toutes les décisions sont `[ADOPTED]` : l'auteur les valide en bloc. AD-1 et AD-3 viennent de ses choix explicites. Les hypothèses sont marquées `[ASSUMPTION]` et reprises dans les questions ouvertes.

### AD-1 — Un seul écrivain par table

- **Binds:** FR-18 à FR-27, FR-35 à FR-41, FR-46, FR-47, NFR-3
- **Prevents:** les courses entre un coup et un chrono qui expire, les doubles jeux automatiques, et les états qui divergent entre joueurs.
- **Rule:** Chaque table vivante a exactement un `TableActor`. Tout ce qui la touche est un message dans sa file, traité un par un : commande, minuteur échu, connexion perdue ou retrouvée, arrivée validée par le lobby. Aucun autre code ne lit l'état mutable d'une table ni ne l'écrit. Les autres composants reçoivent des copies immuables. Les acteurs reposent tous sur une classe unique `Actor<M>` : une file, un fil virtuel, la méthode `tell(M)`. Il n'y a pas d'appel bloquant de type requête-réponse : une réponse est un message. Un `ScheduledExecutorService` partagé ne fait que des `tell`.

### AD-2 — Moteur pur, seul juge des règles

- **Binds:** FR-1 à FR-17, FR-19, FR-20, NFR-12
- **Prevents:** des règles dupliquées entre client, robots et serveur, et un moteur impossible à tester ou à rejouer.
- **Rule:** Le moteur expose deux fonctions :
  - `decide(GameState, Action, Rng) → Accepted(GameState, List<GameEvent>) | Rejected(code)` ;
  - `viewFor(GameState, Seat) → PlayerView`.

  Il n'a ni IO ni horloge. La légalité (cartes jouables, enchères possibles, contre, belote déclarable) n'est calculée **que** par le moteur. Elle est livrée dans `PlayerView.legalActions`. Le client et les robots n'implémentent aucune règle.

### AD-3 — Instantané persistant, écrit avant diffusion

- **Binds:** FR-25, FR-26, FR-29, FR-45, FR-46, NFR-3
- **Prevents:** un joueur qui voit un coup perdu au redémarrage, deux façons de sauvegarder, des données qui s'accumulent, et un démarrage bloqué par un vieil instantané.
- **Rule:**
  - **Écriture :** après chaque changement de `TableState` (AD-14), l'acteur écrit l'instantané complet dans une transaction SQLite (`SnapshotStore.save`). L'instantané porte `version` et `schemaVersion`. La diffusion vient seulement ensuite. Seuls les acteurs écrivent dans les stores.
  - **Démarrage :** le serveur recrée un acteur par instantané. Un instantané illisible ou d'une `schemaVersion` inconnue est journalisé puis supprimé, et sa table est annulée. Le démarrage n'échoue jamais à cause d'un instantané.
  - **Disparition :** quand la table disparaît (FR-46), son instantané est supprimé dans la même transaction.
  - **SQLite :** mode `journal_mode=WAL`, `synchronous=FULL`, `busy_timeout=5000`. Une seule connexion d'écriture, aux appels sérialisés, sert `SnapshotStore` et `CounterStore`.

### AD-4 — Reprise après redémarrage

- **Binds:** FR-22, FR-23, FR-25, FR-27
- **Prevents:** des tables restaurées puis annulées aussitôt par FR-27, et des chronos fantômes hérités d'avant la coupure.
- **Rule:** Les minuteurs ne sont jamais persistés.
  - **Restauration :** la table entre en état `restoring`. Tous ses sièges sont déconnectés. FR-27 et FR-46 sont suspendus pendant `RESTORE_GRACE_MS` = 30 s.
  - **Personne ne revient** à l'échéance : la table est annulée.
  - **Première reconnexion :** la table repasse en régime normal. La pause FR-23 s'applique au siège dont c'est le tour. Ensuite, si ce siège est reconnecté, son chrono repart pour 15 s complètes. Sinon, `AutoPlay(absent)` est joué immédiatement. `[ASSUMPTION]`

### AD-5 — Le temps appartient au serveur

- **Binds:** FR-18 à FR-24, FR-35, FR-41, NFR-2
- **Prevents:** les chronos calculés côté client, un minuteur périmé qui joue après un coup humain, et des minuteurs sans propriétaire.
- **Rule:**
  - **Armement :** seuls les acteurs arment des minuteurs de jeu. Le `TableActor` arme le chrono, la pause, l'expiration de ses invitations, la revanche et l'affichage. Le `LobbyActor` arme l'expiration des sessions.
  - **Jeton :** chaque minuteur porte un jeton `(version, type)`. Un minuteur échu dont la version a changé depuis est ignoré.
  - **Client :** il reçoit des temps restants (`turnRemainingMs`, `pauseRemainingMs`), décomptés à partir de la réception de la vue, et ne s'en sert que pour l'affichage.
  - **Temps d'affichage :** les plis 1 à 7 ne font aucune pause : le client garde le dernier pli affiché à côté du pli en cours. Après le 8ᵉ pli, ce pli reste visible `TRICK_DISPLAY_MS` = 1,5 s, puis le décompte de la donne `DEAL_SCORE_DISPLAY_MS` = 5 s, avant la donne suivante. `[ASSUMPTION]`
  - **Exception :** la détection de présence (AD-9).

### AD-6 — Protocole : vues complètes sur WebSocket

- **Binds:** tout échange entre client, robots et serveur ; FR-11, FR-17, FR-19, FR-22 ; NFR-1, NFR-3
- **Prevents:** l'accumulation de deltas qui désynchronisent, des fuites d'information cachée, et des formats d'erreur multiples.
- **Rule:**
  - **Format :** messages JSON `{ "type": "...", ... }` sur `/ws`.
  - **Commandes :** elles portent un `cmdId`. Un refus renvoie `{type:"rejected", cmdId, code}`, sans changement d'état.
  - **Vues :** après chaque changement, le serveur envoie à chaque siège concerné sa `PlayerView` complète, avec sa `version`, et à chaque session sa `LobbyView` complète, versionnée elle aussi. Il n'y a jamais de delta. Le client ne remplace une vue que si sa `version` est strictement supérieure à celle qu'il a.
  - **Ce qui vient de se passer :** il est porté par `PlayerView.recent` : dernier pli complet, dernier coup avec `auto: true|false`, belote annoncée, détail du dernier décompte, sièges absents.
  - **Information cachée :** une vue ne contient que la main de son siège. Ni `seed`, ni mains adverses, ni état du `Rng` n'y figurent jamais. Les fixtures le vérifient.
  - **Contrat partagé :** les exemples canoniques vivent dans `protocol/fixtures/*.json`, relus par les tests Java et TypeScript. Un message absent des fixtures n'existe pas.

### AD-7 — Identité liée au jeton de session

- **Binds:** FR-22, FR-25, FR-26, FR-28 à FR-30, NFR-11
- **Prevents:** un siège rattaché au pseudo ou à la connexion, et un joueur qui ne retrouve plus sa place après un redémarrage.
- **Rule:**
  - **Émission :** à la saisie du pseudo, le serveur émet un `sessionToken` opaque, aléatoire, en base64url. Le client le garde en `localStorage` avec le pseudo et le présente dans le premier message de chaque WebSocket (`hello`).
  - **Liaison :** un siège est lié au `sessionToken`. Une connexion n'est qu'un canal.
  - **Après redémarrage :** le `LobbyActor` reconstruit les sessions liées à un siège à partir des instantanés. Si un `hello` porte un jeton inconnu avec un pseudo libre, la session est recréée avec ce jeton. Si le pseudo est réservé, la réponse est `rejected PSEUDO_TAKEN`.
  - **Données conservées :** le pseudo et le jeton n'existent côté serveur que dans la mémoire et dans l'instantané d'une table vivante, et disparaissent avec elle. Ils ne figurent jamais dans les journaux ni dans le compteur.

### AD-8 — Lobby et tables : propriétaires distincts

- **Binds:** FR-24, FR-28, FR-31 à FR-37, FR-46
- **Prevents:** deux propriétaires pour un siège, une invitation ou un pseudo, et une session assise à deux tables.
- **Rule:**
  - **`LobbyActor` (unique)** possède :
    - les sessions et l'unicité des pseudos ;
    - la présence (libre, en partie ou hors ligne) ;
    - le **registre des acteurs de table**, qu'il crée et retire ;
    - la relation **session → au plus une table** ;
    - l'annuaire, fait des résumés publiés par les tables.
  - **`TableActor`** possède les sièges, le statut Prêt, la partie, la série, le statut `test` et **ses invitations** : minuteur de 30 s, expiration, vérification que le siège est à pourvoir.
  - **Arrivée à une table :** toute arrivée, par lien, par le lobby ou par invitation, suit le même chemin. Le lobby réserve la session, la table confirme ou refuse, puis le lobby libère la réservation en cas de refus.
  - **Invitations :** un invité a au plus une invitation en attente. Une seconde reçoit `rejected INVITEE_BUSY`.
  - **Routage :** l'adaptateur WebSocket route les commandes de table grâce à une copie immuable du registre, publiée par le lobby.
  - **Sessions libres :** une session sans siège et hors ligne expire après `SESSION_TTL_MS` = 60 s, ce qui libère son pseudo. Un pseudo lié à un siège reste réservé jusqu'au remplacement.

### AD-9 — Présence détectée par l'adaptateur

- **Binds:** FR-22, FR-23, FR-31, NFR-2
- **Prevents:** deux détecteurs de coupure aux seuils décalés, et des personnes libres jamais déclarées hors ligne.
- **Rule:**
  - **Battement :** client et serveur s'envoient `{type:"ping"}` toutes les 1 s.
  - **Détection côté serveur :** c'est la seule exception à AD-5. L'adaptateur WebSocket la possède, connexion par connexion. Quand une connexion reste 4 s sans aucun message, ou qu'elle se ferme, il poste `ConnectionLost(sessionToken, connId)` au lobby et à chaque table où la session est assise. Une reconnexion poste `ConnectionRestored`. Les acteurs n'arment aucun minuteur de présence.
  - **Plusieurs connexions :** un siège n'est déconnecté que lorsqu'aucune connexion vivante ne le suit (AD-13).
  - **Côté client :** il signale le problème après 4 s sans message, puis se reconnecte avec son jeton. Quitter la table en cours de partie équivaut à une déconnexion (FR-22).

### AD-10 — Robots et mode test par la porte d'entrée

- **Binds:** FR-42 à FR-45, NFR-7
- **Prevents:** une porte dérobée qui contourne les règles, et des parties de robots ou de test comptées comme réelles.
- **Rule:**
  - **Robots :** ce sont des clients Node/TypeScript séparés. Ils parlent uniquement le protocole public, s'annoncent dans `hello` (`client: "robot"`) et jouent une action tirée de `legalActions`. Ils rejoignent une table par son lien (`/t/{tableId}`).
  - **Mode test :** il se demande à la création de la table, par un paramètre caché. Une table créée en mode test, ou qui reçoit un robot, devient `test`, de façon irréversible. Elle est alors absente de la `LobbyView` mais reste joignable par son lien.
  - **Compteur :** `created` est incrémenté par le `LobbyActor` à la création d'une table. `started` est incrémenté à chaque partie démarrée, revanche comprise, et `finished` à chaque partie terminée. Ces deux-là le sont par le `TableActor`, dans la transaction de l'instantané qui fait le changement. Chaque ligne porte `kind ∈ {real, test}`. Chaque incrément est aussi journalisé (événement `counter`), ce qui sert pour la coupe n°1.
  - **Administration :** `/admin` exige l'en-tête `Authorization: Bearer ${ADMIN_SECRET}`.

### AD-11 — Erreurs et reprise d'un acteur

- **Binds:** tous les acteurs
- **Prevents:** une exception qui gèle une table, un état à moitié appliqué, et une boucle sur un message toxique.
- **Rule:**
  - **Atomicité :** un changement est appliqué en entier ou pas du tout. Le nouvel état n'est adopté qu'après `decide` et `save` réussis.
  - **Commande invalide :** ce n'est jamais une exception, c'est un `Rejected(code)`.
  - **Exception :** le message fautif est abandonné et journalisé avec `tableId` et `version`. L'émetteur reçoit `rejected INTERNAL_ERROR`. L'acteur est recréé depuis le dernier instantané et conserve les connexions vivantes que l'adaptateur lui renvoie, sans appliquer AD-4.
  - **Échecs répétés :** après 3 échecs en 60 s, la table est annulée.

### AD-12 — Aléa reproductible

- **Binds:** FR-2, FR-19, FR-43
- **Prevents:** des bugs de donne impossibles à rejouer, et un rejeu qui diverge après une restauration.
- **Rule:** Chaque donne tire une graine `long`. Elle est stockée dans `GameState`, avec un compteur de tirages, et journalisée avec `tableId`. Le `Rng` passé à `decide` est dérivé de `(graine, compteur)`, et le compteur avance à chaque tirage. Le `Rng` n'est jamais un champ du moteur.

### AD-13 — Adressage du siège

- **Binds:** FR-42, FR-22, FR-25, FR-29
- **Prevents:** un mode test à 4 sièges impossible à adresser, et des onglets d'une même session qui s'évincent.
- **Rule:**
  - **Commandes :** toute commande de table porte `tableId` et `seat`. Le serveur vérifie que `(sessionToken, tableId, seat)` désigne un siège lié à cette session.
  - **Connexions :** une session peut ouvrir plusieurs WebSockets en même temps. Chacune déclare dans `hello` les sièges qu'elle suit (`watchSeats`). Chaque `tableView` porte son `seat`.
  - **Un seul écran :** en mode test, l'interface « changer de siège depuis un seul écran » ne fait que changer le `seat` des commandes envoyées et de la vue affichée.

### AD-14 — État de table et jeu automatique

- **Binds:** FR-19 à FR-23, FR-37, FR-39 à FR-41, FR-47
- **Prevents:** un état d'absence hors du versionnage, un même siège joué deux fois par deux mécanismes, et un compteur unique qui mélangerait l'inactivité (FR-21) et l'absence (FR-47).
- **Rule:**
  - **Contenu de l'état :** `TableState = { GameState (domaine), SeatState[4], version }`. `SeatState` contient : liaison à une session, connexion, compteur d'inactivité, compteur d'absence, pause consommée, Prêt, réponse à la revanche, dernier `cmdId` et son résultat.
  - **Changements :** tout changement de `TableState`, qu'il passe par le moteur ou non, incrémente `version`, puis est sauvegardé (AD-3) et diffusé (AD-6).
  - **Jeu automatique :** le coup automatique est l'action moteur `AutoPlay(seat, reason ∈ {timeout, forced, absent})`. Seul le moteur choisit l'action et applique l'exception belote de FR-20. Seul l'acteur décide quand l'envoyer. Le moteur ne s'enchaîne jamais lui-même.
  - **Inactivité :** seul `reason = timeout` compte pour l'inactivité de FR-21. `[ASSUMPTION]`
  - **Absence (FR-47) :** le compteur d'absence compte les coups `timeout` et `absent` d'affilée. Un coup `forced` ne le change pas, et un coup joué par le joueur le remet à zéro. Quand les quatre sièges atteignent 3, l'acteur annule la table (FR-46). Ce compteur ne dépend pas de celui de FR-21.
  - **Commande en double :** un `cmdId` déjà traité pour `(session, siège)` renvoie le même résultat, sans nouvel effet. Le client ne renvoie jamais une commande après une reconnexion : il se fie à la vue reçue.

### AD-15 — Une connexion et un store côté client

- **Binds:** client, NFR-1, NFR-3
- **Prevents:** deux WebSockets ouvertes par deux écrans, et deux sources d'état côté client.
- **Rule:**
  - **Connexion :** un module unique `client/src/connection.ts` possède la WebSocket : `hello`, ping, reconnexion, envoi des commandes.
  - **Store :** un store unique, sans bibliothèque (`useSyncExternalStore`), contient seulement `{ lobbyView, tableViews par siège, connectionStatus }`.
  - **Composants :** ils lisent le store et envoient des commandes par `connection.ts`. Ils ne contiennent aucune règle de jeu.

### AD-16 — Envoi WebSocket sérialisé et frontière réseau

- **Binds:** `adapters.ws`, AD-6, AD-9
- **Prevents:** des erreurs d'envois concurrents sur une même session, et des connexions venues d'un autre site.
- **Rule:**
  - **Envois concurrents :** chaque session WebSocket Spring est enveloppée dans un `ConcurrentWebSocketSessionDecorator`, car la table, le lobby et le ping y écrivent depuis des fils différents.
  - **Origine :** la connexion est refusée si son `Origin` diffère de `PUBLIC_HOST`. Les robots en sont exemptés, sur des tables `test` uniquement.
  - **Taille :** les messages de plus de 4 Ko sont refusés.

## Consistency Conventions

| Concern | Convention |
| --- | --- |
| Langue du code | Identifiants et messages du protocole en anglais. Textes d'interface en français (NFR-6). |
| Glossaire FR → code | preneur → `taker`, défense → `defenders`, contrat → `contract`, contre/surcontre → `double`/`redouble`, capot → `capot`, belote/rebelote → `belote`/`rebelote`, série → `series`, donne → `deal`, pli → `trick`, siège → `seat`, inactif/déconnecté/absent → `idle`/`disconnected`/`absent`, robot → `robot` |
| Sièges et équipes | `N`, `E`, `S`, `W`. Équipes `NS` et `EW`. Rotation N→W→S→E, dans le sens inverse des aiguilles d'une montre (FR-2). |
| Cartes | Code rang + couleur. Rangs `7 8 9 T J Q K A`, couleurs `S H D C`. Exemple : `JH` pour le valet de cœur. |
| Identifiants | `tableId` et `sessionToken` sont des chaînes opaques aléatoires en base64url. `cmdId` est fourni par le client. |
| Messages | Commandes au présent impératif : `placeBid`, `playCard`, `setReady`, `invite`. Vues : `tableView`, `lobbyView`. Refus : `rejected` avec un `code` en `SCREAMING_SNAKE`. Côté TypeScript, les types sont des unions de littéraux, sans `enum`. |
| Durées | En millisecondes, entières, toujours un temps restant (`…RemainingMs`). Aucune date absolue dans le protocole. |
| Constantes de rythme | Elles sont nommées et rassemblées dans `belote.app.Timing` : `TURN_MS` 15 s, `RECONNECT_PAUSE_MS` 20 s, `INVITE_TTL_MS` 30 s, `REMATCH_TTL_MS` 30 s, `RESTORE_GRACE_MS` 30 s, `SESSION_TTL_MS` 60 s, `TRICK_DISPLAY_MS` 1,5 s, `DEAL_SCORE_DISPLAY_MS` 5 s, `HEARTBEAT_MS` 1 s, `DISCONNECT_MS` 4 s. |
| Routes | `/` et `/t/{tableId}` (lien de table, FR-33) servent `index.html`, comme toute route GET autre que `/ws`, `/admin`, `/health` et les ressources statiques. |
| Configuration | Uniquement par variables d'environnement : `ADMIN_SECRET`, `DB_PATH`, `PUBLIC_HOST`. Aucun secret dans l'image. |
| Journaux | JSON sur la sortie standard. Champs `tableId`, `version`, `seed` dès qu'ils existent. Aucun pseudo ni jeton, seulement des identifiants opaques. |
| Tests | Moteur : JUnit, conformément à NFR-12. Protocole : chaque fixture est testée des deux côtés. Bout en bout : robots (FR-44). |

## Stack

| Name | Version |
| --- | --- |
| Java (JDK, LTS) | 25 |
| Spring Boot (web + WebSocket brute, sans STOMP) | 4.2.x |
| JUnit Jupiter, Jackson | gérés par Spring Boot 4.2 |
| sqlite-jdbc (org.xerial) | 3.54.1.x |
| React | 19.3 |
| Vite | 8 |
| TypeScript | 6.0 |
| Node.js (build du client, robots) | 26 LTS |
| Caddy | 2.11.8 ou plus |
| Docker Compose | v5 |

## Structural Seed

```text
belote/
  server/                 # Spring Boot ; paquets belote.domain | belote.app | belote.adapters.*
  client/                 # React + Vite ; src/connection.ts, store unique ; build servi en statique par le serveur
  robots/                 # clients robots Node/TS (FR-43, FR-44)
  protocol/fixtures/      # exemples JSON canoniques du protocole (AD-6)
  deploy/                 # compose.yaml, Caddyfile, deploy.sh (NFR-9)
```

```mermaid
graph TB
  subgraph VPS["VPS unique, hébergeur à choisir (Q-1)"]
    caddy["caddy : TLS automatique, reverse proxy, stream_close_delay"]
    subgraph app["conteneur app : Spring Boot"]
      wsA["/ws"]
      static["build React statique, repli SPA"]
      admin["/admin, /health"]
      actors["LobbyActor + TableActor × N"]
    end
    vol[("volume /data : belote.db + -wal + -shm")]
  end
  browser["navigateurs desktop et mobile"] -->|HTTPS / WSS| caddy
  caddy --> app
  actors --> vol
  robotsHost["robots : poste de l'auteur"] -->|WSS| caddy
```

Exploitation (`deploy/compose.yaml`) :
- `restart: unless-stopped`, healthcheck HTTP sur `/health`, journaux Docker `max-size: 10m` et `max-file: 3` ;
- arrêt propre en 10 s : vider les files, puis un dernier `save` ;
- image construite sur le VPS par `deploy.sh`, en multi-stage : Node pour le client, JDK pour le serveur ;
- en local, le même compose, avec Caddy sur `localhost`.

```mermaid
sequenceDiagram
  participant C as Client (siège S)
  participant WS as adapters.ws
  participant T as TableActor
  participant D as domain
  participant DB as SQLite
  C->>WS: playCard {cmdId, tableId, seat, card}
  WS->>T: tell(Command)
  T->>D: decide(state, PlayCard, rng)
  D-->>T: Accepted(state', events)
  T->>DB: save(snapshot v+1)
  T->>WS: tableView v+1 pour chaque siège suivi
  WS-->>C: tableView (sa main seulement, recent)
```

## Capability → Architecture Map

| Capability / Area | Lives in | Governed by |
| --- | --- | --- |
| Moteur de jeu (FR-1 à FR-17) | `belote.domain` | AD-2, AD-12, conventions cartes et sièges |
| Accès et identité (FR-28 à FR-30) | `LobbyActor`, `adapters.ws`, `connection.ts` | AD-7, AD-8 |
| Lobby, tables, revanche, série (FR-31 à FR-41, FR-46) | `LobbyActor`, `TableActor` | AD-1, AD-3, AD-8, AD-14 |
| Chrono et jeu automatique (FR-18 à FR-20) | `TableActor` + `domain` | AD-5, AD-14 |
| Absences, pause, remplacement (FR-21 à FR-27, FR-47) | `TableActor`, `adapters.ws` | AD-4, AD-9, AD-13, AD-14 |
| Outils de test et compteur (FR-42 à FR-45) | `robots/`, `/admin`, SQLite | AD-3, AD-10, AD-13 |
| Interface mobile, navigateurs, langue (NFR-4 à NFR-6) | `client/` | AD-15, convention Langue |
| Latence, capacité, cohérence (NFR-1, NFR-3, NFR-7) | un processus, acteurs, vues complètes | AD-1, AD-6, AD-16 |
| Conteneurs et déploiement (NFR-8 à NFR-10) | `deploy/` | Structural Seed, Q-1 |
| Tests du moteur (NFR-12) | `server` (JUnit) | AD-2, convention Tests |

## Open Questions

- **Q-1 — Hébergeur et nom de domaine.** Il n'existe pas encore d'offre confirmée qui reste dans les 10 €/mois, nom de domaine compris, avec au moins 2 Go de RAM. Les offres Hetzner CX n'étaient pas disponibles fin 2026, et l'offre OVH VPS-1 est à vérifier. Responsable : l'auteur, avant la story de déploiement.
- **Q-3 — Hypothèses de rythme.** Le chrono complet après une restauration (AD-4), les temps d'affichage du pli et du décompte (AD-5), et le fait que seul le dépassement du chrono compte pour l'inactivité (AD-14). À confirmer lors de la première partie entre humains.

## Deferred

- **Environnements :** un seul environnement de production, plus le même compose en local.
- **CI/CD et infrastructure as code :** hors périmètre du MVP (PRD §5).
- **Sauvegarde du fichier SQLite :** à décider après le lancement.
- **Plusieurs instances :** à décider face à un vrai besoin de charge. AD-1 et AD-3 seraient alors à revoir.
- **Supervision au-delà des journaux et du compteur :** après le lancement.
- **Découpage des composants React :** décidé par chaque story, dans les limites d'AD-15.
- **Application native et bots de jeu (phase 2) :** ils se brancheront sur le protocole public et ses fixtures.
- **Encodage interne de l'instantané :** décidé par la story de persistance, dans les limites d'AD-3.
