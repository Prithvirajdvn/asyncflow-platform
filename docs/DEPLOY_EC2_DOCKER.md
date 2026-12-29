# EC2 Deployment Runbook: Hardened Docker Compose + Caddy 2 (Milestone 10)

This runbook deploys AsyncFlow on an AWS EC2 instance using hardened Docker Compose (`docker-compose.yml` + `compose.prod.yml`) with **Caddy 2** automatic HTTPS, two isolated networks (`frontend`, `backend`), non-root containers, read-only root filesystems, dropped Linux capabilities, resource limits, and log rotation.

- **Part A (Sections 0–6):** Deploy on a **fresh EC2 instance** (recommended for a newly created instance).
- **Part B (Section 7):** Migrate an **existing** `systemd` + host PostgreSQL server and roll back in under 5 minutes.

> **OS note:** Commands show **Amazon Linux 2023** (`ec2-user`, `dnf`) first, with **Ubuntu** (`ubuntu`, `apt`) equivalents right next to them.

---

## Architecture on EC2

```text
Internet
   │  TCP 80 (HTTP -> HTTPS redirect), TCP 443 (+ optional UDP 443)
   ▼
AWS Security Group  [ALLOW: 22 from your IP, 80 & 443 from 0.0.0.0/0]
                    [DENY/DO NOT ADD: 8080, 5432]
   ▼
proxy (caddy:2)              mem=128m, cpu=0.5, read_only, cap_drop=ALL + NET_BIND_SERVICE
   │  network: frontend
   ▼
app (asyncflow:local)        mem=640m, cpu=1.0, read_only, cap_drop=ALL, uid=10001
   │  network: backend (internal: true — no internet, proxy cannot reach db)
   ▼
db (postgres:16)             mem=256m, cpu=0.5, read_only, cap_drop=ALL, uid=999
   │
   ▼
volume: db-data (/var/lib/postgresql/data)
```

---

## Part A: Fresh EC2 Deployment

### 0. Pre-flight checklist (AWS Console & DNS)

