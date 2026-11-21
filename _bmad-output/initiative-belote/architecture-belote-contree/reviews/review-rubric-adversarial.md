---
title: 'Revue rubrique + lentille adversariale — Spine Belote contrée'
target: _bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md
inputs:
  - architecture-belote-contree/.memlog.md
  - prd-belote-contree/prd-belote-contree.md
date: '2026-11-21'
reviewer: 'rubric walker + adversarial'
---

# Revue du spine — Belote contrée en ligne

## Verdict

Le spine est solide sur le noyau (écrivain unique par table, moteur pur, vues complètes, temps serveur) et bien proportionné pour un MVP solo d'une semaine. Il n'est pourtant **pas encore prêt pour le découpage en stories**. Deux règles se contredisent avec des FR du socle jamais coupé : la restauration au redémarrage déclenche FR-27, et le mode test à 4 sièges pour une session est impossible à adresser avec le protocole. Plusieurs frontières de propriété restent ouvertes : sessions après redémarrage, routage session → table, invitations, état d'absence hors moteur, compteur. Deux stories peuvent respecter chaque AD à la lettre et pourtant produire du code incompatible.

| Sévérité | Nombre |
| --- | --- |
| Critique | 2 |
| Haute | 6 |
| Moyenne | 11 |
| Basse | 8 |
| **Total** | **27** |

## Grille de lecture (rubrique)

| Critère | État | Constats |
| --- | --- | --- |
| Points de divergence fixés pour le niveau inférieur, aucun oublié | Partiel | C2, H1 à H6, M4, M5, M8, M9 |
| Chaque Rule est vérifiable et empêche vraiment sa divergence | Partiel | C1, H5, H6, M1, M6, M7 |
| Rien dans Deferred ne laisse deux unités diverger | Non | M8, M2 |
| Techno nommée à jour | Presque | L1, L2 |
| Couverture des capacités du PRD | Bonne, quelques trous | H3, H6, M9, L6 |
| Dimensions de l'altitude : décidées, différées ou en question ouverte (déploiement, environnements, hébergeur, exploitation) | Partiel | M10, L4 |
| Pas de justification ni de détail par story (bloat) | Léger excès | L5 |

---

## Constats

### CRITIQUE

#### C1 — AD-4 restaure toutes les tables… puis FR-27 les annule aussitôt

- **Où :** AD-4, AD-3, FR-27, FR-46
- **Constat :** AD-4 impose qu'à la restauration, *tous les sièges soient marqués déconnectés* et que *les règles normales s'appliquent*. Or la règle normale FR-27 dit : « dès qu'il ne reste plus aucun joueur connecté à la table, la partie est annulée immédiatement et la table disparaît ». Appliquées à la lettre, les deux règles suppriment chaque instantané au démarrage (AD-3, suppression liée à FR-46). La persistance d'AD-3 ne sert alors plus à rien, alors que FR-23, FR-25 et FR-29 font partie du socle jamais coupé.
- **Paire adversariale :** la story « reprise » applique AD-4 et marque les 4 sièges déconnectés. La story « cycle de vie de la table » applique FR-27 sur l'événement `SeatDisconnected`. Chacune obéit à la lettre, et le résultat est qu'aucune table ne survit à un redéploiement.
- **Correctif (AD-4 resserré) :** « À la restauration, la table entre en état `restoring`. Tous les sièges sont `disconnected`, mais FR-27 et FR-46 sont suspendues pendant une **fenêtre de grâce de 30 s** (constante `RESTORE_GRACE_MS`), armée par l'acteur via `Clock`. Si aucun siège ne s'est reconnecté à l'échéance, la table est annulée (FR-27). Dès la première reconnexion, la table repasse en régime normal, et la pause FR-23 s'applique au siège dont c'est le tour. »

#### C2 — Mode test : une session occupe 4 sièges, mais rien ne permet d'adresser un siège

- **Où :** AD-6, AD-7, AD-10, FR-42 (outils de test = socle jamais coupé)
- **Constat :**
  - AD-7 lie un siège au `sessionToken`, et AD-10 permet à une même session d'occuper 4 sièges.
  - AD-6 prévoit *une seule WebSocket par client*, des commandes `{cmdId, card}` sans siège, et une `PlayerView` par siège.
  - FR-42 demande « plusieurs onglets ». Or plusieurs onglets partagent le même `localStorage`, donc le même jeton, et AD-7 traite la connexion comme un « canal remplaçable » : chaque nouvel onglet évincerait le précédent.
  - Rien ne dit quelle vue reçoit une connexion liée à 4 sièges, ni pour quel siège vaut un `playCard`.
