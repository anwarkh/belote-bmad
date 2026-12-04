---
title: "PRD : Belote contrée en ligne"
status: final
created: 2026-10-23
updated: 2026-12-04
---

# PRD : Belote contrée en ligne

## 1. Vision et objectifs

### Vision

Une belote contrée à quatre, jouée dans le navigateur, sur ordinateur comme sur téléphone. On ouvre une URL, on choisit un pseudo, et on joue. Chaque joueur est sur son propre appareil. La partie va jusqu'à 1000 points **sans interruption ni temps mort** : les coups arrivent tout de suite chez les autres, personne ne bloque la table, et une coupure réseau ne casse pas la partie.

Le jeu entretient **la rivalité entre les deux équipes**. À la fin d'une partie, la revanche est proposée tout de suite et le score de la série s'affiche (« 2 à 1 pour nous ce soir »).

### Pour qui et quel ton

Des groupes d'amis qui veulent faire une contrée à distance, chacun chez soi, le temps d'une soirée. C'est un projet personnel et gratuit, sans publicité ni compte. Le ton est détendu : le chrono fait avancer la partie sans stresser les joueurs.

### Principes produit

- **Aucune friction pour entrer.** Pas de compte ni de mot de passe : un pseudo suffit. Un lien partagé amène directement à la table.
- **La partie ne s'arrête jamais toute seule.** Un compte à rebours de 15 s fait avancer le jeu. Un joueur absent est joué automatiquement en attendant son retour ou son remplaçant.
- **Le serveur fait foi.** Les règles maison sont appliquées par le serveur, et un coup interdit est impossible.
- **La rivalité donne envie de rester.** Revanche en un geste, score de la série visible.

### Double objectif du projet

Le produit sert aussi de terrain d'essai pour un **process de livraison** : la méthode BMAD de bout en bout dans Claude Code, une application entièrement dockerisée, un déploiement reproductible en production, le tout **en une semaine au plus** pour un premier produit utilisable (MVP), par un développeur seul. Quand une fonctionnalité menace ce délai, elle est reportée (plan de coupe, §5).

## 2. Fonctionnalités

Les identifiants FR sont stables : ils servent de références et ne suivent pas l'ordre de lecture.

### 2.1 Accès

- **FR-28.** En arrivant sur l'URL, le joueur saisit un pseudo, sans compte ni mot de passe. Deux personnes connectées en même temps ne peuvent pas avoir le même pseudo. Le pseudo d'un joueur absent reste réservé tant qu'il n'a pas été remplacé.
- **FR-29.** Le navigateur garde le pseudo d'une visite à l'autre. Il garde aussi l'identité de session, pour qu'un joueur reconnecté (FR-22) ou qui recharge la page retrouve sa place à la table.
- **FR-30.** Aucune donnée personnelle n'est stockée au-delà du pseudo et de la session en cours. Il n'y a pas d'historique.

### 2.2 Lobby, tables et revanche

**Lobby**

- **FR-31.** Le lobby montre les personnes connectées et indique pour chacune si elle est libre ou en partie.
- **FR-32.** Le lobby montre les tables qui attendent des joueurs, avec les places libres. Un joueur peut rejoindre une de ces tables. Toutes les tables sont visibles dans le lobby. Le lien partagé est un raccourci, pas un moyen de cacher la table.

**Former une table**

- **FR-33.** Un joueur crée une table et s'y assoit. Il obtient un lien à partager, par exemple sur WhatsApp.
- **FR-34.** Celui qui ouvre le lien choisit un pseudo s'il n'en a pas encore, puis arrive directement à la table. Si la table est complète ou n'existe plus, un message le lui dit et il est renvoyé au lobby.
- **FR-35.** Tout joueur assis à une table peut inviter une personne libre du lobby. L'invité reçoit l'invitation et peut l'accepter ou la refuser. Sans réponse au bout de 30 s, l'invitation expire. Le même mécanisme sert à remplacer un joueur (FR-24).
- **FR-36.** Chaque joueur choisit son siège en cliquant dessus. Les sièges qui se font face forment une équipe. Tant que la partie n'a pas commencé, un joueur peut changer de siège ou quitter la table.
- **FR-37.** Chaque joueur assis dispose d'un bouton « Prêt ». La partie démarre quand les 4 sièges sont occupés et que les 4 joueurs sont prêts. `[ASSUMPTION]` Un joueur qui change de siège n'est plus prêt.

