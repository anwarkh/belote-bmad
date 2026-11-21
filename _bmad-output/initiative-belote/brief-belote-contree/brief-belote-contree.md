---
title: "Product Brief: Belote contrée en ligne"
status: final
created: 2026-10-22
updated: 2026-10-23
---

# Product Brief: Belote contrée en ligne

## Résumé

Une belote contrée multijoueur, jouable dans un navigateur sur ordinateur comme sur téléphone. On ouvre une URL, on choisit un pseudo, on crée ou on rejoint une table, et quatre joueurs font une partie complète jusqu'à 1000 points. Le serveur arbitre les règles maison.

Le vrai sujet du projet est le **process** : vérifier qu'un développeur seul, avec la méthode BMAD dans Claude Code, peut amener une application temps réel de l'idée à la production **en une semaine au plus**.

Le MVP est volontairement réduit : pas de comptes, pas d'annonces, pas d'appli native, pas de CI/CD. Un plan de coupe est décidé à l'avance pour tenir le délai. Pour attirer les premiers joueurs, on compte sur le lien de partie privée : un joueur motivé fait venir sa table.

## Pourquoi ce projet : un double objectif

Ce projet sert d'abord à **éprouver un process de livraison** : la méthode BMAD de bout en bout, une application entièrement dockerisée et un déploiement reproductible jusqu'en production, le tout en une semaine au maximum.

La belote contrée est le terrain d'essai. Elle a été choisie parce que l'auteur en maîtrise parfaitement les règles (aucun risque sur le domaine), parce qu'il aime ce jeu, et parce que le multijoueur temps réel pose des défis techniques intéressants sans être démesurés. Toute la difficulté se concentre donc sur la livraison et le temps réel.

Conséquence : **la vitesse et le fait d'aller jusqu'au bout priment sur la richesse fonctionnelle.** Toute fonctionnalité qui menace le délai est reportée après le MVP.

## Pour qui

- **Aujourd'hui** : l'auteur, à la fois développeur et premier testeur.
- **Au lancement** : les amateurs de belote contrée, surtout des groupes qui se connaissent et veulent jouer ensemble à distance. Le lien de partie privée sert exactement ce cas : une personne crée la table et envoie le lien à ses trois partenaires.
- **Plus tard** : des inconnus qui viennent jouer depuis le lobby public. Ce cas suppose une masse critique de joueurs ou des bots (voir Risques).

## Critères de succès

**Côté process** (obligatoire pour le MVP) :
- Chaque étape BMAD (brief → PRD → architecture → stories → développement), réalisée dans Claude Code, a produit son livrable.
- Tous les composants tournent dans des conteneurs Docker.
- Le déploiement est reproductible à partir d'un script ou d'un `docker compose` documenté (lancement manuel accepté).

**Côté produit** :
- Une URL publique ouvre une page simple avec un lobby.
- Un joueur peut créer une partie, en rejoindre une depuis le lobby, ou la rejoindre grâce à un lien partagé.
- Quatre joueurs jouent une partie complète de belote contrée, sur plusieurs donnes, jusqu'au score cible, et voient le score final.
- Le jeu est fluide en wifi comme en 4G. En temps normal, une action apparaît chez les autres joueurs en moins de 500 ms. Au-delà de 4 s, l'application signale un problème de connexion.
- Si un joueur perd la connexion, l'application tente de le reconnecter automatiquement et prévient les autres joueurs de la coupure.
- Si le joueur ne revient pas, les joueurs restants peuvent inviter à sa place une personne connectée au lobby et libre. La partie continue alors sans repartir de zéro.
- Le front est responsive et jouable sur téléphone.

**Validation** : au départ, l'auteur valide seul grâce au mode test (il joue les 4 sièges) et aux robots de test. La validation par de vrais joueurs vient avec le lancement public : le compteur de parties montre alors si des gens sont venus et s'ils sont allés au bout.
## Périmètre du MVP

Le MVP comprend trois briques de poids comparable : l'accès, le lobby, et le moteur de jeu. S'y ajoutent les outils dont l'auteur a besoin pour tester seul.

**Accès** : en ouvrant l'URL, le joueur saisit un pseudo. Il n'y a ni compte, ni mot de passe, ni historique.

**Lobby** :
- Voir les personnes connectées, et savoir si chacune est libre ou en partie.
- Créer une partie ou rejoindre une partie existante.
- Partager un lien qui permet de rejoindre directement une partie.
- Inviter une personne libre, pour compléter une table ou remplacer un joueur parti.