- **Paire adversariale :**
  - La story « protocole » envoie `playCard` sans siège et laisse le serveur déduire le siège du jeton.
  - La story « mode test » envoie 4 vues sur la même WebSocket et laisse le client choisir.
  - La story « reconnexion » ferme l'ancienne WebSocket quand un `hello` arrive avec le même jeton.
  - Les trois sont conformes, et le mode test ne fonctionne pas.
- **Correctif (nouvel AD-13 « Adressage du siège ») :**
  - Toute commande de table porte `tableId` et `seat`. Le serveur vérifie que `(sessionToken, tableId, seat)` correspond à un siège lié.
  - Une session peut avoir plusieurs WebSockets simultanées : la règle « canal remplaçable » s'applique **par siège souscrit**, pas par session.
  - Chaque WebSocket déclare dans `hello` les sièges qu'elle suit (`watchSeats`). Chaque `tableView` porte `seat`.
  - En mode test, l'interface de « changement de siège depuis un seul écran » ne fait que changer le `seat` des commandes envoyées.
  - Les fixtures couvrent le cas des 4 sièges pour une même session.

### HAUTE

#### H1 — Sessions du lobby non persistées : après un redémarrage, le comportement du `hello` est indéfini

- **Où :** AD-3, AD-7, AD-8, FR-25, FR-28, FR-29
- **Constat :** AD-3 ne recrée que les `TableActor`. Le `LobbyActor`, propriétaire des sessions et de l'unicité des pseudos, repart vide. Un client qui présente son jeton au `hello` après le redémarrage est inconnu du lobby. Rien n'empêche non plus un tiers de prendre, dans l'intervalle, le pseudo d'un joueur assis, alors que FR-28 réserve le pseudo d'un absent.
- **Paire adversariale :** la story « identité » rejette les jetons inconnus (`UNKNOWN_SESSION`) et renvoie à la saisie du pseudo, ce qui crée un nouveau jeton. La story « reprise » attend l'ancien jeton pour rattacher le siège. Les deux sont conformes, et le joueur ne retrouve jamais sa place.
- **Correctif (AD-7 / AD-8 resserrés) :** « Au démarrage, le `LobbyActor` reconstruit les sessions **à partir des instantanés de table** : `(sessionToken, pseudo, tableId, seat)` des sièges liés, avec les pseudos réservés. Un `hello` portant un jeton inconnu et un pseudo libre crée la session avec ce jeton, sans en émettre de nouveau. Si le jeton est inconnu et le pseudo réservé, la réponse est `rejected PSEUDO_TAKEN`. »

#### H2 — Personne ne possède la correspondance session → table, ni l'invariant « une table par session »

- **Où :** AD-1, AD-8, FR-31, FR-32, FR-35
- **Constat :**
  - L'adaptateur WebSocket doit router chaque commande vers un `TableActor`, mais aucune AD ne dit qui tient le registre `tableId → acteur`, qui crée les acteurs, ni qui sait à quelle table est assise une session.
  - Le lobby déduit « en partie » des résumés publiés par la table, de façon asynchrone.
  - Entre deux résumés, une session libre peut accepter une invitation à la table A et rejoindre la table B par lien : elle se retrouve assise à deux tables.
- **Paire adversariale :** la story « join par lien » envoie `joinTable` directement au `TableActor` via un registre local à l'adaptateur. La story « invitations » passe par le lobby, qui croit la personne libre. Les deux respectent AD-8, et la même session se retrouve assise deux fois.
- **Correctif (AD-8 resserré) :**
  - Le `LobbyActor` possède le **registre des acteurs de table**, qu'il crée et retire, et la relation **session → au plus une table**.
  - Toute arrivée à une table, par lien, par le lobby ou par invitation, passe par le lobby. Le lobby réserve la session, la table confirme ou refuse, puis la réservation est libérée en cas de refus.
  - L'adaptateur WebSocket route les commandes de table grâce à une copie immuable du registre publiée par le lobby.