**Fin de partie et revanche**

- **FR-38.** À la fin de la partie, les quatre joueurs voient l'équipe gagnante, le score final et le score de la série.
- **FR-39.** Un bouton « Revanche » est proposé à chaque joueur. Une nouvelle partie démarre quand les 4 joueurs ont accepté. Les sièges et les équipes ne changent pas.
- **FR-40.** Le score de la série dure aussi longtemps que la table. Il suit l'équipe, et un remplacement ne le remet pas à zéro. Rien n'est conservé quand la table disparaît.
- **FR-41.** Si un joueur quitte la table au lieu d'accepter la revanche, la table repasse en attente : son siège est libre et la série est conservée. Un joueur qui ne répond pas à la revanche dans un délai de 30 s est traité de la même façon.
- **FR-46.** Une table disparaît quand il n'y a plus personne assis, quand plus aucun joueur assis n'est connecté (FR-27), ou quand ses quatre sièges sont absents (FR-47). Le score de la série disparaît avec elle (FR-40).

### 2.3 Moteur de jeu

Les termes de jeu (preneur, défense, contrat, pisser…) sont définis au §8.

Le serveur arbitre une belote contrée à 4 joueurs, répartis en 2 équipes de partenaires assis face à face. Il applique les règles maison ci-dessous et refuse tout coup interdit. Le client n'est jamais la source de vérité.

**Donne**

- **FR-1.** Le jeu compte 32 cartes. Chaque joueur reçoit 8 cartes par donne. L'ordre et la valeur des cartes, à l'atout comme hors atout, suivent la belote standard.
- **FR-2.** Le premier donneur est tiré au hasard. Le donneur change à chaque donne et passe au joueur suivant, dans le sens inverse des aiguilles d'une montre, comme la parole et le jeu. Le donneur change aussi après une redistribution (FR-6). Les cartes sont mélangées au hasard à chaque donne.

**Enchères**

- **FR-3.** Une enchère est composée d'une valeur et d'une couleur d'atout. Les valeurs vont de 90 à 180 par paliers de 10. Le capot est l'enchère la plus haute, au-dessus de 180. Le joueur placé après le donneur (à sa droite, FR-2) parle en premier, puis la parole tourne. À son tour, un joueur enchérit plus haut que la dernière enchère, passe, ou contre (FR-5). Un joueur qui a passé peut reparler à son tour suivant si une enchère a été faite depuis.
- **FR-4.** Le capot peut être annoncé à tout moment pendant les enchères, tant qu'aucun contre n'a été posé. C'est le plafond des enchères : une fois le capot annoncé, les autres joueurs ne peuvent plus que passer, et aucun capot dans une autre couleur n'est possible.
- **FR-5.** À son tour, l'un ou l'autre adversaire peut contrer la dernière enchère, tant qu'aucune enchère plus haute n'a été faite. Le capot ne peut pas être contré. Après un contre, seuls les deux joueurs de l'équipe contrée parlent encore, sans ordre fixe : chacun peut surcontrer ou passer tout de suite, sans attendre l'autre. Un surcontre ferme les enchères immédiatement, et un joueur qui a passé n'a plus rien à faire. Aucune autre enchère n'est possible, capot compris.
- **FR-6.** Clôture des enchères :
  - après une enchère non contrée, les enchères se ferment quand les trois joueurs suivants ont passé d'affilée ;
  - après un contre, elles se ferment quand les deux joueurs de l'équipe contrée ont passé, et le contrat est joué contré ;
  - un surcontre ferme les enchères immédiatement ;
  - si les quatre joueurs passent sans qu'aucune enchère soit faite, les cartes sont redistribuées et le donneur change (FR-2).

