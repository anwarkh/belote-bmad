# Revue qualité du PRD — Belote contrée en ligne (v2)

Calibrage : projet solo de loisir qui sert aussi à tester un process de livraison (un développeur, MVP en une semaine, lancement public modeste). Un PRD court est voulu et la brièveté n'est pas pénalisée. Cette revue porte sur la version révisée du 2026-11-21. Elle vérifie d'abord les constats de la revue précédente (`review-rubric.md`), puis cherche les problèmes nouveaux, en particulier ceux que la révision a introduits.

## Verdict global

La révision a fait le travail. Les trois contradictions graves sont levées : la pause sans fin, l'inactivité qui bloquait la table, et les critères de succès qui exigeaient des FR coupables. Les trous du moteur (clôture des enchères, surcoupe et sous-coupe, priorité du barème) sont comblés, et le PRD peut maintenant servir de base aux stories. Il reste une zone floue, toujours dans §2.4 : on ne sait pas si la pause de 20 s se répète à chaque tour d'un joueur déconnecté, et FR-27 (« aucun joueur humain connecté ») entre en conflit avec les tables de robots. Sur le plan stratégique, la rivalité, mise en avant dans la vision, est la deuxième chose coupée et rien ne la mesure. Ce choix se défend, mais le PRD ne le présente pas comme un choix.

## Décision — strong

