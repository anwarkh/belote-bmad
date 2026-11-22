---
id: SPEC-belote-contree
companions:
  - precisions-regles.md
  - ../prd-belote-contree/prd-belote-contree.md
  - ../architecture-belote-contree/architecture-belote-contree.md
sources:
  - ../brief-belote-contree/brief-belote-contree.md
  - ../brief-belote-contree/addendum.md
---

> **Canonical contract.** This SPEC and the files in `companions:` are the complete, preservation-validated contract for what to build, test, and validate. Source documents listed in frontmatter are for traceability — consult them only if you need narrative rationale or prose color this contract intentionally omits.

# Belote contrée en ligne — MVP

## Why

Deux raisons portent ce projet.

- **Une envie à réaliser.** Des groupes d'amis veulent faire une contrée à quatre à distance, chacun sur son appareil, sans compte ni temps mort, et retrouver la rivalité d'une soirée (« 2 à 1 pour nous ce soir »).
- **Un process à éprouver.** Le projet sert à tester la méthode BMAD de bout en bout dans Claude Code. Un développeur seul doit livrer en production, en une semaine au plus, une application entièrement dockerisée et déployée de façon reproductible. Quand un compromis est nécessaire, une partie qui va au bout prime sur la richesse fonctionnelle.

## Capabilities

Les FR et NFR cités renvoient au PRD. Les AD renvoient à l'architecture. Tous deux sont des companions et contiennent le détail des règles. `precisions-regles.md` tranche les points de règle que le PRD laisse ouverts.

- **CAP-1**
  - **intent:** Un visiteur entre avec un simple pseudo, sans compte, et retrouve sa place à table après un rechargement de page (FR-28 à FR-30).
  - **success:** Un pseudo déjà connecté est refusé. Un joueur assis qui recharge la page revient à son siège, avec sa main.
- **CAP-2**
  - **intent:** Le lobby montre les personnes connectées, avec leur état libre ou en partie, ainsi que les tables qui attendent des joueurs (FR-31, FR-32).
  - **success:** Une personne qui se connecte, s'assoit ou part apparaît comme telle chez les autres, sans qu'ils aient à recharger la page.
- **CAP-3**
  - **intent:** Un joueur crée une table, partage son lien et invite des personnes libres. Chacun choisit son siège, et la partie démarre quand les quatre joueurs sont prêts (FR-33 à FR-37).
  - **success:** Quatre personnes arrivées par le lien, le lobby ou une invitation lancent une partie avec les équipes qu'elles ont choisies. Une invitation sans réponse expire au bout de 30 s.
- **CAP-4**
  - **intent:** Le serveur arbitre chaque donne de contrée selon les règles maison : donne, enchères avec contre et surcontre, obligations de jeu, belote-rebelote (FR-1 à FR-11).
  - **success:** Le serveur rejette tout coup ou toute enchère illégale. L'interface ne propose que les actions légales. Des tests automatisés couvrent chaque règle de clôture des enchères et chaque cas de coupe (NFR-12).
- **CAP-5**
  - **intent:** Chaque donne est décomptée selon le barème maison, et la partie s'arrête à 1000 points (FR-12 à FR-17).
  - **success:** Chaque ligne du barème et chaque règle de priorité ou de belote a un test automatisé qui passe. Les joueurs voient le détail de chaque donne.
- **CAP-6**
  - **intent:** La partie avance toujours. Un chrono de 15 s joue à la place du joueur qui tarde, et une carte seule jouable part tout de suite, sauf si elle permet d'annoncer la belote (FR-18 à FR-20).
  - **success:** Aucun tour ne dure plus de 15 s, et une carte seule jouable part tout de suite. Une table où personne n'agit plus est annulée quand ses quatre sièges sont absents, au lieu de redistribuer sans fin (`precisions-regles.md`).
- **CAP-7**
  - **intent:** Un joueur inactif ou déconnecté est joué automatiquement après une seule pause de 20 s, peut être remplacé sans arrêter la partie, et la table est annulée quand plus personne n'y est connecté (FR-21 à FR-27).
  - **success:** Couper le réseau d'un joueur ne bloque jamais la table. Il retrouve sa place s'il revient avant d'avoir été remplacé. Un remplaçant reprend exactement sa main et son score.
- **CAP-8**
  - **intent:** En fin de partie, les joueurs se voient proposer une revanche en un geste et voient le score de la série, qui dure tant que la table existe (FR-38 à FR-41, FR-46).
  - **success:** Quatre acceptations relancent une partie avec les mêmes équipes et une série mise à jour. Un refus ou un silence de 30 s libère le siège.
