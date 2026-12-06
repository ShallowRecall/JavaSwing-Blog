# Repository Guidelines

## Project Structure & Module Organization

Java 17 Swing desktop blog client over MySQL 8, built with Maven. Production code lives in `src/main/java/com/zyproject/`: `domain` (records and enums), `repository` (persistence interfaces), `jdbc` (MySQL implementations and the only package that writes SQL), `service` (authorization and the article review workflow), `security` (BCrypt), `config` and `db` (settings, HikariCP, Flyway), and `ui` (Swing windows). Entry points are `BlogApplication` and `AdminBootstrap`. Flyway migrations sit in `src/main/resources/db/migration/` and tests in `src/test/java/`. The pre-Maven code under `src/com/zyproject/` is reference only and never compiled; do not import from it.

## Build, Test, and Development Commands

```sh
mvn verify                     # compile and run unit tests
mvn -Dblog.it=true verify      # also run MySQL integration tests (needs Docker)
mvn exec:java                  # run the app: migrate, then open the login window
mvn exec:java -Dblog.main.class=com.zyproject.AdminBootstrap   # create the first account
mvn package -Ppackage-app      # jpackage image in target/installer (jpackage on PATH)
```

Configure the database with `-Dblog.db.url`, `-Dblog.db.user`, and `-Dblog.db.password`, or the matching `BLOG_DB_*` variables; properties win.

## Coding Style & Naming Conventions

Use four-space indentation, UTF-8, `PascalCase` types, and `camelCase` members. No formatter or linter is configured, so match the surrounding code. Keep JDBC in try-with-resources, wrap multi-statement writes in `JdbcSupport.inTransaction`, and change an article's status only through the conditional updates `updateStatus(id, expected, next)` and `ReviewEventRepository.apply`. Keep every database call off the Swing event dispatch thread with `UiSupport.runAsync`. User-facing text is Chinese.

## Testing Guidelines

Tests use JUnit 5. Unit tests end in `Test` and use in-memory fakes such as `RecordingArticles`; add one for every changed service rule. `WorkspaceSmokeTest` builds the Swing windows and is skipped without a display. Integration tests end in `IT`, are gated by `-Dblog.it=true`, share the `TestDatabase` MySQL 8.4 container, and must create their own users; add one for every changed SQL statement or migration. With colima, first export `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock` and `TESTCONTAINERS_RYUK_DISABLED=true`.

## Commit & Pull Request Guidelines

History has no fixed convention; use an imperative subject with an optional scope, for example `service: lock published articles`. Pull requests should state the behavior change, any migration or configuration it needs, the verification commands run, and a screenshot for UI changes.

## Security & Configuration Tips

Never commit passwords, connection strings, or data dumps. Migrations are append-only: add `V3__description.sql` instead of editing an applied file, and never insert accounts or password hashes in them. The legacy `db_blog.sql` and `util/DbUtil.java` contain plaintext passwords; treat them as reference data.