#### H3 — L'invitation (FR-35, FR-24) a deux propriétaires possibles

- **Où :** AD-8, AD-5, FR-24, FR-35
- **Constat :** AD-8 dit seulement que « le lobby transmet les invitations ». Il manque :
  - qui détient l'invitation en attente ;
  - qui arme le minuteur de 30 s ;
  - ce qui arrive si un même invité reçoit deux invitations ;
  - qui vérifie, au moment de l'acceptation, que le siège est toujours à remplacer (FR-24 : seulement après la pause de 20 s).
- **Paire adversariale :** la story « lobby » stocke les invitations et leur minuteur dans le `LobbyActor`. La story « remplacement » les stocke dans le `TableActor`, qui seul connaît l'éligibilité du siège. On obtient deux minuteurs, deux expirations et des vues incohérentes.
- **Correctif (ajout à AD-8) :**
  - L'invitation appartient au `TableActor` émetteur : minuteur, expiration, éligibilité du siège. Le lobby ne fait que la remettre à l'invité.
  - L'acceptation suit le chemin de H2 (réservation par le lobby, puis confirmation par la table).
  - Un invité a au plus une invitation en attente. Une seconde invitation reçoit `rejected INVITEE_BUSY`.

#### H4 — La frontière entre l'état du moteur et l'état de la table hors moteur n'est pas fixée, et deux unités peuvent jouer automatiquement

- **Où :** AD-1, AD-2, AD-3, AD-5, FR-19 à FR-23, FR-37, FR-39 à FR-41
- **Constat :**
  - Une partie de l'état n'appartient pas au moteur, ou on ne sait pas s'il lui appartient : connecté ou déconnecté, compteur d'inactivité (3 coups automatiques), pause déjà consommée, Prêt, réponses à la revanche, statut test.
  - AD-3 ne versionne et ne sauvegarde qu'« après chaque action acceptée » par `decide`. Un `SeatDisconnected` ne passe peut-être pas par `decide` : dans ce cas, la version ne change pas, le minuteur périmé d'AD-5 n'est pas invalidé, et l'instantané n'est pas complet.
  - On ne sait pas non plus qui calcule le coup automatique (carte au hasard pour FR-19, carte forcée pour FR-20 avec l'exception belote, jeu immédiat si déconnecté pour FR-23).
- **Paire adversariale :** la story « moteur » enchaîne elle-même le coup forcé de FR-20 dans `decide`, ce qui reste pur. La story « chrono » voit une seule `legalAction` et poste un `AutoPlay`. Le même siège joue deux fois, exactement la divergence qu'AD-1 prétend empêcher.
- **Correctif (nouvel AD-14 « État de table et jeu automatique ») :**
  - `TableState = { GameState (domaine), SeatState[4] (application : liaison, connexion, inactivité, pause consommée, prêt, revanche), version }`.
  - **Tout** changement de `TableState`, qu'il vienne du moteur ou non, incrémente `version`, est sauvegardé puis diffusé (AD-3 et AD-5 s'appliquent alors à tout).
  - Le choix du coup automatique est une action du moteur, `AutoPlay(seat, reason ∈ {timeout, forced, absent})`. Seul le moteur choisit la carte et applique l'exception belote. Seul l'acteur décide **quand** l'envoyer. Le moteur ne s'enchaîne jamais lui-même.
  - Le compteur FR-21 vit dans `SeatState`.

#### H5 — Détection de présence : le minuteur de l'adaptateur contredit AD-5, et rien ne couvre les sessions du lobby

- **Où :** AD-5, AD-9, FR-22, FR-28, FR-31
- **Constat :**
  - AD-9 confie à l'adaptateur WebSocket la décision « 4 s sans message », alors qu'AD-5 dit que *seul l'acteur arme les minuteurs*.
  - AD-9 ne parle que des **sièges**. Personne n'est chargé de déclarer hors ligne une personne libre dans le lobby (FR-31), ni de libérer son pseudo (FR-28).
  - Rien ne dit à partir de quand une session sans table expire.
