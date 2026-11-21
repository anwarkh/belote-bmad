# Addendum : Belote contrée en ligne

Ce document rassemble les détails utiles au PRD qui n'ont pas leur place dans le brief.

## Règles maison du MVP (arbitrage serveur)

### Enchères
- Les enchères vont de 90 à 180, par paliers de 10.
- Le capot peut être annoncé à tout moment pendant les enchères.
- Une enchère peut être contrée, puis surcontrée.
- Si les 4 joueurs passent, on redistribue.

### Jeu de la carte
- Il faut fournir la couleur demandée.
- À défaut, il faut couper. Exception : si le partenaire est maître du pli, on n'est pas obligé de couper.
- Il faut monter à l'atout.
- Si un adversaire a coupé et qu'on ne peut pas surcouper, on doit sous-couper (« pisser »). Si on ne peut ni fournir ni couper, on se défausse. (Corrigé le 2026-11-21 : « pisser » veut dire sous-couper, voir FR-8 du PRD.)
- La belote-rebelote est en vigueur.

### Décompte
- Contrat réussi : l'équipe qui a pris marque les points qu'elle a faits.
- Contrat chuté : l'équipe adverse marque 160, ou 320 si le contrat était contré, ou 640 s'il était surcontré.
- La partie se gagne à 1000 points (valeur fixe pour le MVP).

### Questions de décompte à trancher dans le PRD
- Contrat réussi : la défense marque-t-elle ses propres points ?
- Contrat contré ou surcontré et réussi : combien marque l'équipe qui a pris ?
- Capot : combien vaut-il, qu'il soit réussi ou chuté ?
- Belote-rebelote : les 20 points restent-ils acquis à l'équipe qui les a, même si son contrat chute ?
- Un contrat est-il réussi si les points faits atteignent sa valeur, ou faut-il aussi faire plus que la défense ?
- Que se passe-t-il si les deux équipes dépassent 1000 points dans la même donne ?

## Hors MVP (confirmé)
- Générale, sans-atout, tout-atout.
- Annonces : tierce, cinquante, cent, carrés.

## Identité (phase 2)
- Instagram n'est pas une option : l'API Instagram Basic Display a été fermée fin 2024.
- Si on ajoute un login social, Google est préférable à Facebook. Facebook demande une app Meta publique, une politique de confidentialité et une URL de suppression des données, et il rend l'accès à la liste d'amis très difficile.

## Lancement et diffusion (pistes)
- **Retenu pour le MVP :** le lien de partie privée. Une personne crée la table et partage le lien, par exemple sur WhatsApp.
- **À essayer après la mise en ligne :**
  - des soirées test à heure fixe, pour que les joueurs arrivent tous en même temps ;
  - des annonces dans les groupes Facebook de belote et de coinche, sur des serveurs Discord de jeux de cartes, dans des subreddits francophones et sur les forums de coinche, sur le ton « projet perso, gratuit, je cherche des testeurs ».
- **Phase 2 :** des bots pour compléter les tables. C'est la vraie réponse au démarrage à froid.

## Stratégie de test
- **Moteur :** des tests unitaires sur les règles et le décompte, car ce sont les erreurs les plus visibles pour les joueurs.
- **Bout en bout :** des clients robots scriptés qui jouent des coups légaux au hasard pendant des parties entières. Lancés en parallèle (environ 40), ils servent aussi de petit test de charge.
- **Mode test :** une seule personne joue les 4 sièges.
- **Validation finale :** au moins une partie entre 4 vrais joueurs, dont un en 4G et un sur mobile.
