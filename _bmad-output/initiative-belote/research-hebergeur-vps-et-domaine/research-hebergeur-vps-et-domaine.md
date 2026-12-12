---
title: 'technical research: hébergeur VPS et domaine'
type: 'technical'
topic: 'hébergeur VPS et domaine'
decision: 'Choisir l'hébergeur VPS et le registrar pour l'entrée 1.1 (Q-1)'
source: 'run'
status: final
preset: 'standard'
validation: 'normal'
created: '2026-12-04'
updated: '2026-12-04'
---

# technical research: hébergeur VPS et domaine

**Decision this research serves:** Choisir l'hébergeur VPS et le registrar pour l'entrée 1.1 (Q-1)

## Synthèse

**Choix : OVHcloud VPS-1 sans engagement (5,39 € TTC/mois) dans un datacenter français (Gravelines, Roubaix ou Strasbourg), avec un domaine `.fr` chez OVH (9,35 €/an au renouvellement). Total : environ 6,2 €/mois, ou 6,6 € si une option de sauvegarde payante s'ajoute.** C'est le seul finaliste qui ait un datacenter en France, et il garde la plus grande marge sous les 10 € [1][2][3][4]. Contabo, avec plus de RAM mais des datacenters en Allemagne uniquement, est le second choix [7][8]. Hetzner, Scaleway et netcup sont éliminés (indisponibles ou au-dessus du budget).

Ce rapport date du 2026-12-04. Les prix bougent beaucoup en 2026 : il faut le rafraîchir s'il sert après juin 2027.

## Cadre de sélection

Critères éliminatoires, repris de l'architecture et du PRD :
- coût total ≤ 10 €/mois TTC, domaine compris, au prix de **renouvellement** ;
- au moins 2 Go de RAM, VPS KVM avec accès root (Docker, Compose v5), IPv4 publique incluse ;
- datacenter en Europe ;
- facturation mensuelle sans engagement long (NFR-10).

| Préférence | Poids |
|---|---|
| Latence depuis la France (NFR-1) | 30 |
| Marge sous les 10 € | 25 |
| Fiabilité et réputation | 20 |
| Marge de RAM et de CPU | 15 |
| Confort d'exploitation | 10 |

## Candidats écartés

| Candidat | Raison | Sources |
|---|---|---|
| Hetzner CX23 / CAX11 (4 Go, environ 7,2 à 7,8 € TTC) | « Currently not available » à la date du rapport. Le seul plan de 2 Go commandable, CPX12, coûte au moins 11,99 € TTC. Les prix 2026 ont fortement augmenté. Datacenters en Allemagne et en Finlande. | [9][10][11] |
| Scaleway DEV1-S | Environ 7,86 € TTC plus environ 3,50 € pour l'IPv4, soit environ 11,4 € TTC. Chiffres de seconde main, car les pages officielles ont répondu 403 (*non vérifié*). Plusieurs incidents FR-PAR en 2025. | [12][13] |
| netcup VPS 500 G12.5 | Environ 9,91 € TTC avec 12 mois d'engagement, avant le domaine. Hausses en avril 2026, et une autre annoncée pour septembre 2026. | [14][15] |
| Oracle Always Free (ARM) | Gratuit, mais une instance trop peu sollicitée peut être reprise par Oracle. Un serveur de jeu peu chargé est exposé à ce risque. | [16] |

## Finalistes