- **Paire adversariale :** la story « table » arme un minuteur de dernière activité dans l'acteur, comme AD-5 le demande. La story « adaptateur » arme le sien, comme AD-9 le demande. On obtient deux `SeatDisconnected`, ou des seuils décalés. En parallèle, la story « lobby » garde les sessions libres indéfiniment, et les pseudos ne sont jamais libérés.
- **Correctif (AD-9 réécrit) :**
  - La détection des 4 s est une exception explicite à AD-5 : elle appartient à l'adaptateur, par connexion.
  - L'adaptateur poste `ConnectionLost(sessionToken, connId)` **au lobby et à chaque table où la session est assise**. Les acteurs n'arment aucun minuteur de présence.
  - Le lobby marque la session hors ligne. Il libère le pseudo d'une session sans siège lié au bout de `SESSION_TTL_MS` (par exemple 60 s). Un pseudo lié à un siège reste réservé jusqu'au remplacement.

#### H6 — Compteur FR-45 : robots sur des tables réelles, créateur de « créées » flou, double comptage possible

- **Où :** AD-3, AD-10, AD-11, FR-44, FR-45
- **Constat :**
  - AD-10 ne marque `test` que les tables créées avec le paramètre caché. Un robot qui rejoint une table normale fait compter sa partie en `real`, alors que FR-45 sépare explicitement les robots des parties réelles. La Rule ne prévient donc pas la divergence qu'elle annonce.
  - « Créée » est incrémenté par les acteurs, mais la création d'une table passe par le lobby, ou par personne de défini (voir H2).
  - Si l'incrément n'est pas dans la même transaction que l'instantané, AD-11 (recréation, nouveau traitement) peut compter deux fois.
- **Correctif (AD-3 / AD-10 resserrés) :**
  - Les robots s'annoncent dans `hello` (`client: "robot"`). Une table qui reçoit un robot, ou qui est créée en mode test, devient `test` de façon irréversible.
  - `created` est incrémenté par le `LobbyActor` à la création. `started` et `finished` sont incrémentés par le `TableActor` **dans la même transaction SQLite que l'instantané** qui fait passer la partie à `started` ou `finished`.

### MOYENNE

#### M1 — Aléa : la signature de `decide` n'a pas de `Rng`, le tirage n'est pas reproductible après restauration, et la graine peut fuiter

- **Où :** AD-2, AD-12, AD-6
- **Constat :**
  - AD-2 écrit `decide(GameState, Action)` sans `Rng`, tout en exigeant un `Rng` injecté. Une story l'injecte au constructeur d'un moteur qui devient alors à état. Une autre le reconstruit depuis la graine stockée.
  - Si le `Rng` est reconstruit depuis la graine à la restauration, sa position est perdue : les tirages automatiques diffèrent du rejeu.
  - Enfin, la graine est « stockée dans l'état ». Si elle se retrouve dans la `PlayerView`, elle révèle les 4 mains.
- **Correctif :**
  - Signature `decide(GameState, Action, Rng)`, avec `Rng` dérivé de façon déterministe : `Rng(seed, compteurDeTirages)` ou `Rng(seed ⊕ actionIndex)`, et le compteur dans `GameState`.
  - Ajouter à AD-6 : « `seed` et les mains adverses ne figurent jamais dans une `PlayerView`, ce que les fixtures vérifient. »

#### M2 — Instantanés incompatibles après un redéploiement

- **Où :** AD-3, Deferred « Format interne de l'instantané »
- **Constat :** le format est laissé libre, ce qui est acceptable puisqu'une seule story le traite. Mais rien ne dit ce qui se passe quand un redéploiement change la forme de `TableState` : la désérialisation échoue au démarrage, et le serveur risque de refuser de démarrer. Ce cas se produira dès le deuxième déploiement de la semaine.
- **Correctif :** ajouter à AD-3 : « L'instantané porte `schemaVersion`. Un instantané illisible ou d'une version inconnue est journalisé puis supprimé, et la table est annulée. Le démarrage n'échoue jamais à cause d'un instantané. »

#### M3 — SQLite et écrivains concurrents

- **Où :** AD-3, Stack sqlite-jdbc
- **Constat :** jusqu'à 11 acteurs écrivent en parallèle dans le même fichier. Sans mode WAL ni sérialisation, on obtient des `SQLITE_BUSY` intermittents sous la charge FR-44, et une story finira par ajouter des tentatives à sa façon.
- **Correctif (convention) :** « SQLite en `journal_mode=WAL`, `synchronous=NORMAL`, `busy_timeout=5000`, une seule connexion d'écriture partagée derrière `SnapshotStore` et `CounterStore`. »