**Jeu de la carte**

- **FR-7.** Le joueur placé après le donneur entame le premier pli. Ensuite, c'est le gagnant de chaque pli qui entame le suivant.
- **FR-8.** Il faut fournir la couleur demandée. Le joueur qui ne peut pas fournir suit ces règles, dans l'ordre :
  - si son partenaire est maître du pli, il joue la carte de son choix, atout compris ;
  - sinon, il doit couper. Si un adversaire a déjà coupé, il doit surcouper s'il le peut. S'il ne le peut pas, il doit quand même sous-couper (« pisser ») ;
  - s'il n'a aucun atout, il se défausse.
- **FR-9.** Quand l'atout est demandé, il faut monter sur le plus fort atout déjà posé quand on le peut, même si le partenaire est maître du pli. Si on ne peut pas monter, on joue un atout plus faible. Si on n'a plus d'atout, on se défausse.
- **FR-10.** Seules les cartes légales peuvent être jouées. L'interface les distingue des autres, et le serveur rejette toute carte illégale.
- **FR-11.** Belote-rebelote : le joueur qui détient le roi et la dame d'atout déclare « belote » en posant la première des deux cartes, puis « rebelote » en posant la seconde, chaque fois avec un bouton. Les 20 points ne comptent que si les deux déclarations ont été faites. Le serveur ne déclare jamais à la place du joueur : une carte posée par le jeu automatique (FR-19) n'est pas déclarée. La rebelote est toujours proposée sur la seconde carte, même si la belote n'a pas été déclarée sur la première ou si celle-ci a été posée par le jeu automatique. Elle ne rapporte alors rien.

**Décompte d'une donne**

- **FR-12.** On compte les points de plis de chaque équipe, dix de der compris (162 au total). Le total de chaque équipe est arrondi séparément à la dizaine la plus proche : 85 devient 90, 84 devient 80.
- **FR-13.** Dans le décompte, « le preneur » désigne son équipe, pour le seuil comme pour le capot. Un contrat chiffré est réussi si les points arrondis du preneur, belote comprise, atteignent la valeur annoncée. Il l'est aussi, quels qu'en soient la valeur et le niveau, même à 170 ou 180, contré ou surcontré, si le preneur fait les 8 plis. Un capot annoncé est réussi si le preneur fait tous les plis. Règle maison assumée : la valeur annoncée ne fixe que le seuil de réussite, elle ne s'ajoute pas aux points marqués.
- **FR-14.** Le serveur applique le barème suivant :

| Situation | Preneur | Défense |
|---|---|---|
| Contrat simple réussi | ses points arrondis (+20 belote) | ses points arrondis (+20 belote) |
| Contrat simple chuté | 0 | 160 (+20 si la défense a déclaré la belote) |
| Contré réussi | 320 (340 avec belote) | 0 |
| Contré chuté | 0 | 320 (+20 si la défense a déclaré la belote) |
| Surcontré réussi | 640 (660 avec belote) | 0 |
| Surcontré chuté | 0 | 640 (+20 si la défense a déclaré la belote) |
| Capot annoncé réussi | 500 (520 avec belote) | 0 |
| Capot annoncé chuté | 0 | 500 (+20 si la défense a déclaré la belote) |
| Capot non annoncé (le preneur fait tous les plis) | 250 (270 avec belote) | 0 |

Priorité entre les lignes : un contrat simple où le preneur fait tous les plis est payé comme un capot non annoncé (250, 270 avec belote), quelle que soit sa valeur. Un contrat contré ou surcontré réussi est payé selon sa ligne (320 ou 640), même si le preneur fait tous les plis.

- **FR-15.** Belote dans le décompte :
  - quand le contrat chute, la belote du preneur est perdue. Celle de la défense lui reste acquise si elle l'a déclarée ;
  - quand la défense marque 0 (contré, surcontré ou capot réussis, capot non annoncé), sa belote est perdue elle aussi.

