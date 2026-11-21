---
title: "Réconciliation brief / addendum → PRD : Belote contrée en ligne"
created: 2026-11-21
sources:
  - brief-belote-contree/brief-belote-contree.md
  - brief-belote-contree/addendum.md
  - prd-belote-contree/prd-belote-contree.md (draft, 2026-11-21)
  - prd-belote-contree/.memlog.md
---

# Réconciliation brief / addendum → PRD

Méthode : chaque idée du brief et de l'addendum a été cherchée dans le PRD. Les écarts que le memlog présente comme des décisions (ou des hypothèses validées ensuite) sont listés à part, en fin de document, et ne comptent pas comme des manques. Le PRD n'a pas été modifié.

**Bilan : 11 écarts non tracés** (2 moyens-élevés, 3 moyens, 6 faibles), plus 1 écart délibéré dont une conséquence n'est pas traitée.

| # | Écart | Gravité |
|---|---|---|
| G1 | Le principe « vitesse et aller au bout > richesse fonctionnelle » est dilué, et le périmètre a grossi sans que le risque de délai soit réévalué | Moyenne-élevée |
| G2 | La validation finale par 4 vrais joueurs devient « non bloquante », ce qui contredit le §7 du PRD lui-même | Moyenne-élevée |
| G3 | Les tests unitaires sur les règles et le décompte ont disparu | Moyenne |
| G4 | Pas de section « Pour qui » : les groupes d'amis comme cible du lancement ne sont plus nommés | Moyenne |
| G5 | L'intention d'un chrono « léger et non stressant » est perdue (ambiance) | Moyenne |
| G6 | Plan de lancement : canaux, calendrier et ton « projet perso, gratuit » perdus | Faible |
| G7 | La raison du choix de la belote (aucun risque sur le domaine) a disparu | Faible |
| G8 | Les robots « préparent les futurs bots » : intention perdue | Faible |
| G9 | Les agents IA de BMAD implémentent les stories : non repris | Faible |
| G10 | Hébergement « simple à mettre en place » : critère perdu | Faible |
| G11 | Le terme « pisser » a un sens différent dans l'addendum et dans le PRD | Faible |

---

## G1. Le principe « vitesse > richesse » et la croissance du périmètre

- **Brief :** « **la vitesse et le fait d'aller jusqu'au bout priment sur la richesse fonctionnelle.** Toute fonctionnalité qui menace le délai est reportée après le MVP. » ; « Le MVP est volontairement réduit ».
- **PRD :** le §1 garde une version faible (« Quand une fonctionnalité menace ce délai, elle est reportée »), mais ce n'est pas un des **principes produit**. Il en ajoute au contraire un qui pousse à enrichir le produit (« La rivalité donne envie de rester »). Par rapport au brief, le PRD ajoute la revanche et la série, le chrono de 15 s avec jeu automatique, la détection d'inactivité, le bouton « Prêt », la pause de 20 s, l'expiration des invitations, la page d'administration persistante et le cycle de vie des tables. Le risque « Délai » du §7 reprend le brief mot pour mot et ne tient pas compte de ces ajouts. Le socle jamais coupé est aussi bien plus large que dans le brief : chrono, jeu automatique, pause et outils de test s'ajoutent au moteur.
- **Délibéré ?** En partie. Chaque ajout a été décidé un par un (memlog : « Nouveau vs brief: … revanche », chrono, socle élargi). Mais rien dans le memlog ne réévalue l'ensemble face à la semaine de délai, ni ne retire le principe de sobriété.
- **Action proposée :** remonter « vitesse et aller au bout d'abord » dans les principes produit. Compléter le risque « Délai » du §7 : le périmètre a grossi depuis le brief et le socle non coupable est plus large. Vérifier que les seules coupes possibles (§5) suffisent à tenir la semaine.

## G2. La validation par de vrais joueurs devient non bloquante, ce qui contredit le §7

- **Addendum :** « **Validation finale :** au moins une partie entre 4 vrais joueurs, dont un en 4G et un sur mobile. »
- **Brief :** « Une vraie partie à quatre humains reste nécessaire pour valider complètement. »
- **PRD :** au §6, cette partie est « souhaitable mais pas bloquante ». Le §7 dit pourtant qu'elle « reste nécessaire pour valider complètement ». Le PRD se contredit.
- **Délibéré ?** Pas clairement. Le memlog note seulement « §6 critère vérifié avec 4G simulée ». La 4G simulée remplace une partie de la mesure de latence, mais pas l'ergonomie sur mobile, et rien ne dit qu'on a décidé de rendre la partie entre humains non bloquante.
- **Action proposée :** demander à l'auteur de trancher. Soit la partie entre 4 humains est un critère de sortie du MVP. Soit elle est explicitement reportée après la mise en ligne, et le §7 doit le dire (risque accepté).

