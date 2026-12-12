# D3 — Registrars (round 1, agent 1)

Accessed: 2026-12-04. Decision served: cheapest sound registrar (renewal price) for a hobby French web game, DNS able to point an A record at any VPS.
Budget used: ~15 tool calls (slightly over the ~12 target), 9 sources consulted. Several official pages failed (OVH truncation/timeout, Gandi 404 on one URL).

## Claims

| # | Claim | Source URL | Publisher | Pub date / page consulted | Accessed | Confidence | Class |
|---|---|---|---|---|---|---|---|
| C1 | Gandi .fr: registration 7,20 €/yr (1–10 yrs); renewal 28,78 €/yr (1 yr), 25,90 €/yr promo for 2–9 yrs; page says "Prices for France, Taxes included" (TTC) | https://www.gandi.net/fr/domain/tld/fr | Gandi | page consulted, no date shown | 2026-12-04 | Medium-high (TTC label read by fetch model; a VAT toggle exists) | pricing |
| C2 | Gandi .fr renewal excl. VAT: 23,98 € (1 yr), 21,58 €/yr (2–9 yrs); registration 6,00 € HT. 23,98 × 1,2 = 28,78, consistent with C1 | https://gandi.net/en/tlds/fr/prices (search-result summary) | Gandi | search snippet, no date | 2026-12-04 | Medium (snippet, arithmetic agrees with C1) | pricing |
| C3 | Gandi includes LiveDNS nameservers (Anycast + DNSSEC) with the domain | https://www.gandi.net/fr/domain/tld/fr | Gandi | page consulted | 2026-12-04 | High | pricing |
| C4 | .fr eligibility: individuals or entities resident or established in France, EEA or Switzerland (also applies to the admin contact) | https://www.gandi.net/fr/domain/tld/fr | Gandi (restating AFNIC rule) | page consulted | 2026-12-04 | High | constraint |
| C5 | Cloudflare Registrar sells at cost: prices "at or below what registries and ICANN charge us", no markup; free WHOIS redaction | https://www.cloudflare.com/products/registrar/ | Cloudflare | page consulted, no date | 2026-12-04 | High | pricing |
| C6 | All Cloudflare Registrar domains must use Cloudflare nameservers; no external nameservers (you would have to transfer out). An A record to any VPS is still possible inside Cloudflare DNS | https://developers.cloudflare.com/registrar/faq/ | Cloudflare | dateModified 2026-08-03 | 2026-12-04 | High | constraint |
| C7 | Cloudflare .com: 10,46 USD registration = renewal; .fr and .eu NOT listed | https://cfdomainpricing.com/ | third-party aggregator (lead only) | page consulted | 2026-12-04 | Low-medium (aggregator, not official) | pricing |
| C8 | Porkbun .com: 11,81 USD registration/renewal/transfer (1 yr, ICANN fee included); free WHOIS privacy and free DNS with every domain | https://porkbun.com/tld/fr (served .com info) | Porkbun | page consulted | 2026-12-04 | Medium (URL requested for .fr returned .com data) | pricing |
| C9 | Porkbun: no .fr price shown → .fr likely not offered | https://porkbun.com/tld/fr | Porkbun | page consulted | 2026-12-04 | Low-medium (absence of evidence) | constraint |
| C10 | INWX public price list is a reseller/volume list (net, + VAT): .com 13,10 €, .eu 9,40 € at tier 1; .fr not listed ("on request"); WHOIS privacy sold separately | https://www.inwx.de/en/domain/pricelist | INWX | page consulted, no date | 2026-12-04 | Medium (not retail prices) | pricing |
| C11 | OVHcloud: .com.fr and .nom.fr renew at 6,99 € HT / 8,39 € TTC per year (NOT .fr) | https://www.ovhcloud.com/fr/domains/tld/comfr/ (search summary) | OVHcloud | search snippet | 2026-12-04 | Low-medium | pricing |
| C12 | OVHcloud .ovh renewal 2,99 € HT / 3,59 € TTC per year (fr-ca page) | https://www.ovhcloud.com/fr-ca/domains/tld/end-tld-ovh/ | OVHcloud | search snippet | 2026-12-04 | Low | pricing |

## Compact table (renewal, 1 year)

| Registrar | TLD | Renewal /yr | Currency, VAT | Privacy incl. | DNS incl. | Status |
|---|---|---|---|---|---|---|
| Gandi | .fr | 28,78 € (25,90 € if 2–9 yrs) | EUR TTC | not stated (.fr individuals are redacted by AFNIC by default: unverified this run) | yes (LiveDNS) | verified |
| Cloudflare | .com | ~10,46 $ | USD, VAT not stated | yes | yes, mandatory | aggregator only |
| Cloudflare | .fr / .eu | not offered (per aggregator) | – | – | – | lead |
| Porkbun | .com | 11,81 $ | USD, VAT not stated | yes | yes | verified (medium) |
| Porkbun | .fr | not found | – | – | – | likely not offered |
| OVHcloud | .fr / .com / .eu | NOT FOUND | – | – | – | unverified |
| INWX | .com / .eu | 13,10 € / 9,40 € net (reseller tier) | EUR HT | separate | – | not retail |

## Leads (not verified)
- OVHcloud price catalog JSON: https://www.ovh.com/engine/apiv6/order/catalog/public/domain?ovhSubsidiary=FR (timed out this run) — the most reliable way to get OVH .fr/.com/.eu create/renew prices.
- OVH /fr/domains/tld/fr/ page truncates in fetcher; check in a browser.
- Cloudflare official TLD list: https://developers.cloudflare.com/registrar/top-level-domains/ (to confirm .fr/.eu absence and .com price; Cloudflare dashboard shows exact price).
- Gandi .com page (https://www.gandi.net/fr/domain/tld/com) not fetched; Gandi is historically expensive on renewals.
- Infomaniak, Namecheap not checked (budget).

## Could not find / unverified
- Any OVHcloud .fr, .com, .eu price (key gap: OVH is often cited as cheapest .fr in France).
- Official Cloudflare .com price and whether EU VAT is added for an EU buyer.
- EUR conversion of USD prices (FX not retrieved).
- 2025–2026 Verisign .com wholesale increases and AFNIC .fr tariff changes: not researched with evidence this run.
- Whether Gandi .fr includes WHOIS privacy.
