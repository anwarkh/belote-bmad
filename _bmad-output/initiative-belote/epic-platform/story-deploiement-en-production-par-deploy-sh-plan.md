---
title: 'Déploiement en production par deploy.sh'
type: 'feature'
ticket: '3'
created: '2026-12-13'
status: 'draft'
baseline_revision: 'f9a693bfdc89da5f080bd66314f88cec45edbabb'
route: 'full'
route_source: 'auto'
risk: 'high'
review: ''
review_source: ''
lenses_ran: []
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The server is prepared (entry 1) and the stack runs locally (entry 2), but nothing puts it online: there is no `deploy.sh`, and the compose file has no restart policy, healthcheck, log rotation or shutdown budget. Caddy also closes every WebSocket on a config reload, which would disconnect every seat (AD-9).

**Approach:** One `deploy/deploy.sh` that builds the image on the server and starts the same `compose.yaml` used locally (NFR-8, NFR-9), plus the operations settings of the Structural Seed in that compose file and `stream_close_delay` in the one Caddyfile. Configuration stays in `ADMIN_SECRET`, `DB_PATH`, `PUBLIC_HOST` (NFR-10).

**Decisions (2026-12-13, author):**
- `deploy.sh` runs on the author's machine. It sends the committed revision (`git archive HEAD`) over SSH and builds and starts the stack on the server. The server needs no GitHub access. The SSH target comes from a variable set in `deploy/private/`, never from a tracked file.
- The step-by-step procedure lives only in `deploy/private/` (ignored by git). `deploy/README.md` only says that `deploy.sh` exists and that the procedure is kept there.
- The plan is kept whole despite its size: one goal, and its parts do not ship separately.

## Boundaries & Constraints

**Always:** the same `compose.yaml` and `Caddyfile` serve local and production; production values come from an env file kept on the server, outside the repo and the image, created once by the author; `deploy.sh` refuses to deploy when its SSH target is unset, or when the server's env file is missing, lacks `ADMIN_SECRET`, or has `PUBLIC_HOST` empty or `localhost`; it deploys only committed code and warns when the working tree is dirty; it runs under Git Bash on the author's Windows machine as well as on Linux; `*.sh` files are always LF; the remote source tree is replaced atomically (upload to a temporary folder, then `mv`), and a remote folder that is empty or `/` is refused; the server's env file sits outside the source tree (beside it, never inside the build context); `ssh` runs with `BatchMode=yes` and host-key checking left on; a redeploy keeps the `data` volume; scripts are POSIX-safe (`set -eu`), idempotent, and print what they do.

**Never:** a host name, IP, user, port list, SSH command with real values, or secret in any tracked file (everything specific stays in `deploy/private/`, ignored by git); CI/CD or infrastructure as code (spec non-goals); changes to server or client code; `stream_timeout`; `set -x`, printing `docker compose config` or the env file's content; a secret passed as an SSH argument; disabling host-key checking; a `ports:` entry on `app`.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| First deploy | fresh server, env file present | image built, stack up, `https://PUBLIC_HOST` shows « connecté » | — |
| Redeploy | stack running, new commit | new image, containers recreated, `belote.db` still in `/data` | — |
| Missing config | SSH target unset; or on the server no env file, no `ADMIN_SECRET`, `PUBLIC_HOST` empty / `localhost` | nothing deployed | exits non-zero with a message naming what is missing |
| Interrupted upload | SSH drops during the transfer | the previous source tree and the running site are untouched | exits non-zero |
| HTTPS fails | `/health` healthy inside, but `https://PUBLIC_HOST/health` fails (TLS, Caddy, host) | reported as a failed deploy | exits non-zero, prints `docker compose logs --tail` for `caddy` |
| Dirty tree | uncommitted local changes | the committed revision is deployed | warning naming the deployed commit |
| Failing build | a test fails in the image build | running stack untouched | exits non-zero |
| Unhealthy app | `/health` does not answer | `deploy.sh` reports failure after a bounded wait | exits non-zero, prints `docker compose ps` |

</frozen-after-approval>

## Code Map

- `deploy/compose.yaml` -- local stack from entry 2. Add top-level `name: belote` (fixes the volume name whatever the folder), `restart: unless-stopped`, `logging` json-file `max-size: 10m`, `max-file: "3"` on both services, `stop_grace_period: 10s` and a healthcheck on `http://127.0.0.1:8080/health` for `app` with a `start_period` long enough for the JVM to boot, `depends_on: app: condition: service_healthy` for `caddy`. Keep env defaults so `docker compose up` still works locally.
- `deploy/Caddyfile` -- `{$PUBLIC_HOST:localhost} { reverse_proxy app:8080 }`. Add `stream_close_delay 5m` inside `reverse_proxy` (review-tech-currency I-5); update the comment that says production comes later.
- `Dockerfile` -- runtime stage `eclipse-temurin:25-jre`, user `belote`, no HEALTHCHECK, curl/wget not confirmed. The healthcheck must not depend on them: use `bash` with `/dev/tcp`, or install `curl` in the runtime stage. Do not touch the build stages.
- `.dockerignore` -- already excludes `deploy`. Add `.env` and `*.env` as a second guard.
- `git archive HEAD` -- sends tracked files only, so `deploy/private/` never leaves the author's machine.
- `server/.../application.properties` -- `server.shutdown=graceful`, phase timeout 3 s + 5 s actor drain = 8 s (`AppConfig.java:39-40`): fits `stop_grace_period: 10s`. Do not change.
- `server/.../OriginInterceptor.java:50-57` -- refuses an `Origin` whose host differs from `PUBLIC_HOST`: the server's `PUBLIC_HOST` must equal the host in the URL.
- `deploy/README.md` -- generic, no infrastructure detail (entry 1). Gains two sentences on `deploy.sh`, nothing more.
- `deploy/private/` -- ignored by git, holds the entry 1 details. The step-by-step procedure goes here.
- `.gitignore` -- already ignores `deploy/private/`.

