---
type: review
lens: reconcile-inputs
target: architecture-belote-contree.md
inputs:
  - prd-belote-contree/prd-belote-contree.md
  - brief-belote-contree/addendum.md
date: 2026-11-21
---

# Réconciliation des entrées avec le spine

Le relevé porte seulement sur les divergences et les contradictions. Chaque point est un endroit où deux builders pourraient faire des choix incompatibles, ou bien où le spine contredit une entrée. Le niveau de détail par fonctionnalité n'est pas demandé.

Gravité : **Haute** = contradiction ou comportement cassé ; **Moyenne** = deux implémentations incompatibles possibles ; **Basse** = à préciser en une ligne.

## Contradictions

### R-1 — Restauration au démarrage contre FR-27 / FR-46 — Haute

- **Entrée :** FR-27 dit que, dès qu'il ne reste aucun joueur connecté à la table, la partie est annulée **immédiatement** et la table disparaît (FR-46, socle jamais coupé).
- **Spine :** d'après AD-4, à la restauration, *tous les sièges sont marqués déconnectés et les règles normales s'appliquent*.
- **Divergence :** si on applique ces deux règles à la lettre, chaque table restaurée est annulée et son instantané est supprimé (AD-3) dès le démarrage. AD-3 et AD-4 ne servent alors plus à rien. Il faut une règle explicite : une fenêtre de grâce après le démarrage, pendant laquelle FR-27 est suspendu ; sa durée ; et ce qui se passe si personne ne revient.

### R-2 — Instantanés persistants contre FR-30 / NFR-11 et « pas d'historique » — Haute

- **Entrée :** FR-30 et NFR-11 disent qu'aucune donnée personnelle n'est conservée côté serveur, et que le pseudo et la session restent dans le navigateur. La `.memlog` porte encore la contrainte « seul le compteur FR-45 est persistant ».
- **Spine :** AD-3 écrit sur disque l'instantané complet de chaque table. Cet instantané contient forcément les sièges, donc les `sessionToken` et très probablement les pseudos, puisque FR-26 et FR-31 les affichent. AD-7 affirme pourtant que « le serveur ne stocke rien d'autre sur la personne ».
- **Divergence :**
  - La décision utilisateur (état persistant) contredit une NFR et une contrainte de la memlog sans que la contradiction soit levée.
  - Il faut trancher entre deux options : (a) amender NFR-11 dans le PRD, en précisant que les données sont temporaires et supprimées avec la table ; (b) exclure le pseudo de l'instantané et le reconstruire à partir du `hello`.
  - Il faut aussi dire si le `sessionToken` est stocké en clair ou haché.
  - La memlog doit être corrigée. Sinon, un builder qui la lit refusera la persistance.

### R-3 — Événements sur le fil contre « vues complètes, jamais de delta » — Moyenne

- **Entrée :** FR-19 demande que les quatre joueurs voient qu'un coup a été joué automatiquement. FR-17 demande le détail du décompte après chaque donne. FR-22 demande que les autres soient prévenus d'une coupure. FR-11 demande que la belote soit visible.
- **Spine :** AD-6 n'envoie que des `PlayerView` complètes, « jamais de delta ». Pourtant, la convention Messages nomme des « événements du serveur au passé » (`cardPlayed`, `dealScored`), et `decide` produit des `GameEvent`.
- **Divergence :** on ne sait pas si les événements partent sur le fil. Un builder les enverra comme messages à part, un autre ajoutera `lastEvents` ou `lastAction` dans la vue, un troisième déduira tout par comparaison de vues. Il faut fixer où vivent « coup automatique », « dernier pli », « détail de la donne » et « belote déclarée » : dans la vue, ou dans des messages d'événement à côté de la vue.

## Points de divergence non couverts

### R-4 — Mode test : une session, quatre sièges, plusieurs onglets — Haute

- **Entrée :** dans FR-42, une seule personne occupe les 4 sièges, avec plusieurs onglets ou en changeant de siège depuis un seul écran. C'est un outil du socle.
- **Spine :** AD-7 lie le siège au `sessionToken`. AD-6 prévoit une WebSocket par client et **une** `PlayerView` par siège. AD-9 détecte les déconnexions par siège.
- **Divergence :** avec un seul jeton (le `localStorage` est partagé entre les onglets), rien ne dit :
  - comment une connexion choisit le siège qu'elle regarde et pour lequel elle joue (champ `seat` dans les commandes ? sélection de siège dans le `hello` ?) ;
  - ce que reçoit une connexion qui pilote 4 sièges ;
  - comment la présence est comptée quand un même jeton a plusieurs connexions ;
  - ce qui se passe hors mode test quand un joueur ouvre un deuxième onglet : la nouvelle connexion remplace-t-elle l'ancienne, ou les deux restent-elles actives ?