**Fin de partie**

- **FR-16.** La première équipe qui atteint ou dépasse 1000 points gagne la partie. Cette valeur est fixe dans le MVP. Si les deux équipes atteignent ou dépassent 1000 dans la même donne, l'équipe qui a le score le plus haut gagne. En cas d'égalité exacte, on joue une donne de plus, et ainsi de suite tant que l'égalité reste exacte.
- **FR-17.** Après chaque donne, les quatre joueurs voient le détail du décompte et le score cumulé.

### 2.4 Rythme et absences

La partie ne doit jamais rester bloquée. Un joueur **inactif** est connecté mais a laissé jouer le chrono 3 fois d'affilée (FR-21). Un joueur **déconnecté** a perdu la connexion ou a quitté la table en cours de partie (FR-22). Dans les deux cas, il est **absent** : le serveur joue à sa place, la partie continue, et l'absent peut être remplacé. La partie n'est jamais mise en pause indéfiniment.

**Chrono**

- **FR-18.** Quand c'est au tour d'un joueur, pendant les enchères comme pendant le jeu, un compte à rebours de 15 s démarre. Les quatre joueurs le voient.
- **FR-19.** À la fin du compte à rebours, le serveur joue à la place du joueur. Pendant les enchères, il passe : une donne où les quatre joueurs passent ainsi est redistribuée normalement (FR-6). Pendant le jeu, il pose une carte légale tirée au hasard. Les quatre joueurs voient que le coup a été joué automatiquement.
- **FR-20.** Quand le joueur n'a qu'une seule carte légale, le serveur la joue tout de suite, sans attendre la fin du chrono. Exception : si cette carte est le roi ou la dame d'atout et que le joueur peut déclarer belote ou rebelote (FR-11, où la rebelote est toujours proposée), le jeu n'est pas automatique. Le joueur pose la carte lui-même, avec le chrono normal, et choisit de déclarer ou non.

**Joueur inactif**

- **FR-21.** Après 3 coups joués automatiquement d'affilée, le joueur est marqué absent aux yeux des autres, et les joueurs restants peuvent inviter un remplaçant (FR-24). Le serveur continue de jouer pour lui au chrono (FR-19). Dès qu'il joue lui-même un coup, il redevient actif.

**Joueur déconnecté**

- **FR-22.** Le serveur considère un joueur comme déconnecté quand il n'a reçu aucune nouvelle de lui depuis 4 s. Quand un joueur perd la connexion, son client tente de se reconnecter automatiquement. Les trois autres joueurs sont prévenus de la coupure. Un joueur qui quitte la table pendant une partie est traité comme un joueur déconnecté.
- **FR-23.** Si c'est au tour du joueur déconnecté, la partie se met en pause pendant 20 s au plus, le temps de la reconnexion. Un compte à rebours est visible par tous. Pendant cette pause, le chrono du joueur est suspendu. Si ce n'est pas son tour, la partie continue, et la pause s'applique quand son tour arrive. Il n'y a qu'une seule pause par déconnexion. Ensuite, tant qu'il est déconnecté, le serveur joue à sa place dès que son tour arrive, sans attendre la fin du chrono.
- **FR-24.** Dès que la pause de 20 s est écoulée, les joueurs restants peuvent inviter un remplaçant : une personne connectée au lobby et libre (FR-35). La partie n'attend pas le remplaçant : elle continue avec le jeu automatique jusqu'à son arrivée.
- **FR-25.** Le joueur déconnecté reprend sa place s'il revient avant d'avoir été remplacé. Il reprend la main au coup suivant, dans la situation où se trouve alors la partie.
- **FR-26.** Le remplaçant arrive dans la situation exacte du joueur parti : même main, même siège, même équipe, même partie en cours. Le score de la partie et celui de la série sont conservés.
- **FR-27.** Dès qu'il ne reste plus aucun joueur connecté à la table, humain ou robot (FR-43), la partie est annulée immédiatement et la table disparaît (FR-46).
- **FR-47.** Quand les quatre sièges sont absents, la partie est annulée et la table disparaît (FR-46), au lieu de redistribuer sans fin. Un siège compte comme absent après 3 coups joués automatiquement d'affilée, au chrono (FR-19) ou pendant une déconnexion (FR-23). Un coup forcé (FR-20) ne compte pas, et un coup joué par le joueur remet son compte à zéro. Cette règle ne dépend pas de FR-21. `[ASSUMPTION]` seuil de 3 et coups comptés.

