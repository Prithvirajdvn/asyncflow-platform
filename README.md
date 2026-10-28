# AsyncFlow

Task management backend (Java 17, Spring Boot 3, PostgreSQL, Flyway, JWT security).
Currently at **Milestone 5: comments, activity history and notifications**.
API: `docs/API.md`. File-by-file reference: `docs/PROJECT_FILES.md`.

## Prerequisites (Windows)

- JDK 17 (IntelliJ can download it: File > Project Structure > SDK > Download JDK)
- Maven 3.9+ (IntelliJ bundles one) and PostgreSQL 14+ (16 or 18 is fine)
- Postman (for trying the API)

## Database setup

```sql
-- pgAdmin Query Tool, or: psql -U postgres
CREATE USER asyncflow WITH PASSWORD 'choose-a-password';
CREATE DATABASE asyncflow OWNER asyncflow;
CREATE DATABASE asyncflow_test OWNER asyncflow;
```

## Configure

```powershell
Copy-Item .env.example .env
```

Edit `.env` (it is git-ignored, never commit it):
- set the two database passwords;
- set `JWT_SECRET` to a long random value (at least 32 characters). Generate one in PowerShell:

```powershell
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

The app refuses to start without a valid `JWT_SECRET`. Tests use their own fixed test-only secret.

## Run and test

```powershell
mvn spring-boot:run
mvn test
```

Check: `http://localhost:8080/actuator/health` returns `{"status":"UP"}` (the only public endpoint besides register and login).

## Try the API

1. Import `docs/postman/AsyncFlow-M5.postman_collection.json` into Postman.
2. Run folder **0. Setup** (registers and logs in three users; tokens are saved as variables).
3. Run the other folders in order (folder 7 switches to bob for you; folder 8 holds the destructive requests: delete, remove, logout, so run it last). Change the collection variable `actingAs` (`alice`, `bob`, `carol`) to call as another user.
4. Tokens last `JWT_ACCESS_TOKEN_TTL` (60 minutes with the provided `.env.example`). After that, run the Login requests again.

Admin endpoints need the ADMIN role: `UPDATE users SET role = 'ADMIN' WHERE email = '...';`, then log in again.

## Troubleshooting

- `Could not resolve placeholder 'DB_URL'` or `'JWT_SECRET'`: `.env` is missing, misnamed, or the run configuration's working directory is not the project root.
- `app.jwt.secret ... must be at least 32 characters`: use a longer `JWT_SECRET`.
- `password authentication failed`: the password in `.env` does not match the database user.
- `NoUniqueBeanDefinitionException ... CurrentUserProvider`: the old `HeaderCurrentUserProvider.java` is still in `src/main/java/com/asyncflow/security`. Delete it.
- `401` right after logging in: the `Authorization` header must be exactly `Bearer <token>`; the token may have expired.
- Log line `Encoded password does not look like BCrypt`: a leftover Milestone 3 test user with a dummy password tried to log in. Register a new account instead.