#### M4 — Exécution des acteurs non spécifiée

- **Où :** AD-1, AD-5 (« ordonnanceur partagé »)
- **Constat :** rien ne dit sur quoi repose un acteur (fil virtuel et `BlockingQueue`, exécuteur à un seul fil, autre), comment l'adaptateur obtient une réponse (par exemple pour `hello`, qui attend le résultat du rattachement), ni comment un minuteur poste dans une file. Les stories `LobbyActor` et `TableActor` peuvent produire deux mécanismes incompatibles.
- **Correctif (Convention) :**
  - Une classe `Actor<M>` unique dans `belote.app` : une file, un fil virtuel, la méthode `tell(M)`. Pas de demande avec attente de réponse : une réponse est un message.
  - Un seul `ScheduledExecutorService` partagé, qui ne fait que `tell`.

#### M5 — Idempotence `cmdId` : propriétaire et portée indéfinis

- **Où :** AD-6, convention Identifiants
- **Constat :** « clé d'idempotence par session » ne dit pas qui stocke les `cmdId` vus, combien de temps, ni s'ils survivent à la recréation de l'acteur (AD-11) ou à un redémarrage. Avec C2, une session à plusieurs sièges et plusieurs onglets peut produire des collisions. Le client en reconnexion ne sait pas s'il doit renvoyer.
- **Correctif :**
  - Le `TableActor` garde, par `(sessionToken, seat)`, le dernier `cmdId` traité et son résultat, dans `SeatState`, donc dans l'instantané.
  - Un doublon renvoie le même résultat, sans nouvel effet.
  - Le client **ne renvoie jamais** une commande après reconnexion : il se fie à la vue reçue.

#### M6 — AD-4 « le chrono repart pour 15 s » contredit FR-23

- **Où :** AD-4, FR-23
- **Constat :** FR-23 dit qu'après la pause unique, *tant qu'il est déconnecté, le serveur joue à sa place dès que son tour arrive, sans attendre la fin du chrono*. AD-4 relance 15 s complètes après la pause, sans condition. Une story suit AD-4, une autre suit FR-23.
- **Correctif :** « … puis, si le joueur s'est reconnecté, le chrono repart pour 15 s complètes. Sinon, `AutoPlay(absent)` immédiat. » Garder l'`[ASSUMPTION]` et la reporter dans une section Open Questions (voir L4).

#### M7 — AD-11 : boucle sur un message toxique et état de connexion après recréation

- **Où :** AD-11
- **Constat :** si le même message lève à nouveau une exception après la recréation, l'acteur boucle. Rien ne dit non plus si l'acteur recréé applique AD-4 (tous déconnectés) ou conserve les connexions vivantes, ni ce que reçoit l'émetteur de la commande.
- **Correctif :** « Le message fautif est abandonné et journalisé. L'émetteur reçoit `rejected INTERNAL_ERROR`. L'acteur recréé conserve les connexions vivantes, qu'il reçoit de l'adaptateur, et n'applique pas AD-4. Après 3 échecs en 60 s, la table est annulée. »

#### M8 — Deferred « bibliothèque d'état client : chaque story choisit » ouvre la divergence

- **Où :** Deferred, AD-6
- **Constat :** deux stories client peuvent choisir deux bibliothèques d'état, ou ouvrir deux WebSockets (écran lobby et écran table), ce qui viole AD-6 sans que personne ne s'en aperçoive. C'est exactement une divergence entre unités, à ne pas différer.
- **Correctif :** décider maintenant : un module client unique `connection.ts` (une WebSocket, `hello`, ping, reconnexion) et un store unique sans bibliothèque (`useSyncExternalStore`) qui contient seulement `{lobbyView, tableViews par siège, connectionStatus}`. Seul le découpage des composants reste différé.

#### M9 — Format du lien de table et repli SPA non fixés

- **Où :** FR-33, FR-34, Structural Seed (« build servi en statique »)
- **Constat :** la story client choisit `/table/:id`, la story serveur ne sert que `/` et les ressources, et le lien partagé sur WhatsApp renvoie une erreur 404. Le format du lien est un contrat partagé entre le client, le serveur et les robots.
- **Correctif (Convention) :** « Lien de table : `https://{PUBLIC_HOST}/t/{tableId}`. Le serveur renvoie `index.html` pour toute route GET qui n'est ni `/ws`, ni `/admin`, ni une ressource statique. »

