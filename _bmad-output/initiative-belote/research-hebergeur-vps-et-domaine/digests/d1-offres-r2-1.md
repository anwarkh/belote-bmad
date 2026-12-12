# Digest D1 — Offres, round 2 (vérification ciblée)

Accédé le 2026-12-04. Toutes les pages ont été lues ce jour (≤ 3 mois). Conversion TTC = HT × 1,20 (taux 20 % confirmé par le champ `taxRate: 20` du catalogue OVH FR).

Classes : `primary` = page ou API du vendeur ; `third-party` = agrégateur ou presse ; `derived` = calcul à partir de sources primaires.

## 1. OVHcloud VPS-1

| # | Claim | Source URL | Publisher | Page consultée | Confidence | Class |
|---|---|---|---|---|---|---|
| 1.1 | La gamme affichée s'appelle désormais « VPS 2027 ». VPS-1 = 2 vCores, 4 Go RAM, 40 Go SSD NVMe, 500 Mbit/s, trafic illimité, sauvegarde quotidienne (24 h). Le prix est « À partir de 3,81 € HT/mois soit 4,57 € TTC/mois ». | https://www.ovhcloud.com/fr/vps/ | OVHcloud | 2026-12-04 | high | primary |
| 1.2 | « À partir de » correspond à l'engagement de 12 mois. Plan `vps-2027-model1` : sans engagement (mode `default`, mensuel) 4,49 € HT ; engagement 6 mois (`upfront6`) 4,26 € HT/mois ; engagement 12 mois (`upfront12`) 3,81 € HT/mois. Les engagements sont de type `upfront` et ont `defaultEndAction: REACTIVATE_ENGAGEMENT`, donc l'engagement se reconduit par défaut. | https://eu.api.ovh.com/1.0/order/catalog/public/vps?ovhSubsidiary=FR | OVHcloud (catalogue public de commande) | 2026-12-04 | high | primary |
| 1.3 | Prix TTC sans engagement : 4,49 × 1,2 = 5,39 € TTC/mois (taxe du catalogue : 0,898 €). | idem | OVHcloud | 2026-12-04 | high | derived |
| 1.4 | Frais d'installation de 0 € dans tous les modes (default, upfront6, upfront12). | idem | OVHcloud | 2026-12-04 | high | primary |
| 1.5 | Datacenters possibles pour `vps-2027-model1` : BHS, DE, EU-SOUTH-MIL, EU-WEST-RBX (Roubaix), GRA (Gravelines), SBG (Strasbourg), SGP, SYD, UK, WAW, YNM. Aucun supplément par localisation dans la grille du plan : un seul prix, quel que soit le datacenter. Paris n'est pas listé. | idem | OVHcloud | 2026-12-04 | high (liste), medium (absence de supplément, déduite de la structure du catalogue) | primary |
| 1.6 | Une variante « Local Zone » (`vps-2027-model1.LZ`) existe à 5,49 € HT/mois sans engagement. Elle est proposée notamment à Marseille (EU-WEST-LZ-MRS), Bruxelles, Amsterdam, etc. D'après la page VPS, elle n'a pas certaines fonctions : Windows, monitoring, stockage additionnel, etc. | catalogue API + https://www.ovhcloud.com/fr/vps/ | OVHcloud | 2026-12-04 | high | primary |
| 1.7 | Une IPv4 dédiée est incluse (page : « Adresse IPv4 dédiée … Inclus » ; catalogue : `IPv4 Address: 1`, `IPv6 /128`). Anti-DDoS et SLA 99,9 % sont aussi inclus. | page VPS + catalogue | OVHcloud | 2026-12-04 | high | primary |
| 1.8 | Point à vérifier : la famille d'add-ons obligatoire `automatedBackup` liste `option-auto-backup-2027-1-model1` à 0,35 € HT/mois, alors que la page indique la sauvegarde quotidienne comme « Inclus ». Il faut contrôler dans le tunnel de commande si 0,35 € HT s'ajoute au total. | catalogue API | OVHcloud | 2026-12-04 | low | primary (interprétation incertaine) |
| 1.9 | Hausse de prix 2026–2027 : rien d'annoncé sur les pages consultées. Le catalogue liste encore d'anciens plans « VPS-1 2026 » à côté de « VPS 2027 ». La hausse de mars/avril 2026 citée par l'agrégateur n'a pas été vérifiée. | — | — | — | unverified | — |

## 2. OVHcloud domaines

