---
title: "Revue de polissage : PRD Belote contrée en ligne"
reviewed: _bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md
lenses: structure, prose
date: 2026-11-21
---

# Revue de polissage (structure, prose)

**Lecture de l'objectif.** Ce document sert à l'auteur (développeur seul) et aux étapes BMAD suivantes (architecture, stories) : il fixe ce que le MVP de belote contrée en ligne doit faire, dans quel périmètre et avec quels critères de succès.

**Modèle de structure retenu.** Strategic/Context (pyramide) pour l'ensemble, avec la section 2 traitée comme une référence (accès direct par identifiant FR).

**Lecteur.** Humain (valeur par défaut). Le contenu et les choix produit sont considérés comme définitifs : seules l'organisation et la formulation sont examinées. Chaque ligne est une proposition que l'auteur accepte ou refuse.

**Volume mesuré.** 4 063 mots au total ; sections les plus longues : §2.3 Moteur de jeu (1 010), §2.4 Rythme et absences (534), §2.2 Lobby (418).

## Passe structure (10 lignes)

| # | Passe | Texte d'origine | Proposition | Justification |
|---|---|---|---|---|
| S1 | structure | §2 Fonctionnalités, en-tête (0 mot) : les identifiants s'enchaînent FR-28…FR-37, FR-46, FR-38…FR-41, puis FR-1…FR-17, FR-18…FR-27, FR-42…FR-45 | QUESTION / AJOUT d'échafaudage. Ajouter sous le titre §2 : « Les identifiants FR sont stables : ils servent de références et ne suivent pas l'ordre de lecture. » (ou renuméroter si aucune référence externe n'existe encore) | Un lecteur qui découvre FR-28 en premier croit à une erreur ou à des exigences manquantes. Une phrase lève l'ambiguïté sans casser la traçabilité (+16 mots). |
| S2 | structure | §8 Glossaire (154 mots), placé en fin de document alors que « preneur », « défense », « contrat », « pisser », « série » sont utilisés dès §1 et §2.3 | MOVE §8 avant §2, ou à défaut ajouter en tête de §2.3 : « Les termes de jeu (preneur, défense, contrat, pisser…) sont définis au §8. » | Modèle pyramide et parcours du lecteur : définir avant d'utiliser. Le renvoi seul coûte ~15 mots. |
| S3 | structure | §2.2, bloc « Former une table » — FR-46 : « Une table disparaît quand il n'y a plus personne assis… » | MOVE FR-46 en fin de §2.2, après FR-41, sous un petit intertitre **Fin de la table** (ou à la suite de FR-40, qui parle déjà de la disparition de la table) | FR-46 décrit la fin de vie de la table, pas sa formation ; il est lu avant la revanche alors qu'il en conclut le cycle. 0 mot. |
| S4 | structure | §2.2, bloc « Fin de partie et revanche » (FR-38 à FR-41, ~150 mots), placé avant le moteur de jeu (§2.3) | QUESTION. Envisager de déplacer ce bloc après §2.3 « Fin de partie » (nouvelle §2.3 bis ou en tête de §2.4), pour suivre l'ordre chronologique : entrer → former la table → jouer → finir → revanche | Le lecteur lit la revanche avant d'avoir vu une donne. À garder tel quel si le regroupement « tout ce qui touche à la table » est voulu. 0 mot. |
| S5 | structure | FR-15, troisième puce : « priorité entre les lignes : un contrat simple où le preneur fait tous les plis est payé comme un capot non annoncé (250)… » | MOVE sous le tableau de FR-14, en phrase autonome : « Priorité entre les lignes : un contrat simple où le preneur fait tous les plis est payé comme un capot non annoncé (250). Un contrat contré ou surcontré réussi est payé selon sa ligne (320 ou 640), même si le preneur fait tous les plis. » | FR-15 est annoncé « Belote dans le décompte » ; cette puce ne parle pas de belote mais du choix de ligne dans le barème. 0 mot. |
| S6 | structure | §5, paragraphe « **Socle jamais coupé.** Le moteur de jeu (FR-1 à FR-17). Le chrono et le jeu automatique (…). La pause de reconnexion… L'annulation… Les outils de test… » | CONDENSE en liste à puces : « **Socle jamais coupé :** » puis une puce par élément (moteur de jeu ; chrono et jeu automatique ; pause de reconnexion et retour du joueur ; annulation de la table vide ; outils de test), chaque puce gardant ses FR et sa justification | Cinq phrases nominales enchaînées se lisent mal ; la liste juste au-dessus (plan de coupe) est numérotée, celle-ci gagne à être à puces pour le balayage visuel. ~0 mot. |
| S7 | structure | NFR-11 : « Aucune donnée personnelle n'est conservée côté serveur (voir FR-30). Seul le navigateur du joueur garde son pseudo et son identité de session, en local (FR-29). » | CONDENSE : « **NFR-11. Données.** Aucune donnée personnelle n'est conservée côté serveur ; le pseudo et l'identité de session restent dans le navigateur (FR-29, FR-30). » | Redit FR-29 et FR-30 presque mot pour mot. Le garder comme NFR est légitime, mais une phrase suffit (~ -10 mots). |
| S8 | structure | FR-38 : « …et le score de la série (« 2 à 1 pour nous ce soir »). » — exemple répété aussi dans §1 Vision et §8 Série | CONDENSE dans FR-38 : supprimer l'exemple entre parenthèses (le garder dans la Vision et le Glossaire) | Troisième occurrence de la même illustration ; dans une exigence, elle n'apporte plus rien (~ -7 mots). |
| S9 | structure | §9 Index des hypothèses et questions ouvertes (80 mots), qui reprend les balises `[ASSUMPTION]` / `[OPEN]` déjà présentes dans le texte | PRESERVE | Redondant en apparence, mais c'est l'outil de suivi des hypothèses à lever ; il évite de parcourir tout le document. |
| S10 | structure | §1 « Vision » et « Principes produit » (partie qui ne s'arrête jamais, rivalité, accès sans friction redits en principes puis en FR) ; §7 « Validation en solo » qui reprend §6 « Validation du MVP » | PRESERVE | Vue d'ensemble avant le détail, et justification du risque : c'est du renforcement, pas de la redondance. |

## Passe prose (16 lignes)

**Style observé à préserver.** Phrases courtes au présent de l'indicatif, ton direct et détendu, « on » impersonnel dans la vision, jargon de belote assumé (« pisser », « dix de der »), anglicismes techniques courants (lobby, MVP, p95). Les corrections ci-dessous restent minimales.

| # | Passe | Texte d'origine | Texte révisé | Changement |
|---|---|---|---|---|
| P1 | prose | FR-43 « **Robots scriptés** » ; FR-27 « humain ou robot » ; §5 Hors périmètre « Bots capables de remplacer un joueur humain » ; §7 « La vraie réponse viendra en phase 2, avec les bots. » | §5 : « Bots de jeu (IA de phase 2) capables de remplacer un joueur humain à une table. » ; §7 : « …en phase 2, avec les bots de jeu. » ; et ajouter au §8 : « **Robot.** Client de test scripté (FR-43), distinct des bots de jeu de la phase 2. » | « Robot » et « bot » désignent deux choses différentes mais se lisent comme synonymes ; le lecteur peut croire que les robots de FR-43 sont hors périmètre. |
| P2 | prose | §5 Socle : « L'annulation quand plus aucun humain n'est connecté (FR-27). » | « L'annulation quand plus aucun joueur n'est connecté à la table, humain ou robot (FR-27). » | FR-27 compte les robots comme joueurs connectés ; « aucun humain » contredit la formulation de la FR citée. |
| P3 | prose | §7 Délai : « Le socle jamais coupé s'est élargi (chrono, jeu automatique, retour du joueur, outils de test) » | « Le socle jamais coupé est large (chrono, jeu automatique, retour du joueur, outils de test) » | « s'est élargi » renvoie à une version antérieure du document que le lecteur n'a pas. |
| P4 | prose | Renvois de section : §1 « (voir le plan de coupe) », §7 « (section 5) », §6 et §7 « (§5) », « (§6) » | Uniformiser en « (§5) » / « (§6) » partout, par exemple §1 : « …elle est reportée (plan de coupe, §5). » | Trois styles de renvoi pour le même objet ; un seul format se repère mieux. |
| P5 | prose | §8 : « **Inactif.** Joueur connecté qui ne joue plus (FR-21). » / « **Absent.** Joueur inactif (après 3 coups automatiques, FR-21) ou déconnecté (FR-22). » | « **Inactif.** Joueur connecté dont le chrono a joué 3 coups d'affilée (FR-21). » / « **Absent.** Joueur inactif ou déconnecté. Le serveur joue à sa place. » | Le critère des 3 coups définit l'inactivité, pas l'absence ; il est rangé sous la mauvaise entrée, et « qui ne joue plus » est plus vague que §2.4. |
| P6 | prose | §2.4 intro : « Un joueur **déconnecté** a perdu la connexion ou a quitté la table (FR-22). » | « Un joueur **déconnecté** a perdu la connexion ou a quitté la table en cours de partie (FR-22). » | Aligne avec le glossaire et FR-22 ; quitter la table avant la partie (FR-36) n'en fait pas un déconnecté. |
| P7 | prose | §4 : « **Choix d'hébergeur.** Il est laissé à l'étape d'architecture. » | « **Choix d'hébergeur.** Laissé à l'étape d'architecture. » | « Il » n'a pas d'antécédent grammatical (le libellé en gras n'en est pas un). |
| P8 | prose | FR-2 : « C'est aussi le cas après une redistribution. » | « Le donneur change aussi après une redistribution (FR-6). » | « C'est » peut renvoyer au sens de rotation ou au changement de donneur ; le sujet explicite lève le doute. |
| P9 | prose | FR-5 : « …peut contrer la dernière enchère, tant qu'elle reste la dernière. » | Consider : « …peut contrer la dernière enchère, tant qu'aucune enchère plus haute n'a été faite. » ? | La reprise « dernière… la dernière » est tautologique à la lecture. |
| P10 | prose | FR-9 : « il faut monter sur le plus fort atout déjà posé quand on le peut, même si son partenaire est maître du pli. » | « …quand on le peut, même si le partenaire est maître du pli. » | Mélange « on » et « son » dans la même phrase ; FR-8 utilise « il », FR-9 « on ». |
| P11 | prose | « les 4 sièges… les 4 joueurs » (FR-37, FR-39), « les quatre joueurs » (FR-17, FR-18, FR-38, NFR-3), « 4 vrais joueurs » / « 4 humains » (§6, §7) | Consider : « quatre » en toutes lettres dans le texte courant, chiffres réservés aux valeurs avec unité (15 s, 1000 points, 40 robots) ? | Même quantité écrite de deux façons, parfois à une ligne d'écart. |
| P12 | prose | FR-16 : « Cette valeur est fixe dans le MVP. » (première occurrence de « MVP » dans le corps ; §1 n'emploie pas le sigle) | Dans §1 Double objectif, Consider : « …le tout **en une semaine au plus** pour un premier produit utilisable (MVP), par un développeur seul. » ? | Le sigle apparaît sans définition ; une glose à la première occurrence suffit. |
| P13 | prose | §1 « un **process de livraison** » ; §6 « Process (obligatoires pour le MVP) » | Consider : « processus de livraison » / « Processus (obligatoires pour le MVP) » ? | Anglicisme ; à garder si c'est un choix de registre assumé. |
| P14 | prose | FR-3 et FR-7 : « Le joueur placé après le donneur… » | Consider : « Le joueur placé après le donneur (à sa droite, FR-2)… » ? | « après » dépend du sens de rotation, défini seulement dans FR-2 ; le rappel évite un retour en arrière. |
| P15 | prose | FR-41 : « Un joueur qui ne répond pas à la revanche dans les 30 s… » | « Un joueur qui ne répond pas à la revanche dans un délai de 30 s… » | « les 30 s » suppose un délai déjà introduit ; ce n'est pas le cas dans FR-39 à FR-41. |
| P16 | prose | Front matter : `title: "PRD: Belote contrée en ligne"` / titre H1 : « PRD : Belote contrée en ligne » | `title: "PRD : Belote contrée en ligne"` | Espace avant les deux-points incohérente entre métadonnées et titre (typographie française). |

## Synthèse

- **Recommandations :** 26 (structure : 10, dont 2 PRESERVE et 2 QUESTION ; prose : 16, dont 5 formulées en « Consider »).
- **Réduction estimée si tout est accepté :** quasi nulle, environ -10 mots net sur 4 063 (moins de 1 %). Les coupes (S7, S8, P7) sont compensées par les ajouts d'échafaudage (S1, S2, P1). Aucune cible de longueur n'était fixée.
- **Compromis de compréhension :** aucune coupe ne retire d'élément d'engagement ; S2 et S4 changent l'ordre de lecture et sont à arbitrer par l'auteur.
- **Chevauchements entre passes :** S2 et P1 / P5 touchent tous deux le glossaire ; S6 et P2 touchent le même paragraphe du socle (appliquer P2 dans la liste issue de S6).
