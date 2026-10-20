# AsyncFlow

Task management backend (Java 17, Spring Boot 3, PostgreSQL, Flyway). Currently at **Milestone 2: schema, entities and repositories**.

## Prerequisites (Windows)

- JDK 17 (e.g. `winget install EclipseAdoptium.Temurin.17.JDK`)
- Maven 3.9+ (zip from maven.apache.org, or `choco install maven`)
- PostgreSQL 14+ (EDB installer, or `winget install PostgreSQL.PostgreSQL.16`)
  - Alternative if you prefer not to install it: a throwaway container just for the database,
    `docker run --name asyncflow-db -e POSTGRES_PASSWORD=postgres -p 5432:5432 -d postgres:16`

Check: `java -version`, `mvn -version`, `psql --version`

## Database setup

```sql
-- psql -U postgres
CREATE USER asyncflow WITH PASSWORD 'choose-a-password';
CREATE DATABASE asyncflow OWNER asyncflow;
CREATE DATABASE asyncflow_test OWNER asyncflow;
```

## Configure

```powershell
Copy-Item .env.example .env
# edit .env and set the real passwords
```

## Run, test, verify

```powershell
mvn spring-boot:run
mvn test
curl http://localhost:8080/actuator/health   # expect {"status":"UP"}
```

## Troubleshooting

- `Could not resolve placeholder 'DB_URL'`: `.env` is missing or you are not running from the project root.
- `password authentication failed`: password in `.env` does not match the one set in `CREATE USER`.
- `Connection refused`: PostgreSQL service is not running (check Windows Services).
- `Unsupported Database: PostgreSQL`: `flyway-database-postgresql` missing from `pom.xml`.
