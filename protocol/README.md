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
| `rejected-pseudo-taken.json` | serveur → client | `rejected` d'un `hello` dont le pseudo est déjà tenu par une autre session (`PSEUDO_TAKEN`) |

- `Seat` vaut `"N" | "E" | "S" | "W"`.
- `sessionToken` est une chaîne opaque aléatoire en base64url, sans remplissage (AD-7).
- `code` est en `SCREAMING_SNAKE`. Codes définis à ce stade :
  - `BAD_MESSAGE` : JSON illisible, `type` inconnu, message autre que `ping` avant `hello`, ou second `hello` ;
  - `PSEUDO_TAKEN` : le pseudo du `hello` est tenu par une autre session (comparaison sans casse, espaces de bord retirés).

## Sessions et présence (story 5)

- **Premier message :** tout message autre que `ping` avant `hello` reçoit `rejected BAD_MESSAGE`, de même qu'un
  second `hello` sur la même connexion. Après un `rejected PSEUDO_TAKEN`, la connexion reste ouverte et un nouveau
  `hello` est permis.
- **Jeton connu :** il l'emporte. La session garde son propre pseudo, celui du `hello` est ignoré, et `welcome` renvoie
  le même jeton. Plusieurs connexions d'une même session peuvent coexister.
- **Jeton inconnu** (par exemple après un redémarrage) : si le pseudo est libre, la session est recréée avec ce jeton ;
  sinon `rejected PSEUDO_TAKEN`. Sans jeton, un pseudo libre reçoit un jeton neuf.
- **Pseudos :** comparés sans casse, en forme Unicode NFC, après retrait des espaces de bord ; la session garde le pseudo tel que saisi
  (sans ces espaces). Un pseudo vide reçoit `rejected BAD_MESSAGE`.
- **Battement :** le serveur envoie `ping` toutes les 1 s. Une connexion silencieuse 4 s est fermée par le serveur.
- **Expiration :** une session sans connexion vivante expire après 60 s (`SESSION_TTL_MS`) et libère son pseudo.
  Une reconnexion avec le jeton avant l'échéance annule l'expiration.
- **Frontière réseau :** la poignée de main est refusée (403) si l'en-tête `Origin` est absent ou si son hôte n'est pas
  `PUBLIC_HOST`. Un message texte de plus de 4 096 caractères ferme la connexion avec le code 1009.
