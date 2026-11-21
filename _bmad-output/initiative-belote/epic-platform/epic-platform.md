---
type: epic
title: "Socle technique en production"
parent: initiative-belote
covers: [CAP-13]
after: []
assignee: ""
risk: medium
---

# Socle technique en production

## Description

Une page de l'application est en ligne sur une URL publique en HTTPS. Elle est déployée sur un VPS à 10 €/mois au plus par un script documenté et tourne entièrement en conteneurs Docker. La même composition tourne en local. Sous cette page se trouvent les fondations que les epics suivants réutilisent sans les redéfinir : le squelette hexagonal du serveur, `Actor<M>` et `Timing`, la connexion WebSocket avec sessions et présence, la connexion et le store uniques du client, et les stores SQLite. L'epic porte CAP-13 de la spec. Les autres lignes sont des fondations demandées par les epics 2 et 3 dans le découpage de l'initiative.

## Outcome

Pour l'auteur, chaque epic suivant enrichit une application déjà déployée au lieu de découvrir le déploiement en fin de semaine. Le signal est celui de CAP-13 : sur un serveur neuf, le script documenté suffit à mettre en ligne une URL publique en HTTPS.

## Requirements

- E1 (CAP-13) : toute l'application tourne en conteneurs Docker, et le même compose sert en local et en production (NFR-8, architecture Structural Seed).
- E2 (CAP-13) : le déploiement en production passe par `deploy/deploy.sh` et sa documentation. L'image est construite sur le VPS, en multi-stage (NFR-9).
- E3 (CAP-13) : l'hébergement coûte au plus 10 €/mois, domaine compris. Changer d'hébergeur ne demande aucune modification de code. La configuration passe uniquement par `ADMIN_SECRET`, `DB_PATH` et `PUBLIC_HOST`, et aucun secret ne figure dans l'image (NFR-10, Q-1, convention Configuration).
- E4 (CAP-13) : exploitation. `restart: unless-stopped`, healthcheck sur `/health`, journaux JSON sur la sortie standard sans pseudo ni jeton, rotation `10m × 3`, arrêt propre en 10 s (Structural Seed, convention Journaux).
- E5 (fondation, architecture Design Paradigm, AD-1, AD-5) : paquets `belote.domain`, `belote.app` et `belote.adapters.*`, dont le sens des dépendances est vérifié par un test. `Actor<M>` : une file, un fil virtuel, `tell`, un `ScheduledExecutorService` partagé qui ne fait que des `tell`, jetons de minuteur `(version, type)`. `Timing` et le port `Clock`.
- E6 (fondation, AD-6, AD-7, AD-8 sessions, AD-9, AD-13 `watchSeats`, AD-16) : le serveur expose `/ws`. `hello` émet ou reconnaît le `sessionToken`, et un `LobbyActor` possède les sessions, l'unicité des pseudos et l'expiration `SESSION_TTL_MS`. Battement toutes les 1 s, `ConnectionLost` après 4 s de silence, `ConnectionRestored` à la reconnexion. `ConcurrentWebSocketSessionDecorator`, contrôle d'`Origin`, refus au-delà de 4 Ko. Chaque message est d'abord une fixture dans `protocol/fixtures/`.
- E7 (fondation, AD-15, AD-9 côté client) : `client/src/connection.ts` est le seul propriétaire de la WebSocket (hello avec le jeton en `localStorage`, ping, détection en 4 s, reconnexion). Un store unique `useSyncExternalStore` contient `{ lobbyView, tableViews, connectionStatus }`.
- E8 (fondation, AD-3) : ports `SnapshotStore` et `CounterStore` et leur adaptateur SQLite (WAL, `synchronous=FULL`, `busy_timeout=5000`, une seule connexion d'écriture sérialisée). Un instantané et des incréments du compteur s'écrivent dans une même transaction. Au démarrage, un instantané illisible ou d'une `schemaVersion` inconnue est journalisé puis supprimé. Volume `/data`.

## Done when

1. Sur un VPS neuf, `deploy/deploy.sh`, suivi pas à pas depuis sa documentation, met en ligne `https://PUBLIC_HOST`. La page s'y connecte en WSS et affiche « connecté » (CAP-13).
2. `docker compose up` sur le poste de l'auteur sert la même application sur `https://localhost`, et tous les tests serveur et client passent dans le build de l'image.
3. En production, couper le réseau du navigateur fait afficher l'alerte en 4 s au plus. Au retour du réseau, le client se reconnecte avec le même jeton, et les journaux du serveur, en JSON sans pseudo ni jeton, montrent `ConnectionLost` puis `ConnectionRestored`.
4. Un redéploiement conserve `belote.db` sur le volume `/data`. Un `docker compose restart` termine proprement en moins de 10 s.
5. La facture mensuelle de l'hébergeur et du domaine est de 10 € au plus. L'image ne contient aucun secret ni aucun code propre à l'hébergeur.

## Boundaries

Cet epic est le socle de plateforme de l'initiative, dont il est l'epic d'ouverture. Il possède les trois points de contact de l'initiative : VPS, domaine et DNS, certificat TLS. Il n'écrit aucune règle de jeu (epic 2), ni pseudo, lobby ou table visibles (epic 3), ni absences (epics 4 et 6), ni robots (epic 5). Les fondations qu'il livre sont des mécanismes sans écran métier. La seule interface est un indicateur d'état de connexion. CI/CD et infrastructure as code sont hors périmètre (non-goals de la spec).

## References

- parent — _bmad-output/initiative-belote/initiative-belote.md, Boundaries (points de contact)
- spec — _bmad-output/initiative-belote/spec-belote-contree/spec-belote-contree.md, CAP-13, Constraints (Hébergement et infrastructure, Données)
- constraint — _bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md, NFR-8 à NFR-11
- architecture — _bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md, Design Paradigm, AD-1, AD-3, AD-5 à AD-9, AD-13, AD-15, AD-16, Consistency Conventions, Stack, Structural Seed, Q-1

## Notes

- Decision: le choix de l'hébergeur et du domaine (Q-1) est la première story, réalisée par l'auteur (initiative, 2026-11-21).
- Decision: l'entrée 2 est le tracer bullet. L'entrée 1, réalisée par l'auteur, tourne en parallèle, sans dépendance entre les deux. Le déploiement (entrée 3), la story la moins sûre, vient juste après (2026-11-21).
- Decision: l'entrée 2 possède le contrat de connexion (fixtures `hello`, `welcome`, `ping` et `rejected`), pour que le serveur (5) et le client (6) avancent en parallèle (2026-11-21).
- Open question: Q-1. Quelle offre reste dans les 10 €/mois, domaine compris, avec 2 Go de RAM ? Les entrées 1 et 3 en dépendent.
- Decision: l'entrée 5 applique AD-7 en entier côté protocole. Un `hello` avec pseudo émet le jeton, et un pseudo réservé est refusé (`PSEUDO_TAKEN`). L'epic 3 ajoute l'écran de saisie du pseudo, le lobby et l'annuaire. L'architecture ne change pas (2026-11-21).
- Decision: le Done when n°3 (coupure réseau en production) est vérifié à la main par l'auteur en clôture d'epic, sans story dédiée (2026-11-21).
- Decision: le refactor sweep (entrée 8) est retenu. Aucune suite de bout en bout n'est prévue en clôture : les robots de l'epic 5 la portent (2026-11-21).
- Decision: les stories sont construites une à une avec `bmad-build`, sans points de contrôle (2026-11-21).
