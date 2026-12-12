# D1 — Offres VPS et prix actuels (round 1, agent 1)

Accessed: 2026-12-04 for every source. TTC = HT × 1.20 (French VAT), computed by me unless the page itself shows TTC.
Threshold applied: at least one plan with ≥ 2 GB RAM at ≤ ~9 €/month TTC.

## Claims

| # | Claim | Source URL | Publisher | Date | Confidence | Class |
|---|---|---|---|---|---|---|
| 1 | OVHcloud's current range is "VPS 2027". VPS-1 costs "à partir de 3,81 € HT/mois soit 4,57 € TTC/mois" for 2 vCores, 4 Go RAM, 40 Go SSD NVMe, unlimited traffic at 500 Mbit/s and a daily backup. VPS-2 costs 7,21 € HT / 8,65 € TTC for 4 vCores, 8 Go and 75 Go. VPS-3 costs 10,40 € HT / 12,48 € TTC. | https://www.ovhcloud.com/fr/vps/ | OVHcloud | page consulted | High (official page, HT and TTC both shown) | pricing/spec |
| 2 | OVH VPS: a dedicated IPv4 address is "Inclus", with native IPv6, an anti-DDoS service and a 99,9 % SLA. | https://www.ovhcloud.com/fr/vps/ | OVHcloud | page consulted | High | spec |
| 3 | The OVH price is labelled "à partir de", so it may vary by location or commitment. I could not read the conditions or the list of locations, which the page loads through JavaScript. A third-party source says OVH raised its VPS prices in March 2026, with VPS-1 going from about $4.90 to $6.46. | https://www.ovhcloud.com/fr/vps/ ; search snippet (valebyte.com/en/providers/ovh/) | OVHcloud / aggregator | page consulted | Low for the increase (aggregator, USD, contradicts the official 4,57 € TTC) | pricing |
| 4 | Hetzner Cloud "Cost-Optimized": CX23 has 2 vCPU, 4 GB RAM, 40 GB NVMe on Intel/AMD at 5,99 € HT/month (≈7,19 € TTC). CAX11 has 2 vCPU, 4 GB and 40 GB on ARM Ampere at 6,49 € HT (≈7,79 € TTC). CX33 has 4 vCPU and 8 GB at 8,99 € HT. Every plan was marked "currently unavailable. Please check back later". The plans are listed in NBG1 and HEL1, and the column is labelled "Price incl. IPv4". | https://www.hetzner.com/cloud/cost-optimized | Hetzner | page consulted | High for the prices. Availability as of 2026-12-04. | pricing/availability |
| 5 | Hetzner's old CX22, CX32 and so on no longer appear. The CX line exists as CX23/33/43/53 but cannot be ordered right now. | https://www.hetzner.com/cloud/cost-optimized | Hetzner | page consulted | Medium (inferred from the plans listed) | availability |
| 6 | Hetzner "Regular Performance" (AMD) in the EU: CPX02 has 1 vCPU and 1 GB at 5,49 € HT in HEL1 and 6,49 € in FSN1/NBG1. CPX12 has 1 vCPU, 2 GB and 40 GB at 9,99 € HT in HEL1 (≈11,99 € TTC) and 11,99 € HT in FSN1/NBG1. CPX22 has 2 vCPU and 4 GB at 16,99 € HT. Prices include IPv4, and these plans were also marked unavailable. | https://www.hetzner.com/cloud/regular-performance | Hetzner | page consulted | High | pricing/availability |
| 7 | Hetzner datacenters: Falkenstein, Nuremberg and Helsinki in the EU, plus the US and Singapore. None is in France. Billing is hourly with a monthly cap, with no commitment and no setup fee mentioned. | https://www.hetzner.com/cloud | Hetzner | page consulted | High | availability |
| 8 | IONOS (ionos.fr): VPS S+ has 1 vCore, 2 Go RAM and 60 Go NVMe at 5 € HT / 6 € TTC per month, with a 10 € setup fee. It can be cancelled at any time, and one IPv4 address is included (extra addresses cost 5 € HT). VPS M+ has 2 vCores and 4 Go at 12 € HT / 14,40 € TTC. Datacenters are in Germany, Spain, the UK and the US, not France. No promo price was shown. | https://www.ionos.fr/serveurs/vps | IONOS | page consulted | High (fetch summary) | pricing/spec |
| 9 | Contabo: Cloud VPS 4 has 4 vCPU, 8 GB RAM and 100 GB SSD at 4,40 €/month, the effective rate for a 24-month subscription. The FR page says this is "including applicable taxes", but the EN page summary read it as excluding VAT, so the basis is ambiguous. An unlabelled 5,50 € figure is probably the price on a 1-month term, which would match the 20 % 24-month discount seen on Core 12 (25 € → 20 €). A setup fee applies to Cloud VPS 4 on monthly contracts only, and its amount is not stated. IPv4 is included. The region is "European Union" with no country named, and the UK is listed separately. | https://contabo.com/en/vps/ ; https://contabo.com/fr/vps/ ; https://contabo.com/en/vps/cloud-vps-12/ (Core 12 page) | Contabo | page consulted | Medium for the 24-month price. Low for the 1-month price and the tax basis. | pricing |
| 10 | Contabo: an additional IP costs 3,50 €/month. On Core 12 the 1-, 3- and 6-month terms cost the same, 12 months gets 15 % off and 24 months gets 20 % off. | Contabo Core 12 page (fetched via /en/vps/cloud-vps-4/) | Contabo | page consulted | Medium | pricing |
| 11 | Netcup: the cheapest x86 VPS is VPS 500 G12.5 with 2 vCore, 4 GB and 64 GB SSD at 8,26 € HT/month on a 12-month term. The page shows 9,50 € "incl. VAT", which doesn't match any standard rate. At 20 % French VAT it would be ≈9,91 € TTC. There are no plans below 4 GB. Locations are Vienna, Nuremberg, Amsterdam, Manassas and Singapore. No ARM G11 prices were visible, and I found no setup fee or 1-month price. | https://www.netcup.com/en/server/vps | netcup | page consulted | Medium | pricing |
| 12 | Scaleway: according to a search-engine snippet of the official pricing page, DEV1-S (2 vCPU, 2 GB, x86) costs 0,00898 €/h, about 6,55 €/month HT, and STARDUST1-S (1 GB) about 0,43 €/month. Instance prices do not include IPv4. A third-party figure puts IPv4 at about 2,92 €/month. Scaleway published a blog post, "Navigating the hardware supercycle and impact on Scaleway pricing", which points to price increases. I could not read the official page or the blog (403 / bot challenge). | search snippet of https://www.scaleway.com/en/pricing/virtual-instances/ ; https://www.scaleway.com/en/blog/navigating-the-hardware-supercycle-and-impact-on-scaleway-pricing/ | Scaleway (indirect) | not readable | Low (unverified) | pricing |
| 13 | Oracle Always Free: Ampere A1 gives 1 500 OCPU-hours and 9 000 GB-hours per month, which the doc equates to 2 OCPU and 12 GB. This is lower than the 4 OCPU / 24 GB often quoted, so re-check it. It also gives 200 GB of block storage in total, in the home region only. Idle instances can be reclaimed after 7 days when 95th-percentile CPU, network and memory use are all below 20 %. The page does not say whether Paris or Marseille are available. | https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm | Oracle | no date (© 2026) | High for the limits. Unverified for regions and IPv4. | spec/availability |

