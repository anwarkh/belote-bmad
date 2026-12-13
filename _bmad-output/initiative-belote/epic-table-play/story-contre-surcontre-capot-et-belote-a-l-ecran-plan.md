---
title: "Contre, surcontre, capot et belote à l'écran"
type: 'feature'
ticket: '4'
created: '2026-12-12'
status: 'built'
baseline_revision: '83908e1ef2948467a39f4c68cb6e1c633553eb00'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/protocol/README.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The engine offers double, redouble and belote/rebelote declarations, but the adapter keeps them off the wire, so nobody can contre, surcontre or score a belote at the table. Retro A8: a legal card sent with a declaration that is not offered gets `ILLEGAL_CARD`, like an illegal card. Retro A12: the view only holds the last declaration, so after the rebelote nobody knows whether the belote was declared.

**Approach:** Put every engine action on the wire: `double` and `redouble` commands and legal actions, and `playCard` with an optional `declaration`. The engine gets a new code `ILLEGAL_DECLARATION`, and `PlayerView` carries every declaration of the deal. The client shows Contrer and Surcontrer buttons, one Belote or Rebelote button per declaring card, the contract level, and who declared.

## Boundaries & Constraints

**Always:**
- Legality comes only from `legalActions` (AD-2). Each new button is one legal action; the client implements no rule.
- `ILLEGAL_DECLARATION` is returned when the action is a `PlayCard` with a declaration, in `PLAYING`, from a seat in `toAct`, and the same card without declaration is legal. An illegal card keeps `ILLEGAL_CARD`. The precedence documented on `RejectCode` is kept, with the new code beside `ILLEGAL_CARD`.
- Declarations are public (FR-11): every seat and every watcher-with-game sees them. A view still holds only its own hand (AD-6).
- Every new or changed message shape has a fixture, read by `FixturesRoundTripTest` and `protocol.test.ts`, and listed in `protocol/README.md`.
- UI text in French. Usable at 360 px wide (NFR-4 to NFR-6).
- `AutoPlay` never declares (unchanged): an auto-played trump king or queen plays without declaration.

**Never:**
- Change the rules, scoring, `forcedSeat` or the belote exception of the chrono.
- Rename or remove existing protocol fields: `recent.belote` stays as it is.
- Anything of entries 5 to 9.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Contre | `double` from a defender after an opponent's bid | view: `doubler` set; the doubled team's two seats in `toAct`, each offered `pass` and `redouble` | not offered → `ILLEGAL_BID` |
| Surcontre | `redouble` from a doubled seat | bidding closes; `contract.level = REDOUBLED`; play starts | not offered → `ILLEGAL_BID` |
| Capot | `placeBid` value 250 | button « Capot »; contract shows « Capot » | — |
| Belote | `playCard {card, declaration: "BELOTE"}` on an offered trump K/Q | card played; `declarations` holds `{seat, BELOTE}`; `lastMove.action` carries the declaration | — |
| Rebelote | `playCard {card, declaration: "REBELOTE"}` | `declarations` holds both, in order; `recent.belote` is the rebelote; the deal score counts 20 for that team when FR-15 lets it | — |
| Bad declaration | legal card, declaration not offered | nothing changes | `rejected ILLEGAL_DECLARATION` |
| Illegal card with declaration | card not legal | nothing changes | `rejected ILLEGAL_CARD` |
| Unknown declaration text | `declaration: "FOO"` | — | `rejected BAD_MESSAGE` (no `cmdId`) |

</frozen-after-approval>

## Code Map

