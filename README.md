# Atlas Assist

Spring Boot 3.2.3 starter service for **Project Atlas Assist**, backed by **PostgreSQL 17**.

**Stack:** Java 21 · Spring Boot 3.2.3 · Spring Web · Spring Data JPA · Jakarta Validation · Lombok · PostgreSQL 17

## Run it

```bash
# 1. Start Postgres 17
docker compose up -d

# 2. Start the app
mvn spring-boot:run
```

The app listens on `http://localhost:8080`. Connection settings live in
`src/main/resources/application.yml` and can be overridden with environment variables:

| Variable      | Default                                        |
|---------------|------------------------------------------------|
| `DB_URL`      | `jdbc:postgresql://localhost:5432/atlas_assist` |
| `DB_USERNAME` | `atlas`                                        |
| `DB_PASSWORD` | `atlas`                                        |
| `DDL_AUTO`    | `update`                                       |
| `SERVER_PORT` | `8080`                                         |

## Sample API

`/api/captures` — create, read, list (paged, optional `?status=`), update, delete.

```bash
curl -X POST localhost:8080/api/captures \
  -H 'Content-Type: application/json' \
  -d '{"name":"First capture","source":"manual","payload":"hello atlas"}'

curl localhost:8080/api/captures
```

## Layout

```
com.atlas.assist
├── AtlasAssistApplication
├── domain        Capture entity, CaptureStatus enum
├── repository    Spring Data JPA repositories
├── service       business logic (transactional)
└── web           REST controller, DTOs, exception handler
```

## Notes

- `ddl-auto: update` is for bootstrapping only. For production, set `DDL_AUTO=validate`
  and manage schema with Flyway or Liquibase.
- Rename/replace the sample `Capture` entity with your real Atlas domain model.