### R-5 — Robots : quel type de table, découverte, comptage — Moyenne

- **Entrée :**
  - FR-43 et FR-44 : environ 40 robots sur 10 tables.
  - FR-45 `[ASSUMPTION]` : le compteur sépare les parties jouées « par des robots **ou** en mode test » des parties réelles.
  - FR-27 compte les robots comme des joueurs connectés.
- **Spine :** d'après AD-10, le serveur ne distingue pas un robot d'un humain, car le robot passe par la porte d'entrée. Seul le marquage `test` de la table à sa création permet le comptage `kind=test`.
- **Divergence :**
  - Il faut écrire que les robots créent **toujours** une table en mode test. Sinon, une table de robots créée normalement apparaît dans le lobby et compte en `real`.
  - Les tables de test sont invisibles dans `LobbyView`. Il faut dire comment les 3 autres robots trouvent la table : par le `tableId` transmis par le robot qui l'a créée ? par un orchestrateur ?
  - Il faut dire si un humain peut rejoindre une table de test par son lien, par exemple l'auteur avec 3 robots.

### R-6 — Pseudos, sessions et redémarrage — Moyenne

- **Entrée :** FR-28 réserve le pseudo d'un absent tant qu'il n'a pas été remplacé. FR-29 permet de retrouver sa place après un rechargement.
- **Spine :** AD-8 donne au `LobbyActor` l'unicité des pseudos, mais c'est la `TableActor` qui sait si un siège est absent ou remplacé. Les sessions du lobby ne sont pas persistées, alors que les instantanés gardent les jetons.
- **Divergence :**
  - **Réservation :** il faut dire qui libère le pseudo réservé et par quel message (par exemple la table qui notifie le lobby au moment du remplacement), et quand une session du lobby expire.
  - **Jeton inconnu après redémarrage :** si un `hello` arrive avec un jeton que le lobby ne connaît plus, le serveur doit-il recréer la session avec le pseudo fourni, ou la refuser ? Et que faire si ce pseudo a été pris entre-temps ?
  - **Rattachement au siège :** il faut dire comment un jeton présent dans un instantané restauré est rattaché à son siège.

### R-7 — Minuteurs hors table et règles de rythme non attribuées — Moyenne

- **Entrée :**
  - FR-35 : l'invitation expire au bout de 30 s.
  - FR-41 : sans réponse à la revanche au bout de 30 s, le joueur est traité comme s'il quittait la table.
  - FR-23 : une seule pause par déconnexion, puis jeu automatique immédiat.
  - FR-21 : un joueur est inactif après 3 coups automatiques d'affilée.
  - FR-20 : la carte unique est jouée tout de suite.
- **Spine :** d'après AD-5, « seul l'acteur arme les minuteurs ». On ne sait pas si cela vise aussi le `LobbyActor`.
- **Divergence :**
  - **Propriétaire du minuteur d'invitation :** le lobby ou la table ? L'invitation sert aussi au remplacement (FR-24), qui touche des sièges de la table.
  - **Compteur d'inactivité :** il faut dire si un coup forcé de FR-20 compte dans les 3 coups automatiques, et si un coup joué en déconnexion (FR-23) compte aussi.
  - **Pause déjà consommée :** il faut dire si le drapeau fait partie de l'état persisté (domaine) ou de l'état de l'acteur, puisque AD-4 dit que les minuteurs ne sont pas persistés.
  - **Après un redémarrage :** il faut dire ce que deviennent les invitations et les attentes de revanche en cours.

### R-8 — Temps morts entre plis et entre donnes — Moyenne

- **Entrée :** FR-17 demande que les joueurs **voient** le détail du décompte après chaque donne. La vision promet une partie « sans temps mort », au ton détendu, avec un pli complet visible.
- **Spine :** aucune règle sur ce qui se passe après le 4e carton d'un pli ou après `dealScored`.
- **Divergence :** un builder enchaîne tout de suite, et le chrono de 15 s du joueur suivant tourne pendant que le pli ou le décompte est affiché. Un autre ajoute un délai côté serveur, un troisième un délai côté client. Comme le temps appartient au serveur (AD-5), le serveur doit fixer s'il existe un délai d'affichage et quand démarre le chrono suivant. Sinon, le jeu automatique de FR-19 se déclenche pendant que les joueurs lisent le décompte.

### R-9 — Coût et rythme de la persistance hors plan de coupe — Moyenne