## Tasks & Acceptance

**Execution:**
- [ ] `deploy/compose.yaml` -- add the operations settings listed in the Code Map -- E1, E4.
- [ ] `deploy/Caddyfile` -- add `stream_close_delay 5m` -- seats survive a Caddy reload.
- [ ] `Dockerfile` -- only if the healthcheck needs a tool the JRE image lacks -- E4.
- [ ] `.dockerignore` -- add `.env` and `*.env` -- no secret can enter the build context.
- [ ] `.gitattributes` -- new: `*.sh text eol=lf`, so `git archive` and Git Bash on Windows never see CRLF in shell scripts.
- [ ] `deploy/deploy.sh` -- new, executable (`git update-index --chmod=+x`). Runs on the author's machine: reads the SSH target and remote folder from environment variables (optionally sourced from a file under `deploy/private/`), checks the server's env file for the presence of each variable only (e.g. `grep -q '^ADMIN_SECRET=.'`), never printing a value, uploads `git archive HEAD` to a temporary remote folder and swaps it in atomically, runs `docker compose --env-file … up -d --build` there, waits (bounded) for `app` to be healthy, then checks `https://PUBLIC_HOST/health` end to end through Caddy and TLS, prunes dangling images (`docker image prune -f`), prints free disk space and the deployed commit. No real value in the script -- E2.
- [ ] `deploy/README.md` -- say that `deploy.sh` deploys from the author's machine and that the procedure is kept in `deploy/private/`. Nothing else -- E3.
- [ ] `deploy/private/DEPLOY.md` (untracked) -- step-by-step: the variables for `deploy.sh`, the server env file outside the source tree (variables, permissions 600, generating `ADMIN_SECRET` with `openssl rand -base64 32`, used nowhere else), a 2 GB swap file on the first deploy (the build runs beside the live app on 4 GB of RAM), first deploy, redeploy, checks, logs, rollback by deploying an earlier commit, and « deploy when nobody is playing » (recreating `app` drops the WebSockets) -- E2.

**Acceptance Criteria:**
- Given `docker compose -f deploy/compose.yaml up -d --build` on the author's machine, when `docker compose ps` runs, then `app` is `healthy` (a blocking check before any real deploy: `caddy` waits for it) and `https://localhost/` shows « connecté ».
- Given the local stack, when `time docker compose -f deploy/compose.yaml restart app` runs, then it ends in under 10 s and `belote.db` is still in `/data`.
- Given `docker inspect` on the running containers, then the restart policy is `unless-stopped` and the log config is json-file `10m` × 3.
- Given the server from entry 1 and the env file, when the author follows `deploy/private/DEPLOY.md`, then `https://PUBLIC_HOST` shows « connecté » over WSS; a second run redeploys and `belote.db` is kept (hitl).
- Given the built image, when `docker history --no-trunc` and `docker image inspect` are read, then no secret and no host-specific value appear; and `docker run --rm --entrypoint sh <image> -c 'ls -a /app; env'` shows no `.env` and no secret.
- Given every tracked file, when it is searched for host names, IPs or secrets, then nothing is found.

## Implementation Notes

## Plan Change Log

## Review Triage Log

## Design Notes

`name: belote` matters: compose names volumes after the project, which defaults to the folder name, so a deploy from another folder would start on an empty `data` volume. The healthcheck gates Caddy so the first request never hits a booting JVM. Local runs keep `PUBLIC_HOST=localhost`; `deploy.sh` is the only path that forbids it.

## Verification

**Commands:**
- `git ls-files --eol deploy/deploy.sh` -- expected: `i/lf`.
- `bash -n deploy/deploy.sh` and `shellcheck deploy/deploy.sh` if available -- expected: no error.
- `docker compose -f deploy/compose.yaml config` -- expected: valid, shows the new settings.
- `deploy/deploy.sh` with its SSH target unset -- expected: non-zero exit, message, nothing sent.
- `git status --short --ignored deploy/private` -- expected: `DEPLOY.md` is ignored, never staged.
- `git grep -n -i -E 'ovh|vps-|([0-9]{1,3}\.){3}[0-9]{1,3}|ADMIN_SECRET=.'` -- expected: no infrastructure value and no secret value.

**Manual checks (if no CLI):**
- Environment: run npm/Maven caches on D: (`D:/cache/npm`, `D:/cache/m2`). If Docker Desktop cannot run, report it and leave the Docker checks undone.
- Production deployment and the WSS check are done by the author on the server.
