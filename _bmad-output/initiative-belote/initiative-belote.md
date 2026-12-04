---
type: initiative
title: "Une belote contrée en ligne qui va au bout, livrée en une semaine"
parent: none
covers: [CAP-1, CAP-2, CAP-3, CAP-4, CAP-5, CAP-6, CAP-7, CAP-8, CAP-9, CAP-10, CAP-11, CAP-12, CAP-13]
after: []
assignee: ""
risk: high
---

# Une belote contrée en ligne qui va au bout, livrée en une semaine

## Description

Des groupes d'amis jouent une contrée à quatre dans le navigateur, sans compte ni temps mort. Le projet éprouve en même temps la méthode BMAD de bout en bout : un développeur seul, tout en Docker, déploiement reproductible, en une semaine au plus. La spec porte les capacités, les contraintes et le hors-périmètre. Le PRD et l'architecture qui l'accompagnent portent le détail.

## Outcome

Pour des amis qui jouent à distance, une partie de contrée va jusqu'à 1000 points sans que la table se bloque, sur une URL publique livrée en une semaine. Le signal de succès est celui de la spec.

## Done when

1. Une URL publique en HTTPS est en ligne moins d'une semaine après le début, déployée par le script documenté.
2. Une partie complète jusqu'à 1000 points est validée avec le mode test et les robots, réseau 4G simulé compris.
3. Le socle jamais coupé du PRD (§5) est en production : moteur, chrono et jeu automatique, pause et retour du joueur, annulation d'une table vide, outils de test.
4. Chaque capacité restante est livrée, ou coupée dans l'ordre du plan de coupe avec son comportement de repli en place.
5. Dans la semaine qui suit la mise en ligne, quatre vrais joueurs, dont un en 4G et un sur mobile, terminent une partie et sa revanche.

## Boundaries

Un epic par capacité de la spec, dans l'ordre du plan de coupe du PRD : d'abord le socle jamais coupé (epics 1 à 5), puis les éléments coupables, en commençant par le dernier coupé (epics 6 et 7). Le hors-périmètre est celui de la spec.

Chemin de démonstration : l'epic 1 met une page en ligne, l'epic 3 y fait tourner une partie complète, et chaque epic suivant enrichit la même application déployée.

- Touch point: VPS (hébergeur à choisir, Q-1) — achat et configuration ; owner: epic-platform
- Touch point: nom de domaine et DNS — achat et pointage ; owner: epic-platform
- Touch point: certificat TLS (Caddy, automatique) — configuration ; owner: epic-platform

## References

- spec — _bmad-output/initiative-belote/spec-belote-contree/spec-belote-contree.md, section Capabilities
- constraint — même spec, section Constraints : une semaine, Java + React, au plus 10 €/mois, Docker, NFR-1 à NFR-12
- prd — _bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md, §5 plan de coupe
- architecture — _bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md, AD-1 à AD-16

## Notes

- Decision: les epics suivent l'ordre du plan de coupe. Le socle jamais coupé passe d'abord, puis les éléments coupables, en commençant par le dernier coupé (choix de l'utilisateur, 2026-11-21).
- Decision: le socle des absences (détection, pause, retour, annulation, reprise après redémarrage) est un epic à part, placé avant les robots, pour que tout le socle précède ce qui peut être coupé (2026-11-21).
- Decision: le moteur reste un epic séparé de la partie à quatre. Sa fin se vérifie par « tous les tests passent dans l'image déployée » (2026-11-21).
- Decision: le choix de l'hébergeur et du domaine (architecture Q-1) est la première story de l'epic 1, réalisée par l'auteur (2026-11-21).
- Open question: les seuils chiffrés après le lancement et les contre-indicateurs (PRD §6, `[OPEN]`). Aucun epic n'attend la réponse.
- Source conflict: CAP-6 success — « une partie où aucun joueur n'agit va quand même jusqu'à 1000 points, uniquement par jeu automatique » vs FR-19 + FR-6 (le passe automatique redistribue sans fin) et la décision de l'auteur : une partie est annulée quand les quatre sièges sont absents (2026-11-22). À corriger dans la spec par `bmad-spec` ; l'epic qui livre FR-21 porte la règle.
- Decision: les invitations (FR-35, part de CAP-3) passent de l'epic 3 à l'epic 6, avec le lobby et le remplacement. L'epic 3 forme les tables par le lien (inception de l'epic 3, 2026-12-04).