- `server/.../domain/RejectCode.java`, `Engine.rejectCode` (l.422) -- add `ILLEGAL_DECLARATION` and its branch: a `PlayCard` with declaration whose plain `PlayCard(seat, card)` is in `legalActions`.
- `server/.../domain/PlayerView.java`, `Engine.viewFor` (l.188) -- add `List<Recent.Declared> declarations` from `state.declarations()` (already the deal's declarations in order, reset by `deal`).
- `server/src/test/.../domain/BeloteTest.java` -- `assertRejected` (l.290) expects `ILLEGAL_CARD`; the cases of a legal card with an unoffered declaration (l.89-114: `KS` + `REBELOTE`, etc.) become `ILLEGAL_DECLARATION`; `anIllegalKingStaysIllegalWithADeclaration` stays `ILLEGAL_CARD`. `ViewTest.java` -- home of the A12 view test.
- `server/.../adapters/ws/protocol/TableViews.java` -- `action()` (drops `Double`, `Redouble`, declaring `PlayCard`), `move()` (strips the declaration), `Game` record, class javadoc. Add `DoubleAction` (`kind: "double"`), `RedoubleAction` (`"redouble"`), `PlayCardAction(card, declaration?)`, and `Game.declarations`.
- `server/.../adapters/ws/protocol/Messages.java` -- `PlayCard` gains `DeclarationKind declaration` (nullable = none); new `Double` and `Redouble` seat commands in `permits` and `@JsonSubTypes` (avoid clashing with `java.lang.Double`: name them `DoubleBid`/`RedoubleBid` with `@JsonTypeName("double")`/`("redouble")`).
- `server/.../adapters/ws/GameWebSocketHandler.java` -- `isWellFormed` (l.145) and `onCommand` (l.168): map the new commands and the declaration to `Action`s. An unknown enum value already fails Jackson → `BAD_MESSAGE`; check it.
- `server/.../app/table/TableActor.java` -- no change expected: `Play` carries any player `Action`.
- `protocol/fixtures/` -- new: `double.json`, `redouble.json`, `play-card-belote.json`, `rejected-illegal-declaration.json`, `table-view-doubled.json` (doubler + `double`/`redouble`/`pass` legal), `table-view-belote.json` (declaring legal actions, `declarations` with both, a declared `lastMove`). Every existing `table-view-*` fixture gains `declarations: []` (or real ones).
- `server/src/test/.../adapters/ws/protocol/FixturesRoundTripTest.java` (`EXPECTED`), `GameWebSocketTest.java` -- fixture list; one WS case for a declaration refusal and `BAD_MESSAGE`.
- `client/src/protocol.ts` (`LegalAction` l.71, `REJECTION_CODES` l.144, command parsing l.375, `DECLARATIONS` l.142) + `protocol.test.ts` (fixture maps).
- `client/src/labels.ts` -- `REJECTION_TEXT`, `actionText` (double, redouble, declared card), level text.
- `client/src/screens/GameScreen.tsx` -- `send` (l.80), `BidPanel` (l.258), header contract (l.104), `Bids` (l.244), hand. `client/src/styles.css` for the new buttons.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../domain/RejectCode.java`, `Engine.java`, `PlayerView.java` -- add `ILLEGAL_DECLARATION` and `PlayerView.declarations`, with javadoc -- A8, A12.
- [x] `server/src/test/.../domain/BeloteTest.java`, `ViewTest.java` -- update the refused-declaration cases to the new code; add a view test: after belote then rebelote by one seat, every seat's view holds both declarations in order.
- [x] `server/.../adapters/ws/protocol/Messages.java`, `TableViews.java` -- new commands, legal action kinds, optional `declaration` on `playCard` and `lastMove`, `Game.declarations`; remove the « no double on the wire » restrictions and javadoc.
- [x] `server/.../adapters/ws/GameWebSocketHandler.java` -- dispatch `double`, `redouble`, and `playCard` with declaration.
- [x] `protocol/fixtures/*.json`, `protocol/README.md` -- fixtures from the Code Map; a README section « Contre, surcontre et belote (epic 3, entrée 4) »; update the `game` and `legalActions` shapes and the refusal codes.
- [x] `server/src/test/.../FixturesRoundTripTest.java`, `GameWebSocketTest.java`, `TableActorTest.java` -- fixture map; a doubled then redoubled deal through the actor reaching `REDOUBLED`; a WS refusal `ILLEGAL_DECLARATION`.
- [x] `client/src/protocol.ts`, `protocol.test.ts` -- types, parsers, fixture maps.
- [x] `client/src/labels.ts`, `client/src/screens/GameScreen.tsx`, `client/src/styles.css` -- Contrer / Surcontrer in the bid panel; « contré par X » in the bids and the contract level in the header; one button per declaring legal action (« Belote — R♥ », « Rebelote — D♥ ») above the hand, while tapping the card plays it plain; a « Belote » / « Belote-rebelote » mark beside the declaring seat's name, from `declarations`.

**Acceptance Criteria:**
- Given four isolated browser contexts on `docker compose up`, when a deal is doubled then redoubled, then all four see « surcontré » in the contract and the deal score uses the redoubled line.
- Given a seat holding the trump king and queen, when it plays them with the Belote then Rebelote buttons, then all four see the declaration mark after the rebelote, and the deal score shows 20 belote points for that team when FR-15 lets it keep them.
- Given a 360 px wide viewport, when the bid panel shows Passer, Contrer and the bids, or the hand shows the Belote button, then nothing overflows horizontally and every button can be tapped.

## Implementation Notes

- Fixtures: the Code Map's two view fixtures each asked for states that cannot coexist in one real view (`double` and `redouble` legal together; a declaring legal action and both declarations). They are split into four realistic views of one deal (dealer S, S bids 160♥, W doubles, S redoubles, S plays KH belote then QH rebelote): `table-view-double-offered.json`, `table-view-doubled.json`, `table-view-belote.json`, `table-view-rebelote.json`.
- `GameWebSocketTest`: `awaitForcedMove` and `Client.pushBack` are removed. A trump king or queen that may be declared now comes twice in `legalActions`, so a single legal action is always forced.
- Added `TableViewsTest` (orchestrator, after the implementer): doubles, redoubles and declared cards map to the wire, and the game carries `declarations` and a declared `lastMove` (matrix rows Belote and Rebelote).
- The seat mark reads « Belote-rebelote » after both declarations, otherwise the one declared (« Belote », or « Rebelote » when only the rebelote was declared).

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0, medium 0, low 3, false 1, maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---|---|---|---|
| 1 | `styles.css`: the new rules sit between the « Eight cards always fit » comment and `.hand`, so the comment describes the wrong rule | low | patch | Confirmed in the diff. Fix: move the new block above the comment. |
| 2 | `GameScreen.tsx` `Bids`: the bid lines use seat names, the « contré par » line uses the pseudo | low | patch | Confirmed: `SEAT_NAMES[bid.seat]` vs `pseudo(game.doubler)` in the same `<ol>`. Fix: `SEAT_NAMES`, drop the `pseudo` prop. |
| 3 | Acceptance criteria 1–3 (four browsers, 360 px) have no recorded run | false | reject | Not a code defect: these are the plan's manual checks, handed to the human at presentation. The reviewer found the code paths correct. |
| 4 | `"declaration": null` is accepted by the server as a plain play but refused by the client parser | low | reject | Real but unreachable: the server never emits `null` (`NON_NULL`), and the README says the field is absent. A fix would add a branch to a parser no client message reaches. |

## Design Notes

The engine offers a declaring trump king or queen twice: plain and declared. Both now go on the wire, so the client shows the card (plain) and a separate button (declared). A button label names the declaration and the card, never computes it.

`declarations` is a separate list rather than a change to `recent.belote`, so existing clients keep their meaning. On the wire it is always present, `[]` when empty:

```json
"declarations": [{ "seat": "S", "declaration": "BELOTE" }, { "seat": "S", "declaration": "REBELOTE" }]
"legalActions": [{ "kind": "playCard", "card": "KH" }, { "kind": "playCard", "card": "KH", "declaration": "BELOTE" }]
```

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, LayeringTest included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success

**Manual checks:**
- Four isolated browser contexts on https://localhost play a doubled then redoubled deal, and a deal with belote-rebelote declared, one of them at 360 px.

## Code Review

### 2026-12-13

**Code review complete.** 0 `decision-needed` (1 résolu : rejeté), 4 `patch`, 0 `defer`, 12 rejected. Lenses: blind-hunter, edge-case-hunter, verification-gap, intent-alignment (none failed).

- [x] [Review][Patch] Aucun test WebSocket ne montre un contre, un surcontre ou une carte annoncée acceptés par une vraie table : les branches `DoubleBid`, `RedoubleBid` et `PlayCard` avec `declaration` de `onCommand` ne sont vérifiées que contre une table inconnue [server/src/main/java/belote/adapters/ws/GameWebSocketHandler.java:206]
- [x] [Review][Patch] Le client ne teste ni les libellés (`declarationMark`, `levelText`, `declarationButtonText`, `actionText` des nouvelles actions) ni la commande envoyée pour une action annoncée : sortir de `GameScreen.send` la construction de la commande dans une fonction pure, et tester les deux [client/src/screens/GameScreen.tsx:84]
- [x] [Review][Patch] Le README dit « Un contre ou un surcontre non offert est `ILLEGAL_BID` », mais pendant le jeu le moteur répond `WRONG_PHASE` [protocol/README.md:154]
- [x] [Review][Patch] La Javadoc de `PlayerView` `@param declarations` se termine par une phrase coupée (« once the rebelote is ») [server/src/main/java/belote/domain/PlayerView.java:17]

**Patches appliqués (2026-12-13) :**
- La donne de `GameWebSocketTest.fourConnections…` contre la première enchère puis la surcontre, et joue annoncée toute carte offerte annoncée, le tout par le JSON du protocole. Le test vérifie `lastMove.action`, `doubler`, les deux sièges contrés dans `toAct`, le contrat `REDOUBLED`, et `declarations`. Une carte annoncée dépend de la donne, aussi n'est-elle vérifiée que si la donne en offre une. Le test passe sur trois donnes au hasard et échoue si `RedoubleBid` est traduit en `Action.Double`.
- `client/src/actionCommand.ts` (`commandFor`) construit la commande d'une action légale ; `GameScreen` s'en sert. Tests : `actionCommand.test.ts` et `labels.test.ts`.
- Le README précise `WRONG_PHASE` pendant le jeu, et la phrase de la Javadoc de `PlayerView` est complétée.
- `mvn -q verify`, `npm test` (229), `typecheck` et `build` passent.

**Rejected**
- decision (humain, 2026-12-13) — Une belote perdue d'un clic : laissé tel quel. Annoncer est un choix du joueur, et le bouton « Belote — R♥ » est visible au-dessus de la main.
- false — Le détail de la donne ne montrerait pas le niveau du contrat : son titre `lineText` le dit déjà (« Contrat contré réussi », « Contrat surcontré chuté »).
- false — `assertDeclarationRefusals` serait instable si le chrono jouait entre l'envoi et la lecture : le chrono vaut `Timing.TURN_MS` (15 s) et le refus arrive tout de suite.
- false — Le test de la table ne vérifierait pas que le preneur peut aussi surcontrer : la règle est celle du moteur, couverte par `DoubleAndCapotTest`.
- false — Le test WebSocket supposerait à tort qu'une action seule est toujours forcée : `Engine.forcedSeat` compte `legalActions`, où une carte annonçable apparaît deux fois.
- low — `"declaration": null` ferait rejeter la vue par le client : déjà rejeté à la passe 1, le serveur n'émet jamais `null` (`NON_NULL`).
- low — `assertDeclarationRefusals` ne vérifie pas que les trois autres ne reçoivent pas de vue : `reject` ne fait qu'appeler `sink.rejected`, sans aucune diffusion.
- low — Le joueur qui a surcontré n'est jamais nommé, et celui qui a contré ne l'est plus pendant le jeu : il faudrait ajouter de l'interface, pour un manque mineur.
- low — La conversion `Declaration.valueOf(...)` est écrite dans `GameWebSocketHandler` et non dans un helper de `TableViews` : aucun tort concret.
- low — `recent.belote` fait doublon avec `declarations` : le retirer touche le protocole et les fixtures. À voir au refactor sweep (3.10).
- low — Pas de fixture pour la vue du camp qui a contré : la forme est la même que celle des autres vues, déjà couverte.
- low — L'intention « who declared » se lit de deux façons (qui a contré, qui a annoncé) : le diff couvre les deux.