Note on claim 13: 2 OCPU × 730 h ≈ 1 500 h, so the figures are consistent with each other. They are still half of the widely cited 4 OCPU / 24 GB, so check them in the Console.

## Comparison table (cheapest qualifying plan, ≥ 2 GB)

| Provider | Plan | HT/month | TTC/month (FR 20 %) | vCPU | RAM | Disk | Arch | IPv4 | DC EU (FR?) | Commitment / setup | Status |
|---|---|---|---|---|---|---|---|---|---|---|---|
| OVHcloud | VPS-1 (VPS 2027) | 3,81 € "à partir de" | **4,57 €** (official) | 2 | 4 GB | 40 GB NVMe | x86 | included | FR likely (not verified) | not read | Candidate |
| Contabo | Cloud VPS 4 | 4,40 € (24 mo), ~5,50 € (1 mo?) | ≈4,40–6,60 € (tax basis ambiguous) | 4 | 8 GB | 100 GB SSD | x86 | included | EU (country not named), no FR seen | setup fee on monthly term, amount unknown | Candidate (check the terms) |
| IONOS | VPS S+ | 5 € | **6 €** (official) + 10 € setup | 1 | 2 GB | 60 GB NVMe | x86 | included | DE/ES/UK, no FR | cancel anytime | Candidate |
| Hetzner | CX23 | 5,99 € | ≈7,19 € | 2 | 4 GB | 40 GB NVMe | x86 | included | DE/FI, no FR | hourly, no commitment | **Unavailable at time of fetch** |
| Hetzner | CAX11 | 6,49 € | ≈7,79 € | 2 | 4 GB | 40 GB NVMe | ARM | included | DE/FI | hourly | **Unavailable** |
| Scaleway | DEV1-S | ~6,55 € (unverified) | ~7,86 € + IPv4 (~3,50 € TTC) ≈ 11,4 € | 2 | 2 GB | — | x86 | **extra** | FR (Paris) — not verified | hourly | Likely eliminated |
| netcup | VPS 500 G12.5 | 8,26 € (12 mo) | ≈9,91 € | 2 | 4 GB | 64 GB | x86 | not stated | AT/DE/NL | 12-month term shown | Eliminated |
| Oracle | A1 Always Free | 0 € | 0 € | 2 OCPU | 12 GB | 200 GB | ARM | unverified | regions not verified | — | Wildcard (reclamation and capacity risk) |