**Moteur de jeu** : une belote contrée à 4 joueurs, en 2 équipes. Le serveur fait respecter les règles et refuse les coups interdits.
- Enchères de 90 à 180 par paliers de 10 ; le capot peut être annoncé à tout moment pendant les enchères. Si les quatre joueurs passent, on redistribue.
- Contre et surcontre. Si le contrat chute, l'équipe adverse marque 160, 320 si le contrat était contré, 640 s'il était surcontré.
- Belote-rebelote.
- Obligation de monter à l'atout, de couper et de pisser. On n'est pas obligé de couper quand son partenaire est maître du pli.
- La partie se joue jusqu'à 1000 points (valeur fixe dans le MVP).
- Le détail des règles et les points de décompte restant à préciser sont dans `addendum.md`.

**Fiabilité** : reconnexion automatique, notification des coupures aux autres joueurs, remplacement d'un joueur absent sans perdre la partie.

**Outils de test et de mesure** (invisibles pour les joueurs) :
- Un mode test : une seule personne joue les 4 sièges, avec plusieurs onglets ou en choisissant son siège.
- Des clients robots scriptés qui jouent des coups légaux au hasard. Ils servent aux tests de bout en bout et à un petit test de charge, et préparent les futurs bots.
- Un compteur des parties créées, commencées et terminées.

## Hors périmètre / après le MVP

- Comptes, login social (Google de préférence), historique et statistiques.
- Score cible paramétrable.
- Application mobile native.
- Pipeline CI/CD automatique et infrastructure as code complète.
- Générale, sans-atout, tout-atout, annonces (tierce, cinquante, cent, carrés).
- Bots capables de remplacer un joueur humain à une table.

## Contraintes de process et techniques

- **Équipe** : un seul développeur, l'auteur, qui travaille avec BMAD dans Claude Code. Les agents IA de BMAD prennent en charge l'implémentation des stories.
- **Délai** : une semaine au maximum pour un MVP qui fonctionne. Un week-end serait un bonus, mais n'est pas réaliste vu le périmètre.
- **Stack** : ce qui est déjà maîtrisé, Java côté serveur et React côté client. Le délai ne permet pas d'apprendre une nouvelle stack.
- **Web et mobile** : le front web doit être responsive, et les choix techniques doivent permettre de réutiliser le plus possible pour l'application mobile de la phase 2.
- **Hébergement** : quelques euros par mois au plus, simple à mettre en place et portable. Comme tout tourne en conteneurs Docker, on doit pouvoir changer d'hébergeur sans rien réécrire. Le choix de l'hébergeur revient à l'étape d'architecture.
- **Déploiement** : lancement manuel accepté dans le MVP, mais scripté et documenté. L'automatisation viendra en phase 2.

## Plan de coupe en cas de retard

Décidé à l'avance, le plan s'applique dans cet ordre :
1. Supprimer l'invitation et le remplacement : si un joueur quitte la partie, elle est annulée.
2. Supprimer la présence en ligne : le lobby devient une simple liste de parties, et le lien de partie privée est conservé.
3. Supprimer la reconnexion automatique : on garde seulement la notification de coupure.

Le moteur de jeu, avec le contre et le surcontre, n'est jamais coupé.

## Risques et inconnues

- **Démarrage à froid (risque principal).** Il faut quatre joueurs en même temps. Un inconnu qui arrive sur un lobby vide repart aussitôt. Atténuations : le lien de partie privée, des soirées test à heure fixe, et des annonces honnêtes dans les communautés de belote et de coinche (groupes Facebook, Discord, forums). Les bots en phase 2 sont la vraie réponse.
- **Délai.** Le périmètre est ambitieux pour une seule personne, et le parcours BMAD lui-même consomme une partie de la semaine. Le plan de coupe est là pour absorber ce risque.
- **Décompte incomplet.** Six points de décompte restent ouverts (voir `addendum.md`). Il faut les trancher dans le PRD, sinon ils seront devinés pendant le développement.
- **Synchronisation temps réel.** La reconnexion et la reprise d'un siège par un autre joueur sont les cas où l'état de la partie risque le plus de diverger entre les joueurs.
- **Validation en solo.** Le mode test et les robots ne montrent ni la latence en 4G ni l'ergonomie sur mobile. Une vraie partie à quatre humains reste nécessaire pour valider complètement.