## G3. Les tests unitaires sur les règles et le décompte ont disparu

- **Addendum (Stratégie de test) :** « **Moteur :** des tests unitaires sur les règles et le décompte, car ce sont les erreurs les plus visibles pour les joueurs. »
- **PRD :** le §2.5 couvre le mode test, les robots, la charge et le compteur, mais ne parle jamais de tests unitaires du moteur ni de couverture du barème (FR-12 à FR-16). Le PRD dit pourtant que sa rigueur porte sur les règles et le décompte (memlog, l.9).
- **Délibéré ?** Non. Le memlog n'en parle pas.
- **Action proposée :** ajouter une exigence ou un critère de succès : chaque ligne du barème FR-14, les priorités de FR-15 et les obligations FR-8 et FR-9 sont couvertes par des tests automatisés du moteur. On peut aussi la renvoyer explicitement à l'architecture ou aux stories, mais il faut qu'elle soit écrite quelque part.

## G4. Le public cible n'est plus décrit

- **Brief (Pour qui) :** « **Au lancement** : les amateurs de belote contrée, surtout des groupes qui se connaissent et veulent jouer ensemble à distance. […] **Plus tard** : des inconnus qui viennent jouer depuis le lobby public. »
- **PRD :** il n'a pas de section « Utilisateurs » ou « Pour qui ». La cible n'apparaît qu'indirectement, dans le risque de démarrage à froid et dans « 2 à 1 pour nous ce soir ».
- **Délibéré ?** En partie. Le memlog note « pas de parcours utilisateurs: un seul profil ». C'est une décision sur les parcours, pas sur la disparition de la cible.
- **Action proposée :** ajouter au §1 un court paragraphe « Pour qui » : l'auteur, puis des groupes d'amis à distance, puis plus tard des inconnus via le lobby. C'est ce qui justifie le lien partagé, la série et la revanche.

## G5. L'ambiance « léger et non stressant » du chrono est perdue

