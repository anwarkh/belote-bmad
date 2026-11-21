# Rapport de validation — PRD : Belote contrée en ligne

- **PRD :** `_bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md`
- **Grille :** `bmad-prd/assets/prd-validation-checklist.md`
- **Généré le :** 2026-11-21
- **Note :** Moyen (Fair)

## Verdict global
Le PRD est court et franc. Ses arbitrages sont pris à l'avance (plan de coupe ordonné, règles maison explicites, hors-périmètre net), et il n'y a aucun remplissage. Deux zones posent problème. Le moteur de jeu laisse des trous qu'un développeur devra combler en devinant : la fin des enchères, la surcoupe et la sous-coupe, la priorité entre les lignes du barème. La gestion des absences (§2.4) se contredit : la table peut rester bloquée indéfiniment, à l'inverse du principe « La partie ne s'arrête jamais toute seule ». Enfin, les critères de succès exigent des FR que le plan de coupe autorise à supprimer.

Aucun constat critique. Les constats élevés sont localisés et se corrigent en quelques lignes.

## Verdicts par dimension
- Décision — adequate
- Substance plutôt que façade — strong
- Cohérence stratégique — adequate
- Définition du terminé — thin
- Honnêteté du périmètre — adequate
- Utilisabilité en aval — adequate
- Adéquation de la forme — strong

## Constats par gravité

### Critiques (0)

### Élevés (5)
**[Cohérence stratégique]** — La pause sans fin contredit le principe directeur (§1, FR-24, FR-27, §5, §7)
Sans bots, et avec un lobby souvent vide, une table perd un joueur et reste figée sans limite de durée.
Correction : une durée maximale de pause, ou une règle de décision qui ne bloque pas.

**[Définition du terminé]** — Inactivité, pause et blocage se contredisent (FR-21, FR-23, FR-24)
Un joueur inactif met la table en pause, alors que sans FR-21 le chrono la faisait avancer.
Correction : jeu automatique et remplacement sans pause, ou pause de 20 s plus un bouton « Je suis là ».

**[Définition du terminé]** — La fin des enchères n'est pas définie (FR-3 à FR-6)
Correction : une FR « Clôture des enchères » (trois passes, reprise de parole, surcontre, qui contre et quand, parole du partenaire).

**[Définition du terminé]** — La surcoupe et la sous-coupe ne sont pas précisées (FR-8, FR-9)
Correction : énoncer les quatre cas de coupe.

**[Honnêteté du périmètre]** — Les critères de succès contredisent le plan de coupe (§6, §5 points 5 et 7)
Correction : un critère conditionnel, ou un socle non coupable (FR-23, FR-25).

### Moyens (11)
- **[Décision]** Le barème retire tout intérêt à enchérir haut (FR-14). Confirmer la règle maison ou ajouter la valeur du contrat.
- **[Définition du terminé]** FR-4 contredit FR-5 (capot après un contre).
- **[Définition du terminé]** Cas limites du barème sans règle de priorité (FR-13 à FR-15).
- **[Définition du terminé]** La belote est incompatible avec le jeu automatique (FR-11, FR-19, FR-20).
- **[Définition du terminé]** La détection de déconnexion côté serveur n'est pas définie (FR-22, FR-23).
- **[Définition du terminé]** Les sièges ne peuvent pas être échangés à quatre (FR-36, FR-37).
- **[Définition du terminé]** Le cycle de vie d'une table n'est pas défini (FR-34, FR-40, FR-41).
- **[Définition du terminé]** NFR-1 et NFR-4 ne sont pas mesurables.
- **[Honnêteté du périmètre]** L'état final après coupes est flou (§5, FR-29).
- **[Honnêteté du périmètre]** La validation en solo est incompatible avec « conditions réelles » (§6, NFR-1).
- **[Honnêteté du périmètre]** La persistance du compteur n'est pas précisée (FR-45).

### Faibles (9)
- **[Décision]** La contrainte de réutilisation pour le natif n'a pas de limite (§4).
- **[Substance]** NFR-5 et NFR-10 restent formulées par adjectifs.
- **[Définition du terminé]** Revanche et invitation n'ont pas de délai (FR-35, FR-39).
- **[Définition du terminé]** La distribution est incomplète (FR-2).
- **[Définition du terminé]** La fin de partie à 1000 est ambiguë (FR-16).
- **[Définition du terminé]** Le mécanisme d'abandon reste flou (FR-27).
- **[Honnêteté du périmètre]** Les outils de test n'ont pas de place dans le plan de coupe.
- **[Utilisabilité en aval]** Il n'y a pas de glossaire.
- **[Utilisabilité en aval]** NFR-11 contredit FR-29 dans sa formulation.

## Notes mécaniques
- L'ordre des identifiants ne suit pas celui du document.
- Il n'y a pas d'index des `[ASSUMPTION]` et du `[OPEN]`.
- Redondance contre/surcontre dans le plan de coupe.
- Réservation du pseudo pendant la pause (FR-28).

## Fichiers de revue
- `review-rubric.md`