| | OVH VPS-1 | Contabo Cloud VPS 4 | IONOS VPS S+ |
|---|---|---|---|
| Prix TTC/mois sans engagement | **5,39 €** (4,57 € avec 12 mois) [1][2] | environ 5,50 € plus des frais d'installation de montant inconnu (*non vérifié*) ; 4,40 € avec 24 mois [7][17] | 6 € plus 10 € d'installation [18] |
| RAM / vCPU / disque | 4 Go / 2 / 40 Go NVMe [1] | 8 Go / 4 / 100 Go [7] | 2 Go / 1 / 60 Go [18] |
| IPv4 | incluse [1] | incluse [7] | incluse [18] |
| Datacenters | GRA, RBX, SBG (France), plus DE, UK, WAW, sans supplément [2] | Allemagne uniquement dans l'UE [8] | Allemagne, Espagne, Royaume-Uni [18] |
| Latence mesurée | environ 8 à 10 ms de Gravelines vers Paris [5][6] | aucune donnée | aucune donnée |
| Points de vigilance | Hausse de prix de 9 à 11 % sur les nouveaux services en avril 2026. Une option de sauvegarde à 0,35 € HT figure au catalogue (*à vérifier à la commande*). Incidents Public Cloud à Gravelines, pas sur les VPS [2][19][20] | Vol de CPU (steal) de 20 à 40 % sur certains nœuds (au moins 3 témoignages, 2025). Frais d'installation depuis 2026-04 [17][21] | Hausse 2026 sur les contrats existants, sans chiffre publié. Fiabilité notée 6,9/10 [22][23] |

## Domaine

| Registrar | Renouvellement par an | Notes |
|---|---|---|
| OVH `.fr` | **9,35 € TTC** (5,99 € la 1re année) [3] | Zone DNS et DNSSEC gratuits. Titulaire dans l'UE, l'EEE ou en Suisse [24] |
| Gandi `.fr` | 28,78 € TTC [24] | 3 fois le prix d'OVH |
| Cloudflare `.com` | environ 10,5 à 11,2 USD, prix coûtant (*disputé* : la hausse Verisign de 2026-11 n'apparaît pas chez l'agrégateur) [25][26] | Le DNS doit rester chez Cloudflare |
| OVH `.com` | 17,15 € TTC [3] | |
| Porkbun `.com` | 11,81 USD [27] | |

Le `.fr` chez OVH est le moins cher de ceux relevés. Avoir le domaine chez un autre fournisseur que le VPS ne change rien pour NFR-10 : changer de VPS revient à modifier l'enregistrement A.

## Grille pondérée

Notes de 1 à 5, multipliées par les poids. La grille est modifiable : change les poids et recalcule.

| Critère (poids) | OVH | Contabo | IONOS |
|---|---|---|---|
| Latence depuis la France (30) | 5 : datacenter en France, mesuré | 3 : Allemagne | 3 : Allemagne ou Espagne |
| Marge sous les 10 € (25) | 4 : environ 6,2 € | 3 : conditions mensuelles non vérifiées | 3 : environ 6,8 €, plus 10 € d'installation |
| Fiabilité (20) | 4 | 2 : vol de CPU variable | 3 |
| RAM / CPU (15) | 4 | 5 | 2 |
| Exploitation (10) | 4 : sauvegarde quotidienne, DNS chez le même fournisseur | 3 | 3 |
| **Total / 500** | **430** | **310** | **285** |

## Verdict

- **Le choix** : OVH VPS-1, sans engagement le premier mois, dans un datacenter français, avec le domaine `.fr` chez OVH.
- **Le second** : Contabo, s'il faut plus de 4 Go de RAM ou si le compte OVH pose problème. Ses tarifs mensuels sont à vérifier avant de s'en servir.
- **Le meilleur argument contre** : OVH a augmenté ses prix en 2026 [19]. Mais même avec 20 % de plus, le total reste sous 8 €.
- **Ce qui permet de revenir en arrière à peu de frais** :
  - payer au mois sans engagement ;
  - `deploy.sh` et la configuration passent uniquement par des variables d'environnement (NFR-10) ;
  - passer à l'engagement de 12 mois (4,57 €) seulement après une semaine de jeu.

## Questions ouvertes

- **Latence mesurée depuis la 4G française** : aucune source. Vérifie-la toi-même après l'achat, avec un `ping` et un test WebSocket depuis ton téléphone en 4G (NFR-1).
- **Option de sauvegarde OVH** : les 0,35 € HT/mois s'ajoutent-ils au total ? À contrôler dans le tunnel de commande.
- **Contabo** : prix mensuel sans engagement et montant des frais d'installation, non vérifiés.