- **Memlog (intention de conception) :** « chrono par coup envisagé, mais **léger et non stressant** ».
- **Brief :** le ton est convivial (« un joueur motivé fait venir sa table », un jeu que l'auteur « aime »).
- **PRD :** il fixe 15 s, le jeu automatique, et marque le joueur absent après 3 coups automatiques. Il ne dit rien sur la façon de rendre ce chrono non stressant : affichage discret, pas d'alarme, ton des messages. Le seul reste est le `[OPEN]` du §6, qui renvoie le contre-indicateur « le chrono stresse les joueurs » à après le lancement. Le PRD ne décrit nulle part l'ambiance ou le ton de l'interface : il parle de rivalité, pas de convivialité.
- **Délibéré ?** Non. L'intention vient d'une décision du memlog, et aucune décision ultérieure ne l'annule.
- **Action proposée :** ajouter une phrase d'intention à FR-18, ou un principe produit : le chrono doit rester discret et peu anxiogène, l'étiquette « absent » n'est pas stigmatisante, le ton reste convivial. Transmettre cette intention à l'étape UX.

## G6. Plan de lancement : canaux, calendrier et ton

- **Addendum :** soirées test « à heure fixe » et annonces « dans les groupes Facebook de belote et de coinche, sur des serveurs Discord de jeux de cartes, dans des subreddits francophones et sur les forums de coinche, sur le ton **« projet perso, gratuit, je cherche des testeurs »** ». Ces deux pistes sont classées « **À essayer après la mise en ligne** ».
- **PRD :** le §7 garde « annonces honnêtes dans les communautés ». Il perd les canaux, le ton précis et le calendrier (après la mise en ligne). Le PRD ne dit pas non plus que le jeu est **gratuit**.
- **Délibéré ?** Non tracé.
- **Action proposée :** au §7, préciser que ces actions viennent après la mise en ligne, et ajouter le ton « projet perso, gratuit, je cherche des testeurs » ou un renvoi à l'addendum. Écrire quelque part que le jeu est gratuit et sans monétisation.

## G7. Pourquoi la belote : aucun risque sur le domaine

- **Brief :** la belote a été choisie « parce que l'auteur en maîtrise parfaitement les règles (aucun risque sur le domaine) […] Toute la difficulté se concentre donc sur la livraison et le temps réel. »
- **PRD :** cette justification n'y est pas. Or le PRD a ensuite précisé beaucoup de règles maison (surcoupe, sous-coupe, barème, belote déclarée), ce qui montre que le domaine n'était pas si dénué de risque.
- **Délibéré ?** Non tracé.
- **Action proposée :** au §1 (Double objectif), ajouter une phrase sur ce choix. On peut nuancer : les règles maison sont désormais figées dans le PRD.

## G8. Les robots préparent les futurs bots

- **Brief :** « Des clients robots scriptés […] servent aux tests de bout en bout et à un petit test de charge, **et préparent les futurs bots.** »
- **PRD :** FR-43 et FR-44 ne gardent que les tests et la charge. L'idée de réutiliser les robots pour les bots de la phase 2 (la « vraie réponse » au démarrage à froid, §7) a disparu.
- **Délibéré ?** Non tracé.
- **Action proposée :** ajouter à FR-43 une note d'intention pour l'architecture. Le robot passe par la même interface qu'un humain, ce qui en fait la base des bots de la phase 2.

## G9. Les agents IA implémentent les stories

- **Brief (Équipe) :** « Les agents IA de BMAD prennent en charge l'implémentation des stories. »
- **PRD :** le §4 dit « L'auteur développe seul, avec BMAD dans Claude Code ». Il ne précise pas que l'implémentation est déléguée aux agents. C'est pourtant une hypothèse clé du process qu'on veut éprouver.
- **Délibéré ?** Non tracé.
- **Action proposée :** reprendre la phrase au §4. Cela conditionne la taille des stories et le niveau de détail attendu des FR.

## G10. Un hébergement « simple à mettre en place »

- **Brief :** « quelques euros par mois au plus, **simple à mettre en place** et portable ».
- **PRD :** NFR-10 garde le coût (10 € au plus, une précision décidée) et la portabilité. La simplicité de mise en place disparaît.
- **Délibéré ?** Le plafond chiffré est délibéré (memlog l.85). La perte de la simplicité ne l'est pas.
- **Action proposée :** ajouter à NFR-10, ou à la contrainte « Choix d'hébergeur », la simplicité de mise en place comme critère de choix pour l'architecture.

## G11. Le sens de « pisser » diffère entre l'addendum et le PRD

- **Addendum :** « Si on ne peut ni fournir ni couper, on se défausse (on « pisse ») ». Ici, pisser veut dire se défausser.
- **PRD, FR-8 :** « S'il ne le peut pas, il doit quand même sous-couper (« pisser ») ». Ici, pisser veut dire sous-couper.
- **Délibéré ?** La règle (sous-coupe obligatoire) est délibérée (memlog l.67). Le changement de sens du mot ne l'est pas, et un lecteur qui passe du brief au PRD peut mal le comprendre.
- **Action proposée :** ajouter « pisser » au glossaire du §8 avec le sens retenu, et signaler que l'addendum emploie le mot autrement.

---

## Écart délibéré dont une conséquence n'est pas traitée

### D1. « Partie privée » contre tables toutes visibles

- **Brief :** « on compte sur le **lien de partie privée** : un joueur motivé fait venir sa table » ; « une personne crée la table et envoie le lien à ses trois partenaires ».
- **PRD, FR-32 :** « Toutes les tables sont visibles dans le lobby. Le lien partagé est un raccourci, pas un moyen de cacher la table. »
- **Délibéré ?** Oui (memlog l.46 : « toutes tables visibles (lien = raccourci) »).
- **Conséquence non traitée :** dans le cas d'usage central du lancement, un inconnu du lobby peut prendre une place avant les amis invités. Le PRD ne prévoit ni réservation de siège ni moyen d'écarter quelqu'un. Il faudrait au moins une `[ASSUMPTION]` ou un risque qui dise que ce cas est accepté, ou une parade simple.

## Autres écarts vérifiés et jugés délibérés (aucune action)

- Plan de coupe réordonné et étendu. L'ancienne coupe 1 du brief (« si un joueur quitte la partie, elle est annulée ») est remplacée par le jeu automatique (memlog l.52, 70, 71).
- Le capot n'est plus possible après un contre (« à tout moment » dans le brief) (memlog l.66).
- Toutes les questions de décompte de l'addendum sont tranchées, et le risque « Décompte incomplet » est retiré (memlog l.22 à 42, 55, 74 à 78).
- Obligation de monter à l'atout même quand le partenaire est maître ; liberté de jouer n'importe quelle carte quand le partenaire est maître et qu'on ne peut pas fournir (memlog l.68, 69).
- « Quelques euros » devient 10 € par mois au plus (memlog l.85).
- La réutilisation pour le mobile natif passe de « le plus possible » à « ne pas bloquer, sans y investir » (memlog l.89).
- Mode test caché en production, page d'administration (memlog l.48).
- Langue : français uniquement (memlog l.50).
- Identité de phase 2 : le PRD garde « Google de préférence », sans les raisons données par l'addendum (fermeture de l'API Instagram, contraintes Meta). C'est acceptable pour un PRD de MVP, puisque l'addendum reste la référence. Un renvoi suffirait.