## Eliminations

- **netcup:** its cheapest plan with ≥ 2 GB costs ≈9,91 € TTC on a 12-month term, which is over the ~9 € TTC ceiling. Adding a domain clearly exceeds the 10 € budget.
- **Scaleway (provisional):** a 2 GB instance (DEV1-S) plus the IPv4 billed separately comes to about 11 € TTC. This rests on unverified evidence, because the official page could not be read.
- **Hetzner CPX:** the 2 GB tier, CPX12, costs ≥ 11,99 € TTC, so it fails the threshold. The CX23 and CAX11 plans would pass on price, but they could not be ordered on 2026-12-04, so Hetzner is retained only if stock returns.

## Leads worth chasing

- OVH: which conditions the "à partir de" price depends on (location, commitment), and the location list (Gravelines, Strasbourg, Roubaix?). Check the order configurator. Also confirm or refute the price increase reported in March 2026 against an official OVH changelog.
- Contabo: the exact price on a 1-month term, the setup fee amount, whether the price is HT or TTC, and the EU country (Germany?).
- Hetzner: whether CX23 and CAX11 are unavailable only temporarily (Hetzner status or announcements), and whether there was a 2025–2026 price-increase announcement.
- Scaleway: read the pricing page and the "hardware supercycle" blog post with a browser.
- Oracle: Paris and Marseille home-region capacity for A1, and the public IPv4 terms.
- netcup: the price on a 1-month term and the meaning of the 9,50 € "incl. VAT" figure.

## Looked for, not found

- OVH datacenter list, commitment terms and setup fee (the content is rendered by JavaScript).
- The official Scaleway pricing page and blog (HTTP 403 / bot challenge; I did not try to bypass it).
- Contabo's 1-month price and setup fee amount. netcup's setup fee and ARM prices.
- Official Hetzner and OVH price-increase announcements for 2025–2026 (not searched for lack of budget).
- An explicit statement from Hetzner of the VAT applied to French consumers (I assume 20 % under the EU OSS scheme).
