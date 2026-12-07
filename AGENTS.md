# Repository Guidelines

## Project Structure & Module Organization

Java 17 blog over MySQL 8, built with Maven: a Swing desktop client for writing and review, and a public web site. Code lives in `src/main/java/com/zyproject/`: `domain` (records), `repository` (persistence interfaces), `jdbc` (the only package that writes SQL), `service` (authorization and the review workflow), `security` (BCrypt), `config` and `db` (settings, HikariCP, Flyway), `ui` (Swing windows), and `site` (visitor pages; stylesheet in `src/main/resources/site/`). Migrations sit in `src/main/resources/db/migration/` and tests in `src/test/java/`. Never import from the uncompiled legacy code in `src/com/zyproject/`.

## Build, Test, and Development Commands

```sh
mvn verify                     # build and run unit tests
mvn -Dblog.it=true verify      # with integration tests (needs Docker)
mvn exec:java                  # desktop client (migrates first)
mvn exec:java -Dblog.main.class=com.zyproject.AdminBootstrap    # create the first account
mvn exec:java -Dblog.main.class=com.zyproject.SiteApplication   # public site on http://127.0.0.1:8080
mvn package -Ppackage-app      # app image in target/installer (jpackage on PATH)
```

Settings come from `blog.db.*` or `BLOG_DB_*` and, for the site, `blog.site.*` or `BLOG_SITE_*` (`bind`, `port`, `title`, `description`, `trust-proxy`). Properties win.

## Coding Style & Naming Conventions

Use four-space indentation, UTF-8, `PascalCase` types, and `camelCase` members; no formatter or linter, so match the surrounding code. Keep JDBC in try-with-resources, wrap multi-statement writes in `JdbcSupport.inTransaction`, and change an article's status only through the conditional updates `updateStatus(id, expected, next)` and `ReviewEventRepository.apply`. Keep database calls off the event dispatch thread with `UiSupport.runAsync`. User-facing text is Chinese.

## Testing Guidelines

Tests use JUnit 5; unit tests end in `Test` and use in-memory fakes such as `RecordingArticles`. Add one for every changed service rule. `WorkspaceSmokeTest` needs a display; `SiteHandlerTest` drives the site over HTTP. Integration tests end in `IT`, run with `-Dblog.it=true`, share the `TestDatabase` MySQL 8.4 container, and must create their own users; add one for every changed SQL statement or migration. With colima, export `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock` and `TESTCONTAINERS_RYUK_DISABLED=true`.

## Commit & Pull Request Guidelines

Use an imperative subject with a scope: `ui: give every window one visual language`. Pull requests state the behavior change, any configuration it needs, the verification commands, and a screenshot for UI changes.

## Site Conventions

`SiteHandler` routes, `SitePages` reads through the services, and `Templates` renders. Stored text reaches a template only through `Html`: `Html.body` turns Markdown into HTML and `Html.excerpt` gives plain words. Pages carry no scripts and a `default-src 'none'` policy. Read articles through `ArticleService.findPage(query, null)` or `findPublished`, never through a repository, so drafts stay out. Every POST form carries a hidden `csrf` equal to the `blog_form` cookie. Sessions (`Sessions`) and rate limits (`Throttle`) live in memory, so a restart forgets them.

## UI Conventions

Build controls with `Kit`, with colors and sizes from `UiTheme`. Mark invalid input with `ProblemLabel`, wrap text with `WrappedLabel` or `Column`, and report a failure with `UiSupport.showError` or `StartupError`, saying what to do before what went wrong. Ask and tell through `Dialogs`, never `JOptionPane`. Never name a constant `WIDTH` or `HEIGHT` in a component class: every component inherits both, with the value 1.

## Security & Configuration Tips

Never commit passwords, connection strings, or data dumps; legacy `db_blog.sql` and `util/DbUtil.java` hold them. Migrations are append-only: add `V3__description.sql` instead of editing an applied file, and never insert accounts or password hashes. Behind a reverse proxy (`deploy/Caddyfile`) keep the site on `127.0.0.1` and set `blog.site.trust-proxy=true`; only then are `X-Forwarded-Proto` and the last address in `X-Forwarded-For` believed.