### 2.5 Outils de test et de mesure

Ces outils permettent à l'auteur de développer et de valider le jeu seul. Les joueurs ne les voient pas.

- **FR-42.** Mode test : une seule personne peut occuper les 4 sièges d'une table. Elle le fait soit avec plusieurs onglets, soit en changeant de siège depuis un seul écran. Les règles, le chrono et le décompte s'appliquent comme dans une vraie partie. Le mode test est disponible en production, mais caché : il ne figure nulle part dans l'interface des joueurs. `[ASSUMPTION]` Les tables en mode test n'apparaissent pas dans le lobby.
- **FR-43.** Robots scriptés : un client automatique se connecte comme un joueur humain, avec la même interface et les mêmes règles. Il s'assoit à une table et joue des coups légaux au hasard jusqu'à la fin de la partie. `[ASSUMPTION]` Il déclare la belote au hasard, pour tester les deux cas.
- **FR-44.** Les robots servent aux tests de bout en bout et à un petit test de charge : environ 40 robots en parallèle, soit 10 tables, jouent des parties complètes sans erreur.
- **FR-45.** Un compteur enregistre le nombre de parties créées, commencées et terminées. Il se consulte sur une page d'administration. Il est persistant : il survit à un redémarrage et à un redéploiement. `[ASSUMPTION]` Cette page est protégée par un secret de configuration, et le compteur sépare les parties jouées par des robots ou en mode test des parties réelles.

## 3. Exigences non fonctionnelles

- **NFR-1. Latence.** Un coup s'affiche chez les autres joueurs en moins de 500 ms au p95, mesuré côté client, en wifi comme en 4G.
- **NFR-2. Problème de connexion.** Si un joueur ne reçoit aucune nouvelle du serveur pendant plus de 4 s, l'application lui signale un problème de connexion.
- **NFR-3. Cohérence de l'état.** Après une reconnexion ou un remplacement, les quatre joueurs voient la même partie : mêmes plis, même score, même tour. C'est le serveur qui fait foi.
- **NFR-4. Mobile.** L'interface est jouable sur téléphone, en portrait comme en paysage, et sur ordinateur. Elle s'utilise sans zoom ni défilement horizontal à partir de 360 px de large.
- **NFR-5. Navigateurs.** Le jeu fonctionne sur les deux dernières versions majeures de Chrome et Safari pour mobile, et de Chrome, Firefox et Edge pour ordinateur.
- **NFR-6. Langue.** L'interface est en français uniquement dans le MVP.
- **NFR-7. Capacité.** Le serveur tient au moins 10 tables jouées en même temps (40 joueurs) sans dégrader NFR-1.
- **NFR-8. Conteneurs.** Tous les composants tournent dans des conteneurs Docker.
- **NFR-9. Déploiement reproductible.** Le déploiement en production se fait à partir d'un script ou d'un `docker compose` documenté. Le lancement peut être manuel.
- **NFR-10. Hébergement.** L'hébergement coûte au plus 10 € par mois. On peut changer d'hébergeur sans réécrire le code.
- **NFR-11. Données.** Aucune donnée personnelle n'est conservée durablement côté serveur. Le pseudo et l'identité de session restent dans le navigateur (FR-29, FR-30) ; côté serveur, ils n'existent que pendant la vie d'une table, dans sa sauvegarde, et sont effacés quand elle disparaît (FR-46). Ils n'apparaissent jamais dans les journaux.
- **NFR-12. Tests du moteur.** Les règles de jeu et le barème (FR-1 à FR-17) sont couverts par des tests automatisés, qui reprennent au moins chaque ligne du barème et chaque cas de coupe.