- **Entrée :** le PRD §5 fixe un MVP en une semaine, avec un plan de coupe décidé à l'avance. La persistance des parties n'est demandée nulle part dans le PRD. Seul FR-45 doit survivre à un redémarrage.
- **Spine :** AD-3, AD-4 et la partie d'AD-11 sur la recréation depuis l'instantané ajoutent un chantier qui n'est pas prévu, et que le plan de coupe ne classe pas.
- **Divergence :**
  - **Repli :** il faut dire si la sauvegarde des instantanés est coupable et à quel rang. Le repli naturel est un état en mémoire seulement, avec le compteur persisté à part.
  - **Échec de `save` :** il faut dire ce que fait AD-11 quand l'échec se répète (disque plein, verrou). Faut-il refuser l'action, ou poursuivre sans écrire ?
  - **Exception déterministe :** il faut dire ce qui se passe quand l'exception rejaillit à chaque recréation depuis le même instantané. Il faut alors une limite de tentatives, puis l'abandon de la table.

### R-10 — Plan de coupe n°1 : compteur dans les logs — Basse

- **Entrée :** dans le PRD §5 (coupe 1), si la page `/admin` est coupée, on lit le compteur dans les logs du serveur.
- **Spine :** la convention Journaux ne prévoit pas d'événement de compteur.
- **Divergence :** il faut un événement de journal fixe (par exemple `counter` avec `created`, `started`, `finished` et `kind`) pour que la coupe ne demande pas de nouveau travail.

### R-11 — Définition des incréments du compteur FR-45 — Basse

- **Entrée :** FR-45 compte les parties « créées, commencées, terminées ».
- **Divergence :**
  - **« Créée » :** on ne sait pas si cela veut dire table créée ou partie créée.
  - **Revanche :** on ne sait pas si une revanche (FR-39) compte comme une nouvelle partie créée.
  - **Partie annulée :** on ne sait pas si une partie annulée par FR-27 est comptée à part, ou seulement « non terminée ».
  - **Kind :** on ne sait pas si une table passe de `test` à `real`, ou l'inverse.

  Deux acteurs écrivent ce compteur, et §6 en dépend pour juger l'après-lancement.

### R-12 — Forme du lien partagé et entrée directe à la table — Basse

- **Entrée :** FR-33 et FR-34 : le lien amène directement à la table, avec saisie du pseudo s'il manque, ou un message suivi d'un renvoi au lobby si la table est complète ou n'existe plus.
- **Spine :** pas de forme d'URL fixée (par exemple `/t/{tableId}`). On ne sait pas non plus si c'est le serveur qui renvoie l'`index.html` pour les routes du client. Il n'y a pas de code de refus nommé pour « table complète » ni pour « table inexistante ».
- **Divergence :** le client, le serveur et les robots doivent partager ces éléments. Il faut au moins une fixture.

### R-13 — Mesure de NFR-1 sans date absolue — Basse

- **Entrée :** NFR-1 fixe un p95 inférieur à 500 ms, mesuré côté client. Le PRD §6 demande une vérification en 4G simulée, et FR-44 un test de charge avec 40 robots.
- **Spine :** la convention Durées interdit toute date absolue dans le protocole. Rien ne dit comment mesurer.
- **Divergence :**
  - **Mesure :** il faut choisir entre deux méthodes. Soit les robots mesurent l'aller-retour entre `cmdId` et la `tableView` qui suit. Soit le serveur ajoute un horodatage, ce qui contredit la convention.
  - **Écriture SQLite :** l'écriture synchrone avant diffusion (AD-3), pour 10 tables, suppose un réglage SQLite (WAL, `synchronous`). Ce réglage n'est pas fixé et pèse directement sur NFR-1.

### R-14 — Hébergement : nom de domaine — Basse

- **Entrée :** NFR-10 limite le coût à 10 € par mois au plus.
- **Spine :** Caddy avec TLS automatique et `PUBLIC_HOST` supposent un nom de domaine. Son coût et sa gestion n'apparaissent pas dans le budget ni dans les éléments reportés.
- **Divergence :** une ligne suffit : domaine acheté (compris ou non dans les 10 €) ou sous-domaine gratuit (DNS dynamique). Ce choix a un effet sur le script de déploiement (NFR-9).

## Sans écart notable

Les points suivants sont bien couverts :

- moteur pur et barème (FR-1 à FR-17, NFR-12) ;
- serveur qui fait foi ;
- latence et détection de coupure (AD-9 avec NFR-2 et FR-22) ;
- rotation N→W→S→E dans le sens inverse des aiguilles d'une montre ;
- aléa reproductible ;
- conteneurs et compose (NFR-8, NFR-9) ;
- secret `/admin` ;
- phase 2 (aucun investissement).

L'addendum ne contient rien de plus que le PRD qui touche l'architecture.
