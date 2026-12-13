# Deferred work

## Deferred from: code review of story-sieges-avant-la-partie-changer-quitter-et-liens-refuses-plan (2026-12-13)

- Une table avant la partie dont les joueurs disparaissent sans « Quitter » (onglet fermé, session expirée) ne se ferme jamais : `onSessionExpired` ne libère ni le siège ni `tableByToken`. Pré-existant, rendu plus fréquent par le créateur assis dès la création. Relève des absences (entrée 5 / epic 4).
- Le créateur, assis dès la création, peut être bloqué sur l'accueil par `ALREADY_SEATED` sans moyen de revenir à sa table ni de la quitter (le refus ne porte pas de `tableId`). Décision humaine (2026-12-13) : traité par l'entrée 7 de l'epic 3, avant la mise en production ; l'accueil propose « Retourner à votre table ».

- source_plan: `_bmad-output/initiative-belote/epic-table-play/story-retour-au-siege-apres-un-rechargement-plan.md`
  summary: Dédoublonnage des commandes par `cmdId` (AD-14) : un `cmdId` déjà accepté pour (session, siège) reçoit la vue courante, sans nouvel effet.
  evidence: Séparé de l'entrée 7 à sa planification (décision humaine, 2026-12-13) : livrable seul, aucun client ne renvoie de commande aujourd'hui, et le plan dépassait 1600 tokens.

- source_plan: `_bmad-output/initiative-belote/epic-table-play/story-retour-au-siege-apres-un-rechargement-plan.md`
  summary: Une session expirée libère son siège **avant la partie** (comme `Leave`) et son entrée `tableByToken`. La table se ferme quand son dernier joueur part. **Pendant la partie**, le siège reste lié au jeton jusqu'à la fin : le jeu automatique joue à sa place, et un retour avec ce jeton retrouve le siège sous le pseudo d'origine. Absences et pause de reconnexion : epic 4.
  evidence: Décision humaine (2026-12-13), à la planification de l'entrée 7. Entrée séparée, livrée après l'entrée 7. `SESSION_TTL_MS` vaut 60 s : libérer le siège en pleine donne casserait la partie après une minute de veille. Remplace le premier point de la section ci-dessus. Planifié comme entrée 3.11.

- source_plan: `_bmad-output/initiative-belote/epic-table-play/story-retour-au-siege-apres-un-rechargement-plan.md`
  summary: Détails d'interface de l'entrée 7 : (1) l'accueil affiche « Créer une table » pendant la connexion, puis le remplace par « Retourner à votre table » ; (2) le refus `ALREADY_SEATED` sur le lien d'une autre table n'offre pas de bouton de retour, alors que son `tableId` est connu.
  evidence: Reportés par décision humaine (2026-12-13), jugés secondaires.