Les décisions sont prises et assumées. FR-13 dit « Règle maison assumée : la valeur annoncée ne fixe que le seuil de réussite ». FR-11 tranche « Le serveur ne déclare jamais à la place du joueur ». §4 borne la contrainte native (« le MVP n'y consacre pas de temps »). Chaque étape du plan de coupe (§5) décrit maintenant ce qui reste après la coupe. Le seul `[OPEN]` (§6) a un responsable et une échéance. Aucun constat nouveau.

## Substance plutôt que façade — strong

Rien de décoratif. Les NFR ont toutes un seuil (p95 < 500 ms, 360 px, deux dernières versions majeures, 10 €/mois, 4 s). Le glossaire (§8) est court et sert à quelque chose. Aucun constat.

## Cohérence stratégique — adequate

La thèse « la partie ne s'arrête jamais toute seule » est maintenant tenue de bout en bout. FR-21, FR-24 et FR-27 font toutes avancer ou finir la partie, et le socle jamais coupé (§5) protège justement le chrono, le jeu automatique et la pause bornée. La seconde moitié de la thèse, la rivalité, est traitée plus légèrement.

### Constats
- **[medium]** La rivalité n'est ni protégée ni mesurée (§1 Vision et Principes, §5 point 2, §6, FR-45) — La vision consacre un paragraphe entier à « la rivalité entre les deux équipes », et c'est l'un des quatre principes produit. Pourtant le plan de coupe la supprime en deuxième (« Revanche et score de série (FR-38 à FR-41) »), juste après la page admin et avant la détection d'inactivité. Aucun critère de §6 ne la vérifie, et le compteur FR-45 (parties créées, commencées, terminées) ne permet pas de savoir si les joueurs enchaînent les revanches. Si l'on coupe le point 2, le MVP livré ne teste plus qu'une moitié de la thèse, et le PRD ne le dit pas. *Correction :* une phrase dans §5 qui assume ce choix (« couper la revanche, c'est renoncer à tester la rivalité dans le MVP »), et/ou un compteur « revanches lancées » dans FR-45 pour mesurer la rivalité quand elle est livrée.

## Définition du terminé — adequate

Gros progrès. FR-6 (clôture des enchères), FR-8 et FR-9 (couper, surcouper, sous-couper, monter à l'atout), FR-13 à FR-15 (priorité entre les lignes du barème, belote de la défense), FR-22 (seuil serveur de 4 s), FR-35 et FR-41 (délais de 30 s), FR-37 (bouton « Prêt ») et FR-46 (fin de vie d'une table) sont testables tels qu'écrits. Les points flous restants sont concentrés dans la machine d'état des absences.

### Constats
- **[medium]** On ne sait pas si la pause de 20 s se répète à chaque tour (FR-23, FR-24) — FR-23 : « Si ce n'est pas son tour, la partie continue, et la pause s'applique quand son tour arrive. » Le texte ne dit pas si la pause a lieu une seule fois par déconnexion ou à chaque tour du joueur tant qu'il est déconnecté. De plus, « Passé ce délai, […] le serveur joue à sa place au chrono (FR-19) » peut se lire comme 15 s d'attente supplémentaires. Dans la lecture la plus défavorable, un joueur déconnecté et non remplacé coûte 35 s à chacun de ses tours, soit plus de 4 min par donne, ce qui contredit « sans interruption ni temps mort » (§1). FR-24 (« Dès que la pause de 20 s est écoulée ») suggère une pause unique, sans le dire. *Correction :* « La pause a lieu une seule fois par déconnexion. Ensuite, le serveur joue immédiatement (ou au chrono de 15 s) à chaque tour du joueur jusqu'à son retour ou son remplacement. »
- **[medium]** FR-27 (« joueur humain ») entre en conflit avec les robots et le mode test (FR-27, FR-42, FR-43, FR-44, FR-45) — FR-27 annule la partie « dès qu'il ne reste plus aucun joueur humain connecté ». Une table de 4 robots (FR-44 : « environ 40 robots en parallèle, soit 10 tables ») n'a aucun humain. Si le serveur sait reconnaître les robots, ce que suppose l'`[ASSUMPTION]` de FR-45 (« le compteur sépare les parties jouées par des robots »), les tests de charge seraient annulés dès le départ. FR-27 et FR-44 font pourtant toutes les deux partie du socle jamais coupé. *Correction :* écrire « aucun client connecté » au lieu de « aucun joueur humain », ou exclure explicitement les robots de FR-27.
- **[low]** On ne sait pas exactement à partir de quand un joueur est « absent » (§2.4 intro, FR-21, FR-23, §8) — L'intro de §2.4 et le glossaire disent qu'un joueur inactif ou déconnecté est absent, que « le serveur joue à sa place au chrono » et qu'il « peut être remplacé ». Mais FR-21 ne marque un joueur inactif absent qu'après « 3 coups joués automatiquement d'affilée ». Et pendant la pause de FR-23, le serveur ne joue justement pas à la place du joueur déconnecté. *Correction :* dans le glossaire, « Absent : joueur inactif depuis 3 coups (FR-21) ou déconnecté depuis la fin de la pause (FR-23). C'est seulement à partir de là qu'il est remplaçable. »
- **[low]** Le cas de concurrence entre retour et remplacement n'est pas traité (FR-21, FR-25, FR-35) — FR-25 couvre le joueur déconnecté qui revient « avant d'avoir été remplacé ». Rien ne dit ce qui se passe quand un joueur inactif redevient actif (FR-21) alors qu'une invitation de remplacement est en cours, ni quand le retour et l'acceptation de l'invitation arrivent presque en même temps. *Correction :* « Le retour du joueur annule toute invitation de remplacement en cours. Le premier événement reçu par le serveur l'emporte. »
- **[low]** Il n'est pas clair qu'on puisse déclarer « rebelote » sans avoir déclaré « belote » (FR-11, FR-20) — L'exception de FR-20 s'applique quand le joueur « peut déclarer belote ou rebelote ». Si la belote n'a pas été déclarée sur la première carte, la rebelote ne rapporte rien (FR-11 : « que si les deux déclarations ont été faites »). L'exception, qui suspend le jeu automatique, ne sert alors à rien. *Correction :* préciser que l'exception ne vaut pour la seconde carte que si « belote » a été déclarée sur la première.

## Honnêteté du périmètre — strong

Le plan de coupe est désormais cohérent avec les critères de succès. Le socle d'absence exigé par §6 (« FR-18 à FR-20, FR-23, FR-25, FR-27, FR-29 ») correspond exactement au « Socle jamais coupé ». La clause « Les FR d'absence encore présentes après les coupes éventuelles (§5) fonctionnent aussi » couvre le reste. L'ordre des coupes respecte les dépendances : FR-21 (point 3) part avant FR-24 et FR-35 (point 4), qui partent avant FR-31 (point 5). Les cinq `[ASSUMPTION]` sont indexées. Il reste quelques petites incohérences.

### Constats
- **[low]** « On recrée une table » contredit FR-46 (§5 point 2, FR-46) — Après la coupe de la revanche, « Pour rejouer, on recrée une table ». Mais selon FR-46, la table ne disparaît que quand plus personne n'y est assis. L'état de la table en fin de partie n'est donc pas défini : est-elle détruite, ou revient-elle en attente avec les boutons « Prêt » (FR-37) ? *Correction :* « Sans revanche, la table repasse en attente en fin de partie, et les joueurs relancent avec "Prêt". » C'est sans doute plus simple que de recréer la table.
- **[low]** La validation à quatre humains est à la fois « nécessaire » et « pas bloquante » (§6, §7) — §6 : « souhaitable mais pas bloquante ». §7 : « Une partie entre 4 humains reste nécessaire pour valider complètement. » Les deux peuvent se concilier (nécessaire après le MVP), mais la formulation se contredit. *Correction :* dans §7, écrire « reste nécessaire, après le MVP, pour valider complètement ».
- **[low]** Le socle passe sous silence l'accès et la formation de table (§5 Socle, §6 Produit) — §6 exige « créer une table, en rejoindre une depuis le lobby ou par un lien ». FR-28 à FR-30, FR-32 à FR-34, FR-36, FR-37 et FR-46 ne figurent ni dans le plan de coupe ni dans le socle. On comprend qu'ils sont implicitement intouchables. *Correction :* ajouter « l'accès et la formation d'une table (FR-28 à FR-30, FR-32 à FR-34, FR-36, FR-37, FR-46) » au socle.

## Utilisabilité en aval — adequate

Le glossaire (§8) règle l'essentiel des dérives de vocabulaire : preneur ou équipe, série, inactif, déconnecté, absent. Les identifiants sont uniques (FR-1 à FR-46, NFR-1 à NFR-11) et les renvois aboutissent. L'index des hypothèses (§9) fait l'aller-retour complet. Il reste deux incohérences introduites par la révision.

### Constats
- **[low]** L'`[ASSUMPTION]` de FR-27 n'a plus d'objet (FR-27, FR-40, FR-46, §9) — FR-27 dit que la table disparaît quand la partie est annulée. Selon FR-40 et FR-46, la série disparaît avec la table. Dire qu'« une partie annulée ne compte pas dans la série » n'a donc plus de sens, puisqu'il n'y a plus de série où la compter. *Correction :* supprimer l'hypothèse (dans FR-27 et dans §9), ou la reformuler si une annulation peut survenir sans que la table disparaisse.
- **[low]** La durée de vie d'une table a deux définitions (§8 Table, FR-46, FR-27) — Le glossaire et FR-46 disent qu'une table « dure jusqu'à ce que plus personne n'y soit assis ». FR-27 la fait disparaître quand les quatre joueurs sont déconnectés, alors que des joueurs déconnectés gardent leur siège (FR-25, FR-28). *Correction :* dans FR-46 et au glossaire, « … ou quand plus aucun joueur assis n'est connecté (FR-27) ».

## Adéquation de la forme — strong

La forme convient toujours à un projet solo. La revue précédente proposait de présenter §2.4 sous forme de tableau « état / événement / effet ». Cette suggestion n'a pas été retenue, ce qui est acceptable. Mais les deux constats medium de « Définition du terminé » se trouvent justement dans cette prose. Un tableau de cinq lignes (actif, inactif, absent par inactivité, déconnecté en pause, déconnecté joué au chrono) les aurait fait apparaître. Ce n'est pas bloquant.

## Notes mécaniques

- **Ordre des identifiants :** inchangé. §2.1 commence toujours par FR-28, et FR-46 est placé entre FR-37 et FR-38. Les identifiants restent uniques et sans trou. C'est acceptable.
- **« Série » et « score de la série » :** le glossaire définit la série comme « Le score des parties gagnées ». « Score de la série » (FR-38, FR-40) revient donc à dire « score du score ». *Correction :* « Série : la suite des parties jouées à une même table. Score de la série : nombre de parties gagnées par chaque équipe. »
- **« Partie créée » (FR-45) :** une partie n'est pas « créée », c'est la table qui l'est (FR-33). Le compteur doit-il compter des tables créées ou des parties ? Le glossaire ne définit pas « partie ».
- **NFR-7 sans moyen de vérification :** FR-44 vérifie « sans erreur », mais pas la latence sous charge, alors que NFR-7 exige « sans dégrader NFR-1 ». *Correction :* faire mesurer le p95 par les robots dans FR-44.
- **FR-4 « à tout moment » :** FR-3 précise qu'on parle « à son tour ». Écrire « à son tour, à tout moment des enchères » éviterait qu'on comprenne qu'un joueur peut annoncer le capot hors de son tour.

## Constats précédents

| # | Constat (revue v1) | Sévérité | Statut | Commentaire |
|---|---|---|---|---|
| 1 | Barème : aucun intérêt à enchérir haut (FR-14) | medium | résolu | FR-13 : « Règle maison assumée ». |
| 2 | Réutilisation native sans limite (§4) | low | résolu | « ne doivent pas bloquer […] le MVP n'y consacre pas de temps ». |
| 3 | NFR-5, NFR-10 formulées par adjectifs | low | résolu | Deux dernières versions majeures, 10 € par mois au plus. |
| 4 | Pause sans fin contre le principe directeur (FR-24, FR-27) | high | résolu | FR-24 : la partie n'attend pas. FR-27 : annulation automatique. |
| 5 | Inactivité, pause et blocage se contredisent (FR-21, FR-23) | high | résolu | FR-21 : le serveur continue au chrono. La pause est réservée aux déconnectés. |
| 6 | Fin des enchères non définie | high | résolu | FR-3, FR-5 et FR-6 couvrent les cinq points. |
| 7 | Surcoupe et sous-coupe non précisées | high | résolu | FR-8 et FR-9. |
| 8 | FR-4 contredit FR-5 (capot après un contre) | medium | résolu | « tant qu'aucun contre n'a été posé ». |
| 9 | Cas limites du barème sans priorité | medium | résolu | FR-13, FR-15 et colonne défense du tableau. |
| 10 | Belote incompatible avec le jeu automatique | medium | résolu | FR-11 et l'exception de FR-20. Petit reste, voir le constat sur la rebelote. |
| 11 | Détection de déconnexion côté serveur non définie | medium | résolu | FR-22 (4 s) et FR-23 (pendant son tour). Nouveau flou : la pause se répète-t-elle ? |
| 12 | Sièges et équipes impossibles à choisir à quatre | medium | résolu | Bouton « Prêt » dans FR-37. |
| 13 | Cycle de vie de la table non défini | medium | résolu | FR-46. Seconde définition introduite par FR-27, voir « Utilisabilité en aval ». |
| 14 | NFR-1 et NFR-4 non mesurables | medium | résolu | p95 côté client, 360 px. |
| 15 | Revanche et invitation sans délai | low | résolu | 30 s dans FR-35 et FR-41. |
| 16 | Distribution incomplète (FR-2) | low | résolu | Premier donneur, sens de rotation et mélange précisés. |
| 17 | Fin de partie ambiguë (FR-16) | low | résolu | « atteint ou dépasse » et règle d'égalité. |
| 18 | Mécanisme d'abandon flou (FR-27) | low | résolu | Remplacé par une annulation automatique. |
| 19 | Critères de succès contre plan de coupe | high | résolu | §6 ne cite que des FR du socle. |
| 20 | État final après coupes flou | medium | résolu | Chaque coupe décrit ce qui reste. Petit écart sur le point 2, voir « Honnêteté du périmètre ». |
| 21 | Validation en solo contre « conditions réelles » | medium | résolu | « réseau 4G simulé », partie humaine non bloquante. Formulation de §7 à aligner. |
| 22 | Persistance du compteur non précisée | medium | résolu | FR-45 : « survit à un redémarrage et à un redéploiement ». |
| 23 | Outils de test absents du plan de coupe | low | résolu | Ajoutés au socle. |
| 24 | Pas de glossaire, vocabulaire qui dérive | low | partiel | Glossaire ajouté. Restent « absent » et « série ». |
| 25 | NFR-11 contredit FR-29 | low | résolu | Stockage local dans le navigateur, rien côté serveur. |
| M1 | Ordre des identifiants | note | non traité | Accepté, sans gravité. |
| M2 | Pas d'index des hypothèses | note | résolu | §9, aller-retour complet. |
| M3 | Redondance contre et surcontre dans le socle | note | résolu | Socle réécrit. |
| M4 | Pseudo d'un déconnecté réservé ? | note | résolu | FR-28 : réservé jusqu'au remplacement. |
| M5 | Sections attendues | note | résolu | Toutes présentes, plus glossaire et index. |

Bilan : 24 constats sur 25 résolus, 1 partiel (glossaire), 0 non résolu. Pour les notes mécaniques, 4 sont résolues et 1 n'est pas traitée (l'ordre des identifiants, accepté).