#### M10 — Exploitation et déploiement : plusieurs décisions de l'altitude manquent

- **Où :** Structural Seed, Deferred, NFR-8 à NFR-10
- **Constat :** l'hébergeur et l'environnement unique sont bien différés. En revanche, rien n'est décidé, différé ou ouvert sur :
  - **le nom de domaine** : Caddy TLS automatique exige un domaine, et son coût entre dans le budget de 10 € ;
  - **le chemin de l'image** : build sur le VPS ou registre ;
  - **la politique de redémarrage et le healthcheck** compose ;
  - **l'arrêt propre** : SIGTERM, vider les files, dernier `save` ;
  - **la rotation des journaux Docker** : les journaux JSON sur stdout peuvent remplir le disque d'un petit VPS ;
  - **le local** : Caddy et `localhost`.
- **Correctif :**
  - Ajouter au seed ou aux conventions : `restart: unless-stopped`, un healthcheck HTTP `/health`, `logging: max-size 10m`, `max-file 3`, un délai d'arrêt propre de 10 s.
  - Image construite sur le VPS par `deploy/deploy.sh` (multi-stage : Node puis JDK).
  - Ajouter « Nom de domaine » en Open Question, avec responsable et échéance « avant la story de déploiement ».

#### M11 — Ordre des vues côté client non réglé

- **Où :** AD-6
- **Constat :** la `version` est envoyée, mais aucune règle n'oblige le client à ignorer une vue de version inférieure ou égale, par exemple un message tardif de l'ancienne connexion après une reconnexion. `LobbyView` n'a pas de version.
- **Correctif :** « Le client remplace sa vue seulement si `version` est strictement supérieure à la vue courante pour ce `(tableId, seat)`. `LobbyView` porte aussi une `version`. »

### BASSE

#### L1 — JUnit 5 n'est plus la version gérée par Spring Boot 4

- **Où :** Stack
- **Constat :** Spring Boot 4.x gère JUnit 6 (Jupiter 6) et Jackson 3 (`tools.jackson`). « JUnit 5, version gérée par Spring Boot » se contredit.
- **Correctif :** « JUnit (Jupiter) 6, version gérée par Spring Boot ». Mentionner Jackson 3 comme sérialiseur, puisque les fixtures en dépendent.

#### L2 — Versions à revérifier au moment du build

- **Où :** Stack, memlog
- **Constat :** le memlog note que Spring Boot 4.2 était en RC fin octobre 2026. La GA de novembre est probablement sortie à la date de la revue, le 21/11/2026. TypeScript 7.0 (compilateur natif) peut ne pas être encore pris en charge par tout l'outillage, par exemple typescript-eslint ou certains plugins Vite.
- **Correctif :** garder 4.1.x, qui est stable, ou passer à 4.2.0 si elle est sortie en GA. Ajouter : « Si l'outillage n'accepte pas TS 7, rester sur TS 6.x. » Cela coûte une ligne et évite une demi-journée perdue.

#### L3 — `deadlineInMs` désigne un temps restant

- **Où :** AD-5, convention Durées
- **Constat :** le nom suggère une échéance absolue, alors que la convention interdit les dates absolues. Une story l'interprétera comme un horodatage.
- **Correctif :** renommer en `turnRemainingMs`, sur le modèle de `pauseRemainingMs`, et préciser que le client compte à partir de la réception de la vue.

#### L4 — Pas de section Open Questions, et des étiquettes incohérentes

- **Où :** AD-1, AD-3 (`[ADOPTED]`), les autres AD sans étiquette, AD-4 `[ASSUMPTION]`
- **Correctif :** étiqueter toutes les AD de la même façon. Ajouter une section « Open Questions » : l'hypothèse d'AD-4 (après M6), le nom de domaine (M10), le choix de version de TS (L2), chacune avec un responsable.

#### L5 — Léger excès : justifications et détails par story