| # | Claim | Source URL | Publisher | Page consultée | Confidence | Class |
|---|---|---|---|---|---|---|
| 2.1 | .fr : création 4,99 € HT soit 5,99 € TTC la 1re année. Renouvellement 7,79 € HT/an soit 9,35 € TTC/an. Transfert 4,59 € HT soit 5,51 € TTC. | https://www.ovhcloud.com/fr/domains/tld/fr/ | OVHcloud | 2026-12-04 | high | primary |
| 2.2 | Le catalogue confirme les prix .fr (création 4,99 € HT, renouvellement 7,79 € HT). Une promo `domain_fr_renew_2026` (« .FR : 1 an offert ») est attachée au renouvellement et se termine le 2026-12-31. | https://eu.api.ovh.com/1.0/order/catalog/public/domain?ovhSubsidiary=FR | OVHcloud | 2026-12-04 | high | primary |
| 2.3 | .com : création 8,49 € HT soit 10,19 € TTC. Renouvellement 14,29 € HT/an soit 17,15 € TTC/an. Transfert 10,19 € TTC. | https://www.ovhcloud.com/fr/domains/tld/com/ + catalogue | OVHcloud | 2026-12-04 | high | primary |
| 2.4 | Les add-ons `dns-zone` (zone DNS) et `dnssec` sont à 0 €. `dnsanycast` est une option à 1,09 € HT/an. Le renouvellement automatique est inclus. | catalogue + pages TLD | OVHcloud | 2026-12-04 | high | primary |
| 2.5 | Masquage WHOIS / confidentialité : aucune mention trouvée sur les pages TLD .fr et .com consultées. | — | — | — | unverified | — |

## 3. Cloudflare Registrar .com

| # | Claim | Source URL | Publisher | Page consultée | Confidence | Class |
|---|---|---|---|---|---|---|
| 3.1 | Cloudflare dit vendre sans marge : « Registration, transfer, and renewal prices are always at or below what registries and ICANN charge us » et « does not mark up domain prices at all ». Le masquage WHOIS et le DNS sont gratuits. | https://www.cloudflare.com/products/registrar/ | Cloudflare | 2026-12-04 | high | primary |
| 3.2 | La page .com officielle ne donne pas de chiffre : « You pay what we pay … the registry may adjust their prices occasionally ». | https://www.cloudflare.com/application-services/products/registrar/buy-com-domains | Cloudflare | 2026-12-04 | high | primary |
| 3.3 | .com à 10,46 USD en création comme en renouvellement (« Updated 2026-12-04 »). | https://cfdomainpricing.com/ | tiers (non affilié) | 2026-12-04 | medium | third-party |
| 3.4 | Selon des résumés de presse spécialisée, le prix de gros Verisign .com passe de 10,26 à 10,97 USD au 1er novembre 2026. Le prix Cloudflare au coût serait alors d'environ 11,17 USD, ce qui contredit 3.3. | https://domainincite.com/?p=31668 (via recherche) | DomainIncite | non lu directement | low | third-party |

## 4. Contabo Cloud VPS (plus petit plan)

| # | Claim | Source URL | Publisher | Page consultée | Confidence | Class |
|---|---|---|---|---|---|---|
| 4.1 | Le plus petit plan est « Cloud VPS 4 » : 4 vCPU, 8 Go RAM, 100 Go SSD, 200 Mbit/s, trafic illimité. La page affiche « €5.50 → 4.40 € / month … for the first 24 months ». Le prix affiché est donc une remise liée à 24 mois. On ne sait pas si l'affichage par défaut est HT ou TTC (bascule Including/Excluding VAT). | https://contabo.com/en/vps/ | Contabo | 2026-12-04 | medium | primary |
| 4.2 | Frais d'installation : « a one-time charge that applies to new Cloud VPS 4 orders … For longer contracts, no setup fees apply ». Le montant n'apparaît pas dans le HTML statique. | idem | Contabo | 2026-12-04 | high (existence), unverified (montant) | primary |
| 4.3 | Prix mensuel sans engagement en TTC France : non affiché dans le HTML statique, car le configurateur est en JS. Le taux affiché pour la France est 20 % de TVA pour les particuliers. | idem | Contabo | 2026-12-04 | unverified (prix) | primary |
| 4.4 | Localisations UE : « We serve Europe … from 5 Data Centers in Germany. Select European Union while configuring ». Royaume-Uni : Portsmouth. Aucun datacenter en France. | https://contabo.com/en/locations/ | Contabo | 2026-12-04 | high | primary |
