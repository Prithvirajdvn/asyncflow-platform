# AsyncFlow AWS EC2 Deployment Guide: Commands & Explanations

This document records the complete step-by-step deployment workflow used to host the **AsyncFlow** Spring Boot application on an AWS EC2 Ubuntu server with PostgreSQL 16, `systemd`, Nginx, and optional TLS/HTTPS.

---

## Step 1: Secret Generation (Local Windows PowerShell)

Before configuring the database or application, cryptographically secure random strings were generated so production credentials would never reuse local development secrets.

### Commands Used
```powershell
# 1. Generate a 48-byte Base64 JWT secret (~64 characters)
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)

# 2. Generate a 24-character alphanumeric Database password
$chars = [char[]]'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
$b = New-Object byte[] 24; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
-join ($b | ForEach-Object { $chars[$_ % $chars.Length] })
```

### Why They Were Used
* **`RandomNumberGenerator`:** Uses the operating system's cryptographic random number generator rather than predictable pseudo-random generators.
* **64-character JWT secret:** Satisfies HS256 signing requirements (minimum 256 bits / 32 characters) with high entropy.
* **Alphanumeric-only DB password:** Avoids special shell/SQL characters (such as `$`, `'`, or `\`) that can break `.env` files or SQL string interpolation.

---

## Step 2: PostgreSQL Database & User Setup

### Commands Used
```bash
# 1. Enter the PostgreSQL interactive shell as the default postgres superuser
sudo -u postgres psql
```

Inside the `postgres=#` prompt:
```sql
-- 2. Create the dedicated application database
CREATE DATABASE asyncflow;

-- 3. Create a dedicated application role with an encrypted password
CREATE USER asyncflow WITH ENCRYPTED PASSWORD '<YOUR_24_CHAR_DB_PASSWORD>';

-- 4. Grant database-level privileges
GRANT ALL PRIVILEGES ON DATABASE asyncflow TO asyncflow;

-- 5. Switch connection into the new asyncflow database
\c asyncflow

-- 6. Grant public schema permissions (required in PostgreSQL 15+)
GRANT ALL ON SCHEMA public TO asyncflow;

-- 7. Exit the PostgreSQL shell
\q
```

### Why They Were Used
* **`sudo -u postgres psql`:** Executes `psql` as the `postgres` system user, which uses peer authentication on Ubuntu to grant initial administrative access.
* **Dedicated `asyncflow` user:** Follows the principle of least privilege so the Spring Boot application never connects as the `postgres` superuser.
* **`GRANT ALL ON SCHEMA public`:** Starting in PostgreSQL 15, non-superusers no longer have default `CREATE` privileges on the `public` schema. Without this grant, Flyway migrations fail on startup when creating tables.

---

## Step 3: Server Directory Preparation & Artifact Upload

### Commands Used (on EC2 SSH Terminal)
```bash
# 1. Create the application directory
sudo mkdir -p /opt/asyncflow

# 2. Transfer directory ownership to the ubuntu user
sudo chown ubuntu:ubuntu /opt/asyncflow

# 3. Verify directory permissions and ownership
ls -ld /opt/asyncflow
```

### Command Used (on Local Windows PowerShell)
```powershell
# 4. Upload the compiled Spring Boot fat JAR over SSH
scp -i C:\Users\dvnpr\.ssh\asyncflow-key.pem target\asyncflow-0.1.0-SNAPSHOT.jar ubuntu@<YOUR_PUBLIC_IP>:/opt/asyncflow/
```

### Command Used (on EC2 SSH Terminal)
```bash
# 5. Verify the uploaded JAR file size and integrity
ls -lh /opt/asyncflow/
```

### Why They Were Used
* **`/opt/asyncflow`:** `/opt` is the Linux standard directory for self-contained custom or third-party software packages.
* **`sudo chown ubuntu:ubuntu`:** Because `sudo mkdir` creates directories owned by `root`, changing ownership allows `scp` uploads as `ubuntu` without permission errors.
* **`scp -i ...`:** Securely transfers the compiled `.jar` file over an encrypted SSH tunnel authenticated via your `.pem` private key.
* **`ls -lh`:** Lists file metadata in human-readable sizes (`-h`, e.g., `54M`) to confirm the entire JAR transferred without truncation.

---

## Step 4: Externalized Production Configuration (`asyncflow.env`)

### Commands Used
```bash
# 1. Write environment variables to /opt/asyncflow/asyncflow.env
cat << 'EOF' > /opt/asyncflow/asyncflow.env
SPRING_PROFILES_ACTIVE=prod
SERVER_PORT=8080
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/asyncflow
SPRING_DATASOURCE_USERNAME=asyncflow
SPRING_DATASOURCE_PASSWORD=<YOUR_24_CHAR_DB_PASSWORD>
JWT_SECRET=<YOUR_64_CHAR_JWT_SECRET>
EOF

# 2. Restrict file permissions to owner read/write only (600)
chmod 600 /opt/asyncflow/asyncflow.env
```

### Verification & Secret Rotation Commands Used
```bash
# Inspect keys safely with secrets masked
sed -E 's/(PASSWORD|SECRET)=.*/\1=***REDACTED***/' /opt/asyncflow/asyncflow.env

# Check for leftover placeholder brackets or blank lines
grep -E '[<>]|^$' /opt/asyncflow/asyncflow.env || echo "Format clean"

# Verify character lengths of each variable value without printing secrets
awk -F= '{print $1, length($2)}' /opt/asyncflow/asyncflow.env

# Inspect internal application.yml from inside the packaged JAR
unzip -p /opt/asyncflow/asyncflow-0.1.0-SNAPSHOT.jar BOOT-INF/classes/application.yml | sed -n '40,55p'

# Rotate DB password and JWT secret directly on the server without echoing to terminal
NEW_DB_PASS=$(openssl rand -base64 32 | tr -dc 'A-Za-z0-9' | head -c 24)
sudo -u postgres psql -c "ALTER USER asyncflow WITH PASSWORD '${NEW_DB_PASS}';"
sed -i "s/^SPRING_DATASOURCE_PASSWORD=.*/SPRING_DATASOURCE_PASSWORD=${NEW_DB_PASS}/" /opt/asyncflow/asyncflow.env
unset NEW_DB_PASS

NEW_JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')
sed -i "s|^JWT_SECRET=.*|JWT_SECRET=${NEW_JWT_SECRET}|" /opt/asyncflow/asyncflow.env
unset NEW_JWT_SECRET
```

### Why They Were Used
* **`chmod 600` (`-rw-------`):** Prevents other system users or processes from reading sensitive database credentials and JWT signing keys.
* **`sed` / `awk` / `grep`:** Allows auditing syntax, placeholder removal, and secret string lengths without leaking raw credentials into terminal logs.
* **`unzip -p`:** Prints a specific file (`application.yml`) from inside the `.jar` archive directly to standard output without extracting the archive on disk.
* **`openssl rand` + `unset`:** Generates fresh cryptographic secrets directly in memory on the server, writes them to disk, and clears the shell variables immediately.

---

## Step 5: Background Service Management (`systemd`)

### Commands Used
```bash
# 1. Create the systemd unit file
sudo tee /etc/systemd/system/asyncflow.service > /dev/null << 'EOF'
[Unit]
Description=AsyncFlow Spring Boot Application
After=network.target postgresql.service
Requires=postgresql.service

[Service]
User=ubuntu
Group=ubuntu
WorkingDirectory=/opt/asyncflow
EnvironmentFile=/opt/asyncflow/asyncflow.env
ExecStart=/usr/bin/java -Xms256m -Xmx512m -jar /opt/asyncflow/asyncflow-0.1.0-SNAPSHOT.jar
SuccessExitStatus=143
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
EOF

# 2. Reload systemd daemon, enable startup on boot, and start the service
sudo systemctl daemon-reload
sudo systemctl enable asyncflow
sudo systemctl start asyncflow

# 3. Check service status, logs, and local health endpoint
sudo systemctl status asyncflow
sudo journalctl -u asyncflow -n 25 --no-pager
curl -i http://localhost:8080/actuator/health
```

### Why They Were Used
* **`After=` & `Requires=postgresql.service`:** Ensures PostgreSQL starts before Spring Boot attempts to open database connections on server boot.
* **`EnvironmentFile=`:** Loads secrets cleanly into the process environment so they are never visible in `ps aux` command-line arguments.
* **`-Xms256m -Xmx512m`:** Caps JVM heap memory at 512 MB so Java, PostgreSQL, and Nginx fit comfortably within a 1 GB RAM micro instance without triggering the Linux Out-Of-Memory (OOM) killer.
* **`SuccessExitStatus=143`:** Recognizes exit code `143` (Java's exit status on graceful `SIGTERM`) as a normal shutdown rather than a crash.
* **`Restart=always`:** Automatically restarts the application if it crashes or exits unexpectedly.

---

## Step 6: Nginx Reverse Proxy Configuration

### Commands Used
```bash
# 1. Install Nginx
sudo apt install -y nginx

# 2. Create the AsyncFlow reverse proxy server block
sudo tee /etc/nginx/sites-available/asyncflow > /dev/null << 'EOF'
server {
    listen 80;
    server_name _;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
EOF

# 3. Enable the site and remove the default Nginx welcome site
sudo ln -sf /etc/nginx/sites-available/asyncflow /etc/nginx/sites-enabled/asyncflow
sudo rm -f /etc/nginx/sites-enabled/default

# 4. Validate Nginx configuration syntax and reload
sudo nginx -t && sudo systemctl reload nginx
```

### Why They Were Used
* **Reverse Proxy (`proxy_pass http://127.0.0.1:8080`):** Exposes the application publicly on standard HTTP port `80` while keeping Tomcat bound internally on port `8080`.
* **`X-Forwarded-*` headers:** Passes the client's original IP address, host, and protocol (`http`/`https`) downstream to Spring Boot so logging, rate limiting, and redirect URLs work accurately.
* **`sudo nginx -t`:** Validates configuration syntax before reloading so a typo never takes down the live web server.

---

## Step 7: Optional TLS / HTTPS Setup (Certbot & Let's Encrypt)

*(Requires a custom domain or free DuckDNS subdomain pointed to your EC2 Elastic IP, with inbound TCP port `443` open in your AWS Security Group.)*

### Commands Used
```bash
# 1. Set your domain name in Nginx and reload
sudo sed -i "s/server_name _;/server_name <YOUR_DOMAIN>;/" /etc/nginx/sites-available/asyncflow
sudo nginx -t && sudo systemctl reload nginx

# 2. Install Certbot and the Nginx plugin
sudo apt update && sudo apt install -y certbot python3-certbot-nginx

# 3. Obtain a free Let's Encrypt TLS certificate and configure HTTPS redirect
sudo certbot --nginx -d <YOUR_DOMAIN> --non-interactive --agree-tos -m <YOUR_EMAIL> --redirect

# 4. Test automatic certificate renewal
sudo certbot renew --dry-run
```

### Why They Were Used
* **`certbot --nginx --redirect`:** Automates domain validation, downloads free TLS certificates to `/etc/letsencrypt/live/`, configures Nginx on port `443 ssl`, and enforces an HTTP-to-HTTPS `301` redirect.
* **`certbot renew --dry-run`:** Confirms the automated renewal timer works properly before the 90-day certificate expiration window.