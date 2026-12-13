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

**Problem:** Q-1 is still open: no VPS or domain is reserved, so entry 3 (`deploy.sh`) has nowhere to deploy. The research of 2026-12-04 recommends OVH VPS-1 without commitment (5.39 € TTC/month, 4 GB RAM, French datacenter) and a `.fr` domain at OVH (9.35 €/year on renewal), about 6.2 €/month in total.

**Approach:** The author orders the VPS, installs Docker with Compose v5 and hardens the server minimally (hitl). The repo records it in `deploy/README.md`: the chosen offer and its monthly cost, and the steps that prepare a fresh VPS, which entry 3 then extends with the deployment itself. Q-1 is closed in the architecture. Nothing provider-specific enters the image or the code (NFR-10); the host name only lives in `PUBLIC_HOST`.

**Decisions (2026-12-13, author):**
- OVH VPS-1 without commitment, **no domain**: 5.39 € TTC/month in total.
- `PUBLIC_HOST` is the host name OVH gives the VPS, `vps-1de7d7bc.vps.ovh.net`, which already resolves to the VPS (IPv4 and IPv6). `vps.ovh.net` is not on the Public Suffix List, so Let's Encrypt's per-domain limit is shared by every OVH customer; Caddy's default fallback to ZeroSSL covers it, to be confirmed by entry 3. Buying a domain later only changes `PUBLIC_HOST` and the DNS.
- Ubuntu 26.04 LTS; Docker Engine and the Compose plugin from Docker's official apt repository (`resolute` carries Compose 5.8.x).
- Minimal hardening: SSH by key only with root login off, a non-root user in the `docker` group, `ufw` allowing only 22/tcp, 80/tcp, 443/tcp and 443/udp.
- The README writes the host name only as a placeholder; the real value lives on the VPS.

</frozen-after-approval>

## Tasks & Acceptance

**Execution:**
- [ ] (author, off-repo) order the VPS, follow « Préparer un VPS neuf » of `deploy/README.md`, run the checks -- the hitl part of the entry.
- [x] `deploy/README.md` -- new. Sections « Hébergement retenu » (provider, offer, OS, `PUBLIC_HOST` choice and how to switch to a domain, monthly cost, date checked, link to the research) and « Préparer un VPS neuf » (non-root user, SSH by key, `ufw`, Docker install, the checks below). No IP, no secret; the host name only as a placeholder. -- the documented path that entry 3 builds on (E2, E3).
- [ ] `_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md` -- Q-1 moves from Open Questions to a resolved decision naming the offer and pointing to `deploy/README.md`; the deployment diagram's VPS label names the provider. -- closes Q-1.

**Acceptance Criteria:**
- Given the reserved VPS, when the author runs `ssh <user>@PUBLIC_HOST`, then a shell opens.
- Given that shell, when the author runs `docker compose version`, then it prints v5.x.
- Given OVH's host name, when anyone runs `dig +short PUBLIC_HOST`, then it returns the VPS IPv4.
- Given the order summary, when the monthly price is read, then it is at most 10 € TTC, and `deploy/README.md` states it.
- Given the hardened VPS, when the author tries `ssh root@PUBLIC_HOST` or a password login, then it is refused, and `sudo ufw status` lists only 22/tcp, 80/tcp, 443/tcp and 443/udp.

## Implementation Notes

Oneshot: the code change is one new README and two edits to the architecture document. The real work is the author's order and server setup, verified by the four commands above.

- Checked on 2026-12-13: `vps-1de7d7bc.vps.ovh.net` resolves to the VPS (IPv4 and IPv6), so the VPS is already ordered. Docker's `resolute` repository carries `docker-compose-plugin` 5.8.1 and `docker-ce` 29.9.3.
- `vps.ovh.net` is absent from the Public Suffix List (only `*.hosting.ovh.net` and `*.webpaas.ovh.net` are), hence the ZeroSSL note in the README; entry 3 confirms which issuer Caddy ends up using.
- The OVH Ubuntu image's default user `ubuntu` (sudo) serves as the non-root user; no extra account is created.
- The SSH drop-in is named `10-belote.conf` so that it wins over `50-cloud-init.conf` (sshd keeps the first value read).
- The README warns that Docker-published ports bypass `ufw`; only Caddy publishes 80/443 in `compose.yaml`.
- Q-1 is marked resolved in place in the architecture's Open Questions, and the diagram label names OVH VPS-1. The spec's open question on hosting is left to the next `bmad-spec` update.
- The 5.39 € figure is the catalogue price of 2026-12-04; the author confirms it on the invoice.

## Verification

**Manual checks (if no CLI):**
- The four acceptance commands, run by the author, with their output pasted back.
- `deploy/README.md` contains no IP address, password, or token.

## Review Triage Log

- 2026-12-13: review skipped at the author's request (PR opened directly); no lens ran.
