# Deferred work

## Deferred from: code review of story-sieges-avant-la-partie-changer-quitter-et-liens-refuses-plan (2026-12-13)

- Une table avant la partie dont les joueurs disparaissent sans « Quitter » (onglet fermé, session expirée) ne se ferme jamais : `onSessionExpired` ne libère ni le siège ni `tableByToken`. Pré-existant, rendu plus fréquent par le créateur assis dès la création. Relève des absences (entrée 5 / epic 4).
- Le créateur, assis dès la création, peut être bloqué sur l'accueil par `ALREADY_SEATED` sans moyen de revenir à sa table ni de la quitter (le refus ne porte pas de `tableId`). Décision humaine (2026-12-13) : traité par l'entrée 7 de l'epic 3, avant la mise en production ; l'accueil propose « Retourner à votre table ».

- source_plan: `_bmad-output/initiative-belote/epic-table-play/story-retour-au-siege-apres-un-rechargement-plan.md`
  summary: Dédoublonnage des commandes par `cmdId` (AD-14) : un `cmdId` déjà accepté pour (session, siège) reçoit la vue courante, sans nouvel effet.
  evidence: Séparé de l'entrée 7 à sa planification (décision humaine, 2026-12-13) : livrable seul, aucun client ne renvoie de commande aujourd'hui, et le plan dépassait 1600 tokens.