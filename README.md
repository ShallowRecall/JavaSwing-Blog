# JavaSwing Blog

A personal blog written in Java 17 and backed by MySQL 8: a Swing desktop client for writing and reviewing articles, and a web site where visitors read them.

Authors write drafts and submit them for review. Administrators approve, reject, or take articles offline and manage comments. Readers browse, comment, and like published articles in the client, and read them on the site.

## Requirements

- JDK 17 or newer
- Maven 3
- MySQL 8 (the schema is created by Flyway on first start)
- Docker, for the integration tests and optionally the database

## Local Database

Any MySQL 8 server works. This Docker container matches the default configuration (`localhost:3306`, database
`db_blog`, user `root` without a password) and accepts connections from this machine only:

```sh
docker run -d --name blog-mysql --restart unless-stopped -p 127.0.0.1:3306:3306 \
  -e MYSQL_ALLOW_EMPTY_PASSWORD=yes -e MYSQL_DATABASE=db_blog -v blog-mysql-data:/var/lib/mysql mysql:8.4
```

The container starts with the Docker daemon. With colima, run `colima start` first after a reboot. To remove it
along with its data, run `docker stop blog-mysql && docker rm blog-mysql && docker volume rm blog-mysql-data`.

## Run

The default configuration connects to `localhost:3306/db_blog` as `root` with an empty password. Point the app at
your database with `BLOG_DB_URL`, `BLOG_DB_USER`, and `BLOG_DB_PASSWORD` (or the matching `blog.db.*` system
properties), then:

```sh
mvn exec:java -Dblog.main.class=com.zyproject.AdminBootstrap   # first account: username, password, role
mvn exec:java                                                  # start the desktop client
```

`AdminBootstrap` never takes the password as an argument or echoes it. In a terminal it asks there; without one,
as in an IDE run window, it opens a small form instead. To run it from an IDE, put the database settings in the run
configuration's environment variables or VM options. Choose `ADMIN` for the first account, and run it again for the
first authors and readers.

The default URL uses `useSSL=false` because it targets a local server. For a remote database, set `BLOG_DB_URL`
with `sslMode=REQUIRED`.

On JDK 24 and newer, the runtime prints a warning about native access when the window corners are first drawn,
because FlatLaf loads a small native library for them. The warning does no harm. To keep it out of the console,
add `--enable-native-access=ALL-UNNAMED` to the run configuration's VM options in the IDE, or prefix the Maven
command with `MAVEN_OPTS=--enable-native-access=ALL-UNNAMED`. The tests and the packaged application pass the
option themselves.

The interface has a light and a dark theme; the dark one starts with `-Dblog.ui.theme=flatlaf-dark` or
`BLOG_UI_THEME=flatlaf-dark`. When the database cannot be reached at startup, a window says what to check before
it shows what the driver reported.

## Public Site

Visitors read the blog in a browser. The site runs on the same code and the same database as the desktop client,
on the JDK's own HTTP server, and shows published articles only:

```sh
mvn exec:java -Dblog.main.class=com.zyproject.SiteApplication
```

Open <http://127.0.0.1:8080>. Stop it with Ctrl+C. An article appears on the site as soon as it is approved and
leaves it when it is taken offline. An article is written in Markdown: headings, emphasis, lists, quotations,
tables, links, and code blocks are shown formatted, and a line break inside a paragraph stays a line break. After a
blank line, lines indented by four spaces or a tab are a code block. HTML in the text is shown as text, and an image
is shown only when the site itself serves it, because the site loads nothing from other sites.

| Setting | Property | Environment variable | Default |
| --- | --- | --- | --- |
| Address to listen on | `blog.site.bind` | `BLOG_SITE_BIND` | `127.0.0.1` |
| Port | `blog.site.port` | `BLOG_SITE_PORT` | `8080` |
| Site name | `blog.site.title` | `BLOG_SITE_TITLE` | `JavaSwing Blog` |
| Introduction on the home page | `blog.site.description` | `BLOG_SITE_DESCRIPTION` | `记录、思考与分享` |

By default only this machine can reach the site. To let others read it, set `BLOG_SITE_BIND=0.0.0.0` and put it
behind a reverse proxy that provides HTTPS. Commenting and liking need an account and are done in the desktop
client; the site shows the comments and the like count.

## Build and test

```sh
mvn verify                     # unit tests
mvn -Dblog.it=true verify      # unit tests plus MySQL 8.4 integration tests
mvn package -Ppackage-app      # jpackage app image in target/installer
```

Testcontainers needs a Docker socket. With colima, export these first:

```sh
export DOCKER_HOST=unix://$HOME/.colima/default/docker.sock
export TESTCONTAINERS_RYUK_DISABLED=true
```

The original pre-Maven implementation is kept under `src/com/zyproject/` as a reference and is not compiled.

Contributing conventions are in [AGENTS.md](AGENTS.md).
