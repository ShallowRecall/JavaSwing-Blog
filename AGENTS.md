# Repository Guidelines

## Project Structure & Module Organization

Java 17 blog over MySQL 8, built with Maven: a Swing desktop client for writing and review, and a public web site. Code lives in `src/main/java/com/zyproject/`: `domain` (records), `repository` (persistence interfaces), `jdbc` (the only package that writes SQL), `service` (authorization, the review workflow, `EmailVerification`, pictures), `site` (visitor pages), `ui` (Swing windows), and `security`, `config`, `db` and `mail` (BCrypt and `Secrets`, settings, HikariCP and Flyway, SMTP). Migrations sit in `src/main/resources/db/migration/`, the stylesheet in `src/main/resources/site/`, and tests in `src/test/java/`. Never import from the uncompiled legacy code in `src/com/zyproject/`.

## Build, Test, and Development Commands

```sh
mvn verify                     # build and run unit tests
mvn -Dblog.it=true verify      # with integration tests (needs Docker)
mvn exec:java                  # desktop client (migrates first)
mvn exec:java -Dblog.main.class=com.zyproject.AdminBootstrap    # create the first account
mvn exec:java -Dblog.main.class=com.zyproject.SiteApplication   # public site on http://127.0.0.1:8080
mvn package -Ppackage-app      # app image in target/installer (jpackage on PATH)
mvn package -Ppackage-site     # target/javaswing-blog-site.jar, the site for a server
```

Settings come from system properties, then from `BLOG_*` environment variables: `blog.db.*`, `blog.site.*` (`bind`, `port`, `title`, `description`, `trust-proxy`, `trusted-proxies`, `sign-up`, `url`) and `blog.mail.*` (`host`, `port`, `user`, `password`, `from`, `security`). Properties win.

## Coding Style & Naming Conventions

Use four-space indentation, UTF-8, `PascalCase` types, and `camelCase` members; no formatter or linter, so match the surrounding code. Keep JDBC in try-with-resources, wrap multi-statement writes in `JdbcSupport.inTransaction`, and change an article's status only through the conditional updates `updateStatus(id, expected, next)` and `ReviewEventRepository.apply`. Keep database calls off the event dispatch thread with `UiSupport.runAsync`. User-facing text is Chinese.

## Testing Guidelines

Tests use JUnit 5; unit tests end in `Test` and use in-memory fakes such as `RecordingArticles`. Add one for every changed service rule. `WorkspaceSmokeTest` needs a display, `SiteHandlerTest` drives the site over HTTP, and the mail tests use GreenMail as their mail server on ports 18145 to 18152. Integration tests end in `IT`, run with `-Dblog.it=true`, share the `TestDatabase` MySQL 8.4 container, and must create their own users; add one for every changed SQL statement or migration. A test that signs up gives its visitor an address of its own (`Browser.forwardedFor`), because the limits are counted in the shared database. With colima, export `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock` and `TESTCONTAINERS_RYUK_DISABLED=true`.

## Commit & Pull Request Guidelines

Use an imperative subject with a scope: `ui: give every window one visual language`. Pull requests state the behavior change, any configuration it needs, the verification commands, and a screenshot for UI changes.

## Site Conventions

`SiteHandler` routes, `SitePages` reads through the services, and `Templates` renders. Stored text reaches a template only through `Html`: `Html.body` turns Markdown into HTML and `Html.excerpt` gives plain words. Pages carry no scripts and a `default-src 'none'` policy. Read articles through `ArticleService.findPage(query, null)` or `findPublished`, never through a repository, so drafts stay out. Every POST form repeats a secret in a hidden `csrf` field: the `blog_form` cookie of a stranger, or the secret of the session. `Sessions` and `Throttle` keep what they count in the database, through `SessionRepository` and `LimitRepository`, so a restart forgets neither. A failed request is logged by its path alone, because the query of `/verify` carries a token.

## Sign-Up and Letters

`blog.site.sign-up` is `open`, `verified` or `closed`. With `verified`, `SiteApplication` refuses to start without `blog.mail.host`, `blog.mail.from` and `blog.site.url`, before the database is opened. A link is kept as a SHA-256 digest, lives 24 hours from the whole second, and works once; only the POST behind the button of `/verify?token=…` confirms it. Never let a page, a log line or a refusal say whether an address has an account or repeat a secret. `SignUpModesTest` needs no database; `EmailVerificationIT`, `EmailVerificationClockIT` and `SiteApplicationIT` need `-Dblog.it=true`.

## Pictures

`ImageService.upload` is the only way a picture is kept: PNG, JPEG or GIF, read from the bytes, at most 5 MB, whole or refused. `Reply.kept` lets a browser keep `/image/<id>` for a year, so nothing may change a picture under its number. The editor writes `![words](/image/<id>)` only through `pictureAt` and `pictureLine`, which `ArticleEditorPanelTest` pins; nothing deletes a picture.

## UI Conventions

Build controls with `Kit`, with colors and sizes from `UiTheme`. Mark invalid input with `ProblemLabel`, wrap text with `WrappedLabel` or `Column`, and report a failure with `UiSupport.showError` or `StartupError`, saying what to do before what went wrong. Ask and tell through `Dialogs`, never `JOptionPane`. Never name a constant `WIDTH` or `HEIGHT` in a component class: every component inherits both, with the value 1.

## Security & Configuration Tips

Never commit passwords, connection strings, or data dumps; legacy `db_blog.sql` and `util/DbUtil.java` hold them. Migrations are append-only: add the next `V<number>__description.sql` (`V5__images.sql` is the newest) instead of editing an applied file, and never insert accounts or password hashes. Behind a reverse proxy (`deploy/Caddyfile`) keep the site on `127.0.0.1` and set `blog.site.trust-proxy=true`; only then are `X-Forwarded-Proto` and `X-Forwarded-For` believed, the latter read from the right, past the addresses named in `blog.site.trusted-proxies`.
