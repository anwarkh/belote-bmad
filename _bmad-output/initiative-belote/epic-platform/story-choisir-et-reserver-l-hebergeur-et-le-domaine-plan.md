---
title: "Choisir et réserver l'hébergeur et le domaine"
type: 'chore'
ticket: '1'
created: '2026-12-13'
status: 'built'
baseline_revision: 'b47e5f8fbf2560c15a4bfdde96464a536ceeb4e4'
route: 'oneshot'
route_source: 'auto'
risk: 'medium'
review: 'none'
review_source: 'pinned'
lenses_ran: []
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/research-hebergeur-vps-et-domaine/research-hebergeur-vps-et-domaine.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Q-1 is still open: no server or domain is reserved, so entry 3 (`deploy.sh`) has nowhere to deploy.

**Approach:** The author orders the server, installs Docker with Compose v5 and hardens it (hitl). The repo records only what the code depends on, in `deploy/README.md`: the server must provide Docker and Compose v5, only Caddy publishes ports, and the host name lives in `PUBLIC_HOST`. Q-1 is closed in the architecture. Nothing provider-specific enters the image, the code or the repository (NFR-10).

**Decisions (2026-12-13, author):**
- A VPS with at least 2 GB of RAM, under 10 €/month, **no domain** for now.
- `PUBLIC_HOST` is the server's host name. Buying a domain later only changes `PUBLIC_HOST` and the DNS.
- Infrastructure details (provider, offer, host name, addresses, access and hardening steps) stay out of the repository, in `deploy/private/`, ignored by git.

</frozen-after-approval>

## Tasks & Acceptance

**Execution:**
- [ ] (author, off-repo) order the server, prepare it following `deploy/private/`, run the checks -- the hitl part of the entry.
- [x] `deploy/README.md` -- new. What the server must provide and where the details are kept, with no infrastructure detail. -- the documented path that entry 3 builds on (E2, E3).
- [x] `.gitignore` -- excludes `deploy/private/`.
- [x] `_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md` -- Q-1 moves to resolved, with no provider named. -- closes Q-1.

**Acceptance Criteria:**
- Given the reserved server, when the author connects to it, then a shell opens.
- Given that shell, when the author runs `docker compose version`, then it prints v5.x.
- Given `PUBLIC_HOST`, when it is resolved, then it returns the server's address.
- Given the order summary, when the monthly price is read, then it is at most 10 € TTC.
- Given the hardened server, the checks listed in `deploy/private/` pass.

## Implementation Notes

Oneshot: the code change is one new README, one `.gitignore` line and two edits to the architecture document. The real work is the author's order and server setup, verified by the checks kept in `deploy/private/`.

## Verification

**Manual checks (if no CLI):**
- The acceptance checks, run by the author.
- The tracked files contain no provider name, host name, IP address, port list, access command, password or token.

## Review Triage Log

- 2026-12-13: review skipped at the author's request; no lens ran.
- 2026-12-13: infrastructure details removed from the repository at the author's request and kept in `deploy/private/`.