## Sources

| # | Source | Éditeur | Date | Consultée |
|---|---|---|---|---|
| 1 | https://www.ovhcloud.com/fr/vps/ | OVHcloud | page consultée | 2026-12-04 |
| 2 | https://eu.api.ovh.com/1.0/order/catalog/public/vps?ovhSubsidiary=FR | OVHcloud | catalogue en direct | 2026-12-04 |
| 3 | https://eu.api.ovh.com/1.0/order/catalog/public/domain?ovhSubsidiary=FR ; https://www.ovhcloud.com/fr/domains/tld/fr/ | OVHcloud | catalogue en direct | 2026-12-04 |
| 4 | https://www.ovhcloud.com/fr/domains/tld/com/ | OVHcloud | page consultée | 2026-12-04 |
| 5 | https://www.vpsbenchmarks.com/trials/ovhcloud_performance_trial_08Sep2025/network_transfers | VPSBenchmarks | 2025-09-08 | 2026-12-04 |
| 6 | https://lowendtalk.com/discussion/comment/4566129/ | LowEndTalk | 2025 | 2026-12-04 |
| 7 | https://contabo.com/fr/vps/ | Contabo | page consultée | 2026-12-04 |
| 8 | https://contabo.com/en/locations/ | Contabo | page consultée | 2026-12-04 |
| 9 | https://www.hetzner.com/cloud/cost-optimized | Hetzner | page consultée | 2026-12-04 |
| 10 | https://www.hetzner.com/cloud/regular-performance | Hetzner | page consultée | 2026-12-04 |
| 11 | https://theregister.com/on-prem/2026/02/24/hetzner-50-price-hike-no-fooling-from-april-1st/4547119 | The Register | 2026-02-24 | 2026-12-04 |
| 12 | https://status.scaleway.com/ | Scaleway | page consultée | 2026-12-04 |
| 13 | https://isdown.app/status/scaleway/incidents/369913-fr-par-network-instabilities-impacting-multiple-products | IsDown | 2025 | 2026-12-04 |
| 14 | https://www.netcup.com/en/server/vps | netcup | page consultée | 2026-12-04 |
| 15 | https://lowendtalk.com/discussion/221336/netcup-price-increase-september-2026 | LowEndTalk | 2026 | 2026-12-04 |
| 16 | https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm | Oracle | page consultée | 2026-12-04 |
| 17 | https://contabo.freshdesk.com/en/support/solutions/articles/103000398194-why-is-there-a-setup-fee-on-my-cloud-vps-10-order- | Contabo | 2026 | 2026-12-04 |
| 18 | https://www.ionos.fr/serveurs/vps | IONOS | page consultée | 2026-12-04 |
| 19 | https://us.ovhcloud.com/lp/new-services-repricing/ | OVHcloud | 2026 | 2026-12-04 |
| 20 | https://isdown.app/status/ovhcloud/incidents/524076-gra5-gra7-gra9-gra11-public-cloud-instances-incident-notification | IsDown | 2025-11 | 2026-12-04 |
| 21 | https://lowendtalk.com/discussion/223336/0-steal-28-performance-my-contabo-vps-6-mystery-solved-in-3-5-hours | LowEndTalk | 2025 | 2026-12-04 |
| 22 | https://www.ionos.com/help/2026/vps-information-on-the-2026-price-adjustment/ | IONOS | 2026 | 2026-12-04 |
| 23 | https://www.experte.com/server/ionos | Experte | 2026 | 2026-12-04 |
| 24 | https://gandi.net/en/tlds/fr/prices | Gandi | page consultée | 2026-12-04 |
| 25 | https://developers.cloudflare.com/registrar/faq/ | Cloudflare | 2026-08-03 | 2026-12-04 |
| 26 | https://cfdomainpricing.com/ ; https://domainincite.com/?p=31668 | agrégateur ; Domain Incite | 2026 | 2026-12-04 |
| 27 | https://porkbun.com/tld/fr | Porkbun | page consultée | 2026-12-04 |