## 4. Contraintes

- **Équipe et délai.** L'auteur développe seul, avec BMAD dans Claude Code. Le MVP doit fonctionner en une semaine au plus.
- **Stack.** Java côté serveur et React côté client : c'est ce que l'auteur maîtrise déjà. Les choix techniques ne doivent pas bloquer la réutilisation du code pour l'application mobile native de la phase 2, mais le MVP n'y consacre pas de temps.
- **Choix d'hébergeur.** Laissé à l'étape d'architecture.

## 5. Périmètre

### Plan de coupe en cas de retard

Le plan est décidé à l'avance. En cas de retard, on coupe dans cet ordre :

1. **Page d'administration (FR-45).** Le compteur est conservé, mais on le lit dans les logs du serveur.
2. **Revanche et score de série (FR-38 à FR-41).** Choix assumé : en cas de retard, pouvoir finir une partie compte plus que la revanche. La fin de partie affiche seulement le score final, puis les joueurs sont renvoyés au lobby. Pour rejouer, ils créent une nouvelle table.
3. **Détection d'inactivité (FR-21).** Un joueur inactif est simplement joué au chrono, sans être signalé ni remplaçable.
4. **Invitation et remplacement (FR-24, FR-26, FR-35).** Un joueur absent est joué automatiquement jusqu'à la fin de la partie ou jusqu'à son retour.
5. **Présence en ligne (FR-31).** Le lobby se réduit à la liste des tables. Le lien partagé est conservé.
6. **Reconnexion automatique (tentatives du client dans FR-22).** On garde la notification de coupure. Le joueur revient en rechargeant la page (FR-25, FR-29).

**Socle jamais coupé :**

- le moteur de jeu (FR-1 à FR-17) ;
- le chrono et le jeu automatique (FR-18 à FR-20), sur lesquels repose le principe « La partie ne s'arrête jamais toute seule » ;
- la pause de reconnexion et le retour du joueur (FR-23, FR-25, FR-29) ;
- l'annulation quand plus aucun joueur n'est connecté à la table, humain ou robot (FR-27), ou quand ses quatre sièges sont absents (FR-47) ;
- les outils de test (FR-42 à FR-44), sur lesquels repose toute la validation.

### Hors périmètre du MVP

- Comptes, login social (Google de préférence), historique et statistiques, y compris l'historique des séries.
- Score cible paramétrable.
- Application mobile native.
- Pipeline CI/CD automatique et infrastructure as code complète.
- Générale, sans-atout, tout-atout, annonces (tierce, cinquante, cent, carrés).
- Bots de jeu (IA de phase 2) capables de remplacer un joueur humain à une table.
- Autres langues que le français.

## 6. Critères de succès

### Process (obligatoires pour le MVP)

- Chaque étape BMAD (brief, PRD, architecture, stories, développement) a produit son livrable dans Claude Code.
- Tous les composants tournent dans des conteneurs Docker (NFR-8).
- Le déploiement est reproductible et documenté (NFR-9).
- Le MVP fonctionne en production en une semaine au plus.

### Produit

- Une URL publique ouvre le lobby. On peut créer une table, en rejoindre une depuis le lobby ou par un lien.
- Quatre joueurs jouent une partie complète jusqu'à 1000 points, sur plusieurs donnes, et voient le score final.
- Les exigences de latence (NFR-1, NFR-2) et le socle d'absence (FR-18 à FR-20, FR-23, FR-25, FR-27, FR-29) fonctionnent, vérifiés avec un réseau 4G simulé. Les FR d'absence encore présentes après les coupes éventuelles (§5) fonctionnent aussi.
- **Validation du MVP.** L'auteur valide seul, avec le mode test et les robots. Une partie entre 4 vrais joueurs, dont un en 4G et un sur mobile, ne bloque pas la mise en ligne, mais elle doit avoir lieu dans la semaine qui suit.
- **Après le lancement.** Le compteur (FR-45) montre si des gens viennent et s'ils vont au bout de leurs parties.

