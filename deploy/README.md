# Déploiement

L'application tourne en conteneurs Docker, avec le même `compose.yaml` en local et en production (NFR-8). Sa configuration passe uniquement par `ADMIN_SECRET`, `DB_PATH` et `PUBLIC_HOST`, et l'image ne contient ni secret ni code propre à l'hébergeur (NFR-10).

`deploy/deploy.sh` déploie la révision commitée depuis le poste de l'auteur. La procédure pas à pas est conservée dans `deploy/private/`.

## Hébergement

L'hébergement de production est choisi et le serveur est préparé (entrée 1.1). Les détails (hébergeur, offre, nom d'hôte, accès et préparation du serveur) ne sont pas versionnés : ils sont conservés par l'auteur dans `deploy/private/`, que `.gitignore` exclut.

Le serveur doit fournir :
- Docker Engine et Docker Compose v5 ;
- un accès d'administration réservé à l'auteur ;
- un pare-feu qui n'ouvre que ce dont Caddy a besoin pour servir l'application en HTTPS.

Dans `compose.yaml`, seul Caddy publie des ports. Docker écrit ses propres règles de pare-feu : ne publier aucun autre port.

**Changer de nom d'hôte ou passer à un domaine.** Faire pointer le nom vers le serveur, changer `PUBLIC_HOST` sur le serveur et redéployer. Aucune modification de code.
