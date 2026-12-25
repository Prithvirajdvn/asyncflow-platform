# Docker & Local Compose Guide (Milestone 8)

AsyncFlow ships with a multi-stage `Dockerfile` and a Docker Compose stack so the application and PostgreSQL 16 can run locally in isolated containers with the same `prod` configuration used in cloud deployments.

## How it works

### `Dockerfile` (multi-stage build)
1. **Build stage (`maven:3.9-eclipse-temurin-17`):**
   - Copies `pom.xml` first and runs `mvn -B -q dependency:go-offline`. Because Docker caches each layer, Maven dependencies are only re-downloaded when `pom.xml` changes—not on every Java edit.
   - Copies `src/` and runs `mvn -B package -DskipTests`, removes `target/*.original`, and renames the executable Spring Boot fat JAR to `target/app.jar`.
2. **Runtime stage (`eclipse-temurin:17-jre`):**
   - Ships only the JRE and `app.jar` (no Maven, no JDK, no source code).
   - Creates a dedicated system group/user (`appgroup` / `appuser`, UID/GID `10001`) and runs the process as `appuser` (non-root).
   - Uses exec-form `ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]`:
     - **Exec form** makes Java PID 1 so `docker stop` sends `SIGTERM` directly to Spring Boot, triggering graceful shutdown (`server.shutdown: graceful`).
     - **`-XX:MaxRAMPercentage=75.0`** lets the JVM size its heap relative to the container's memory limit instead of the host machine's RAM.

### `.dockerignore`
Excludes `target/`, `.git/`, `.idea/`, `.vscode/`, `*.iml`, `.env`, `.env.*`, `aws-secrets.txt*`, and `*.log` from the Docker build context. This keeps builds fast and prevents local secrets or build artifacts from being copied into an image layer.

### `docker-compose.yml` & `docker-compose.override.yml`
- **`db` (`postgres:16`):** stores data in the named volume `db-data` mounted at `/var/lib/postgresql/data` and reports readiness via `pg_isready`.
- **`app` (`asyncflow:local`):** reads runtime settings from `.env.docker`, forces `SPRING_PROFILES_ACTIVE=prod` (unless overridden), waits until `db` is healthy (`depends_on: condition: service_healthy`), restarts automatically (`unless-stopped`), and checks `http://127.0.0.1:8080/actuator/health` for `"status":"UP"` using bash `/dev/tcp` (no extra packages needed in the JRE image).
- **`docker-compose.override.yml`:** automatically merged by Compose during local development. It publishes `app` on `127.0.0.1:8080` and `db` on `127.0.0.1:5432` **only** (loopback interface, not reachable from the local network). The base `docker-compose.yml` publishes no ports by default.

## How the containers connect

Docker Compose creates a private bridge network for the project. Inside that network, containers reach each other by service name:

- `app` connects to PostgreSQL using `DB_URL=jdbc:postgresql://db:5432/asyncflow` (the hostname is `db`, not `localhost`).
- On the developer machine, tools like Postman or pgAdmin connect through the loopback bindings from `docker-compose.override.yml`: `http://localhost:8080` for the API and `127.0.0.1:5432` for PostgreSQL.
- `app` does not start until `db`'s `pg_isready` healthcheck passes. Flyway then runs migrations (`V1`, `V2`, ...) automatically on startup.

## How to run (PowerShell)

1. **Create the Docker env file** (git-ignored; never commit it):

```powershell
Copy-Item .env.docker.example .env.docker
```

2. **Edit `.env.docker`:** set a strong `DB_PASSWORD` and a random `JWT_SECRET` (at least 32 characters). Generate one in PowerShell:

```powershell
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

3. **Build and start both containers:**

```powershell
docker compose --env-file .env.docker up --build -d
```

> Pass `--env-file .env.docker` so Compose interpolates `POSTGRES_DB`, `DB_USERNAME`, and `DB_PASSWORD` for the `db` service from the same file that `app` loads via `env_file`.

4. **Check status and logs:**

```powershell
docker compose --env-file .env.docker ps
docker compose --env-file .env.docker logs -f app
```

## Verification

1. **Health endpoint:**

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Expected: `status : UP`.

2. **Flyway migrations ran:** in `docker compose --env-file .env.docker logs app`, look for Flyway applying/validating `V1` and `V2`, followed by `Started AsyncFlowApplication`.

3. **Postman collection:** import `docs/postman/AsyncFlow.postman_collection.json`, confirm `baseUrl` is `http://localhost:8080`, and run folders `0` through `9`.

4. **Non-root container user:**

```powershell
docker compose --env-file .env.docker exec app id
```

Expected: `uid=10001(appuser) gid=10001(appgroup) groups=10001(appgroup)`.

5. **Image size:**

```powershell
docker image ls asyncflow:local
```

## How to stop and reset data

- **Stop containers, keep database data:**

```powershell
docker compose --env-file .env.docker down
```

- **Stop containers AND delete database data (fresh start):**

```powershell
docker compose --env-file .env.docker down -v
```

`down -v` removes the `db-data` named volume. On the next `up`, PostgreSQL initializes a fresh database and Flyway reapplies all migrations from `V1`.

## Troubleshooting

- **`required variable DB_PASSWORD is missing a value`:** pass `--env-file .env.docker` to `docker compose`.
- **Port `5432` already in use:** your local Windows PostgreSQL service is listening on `5432`. Either stop it while using Docker or change the host port in `docker-compose.override.yml` (for example, `"127.0.0.1:5433:5432"`). Note that `app` still talks to `db:5432` inside the Compose network.
- **Healthcheck stays `starting` or `unhealthy`:** check `docker compose --env-file .env.docker logs app` for missing/short `JWT_SECRET` or database authentication errors.
- **Stale DB password after changing `.env.docker`:** PostgreSQL only reads `POSTGRES_PASSWORD` when initializing an empty volume. Run `down -v` (destroys local container data) before restarting with the new password.
