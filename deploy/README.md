# Déploiement

L'application tourne en conteneurs Docker, avec le même `compose.yaml` en local et en production (NFR-8). Sa configuration passe uniquement par `ADMIN_SECRET`, `DB_PATH` et `PUBLIC_HOST`, et l'image ne contient ni secret ni code propre à l'hébergeur (NFR-10).

Ce document décrit l'hébergement retenu et la préparation d'un VPS neuf. Le déploiement lui-même, par `deploy.sh`, arrive avec l'entrée 1.3.

## Hébergement retenu

| | |
|---|---|
| Hébergeur | OVHcloud |
| Offre | VPS-1, sans engagement : 2 vCPU, 4 Go de RAM, 40 Go NVMe, IPv4 et IPv6 incluses |
| Datacenter | France |
| Système | Ubuntu 26.04 LTS |
| Domaine | aucun. `PUBLIC_HOST` est le nom que donne OVH au VPS, de la forme `vps-xxxxxxxx.vps.ovh.net` |
| Coût mensuel | 5,39 € TTC, sans domaine (prix catalogue relevé le 2026-12-04, plafond 10 €) |

Le choix vient de la recherche `_bmad-output/initiative-belote/research-hebergeur-vps-et-domaine/`, qui compare OVH, Contabo, IONOS, Hetzner, Scaleway et netcup. Payer au mois laisse la porte ouverte : passer à l'engagement de 12 mois (4,57 €) seulement après une semaine de jeu.

**Le nom d'hôte OVH et le certificat.** `vps.ovh.net` ne figure pas dans la Public Suffix List : la limite de Let's Encrypt par domaine enregistré est donc partagée par tous les clients OVH. Si Let's Encrypt refuse le certificat, Caddy se tourne de lui-même vers ZeroSSL, l'autre émetteur de sa configuration par défaut.

**Passer à un vrai domaine plus tard.** Réserver le domaine, créer un enregistrement `A` (et `AAAA`) vers l'IP du VPS, puis changer `PUBLIC_HOST` sur le VPS et redéployer. Aucune modification de code.

## Préparer un VPS neuf

Les commandes ci-dessous supposent `PUBLIC_HOST` défini sur le poste de l'auteur, par exemple `export PUBLIC_HOST=vps-xxxxxxxx.vps.ovh.net`.

### 1. Commander

Dans l'espace client OVH : VPS-1, sans engagement, datacenter en France, image Ubuntu 26.04. Ajouter sa clé SSH publique à la commande. OVH crée l'utilisateur `ubuntu`, membre de `sudo`, et donne le nom `vps-xxxxxxxx.vps.ovh.net` dans le courriel de livraison.

### 2. Premier accès

```sh
ssh ubuntu@$PUBLIC_HOST
sudo apt update && sudo apt full-upgrade -y
```

Si OVH a envoyé un mot de passe au lieu d'utiliser la clé, la copier d'abord avec `ssh-copy-id ubuntu@$PUBLIC_HOST`.

### 3. SSH par clé uniquement

Garder la session ouverte pendant cette étape, et tester dans un second terminal avant de la fermer.

```sh
sudo tee /etc/ssh/sshd_config.d/10-belote.conf >/dev/null <<'EOF'
PermitRootLogin no
PasswordAuthentication no
KbdInteractiveAuthentication no
EOF
sudo sshd -t && sudo systemctl reload ssh
```

Le fichier commence par `10-` pour passer avant `50-cloud-init.conf` : pour chaque option, `sshd` garde la première valeur lue.

### 4. Pare-feu

```sh
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow 22/tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw allow 443/udp
sudo ufw enable
```

Docker écrit ses propres règles `iptables` et un port publié par un conteneur contourne `ufw`. Dans `compose.yaml`, seul Caddy publie des ports (80 et 443), déjà ouverts ci-dessus. Ne pas publier d'autre port.

### 5. Docker

Depuis le dépôt officiel de Docker, qui propose Compose v5 pour Ubuntu 26.04 :

```sh
sudo apt install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}")
Components: stable
Signed-By: /etc/apt/keyrings/docker.asc
EOF
sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo usermod -aG docker ubuntu
```

Se déconnecter puis se reconnecter pour que le groupe `docker` soit pris en compte.

### 6. Vérifier

Depuis le poste de l'auteur :

| Commande | Attendu |
|---|---|
| `ssh ubuntu@$PUBLIC_HOST` | un shell s'ouvre |
| `ssh ubuntu@$PUBLIC_HOST docker compose version` | `Docker Compose version v5.x` |
| `dig +short $PUBLIC_HOST` | l'IPv4 du VPS |
| `ssh root@$PUBLIC_HOST` | refusé |
| `ssh -o PubkeyAuthentication=no ubuntu@$PUBLIC_HOST` | refusé, sans demande de mot de passe |
| `ssh ubuntu@$PUBLIC_HOST sudo ufw status` | seulement 22/tcp, 80/tcp, 443/tcp et 443/udp |

Et sur la facture OVH : 10 € TTC par mois au plus.