- **CAP-9**
  - **intent:** L'auteur occupe seul les quatre sièges d'une table cachée pour tester le jeu (FR-42).
  - **success:** Une partie complète est jouée par une seule personne, depuis un seul écran ou depuis quatre onglets, sans que la table apparaisse dans le lobby.
- **CAP-10**
  - **intent:** Des robots scriptés jouent comme des humains, par le protocole public, pour les tests de bout en bout et la charge (FR-43, FR-44).
  - **success:** 40 robots jouent 10 parties complètes en parallèle sans erreur, en respectant NFR-1 (p95 < 500 ms).
- **CAP-11**
  - **intent:** Un compteur persistant enregistre les parties créées, commencées et terminées, et sépare les parties réelles de celles de test. Il se consulte sur une page d'administration protégée (FR-45).
  - **success:** Le compteur survit à un redéploiement, et les parties de robots n'y comptent pas comme réelles.
- **CAP-12**
  - **intent:** Une partie en cours survit à un redémarrage ou à un redéploiement du serveur (AD-3, AD-4).
  - **success:** Si le serveur redémarre en pleine donne, les joueurs qui reviennent dans les 30 s retrouvent la même main, le même score et le même tour.
- **CAP-13**
  - **intent:** Toute l'application tourne en conteneurs Docker et se déploie en production par une procédure documentée et reproductible (NFR-8, NFR-9).
  - **success:** Sur un serveur neuf, le script documenté suffit à mettre en ligne une URL publique en HTTPS.

## Constraints

- **Délai :** le MVP est en production en une semaine au plus, réalisé par un développeur seul, avec BMAD dans Claude Code.
- **Technique :** Java côté serveur, React côté client. Le serveur fait foi. Les décisions AD-1 à AD-16 de l'architecture sont contraignantes.
- **Exigences non fonctionnelles :** NFR-1 à NFR-12 du PRD s'appliquent, notamment : p95 inférieur à 500 ms, 10 tables ou 40 joueurs, interface utilisable dès 360 px, français uniquement, moteur couvert par des tests automatisés.
- **Hébergement et infrastructure :** l'hébergement coûte au plus 10 €/mois et l'hébergeur doit pouvoir changer sans réécrire le code. Tout tourne dans Docker. Il n'y a ni CI/CD automatique ni infrastructure as code.
- **Données :** aucune donnée personnelle durable côté serveur. Le pseudo et la session n'existent sur le serveur que pendant la vie d'une table (NFR-11).
- **Retard :** il se traite par le plan de coupe ordonné du PRD (§5). Le socle n'est jamais coupé : moteur, chrono et jeu automatique, pause et retour du joueur, annulation d'une table vide, outils de test.

## Non-goals

- Comptes, connexion par un réseau social, historique et statistiques, y compris l'historique des séries.
- Score cible paramétrable.
- Application mobile native et bots de jeu capables de remplacer un humain (prévus en phase 2).
- Générale, sans-atout, tout-atout et annonces (tierce, cinquante, cent, carrés).
- Pipeline CI/CD et infrastructure as code complète.
- Autres langues que le français.

## Success signal

- **Mise en ligne :** une URL publique est en ligne moins d'une semaine après le début. Une partie complète jusqu'à 1000 points y est validée avec le mode test et les robots, réseau 4G simulé compris.
- **Dans la semaine qui suit :** quatre vrais joueurs, dont un en 4G et un sur mobile, y terminent une partie, puis la revanche, sans que la table se bloque.

## Assumptions

- Changer de siège annule le statut Prêt (FR-37).
- Les tables en mode test n'apparaissent pas dans le lobby (FR-42).
- Les robots annoncent la belote au hasard (FR-43).
- La page d'administration est protégée par un secret, et le compteur sépare les robots et le mode test des parties réelles (FR-45).
- Rythme :
  - après un redémarrage, le chrono repart à 15 s ;
  - un pli complet reste visible 1,5 s, et le décompte d'une donne 5 s ;
  - seul un dépassement du chrono compte pour l'inactivité (architecture, Q-3).

## Open Questions

- **Hébergeur et domaine :** quelle offre tient dans les 10 €/mois, nom de domaine compris, avec au moins 2 Go de RAM ? Question Q-1 de l'architecture, à régler avant la story de déploiement.
- **Table que personne ne joue :** l'annulation quand les quatre sièges sont absents (CAP-6) fait-elle partie du socle jamais coupé, en comptant seulement les coups automatiques d'affilée (AD-14) ? Ou suit-elle FR-21, coupe n°3 du PRD §5 ? Discussion reportée par l'auteur, à trancher avant l'inception de l'epic 3.
- **Après le lancement :** quels seuils chiffrés retenir, et quels contre-indicateurs, par exemple la part de coups joués automatiquement ? Question `[OPEN]` du PRD, à revoir après la mise en ligne.