1. **AWS Security Group** inbound rules:
   - `TCP 22` (SSH) → **My IP only** (never `0.0.0.0/0`).
   - `TCP 80` (HTTP) → `0.0.0.0/0` (needed for Let's Encrypt validation and HTTP→HTTPS redirect).
   - `TCP 443` (HTTPS) → `0.0.0.0/0` (add `UDP 443` only if you want HTTP/3).
   - Do **not** open `TCP 8080` or `TCP 5432`.
2. **Elastic IP & Domain name (for automatic HTTPS):**
   - Attach an Elastic IP to the instance (so the IP never changes on stop/start).
   - Point a domain `A` record (or a free subdomain from **DuckDNS**, e.g. `asyncflow-demo.duckdns.org`) to that public IP.
   - Verify DNS resolves from your laptop PowerShell:
     ```powershell
     Resolve-DnsName <YOUR_DOMAIN>
     ```
   - *No domain yet?* You can temporarily test over plain HTTP by setting `APP_DOMAIN=:80` (Caddy serves HTTP on port 80 without TLS) and switching back to your real domain once DNS is ready.
3. **RAM / instance size check:**
   - Default limits in `compose.prod.yml` sum to **1024 MB** (`proxy 128m + app 640m + db 256m`).
   - On **`t3.small` (2 GB RAM):** works as-is.
   - On **`t2.micro` / `t3.micro` (1 GB RAM):** add a 1 GB swap file so builds and runtime never hit OOM (see Step 1b), and consider lowering `app` to `mem_limit: 512m` (~384 MB heap), `db` to `192m`, and `proxy` to `96m`.

---

### 1. Connect to EC2 and install Docker + Compose plugin

From Windows PowerShell:
```powershell
# Amazon Linux 2023:
ssh -i C:\path\to\your-key.pem ec2-user@<EC2_PUBLIC_IP>

# Ubuntu:
ssh -i C:\path\to\your-key.pem ubuntu@<EC2_PUBLIC_IP>
```

#### 1a. Install Docker & Compose v2 plugin

**Amazon Linux 2023:**
```bash
sudo dnf update -y
sudo dnf install -y docker git

sudo mkdir -p /usr/local/lib/docker/cli-plugins
sudo curl -SL "https://github.com/docker/compose/releases/latest/download/docker-compose-linux-$(uname -m)" \
  -o /usr/local/lib/docker/cli-plugins/docker-compose
sudo chmod +x /usr/local/lib/docker/cli-plugins/docker-compose

sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"
```

**Ubuntu:**
```bash
sudo apt update && sudo apt install -y ca-certificates curl git
curl -fsSL https://get.docker.com | sudo sh
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"
```

**Log out (`exit`) and SSH back in** so the `docker` group takes effect, then verify:
```bash
docker --version
docker compose version
```

#### 1b. (Recommended on 1 GB RAM `t2/t3.micro`) Add 1 GB swap
Maven builds inside `docker compose up --build` can spike RAM. Add swap before building:
```bash
free -h
sudo fallocate -l 1G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
free -h
```

---

### 2. Clone the repository

```bash
sudo mkdir -p /opt/asyncflow
sudo chown "$USER":"$USER" /opt/asyncflow
git clone https://github.com/Prithvirajdvn/asyncflow-platform.git /opt/asyncflow
cd /opt/asyncflow
```

*(If the repo is private, create a fine-grained read-only GitHub Personal Access Token or a GitHub Deploy Key on EC2.)*

---

### 3. Generate secrets and create `.env.docker`

Generate strong production secrets directly on EC2 (never reuse local dev secrets):
```bash
# 24-character alphanumeric DB password (safe for JDBC/SQL/env files)
openssl rand -base64 32 | tr -dc 'A-Za-z0-9' | head -c 24; echo

# 64-character Base64 JWT signing secret (>= 32 chars required)
openssl rand -base64 48 | tr -d '\n'; echo
```

Copy the template, lock down permissions, and fill in real values:
```bash
cp .env.docker.example .env.docker
chmod 600 .env.docker
nano .env.docker
```

Confirm `.env.docker` contains:
```dotenv
POSTGRES_DB=asyncflow
DB_URL=jdbc:postgresql://db:5432/asyncflow
DB_USERNAME=asyncflow
DB_PASSWORD=<paste-generated-24-char-password>

SERVER_PORT=8080
SPRING_PROFILES_ACTIVE=prod

JWT_SECRET=<paste-generated-64-char-secret>
JWT_ACCESS_TOKEN_TTL=15m

APP_DOMAIN=<your-domain-e.g.-asyncflow-demo.duckdns.org>
ACME_EMAIL=<your-email@example.com>
```

Audit keys and lengths without printing secret values:
```bash
awk -F= '/^[A-Z]/{print $1, length($2)}' .env.docker
```

Validate the merged production Compose config (always pass `-f docker-compose.yml -f compose.prod.yml` so `docker-compose.override.yml` is **never** loaded on EC2):
```bash
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker config --quiet && echo "Compose config OK"
```

---

### 4. Prepare the `db` volume ownership (one-time)

Because `compose.prod.yml` runs `db` directly as non-root `user: "999:999"` with `read_only: true` and `cap_drop: ALL`, pre-create the `db-data` volume owned by `999:999` so PostgreSQL initializes cleanly on the very first boot:
```bash
docker volume create asyncflow_db-data
docker run --rm -v asyncflow_db-data:/data alpine chown -R 999:999 /data
```
*(Verify the exact project name prefix: Compose names volumes `<folder-name>_db-data`, which is `asyncflow_db-data` when cloned into `/opt/asyncflow`.)*

---

### 5. Build and start the full stack

```bash
cd /opt/asyncflow
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker up -d --build
```

Watch startup and confirm health:
```bash
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker ps
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker logs -f db app proxy
```
Press `Ctrl+C` to stop following logs. Expected:
- `db`, `app`, and `proxy` all show **`(healthy)`**.
- `app` logs show Flyway applied migrations `V1` and `V2`, then `Started AsyncFlowApplication`.
- `proxy` logs show Caddy obtained a Let's Encrypt TLS certificate for `APP_DOMAIN` (when using a real domain).

---

### 6. Smoke tests, hardening checks & reboot test

#### From your Windows PowerShell
```powershell
# 1. HTTP port 80 redirects to HTTPS (expect 308 Permanent Redirect)
curl.exe -I http://<YOUR_DOMAIN>/actuator/health

# 2. HTTPS returns 200 {"status":"UP"} plus HSTS/nosniff/DENY headers (no Server header)
curl.exe -i https://<YOUR_DOMAIN>/actuator/health

# 3. Confirm ports 8080 and 5432 are NOT reachable from outside (expect False for both)
Test-NetConnection <YOUR_DOMAIN> -Port 8080
Test-NetConnection <YOUR_DOMAIN> -Port 5432
```

Also run a quick API smoke test (register + login) or point the Postman collection's `baseUrl` at `https://<YOUR_DOMAIN>`.

#### On EC2 (SSH)
```bash
# Non-root UIDs
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker exec app id
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker exec db id

# Confirm proxy CANNOT reach db (backend network is internal: true)
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker exec proxy \
  sh -c "nc -zv -w 2 db 5432 || echo 'BLOCKED (expected)'"

# Check resource usage and listening host ports (only 22, 80, 443 should be public)
docker stats --no-stream
sudo ss -tlnp
```

#### Reboot persistence test
```bash
sudo reboot
```
Reconnect after ~60 seconds and confirm all 3 containers started back up automatically:
```bash
cd /opt/asyncflow
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker ps
curl -fsS "https://<YOUR_DOMAIN>/actuator/health"
```

---

## Deploying future code updates

```bash
cd /opt/asyncflow
git pull origin main
docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker up -d --build
docker image prune -f   # cleans up old untagged build images to save EC2 disk space
```

---

## Part B: Migrating an Existing `systemd` + Host PostgreSQL Server & Rollback

Skip this section on a fresh EC2 instance. Use it only if migrating an older EC2 server that already runs `asyncflow.service` + host `postgresql` + Nginx.

1. **Back up host PostgreSQL and record row counts:**
   ```bash
   mkdir -p /opt/asyncflow-backups && chmod 700 /opt/asyncflow-backups
   sudo systemctl stop asyncflow
   sudo systemctl stop nginx 2>/dev/null || true
   sudo -u postgres pg_dump -Fc -d asyncflow -f /opt/asyncflow-backups/asyncflow-final.dump
   sudo -u postgres psql -d asyncflow -c "
     SELECT table_name, (xpath('/row/cnt/text()', query_to_xml(format('SELECT count(*) AS cnt FROM %I.%I', table_schema, table_name), false, true, '')))[1]::text::int AS row_count
     FROM information_schema.tables WHERE table_schema = 'public' ORDER BY table_name;" \
     | tee /opt/asyncflow-backups/rowcounts-host.txt
   ```
2. **Start only `db` container (after Step 4 volume ownership), restore dump, and verify counts:**
   ```bash
   docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker up -d db
   docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker exec -T db \
     pg_restore -U asyncflow -d asyncflow --clean --if-exists --no-owner --no-privileges \
     < /opt/asyncflow-backups/asyncflow-final.dump
   docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker exec db \
     psql -U asyncflow -d asyncflow -c "
       SELECT table_name, (xpath('/row/cnt/text()', query_to_xml(format('SELECT count(*) AS cnt FROM %I.%I', table_schema, table_name), false, true, '')))[1]::text::int AS row_count
       FROM information_schema.tables WHERE table_schema = 'public' ORDER BY table_name;"
   ```
3. **Stop host PostgreSQL (keep its data for rollback), start the full stack, and smoke test.** Disable old services only after verification:
   ```bash
   sudo systemctl stop postgresql
   docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker up -d --build
   # After smoke tests pass:
   sudo systemctl disable asyncflow postgresql
   sudo systemctl disable nginx 2>/dev/null || true
   ```
4. **Rollback to `systemd` (<5 minutes):**
   ```bash
   cd /opt/asyncflow
   # Stop containers WITHOUT -v so container DB data stays intact for inspection
   docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker down
   sudo systemctl enable --now postgresql asyncflow
   sudo systemctl enable --now nginx 2>/dev/null || true
   sudo systemctl status asyncflow --no-pager
   curl -i http://localhost:8080/actuator/health
   ```

---

## Troubleshooting

- **Caddy fails to issue a TLS certificate:** confirm DNS `A` record points to the EC2 public IP, Security Group allows inbound `TCP 80` and `TCP 443`, and `APP_DOMAIN` matches the DNS name exactly. Check `docker compose -f docker-compose.yml -f compose.prod.yml --env-file .env.docker logs proxy`.
- **`permission denied` on `db-data` volume:** verify Step 4 ran with the exact volume name from `docker volume ls` (`chown -R 999:999 /data`).
- **Build hangs or container OOM-killed (`exit code 137`):** add the 1 GB swap file (Step 1b) and lower `mem_limit` values in `compose.prod.yml` for 1 GB instances.
- **`8080` or `5432` unexpectedly open on host:** you ran `docker compose up` without `-f docker-compose.yml -f compose.prod.yml`, which auto-loaded `docker-compose.override.yml`.
- **Docker pulls/rebuilds slowly or disk fills up:** run `docker system df` and `docker image prune -f`.