- **Où :** Deferred (« car le MVP se fait en une semaine », « Perdre le volume ne coûte que… », « Cela attendra un vrai besoin »), AD-7 (« 128 bits »), convention Tests (« un test par ligne du barème »)
- **Constat :** ces justifications appartiennent au memlog. Le détail des tests par ligne du barème reprend NFR-12 au niveau d'une story. Les lignes Prevents sont dans le format attendu. Le diagramme de séquence est utile.
- **Correctif :** ramener chaque Deferred à « quoi, quand ou par qui c'est décidé », et convertir la convention Tests en « Moteur : JUnit, conformément à NFR-12 ».

#### L6 — NFR-4, NFR-5 et NFR-6 absents de la carte des capacités

- **Où :** Capability → Architecture Map, `companions: []`
- **Correctif :** ajouter une ligne « Interface mobile, navigateurs, langue (NFR-4 à NFR-6) → `client/` → convention Langue, plus un futur compagnon UX ». Cela couvre aussi la cible de build Vite (navigateurs : les deux dernières versions de Safari iOS et de Chrome).

#### L7 — Conventions de sécurité minimales absentes

- **Où :** AD-10 (`/admin`), AD-6
- **Constat :** la façon de transmettre le secret n'est pas fixée (en-tête ou paramètre de requête, qui fuit alors dans les journaux de Caddy), pas plus que la vérification d'`Origin` de la WebSocket ou une borne sur la taille des messages.
- **Correctif :** « `/admin` exige l'en-tête `Authorization: Bearer ${ADMIN_SECRET}`, avec une page de saisie qui le stocke en `sessionStorage`. La WebSocket refuse une `Origin` différente de `PUBLIC_HOST` (sauf `client: robot`) et les messages de plus de 4 Ko. »

#### L8 — Pseudo écrit sur disque face à NFR-11

- **Où :** AD-3, AD-7, NFR-11
- **Constat :** l'instantané contient forcément le pseudo et le jeton des joueurs assis, alors qu'AD-7 affirme que le serveur « ne stocke rien d'autre ».
- **Correctif :** préciser dans AD-7 : « Le pseudo et le jeton ne sont conservés que dans l'instantané d'une table vivante, et supprimés avec elle (FR-46). Ils ne figurent jamais dans les journaux ni dans le compteur. »

---

## Synthèse des paires adversariales

| # | Unité A (conforme) | Unité B (conforme) | Incompatibilité | Correctif |
| --- | --- | --- | --- | --- |
| 1 | Reprise : tous les sièges déconnectés (AD-4) | Cycle de vie : FR-27 sur déconnexion | Aucune table ne survit à un redémarrage | C1 |
| 2 | Protocole : commande sans siège | Mode test : 4 sièges, plusieurs onglets, même jeton | Siège non adressable, onglets qui s'évincent | C2 |
| 3 | Identité : jeton inconnu rejeté | Reprise : siège lié à l'ancien jeton | Retour impossible après redémarrage | H1 |
| 4 | Join par lien direct vers la table | Invitation via le lobby | Session assise à deux tables | H2 |
| 5 | Invitation dans le lobby | Invitation dans la table | Deux propriétaires, deux minuteurs | H3 |
| 6 | Moteur : coup forcé enchaîné | Chrono : `AutoPlay` sur une seule action légale | Double jeu automatique | H4 |
| 7 | Minuteur de présence dans l'acteur (AD-5) | Minuteur dans l'adaptateur (AD-9) | Double déconnexion, seuils décalés | H5 |
| 8 | Robots sur table normale | Compteur `kind` lié au mode test seulement | Robots comptés en réel | H6 |
| 9 | Moteur avec `Rng` au constructeur | Restauration : `Rng` depuis la graine | Rejeu non déterministe | M1 |
| 10 | Store client A (bibliothèque X) | Store client B (bibliothèque Y, seconde WebSocket) | Deux sources d'état, AD-6 violée | M8 |
| 11 | Client : route `/table/:id` | Serveur : statique sans repli | Lien partagé en 404 | M9 |

## Ce qui est bien et à garder

- AD-1, AD-2, AD-5 et AD-6 tracent des frontières nettes et vérifiables : diffusion de vues complètes, légalité livrée par `legalActions`, jeton `(version, type)` sur les minuteurs.
- Le contrat par fixtures partagées (AD-6) est pragmatique et vérifiable des deux côtés.
- Le seed de structure et le déploiement Caddy + app + volume SQLite collent au budget et au délai.
- Les Deferred sur la montée en charge et la phase 2 sont légitimes et ne créent pas de divergence.
