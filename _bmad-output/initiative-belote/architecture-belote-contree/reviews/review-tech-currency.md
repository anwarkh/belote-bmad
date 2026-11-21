# Revue — actualité technologique de la stack

- **Document revu :** `architecture-belote-contree.md` (spine, statut `draft`, 2026-11-21). Le spine n'a pas été modifié.
- **Date de vérification :** 2026-11-21. Toutes les affirmations ci-dessous ont été vérifiées en ligne. Les sources sont citées sous chaque point.
- **Lentille :** les versions existent-elles, sont-elles à jour et compatibles entre elles ? Les décisions techniques affirmées sans preuve tiennent-elles ?

## Verdict

**Accepter, avec corrections avant le gel du spine.** Toutes les technologies citées existent, et aucune n'est incompatible avec une autre de façon bloquante. Il faut cependant corriger plusieurs points :

- deux versions sont déjà dépassées (sqlite-jdbc, et Spring Boot depuis le 19/11) ;
- un libellé est périmé (« Docker Compose v2 ») ;
- TypeScript 7.0 a une limite d'outillage réelle (typescript-eslint) qu'il faut traiter explicitement ;
- deux décisions affirmées de mémoire, la concurrence SQLite et le VPS ≤ 10 €/mois avec ≥ 2 Go, sont fragiles ou non démontrées en novembre 2026.

## Tableau de synthèse