`[OPEN]` Les seuils chiffrés après le lancement et les contre-indicateurs (par exemple le taux de coups joués automatiquement, pour savoir si le chrono stresse les joueurs) sont reportés. Responsable : l'auteur. À revoir après la mise en ligne.

## 7. Risques

- **Démarrage à froid (risque principal).** Il faut quatre joueurs en même temps, et un inconnu qui tombe sur un lobby vide s'en va. Pour limiter ce risque : le lien de table partagé, des soirées test à heure fixe, des annonces honnêtes dans les communautés de belote et de coinche. La vraie réponse viendra en phase 2, avec les bots de jeu.
- **Délai.** Le périmètre est ambitieux pour une seule personne, et le parcours BMAD prend lui-même une partie de la semaine. Le plan de coupe (§5) est là pour absorber ce risque. Le socle jamais coupé est large (chrono, jeu automatique, retour du joueur, outils de test) : s'il ne tient pas dans la semaine, c'est le délai qui glisse, pas le socle.
- **Tables ouvertes.** Toutes les tables sont visibles dans le lobby. Un inconnu peut donc prendre la place d'un ami invité par lien. Ce risque est accepté pour le MVP : le bouton « Prêt » (FR-37) laisse le temps de réagir avant le début de la partie.
- **Synchronisation temps réel.** La reconnexion, le remplacement et le jeu automatique sont les moments où l'état de la partie risque le plus de diverger entre les joueurs (NFR-3).
- **Validation en solo.** Le mode test et les robots ne disent rien de la latence en 4G ni de l'ergonomie sur mobile. C'est pourquoi une partie entre 4 humains doit avoir lieu dans la semaine qui suit la mise en ligne (§6).

## 8. Glossaire

- **Preneur.** Le joueur qui a fait la dernière enchère. Par extension, son équipe.
- **Défense.** L'équipe adverse du preneur.
- **Contrat.** La dernière enchère, éventuellement contrée ou surcontrée, que le preneur doit réussir.
- **Table.** Quatre sièges et les joueurs qui y sont assis. Elle dure jusqu'à ce que plus personne n'y soit assis ou connecté (FR-46).
- **Série.** Le score des parties gagnées par chaque équipe à une même table (« 2 à 1 pour nous ce soir »).
- **Pisser.** Sous-couper : poser un atout plus faible que celui d'un adversaire qui a déjà coupé, quand on ne peut pas surcouper (FR-8). Ce n'est pas se défausser.
- **Inactif.** Joueur connecté dont le chrono a joué 3 coups d'affilée (FR-21).
- **Déconnecté.** Joueur qui a perdu la connexion ou quitté la table en cours de partie (FR-22).
- **Absent.** Joueur inactif ou déconnecté. Le serveur joue à sa place.
- **Robot.** Client de test scripté (FR-43), distinct des bots de jeu de la phase 2.

## 9. Index des hypothèses et questions ouvertes

- `[ASSUMPTION]` FR-37 : un joueur qui change de siège n'est plus prêt.
- `[ASSUMPTION]` FR-42 : les tables en mode test n'apparaissent pas dans le lobby.
- `[ASSUMPTION]` FR-43 : les robots déclarent la belote au hasard.
- `[ASSUMPTION]` FR-45 : page d'administration protégée par un secret, et compteur qui sépare robots et mode test des parties réelles.
- `[ASSUMPTION]` FR-47 : un siège est absent après 3 coups automatiques d'affilée (chrono ou déconnexion, coups forcés exclus). À confirmer à l'inception de l'epic 3.
- `[OPEN]` §6 : seuils chiffrés après le lancement et contre-indicateurs. Responsable : l'auteur. À revoir après la mise en ligne.
