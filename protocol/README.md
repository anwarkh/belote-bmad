# Protocole — fixtures canoniques

Contrat partagé entre le serveur (`server/`), le client (`client/`) et, plus tard, les robots (AD-6).
Chaque fichier de `fixtures/` est un exemple canonique d'un message. Les tests Java et TypeScript
relisent ces fichiers depuis le disque : il n'existe aucune copie. **Un message absent des fixtures n'existe pas.**

Tous les messages sont des objets JSON `{ "type": "...", ... }` échangés sur la WebSocket `/ws`.
Les identifiants du protocole sont en anglais.

## Messages

| Fixture | Sens | Forme |
| --- | --- | --- |
| `hello.json` | client → serveur | `{ type: "hello", pseudo, sessionToken?, watchSeats: Seat[] }` — sans jeton (première visite) |
| `hello-with-token.json` | client → serveur | `hello` présentant un `sessionToken` déjà émis |
| `ping.json` | client ↔ serveur | `{ type: "ping" }` — battement (AD-9), aucune réponse attendue |
| `welcome.json` | serveur → client | `{ type: "welcome", sessionToken }` |
| `rejected.json` | serveur → client | `{ type: "rejected", cmdId?, code }` — `cmdId` est absent quand le message refusé n'en portait pas (ex. `hello`) |

- `Seat` vaut `"N" | "E" | "S" | "W"`.
- `sessionToken` est une chaîne opaque aléatoire en base64url, sans remplissage (AD-7).
- `code` est en `SCREAMING_SNAKE`. Code défini à ce stade : `BAD_MESSAGE` (JSON illisible ou `type` inconnu).

## Comportement provisoire (tracer bullet)

Le serveur actuel est sans état : un `hello` sans jeton reçoit un jeton neuf, un `hello` avec jeton reçoit
ce même jeton en écho. Les sessions, l'unicité des pseudos et la présence arrivent avec la story 5.