| Ligne du Stack | Statut | Constat | Action proposée |
| --- | --- | --- | --- |
| Java 25 LTS | ✅ Confirmé | Java 25 est LTS (GA sept. 2025, Premier Support Oracle jusqu'en sept. 2030). Le prochain LTS est Java 29 (sept. 2027). | Aucune |
| Spring Boot 4.1.x | ⚠️ Dépassé | **4.2.0 est GA depuis le 19/11/2026.** 4.1.3 est sortie le 20/11/2026. La 4.1.x reste supportée en OSS jusqu'au 31/07/2027. Les deux branches sont compatibles Java 25. | Passer à **4.2.x** pour un projet neuf, ou justifier le choix de 4.1.x |
| WebSocket brute sans STOMP | ✅ Confirmé, avec réserve | `spring-boot-starter-websocket` + `@EnableWebSocket` + `TextWebSocketHandler` fonctionne sans STOMP. **Réserve :** les envois concurrents sur une même session sont interdits (voir I-6). | Ajouter une règle d'envoi sérialisé |
| sqlite-jdbc 3.53.2.x | ⚠️ Dépassé | 3.53.2.0 (04/06) et 3.53.2.1 (27/07) existent. Des versions plus récentes sont sorties depuis : **3.53.4.0 (26/08)** et **3.54.1.0 (29/10/2026)**. | Passer à **3.54.1.x**, ou écrire « dernière 3.5x » |
| JUnit 5, version gérée par Boot | ⚠️ Non vérifié / probablement faux | La gamme Spring Boot 4.x gère JUnit **6** (Jupiter 6), pas JUnit 5. Je n'ai pas pu consulter la page des versions de dépendances pendant cette revue. | Vérifier l'annexe « dependency versions » de 4.2. Probablement écrire « JUnit (Jupiter) 6, géré par Boot » |
| React 19.3 | ✅ Confirmé | Sortie le 09/09/2026. Mise à jour mineure, sans rupture. | Aucune |
| Vite 8 | ✅ Confirmé | Vite 8 stable depuis le 12/03/2026. La dernière version est **8.3.7**. Le bundler est Rolldown, `@vitejs/plugin-react` v6 utilise Oxc. | Préciser « 8.3.x » |
| TypeScript 7.0 | ⚠️ Compatible sous conditions | TS 7.0 est GA (08/07/2026), **sans API programmatique**. Vite n'en a pas besoin. **typescript-eslint, lui, est incompatible avec TS 7.** TS 7.1, qui rétablit une API, est en bêta. Sa sortie stable est annoncée vers le 24/11/2026, sans confirmation officielle. | Voir I-3 |
| Node.js 26 LTS | ✅ Confirmé | Passé en LTS le 28/10/2026 (26.13.0, « Lithium »), maintenu jusqu'en avril 2029. Réserve pour les robots : voir I-7. | Aucune |
| Caddy 2.11.x | ✅ Confirmé, avec réserves | La dernière version est **2.11.9** (05/11/2026). Il n'existe pas de 2.12. Le TLS automatique et le proxy WebSocket sont natifs. Deux réserves : les versions 2.11.6 et 2.11.7 ont des régressions de flux, et un rechargement de configuration ferme les WebSockets (voir I-5). | Préciser « ≥ 2.11.8 » et ajouter `stream_close_delay` |
| Docker Compose v2 | ⚠️ Libellé périmé | Compose est passé directement de la v2 à la **v5** (numéro 3 sauté pour éviter la confusion avec les anciens formats de fichier). La dernière version est **v5.8.0** (17/11/2026). Fonctionnellement identique à la v2 pour l'usage visé. | Écrire « Docker Compose v5.x (plugin `docker compose`) » |

## Constats détaillés

### I-1 — Spring Boot 4.1.x n'est plus la dernière ligne (moyen)

Spring Boot 4.2.0 est GA depuis le 19/11/2026, soit deux jours avant la rédaction du spine. La 4.1.x reste un choix défendable : elle est supportée en OSS jusqu'au 31/07/2027 et sa 4.1.3 est sortie le 20/11. Mais pour un projet qui démarre, partir sur 4.1 impose une montée de version mineure dans environ huit mois. La 4.2 exige au minimum Java 17 et est compatible jusqu'à Java 26 (milestone M1), donc Java 25 ne pose pas de problème. La page « system requirements » de 4.1.3 annonce une compatibilité jusqu'à Java 27.

- https://spring.io/blog/category/releases (4.2.0 le 19/11/2026, 4.1.3 et 4.0.10 le 20/11/2026)
- https://docs.spring.io/spring-boot/4.1/system-requirements.html (« requires at least Java 17 and is compatible with versions up to and including Java 27 »)
- https://docs.spring.io/spring-boot/4.2/system-requirements.html
- https://ecorpit.com/spring-boot-4-1-end-of-support-2027/ et https://eosl.date/eol/product/spring-boot/ (fin de l'OSS 4.1 le 31/07/2027, source secondaire)
- https://spring.io/blog/2026/06/10/spring-boot-4/ (GA 4.1.0)

### I-2 — sqlite-jdbc 3.53.2.x est déjà dépassé (faible)

Releases xerial : 3.53.0.0 (14/04), 3.53.1.0 (06/05), 3.53.2.0 (04/06), 3.53.2.1 (27/07), 3.53.4.0 (26/08), **3.54.1.0 (29/10/2026)**. Une note utile : la ligne 3.53 de SQLite corrige un bug de corruption lié à la réinitialisation du WAL (« WAL-reset »). Les versions 3.53 et suivantes sont donc souhaitables, d'autant que le WAL est recommandé en I-4.

- https://github.com/xerial/sqlite-jdbc/releases
- https://sqlite.org/releaselog/3_53_0.html

### I-3 — TypeScript 7.0 : Vite fonctionne, une partie de l'outillage non (élevé)

La question posée était : Vite 8 et l'outillage React fonctionnent-ils avec TS 7, qui n'a pas d'API programmatique ?

- **Vite 8 : oui.** Vite ne fait que transpiler, avec Oxc, et n'effectue **aucune** vérification de types. Il n'appelle donc pas l'API du compilateur. La vérification se fait à part, avec `tsc --noEmit`, ce que la CLI de TS 7 sait faire. Il faut activer `isolatedModules: true`.
- **`@vitejs/plugin-react` v6 : oui.** Il s'appuie sur Oxc, Babel n'est plus une dépendance, et il ne dépend pas de l'API TypeScript.
- **typescript-eslint : non.** Sa plage de dépendances pairs est `>=4.8.4 <6.1.0`. Une installation forcée plante au chargement (`Cannot read properties of undefined (reading 'Cjs')`). Les mainteneurs ont fermé le ticket : il n'y a pas de support de TS 7 tant qu'il n'existe pas d'API TS 7, et ils recommandent TS 6 côte à côte. Le support de TS 7.1 est projeté vers le T1 2027, ce qui reste une estimation.
- **Plugins du serveur de langage et autres outils qui embarquent le compilateur** (vite-plugin-checker, ts-morph, plugins d'éditeur) : non, ils restent sur 6.0 selon l'annonce officielle.
- **Contournement officiel :** des alias npm. `typescript` pointe sur `npm:@typescript/typescript6@^6.0.2`, qui fournit les outils et l'exécutable `tsc6`. `@typescript/native` pointe sur `npm:typescript@^7.0.2`, et `npx tsc` lance alors TS 7. Autre option : Oxlint, dont le lint typé (tsgolint) suit TS 7.
- **TS 7.1** rétablit une API (`typescript/sync`, `typescript/async`). Elle est en bêta, et sa sortie stable est **annoncée vers le 24/11/2026**, une date que je n'ai pas pu confirmer de source officielle.

**Action proposée :** écrire dans la Stack « TypeScript 7.x (CLI `tsc` pour la vérification) + `@typescript/typescript6` en alias pour l'outillage qui a besoin de l'API », ou choisir explicitement Oxlint plutôt que typescript-eslint. Sans cette précision, la première story de mise en place du client ou des robots butera sur `npm ci` dès que l'on ajoute ESLint typé.

- https://devblogs.microsoft.com/typescript/announcing-typescript-7-0/
- https://devblogs.microsoft.com/typescript/announcing-typescript-7-1-beta/
- https://infoq.com/news/2026/11/typescript-7-1-beta
- https://byteiota.com/typescript-71-beta-stable-api-vue-svelte-astro/ (calendrier RC et version stable, source secondaire)
- https://github.com/typescript-eslint/typescript-eslint/issues/12518
- https://vite.dev/guide/features (« Vite only performs transpilation on .ts files and does NOT perform type checking »)
- https://vite.dev/blog/announcing-vite8
- https://vite.dev/releases.html (8.3.7)
- https://voidzero.dev/posts/whats-new-jul-2026 (Oxlint / tsgolint avec TS 7)

### I-4 — SQLite : un seul écrivain, plusieurs acteurs qui écrivent (élevé, décision affirmée de mémoire)

AD-3 fait écrire **chaque** `TableActor` dans SQLite, de façon synchrone avant chaque diffusion, et chaque acteur incrémente aussi le compteur FR-45. Or SQLite n'accepte **qu'un seul écrivain à la fois**, même en mode WAL (« there can only be one writer at a time »). Plusieurs acteurs sur des threads distincts produiront donc des `SQLITE_BUSY` si rien n'est prévu. Le spine ne dit rien de :

1. **Le mode journal.** Le WAL n'est pas mentionné. Sans lui, en mode journal de rollback, les lecteurs bloquent aussi l'écrivain.
2. **L'attente sur verrou.** Ni `busy_timeout` ni stratégie de nouvelle tentative ne sont prévus. Le WAL n'élimine pas `SQLITE_BUSY`, et la doc précise que « applications should be prepared ».
3. **Le modèle de connexion.** Il faut choisir entre une connexion d'écriture unique partagée, sérialisée par un exécuteur, et un pool HikariCP. Avec un pool et plusieurs écrivains, la contention est garantie.
4. **La durabilité.** En WAL, `synchronous=NORMAL` survit à un crash de l'application mais **peut perdre la dernière transaction en cas de coupure de courant ou de crash système**. Il faut `FULL` pour respecter strictement la promesse « écrit avant diffusion » d'AD-3 face à un crash de l'hôte.
5. **Le volume Docker.** Le WAL exige que tous les accès se fassent depuis le même hôte et ne fonctionne pas sur un système de fichiers réseau. Les fichiers `-wal` et `-shm` doivent être dans le même répertoire que `belote.db`. Il faut donc monter le **répertoire** en volume local, pas le seul fichier.
6. **Le checkpoint.** L'auto-checkpoint est passif, toutes les 1000 pages. Des lectures longues, par exemple la page `/admin` ou une restauration, peuvent faire grossir le WAL sans limite. sqlite-jdbc 3.53+ expose `wal_autocheckpoint` dans `SQLiteConfig`.

Au volume du MVP (quelques dizaines de tables, une écriture par coup), un écrivain unique en WAL tient largement la charge. Le problème est la **règle manquante**, pas la capacité. **Action proposée :** ajouter une règle à AD-3 du type « SQLite en WAL, `busy_timeout` ≥ 5 s, une seule connexion d'écriture dont les appels sont sérialisés (ou pool de taille 1), `synchronous` choisi explicitement, volume = répertoire local ».

- https://sqlite.org/wal.html
- https://sqlite.org/pragma.html (synchronous, busy_timeout)
- https://sqlite.org/releaselog/3_53_0.html
- https://codeberg.org/buriedincode/Kraken/pulls/118 (journal des changements de sqlite-jdbc 3.53.0.0 : `wal_autocheckpoint` ajouté à SQLiteConfig)

### I-5 — Caddy : version minimale et coupure des WebSockets au rechargement (moyen)

- Caddy 2.11.x existe. La première version publiée est **2.11.1**, car la publication de 2.11.0 a échoué. La dernière est **2.11.9** (05/11/2026), et il n'y a pas de 2.12. Le TLS automatique est natif, et `reverse_proxy` gère la mise à niveau WebSocket sans configuration.
- La version **2.11.6** a introduit des régressions de flux : flux HTTP/1.1 coupés 60 s après la lecture du corps, flux HTTP/2 réinitialisés après 1 min d'inactivité en écriture. Elles ont été corrigées en 2.11.7, puis 2.11.8 a apporté des correctifs et du durcissement de sécurité. Ces régressions ne visent pas explicitement les WebSockets, mais une connexion `/wss` qui dure toute une partie y est exposée par nature. 2.11.2 a aussi corrigé deux CVE.
- **Par défaut, Caddy ferme toutes les WebSockets à chaque rechargement de configuration.** Avec AD-9, cela provoque une déconnexion de tous les sièges à chaque redéploiement de la configuration, puis la pause de 20 s. Il faut `stream_close_delay` (par exemple `5m`) dans le `Caddyfile`. Il faut aussi éviter `stream_timeout` court, qui est sans limite par défaut.

**Action proposée :** écrire « Caddy ≥ 2.11.8 (dernière 2.11.9) » et ajouter `stream_close_delay` à la graine `deploy/`.

- https://github.com/caddyserver/caddy/releases
- https://caddyserver.com/docs/caddyfile/directives/reverse_proxy
- https://newreleases.io/project/github/caddyserver/caddy/release/v2.11.7
- https://newreleases.io/project/github/caddyserver/caddy/release/v2.11.8
- https://linuxiac.com/caddy-2-11-1-web-server-released-with-automatic-ech-key-rotation/
- https://caddy.community/t/new-2-11-versions-tagged-but-not-as-releases/33496

### I-6 — Envois concurrents sur une même WebSocket (moyen, non couvert par le spine)

Spring indique que la session WebSocket standard (JSR-356) **n'accepte pas d'envois concurrents** : l'application doit les synchroniser, par exemple avec `ConcurrentWebSocketSessionDecorator`. Dans ce design, trois sources écrivent sur la même session depuis des threads différents :

- un `TableActor` (`tableView`) ;
- le `LobbyActor` (`lobbyView`) ;
- le battement d'AD-9 (`ping` toutes les 1 s).

Sans décorateur ni file d'envoi par session, on obtiendra des `IllegalStateException` (« TEXT_PARTIAL_WRITING ») intermittentes. **Action proposée :** une règle dans `adapters.ws` : chaque session est enveloppée dans `ConcurrentWebSocketSessionDecorator` avec des limites de temps et de tampon. Autre point à noter : la vérification d'origine par défaut est « same-origin ». Derrière Caddy, il faut configurer `setAllowedOrigins` à partir de `PUBLIC_HOST`.

- https://docs.spring.io/spring-framework/reference/web/websocket/server.html
- https://docs.spring.io/spring-boot/4.1/reference/messaging/websockets.html

### I-7 — Node.js 26 LTS : confirmé, mais attention au TypeScript natif pour les robots (faible)

Node 26 est LTS depuis le 28/10/2026 et maintenu jusqu'à fin avril 2029. Si les robots sont exécutés directement en `.ts` (suppression des types native, stable et activée par défaut), il faut savoir que :

- **les `enum`, les `namespace` avec du code, les propriétés de paramètres et les décorateurs ne passent pas** ;
- `tsconfig.json` est ignoré (pas de `paths`) ;
- **`--experimental-transform-types` a été supprimé en v26.0.0.**

Les types partagés du protocole (AD-6) doivent donc éviter les `enum` et utiliser des unions de littéraux, sinon il faut une étape de build. À noter aussi : Vite 8 exige Node 20.19+ ou 22.12+, donc Node 26 convient.

- https://nodejs.org/en/blog/release/v26.0.0
- https://nodejs.org/api/typescript.html
- https://www.devx.com/coding/nodejs-26-lts-new-features-release-date/ (date du passage en LTS, source secondaire)

### I-8 — « Docker Compose v2 » est un libellé périmé (faible)

Docker a publié Compose **v5** en 2025 (numéro 3 sauté). La v5 est fonctionnellement identique à la v2, avec un SDK Go en plus. La dernière version est v5.8.0 (17/11/2026). « v2, version courante de l'hôte » est contradictoire : la version courante d'un hôte à jour est une v5. Le format `compose.yaml` (Compose Specification) n'a pas changé.

- https://docs.docker.com/compose/intro/history/
- https://github.com/docker/compose/releases
- https://newreleases.io/project/github/docker/compose/release/v5.0.0

### I-9 — VPS ≤ 10 €/mois avec ≥ 2 Go de RAM : hypothèse fragile en 2026 (élevé, décision affirmée de mémoire)

La section Deferred affirme que « tout VPS d'au moins 2 Go de RAM à 10 €/mois ou moins » convient, comme si l'offre était abondante. Or la pénurie de RAM de 2026 a fortement changé le marché :

- **Hetzner :** hausses le 01/04/2026 et le 15/06/2026. Le CX23 (2 vCPU, 4 Go) passe à 5,49 € HT hors IPv4. Surtout, les offres « cost-optimized » (CX23 à CX53, CAX11 à CAX41) étaient **impossibles à commander** (bouton « Create » désactivé) à chaque vérification du 02/09 au 20/10/2026, selon une source secondaire. Une notice « Limited availability of cloud instances » est en ligne depuis le 26/06. L'alternative commandable citée, CPX22, coûte environ 19,49 à 19,99 €/mois, **au-dessus du budget**.
- **OVHcloud :** deux hausses en 2026, attribuées à la RAM et au SSD, dont environ +20 % sur les petites instances pour les nouveaux clients depuis septembre 2026. Le VPS-1 de la gamme « 2027 » (2 vCores, 4 Go) est affiché à partir d'environ 3,81 € HT sur le site irlandais. Ce prix est à confirmer sur le site français, qui n'a pas pu être lu.
- **Scaleway** a aussi annoncé des hausses.

**Conclusion :** une offre ≤ 10 €/mois avec ≥ 2 Go **existe probablement encore** (OVH VPS-1), mais rien ne garantit sa disponibilité ni la stabilité de son prix d'ici le déploiement. L'expression « tout VPS convient » n'est pas démontrée. **Action proposée :** ne pas reporter entièrement le choix. Valider dès maintenant **une** offre commandable et son prix TTC, IPv4 compris, et prévoir un plan B ARM (Ampere / CAX) en vérifiant que les images Docker sont multi-architectures (`eclipse-temurin:25`, `caddy:2.11`). Par ailleurs, 2 Go suffisent pour une JVM Spring Boot avec Caddy si le tas est borné (`-XX:MaxRAMPercentage` ou `-Xmx`). Cette règle de déploiement est à ajouter, car la JVM ne doit pas tout prendre en conteneur.

- https://docs.hetzner.com/general/infrastructure-and-availability/price-adjustment/ (l'URL a renvoyé une 404 lors de la vérification ; les citations proviennent des sources ci-dessous)
- https://www.tomshardware.com/tech-industry/hetzner-to-raise-prices-by-up-to-37-percent-from-april-1
- https://heise.de/-11333037
- https://www.bitdoze.com/de/hetzner-cloud-guenstige-tarife/ (indisponibilité du 02/09 au 20/10/2026)
- https://www.bitdoze.com/hetzner-cloud-cost-optimized-plans/
- https://www.hetzner.com/cloud/cost-optimized/
- https://us.ovhcloud.com/resources/blog/cloud-infrastructure-pricing-in-2026/
- https://www.macg.co/services/2026/08/rampocalypse-ovhcloud-contraint-daugmenter-de-nouveau-ses-prix-jusqua-87-cette-fois-310315
- https://www.ovhcloud.com/en-ie/vps/vps-2gb/
- https://next.ink/235675/encore-des-hausses-de-prix-chez-ovhcloud-et-scaleway-jusqua-600/
- https://digitiz.fr/hausse-prix-vps-2026/

### I-10 — Java 25 LTS : confirmé (info)

Java 25 est LTS (sept. 2025), avec Premier Support jusqu'en sept. 2030 et Extended Support jusqu'en sept. 2033. L'Oracle JDK 25 est sous licence d'usage libre jusqu'aux mises à jour de sept. 2028. Les versions 4.1.x et 4.2.x de Spring Boot le supportent. Le cache AOT de Spring Boot 4.1 exige Java 25, ce qui est un bonus.

- https://www.oracle.com/java/technologies/java-se-support-roadmap.html
- https://infoq.com/news/2026/06/spring-boot-4-1

### I-11 — React 19.3 : confirmé (info)

Sortie le 09/09/2026. View Transitions et Fragment Refs deviennent stables, sans rupture. Selon InfoQ, la nouvelle API `browser()` serait encore réservée au canal Canary. Elle n'est pas nécessaire ici.

- https://react.dev/blog/2026/09/09/react-19-3
- https://www.infoq.com/news/2026/10/react-19-3-browser-api/

## Points non confirmés

- **JUnit 5 contre JUnit 6** dans la gestion de dépendances de Spring Boot 4.x : la page de l'annexe n'a pas été consultée pendant cette revue.
- **La date stable de TS 7.1** (24/11/2026) : elle ne vient que de sources secondaires.
- **La disponibilité de Hetzner CX23 en novembre 2026 :** la dernière observation datée remonte au 20/10/2026.
- **Le prix TTC du VPS-1 OVH sur ovhcloud.com/fr :** la page n'a pas pu être lue.

## Corrections suggérées pour la table Stack

| Name | Version suggérée |
| --- | --- |
| Java (JDK, LTS) | 25 |
| Spring Boot (web + WebSocket brute, sans STOMP) | 4.2.x (ou 4.1.x justifié, OSS jusqu'au 31/07/2027) |
| sqlite-jdbc (org.xerial) | 3.54.1.x |
| JUnit | Jupiter, version gérée par Spring Boot (vérifier : 6.x) |
| React | 19.3 |
| Vite / @vitejs/plugin-react | 8.3.x / 6.x |
| TypeScript | 7.x pour `tsc --noEmit`, + `@typescript/typescript6` en alias pour l'outillage qui utilise l'API (ou Oxlint) ; réévaluer à la sortie de 7.1 |
| Node.js | 26 LTS |
| Caddy | ≥ 2.11.8 (dernière 2.11.9), `stream_close_delay` configuré |
| Docker Engine + Docker Compose | Compose v5.x (plugin `docker compose`) |
