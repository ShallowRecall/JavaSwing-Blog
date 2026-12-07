# JavaSwing Blog

A personal blog written in Java 17 and backed by MySQL 8: a Swing desktop client for writing and reviewing articles, and a web site where visitors read them.

Authors write drafts and submit them for review. Administrators approve, reject, or take articles offline and manage comments. Visitors read the published articles on the site, and sign up there to comment and like them.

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

An author or an administrator puts a picture into an article from the editor with **插入图片**: choose a PNG, JPG
or GIF file of at most 5 MB, and a line such as `![青海湖](/image/1)` is written where the caret is. Correct the
words between the brackets: they describe the picture on the site. The picture is kept as it is, with nothing
recompressed and with everything the file says beside its pixels, so remove the location note first when that
matters. A file that is not one of these three kinds (a WebP or an SVG, whatever its name says), that is cut off,
or that does not open is refused with a reason on the sheet.

## Public Site

Visitors read the blog in a browser. The site runs on the same code and the same database as the desktop client,
on the JDK's own HTTP server, and shows published articles only:

```sh
mvn exec:java -Dblog.main.class=com.zyproject.SiteApplication
```

Open <http://127.0.0.1:8080>. Stop it with Ctrl+C. An article appears on the site as soon as it is approved and
leaves it when it is taken offline. An article is written in Markdown: headings, emphasis, lists, quotations,
tables, links, and code blocks are shown formatted, and a line break inside a paragraph stays a line break. After a
blank line, lines indented by four spaces or a tab are a code block. HTML in the text is shown as text. A link or
an image keeps its address only when it is relative or uses http, https, or mailto, so a `javascript:` or `data:`
address comes out empty; a picture from another site is shown only over https, by the policy every page carries. A
picture of your own is inserted from the editor, and the site serves it as `/image/1`, which a browser may keep for
a year since nothing changes under that number. The pages run no scripts and load nothing else from other sites.

The newest articles come first, by the time each one was first approved, so editing an old article does not move
it to the top. Every article page links to the one before it and the one after it, and `/feed.xml` offers the
latest 20 as RSS, which most feed readers follow. `/robots.txt` and `/sitemap.xml` tell a search engine what it
may list, every public page names its own address in a canonical link, and the sign-in, sign-up, and confirmation
pages ask not to be listed.

| Setting | Property | Environment variable | Default |
| --- | --- | --- | --- |
| Address to listen on | `blog.site.bind` | `BLOG_SITE_BIND` | `127.0.0.1` |
| Port | `blog.site.port` | `BLOG_SITE_PORT` | `8080` |
| Site name | `blog.site.title` | `BLOG_SITE_TITLE` | `JavaSwing Blog` |
| Introduction on the home page | `blog.site.description` | `BLOG_SITE_DESCRIPTION` | `记录、思考与分享` |
| Believe the reverse proxy about the visitor's address and HTTPS | `blog.site.trust-proxy` | `BLOG_SITE_TRUST_PROXY` | `false` |
| Proxies in front of the reverse proxy, as addresses or ranges | `blog.site.trusted-proxies` | `BLOG_SITE_TRUSTED_PROXIES` | (empty) |
| Who may sign up: `open`, `verified`, or `closed` | `blog.site.sign-up` | `BLOG_SITE_SIGN_UP` | `open` |
| Where visitors reach the site, such as `https://blog.example.com` | `blog.site.url` | `BLOG_SITE_URL` | (empty) |

Each setting is read from its system property first, as `-Dblog.site.sign-up=verified`, and from its environment
variable second.

### Signing Up

Commenting and liking are done on the site, under a signed-in account. `blog.site.sign-up` says who makes one:

- `open`: anyone who fills in `/register` is signed in at once.
- `verified`: the form also asks for an e-mail address, and the site mails a link to it, built from
  `blog.site.url`. Opening the link shows a page with one button; pressing it confirms the address and signs the
  browser in. Until then the account cannot sign in, and the sign-in page offers to send the letter again. The link
  works for 24 hours and once, and asking for the letter again makes the newest letter's link the only one that
  works. The site refuses to start without `blog.site.url`, `blog.mail.host`, and `blog.mail.from`.
- `closed`: `/register` says that sign-up is closed, and every account is made by an administrator.

Accounts with other roles than reader are always made by an administrator. Nothing on the site says whether an
address has an account: a sign-up with an address that has one is answered like any other, and no letter is sent.
A sign-in lasts seven days and survives a restart of the site: each session is kept in the database under the hash
of its token. So that a password cannot be guessed and a letter cannot be sent without end, the site counts in the
database, over a window that begins at the first attempt: ten attempts to sign in per name and a hundred per
address in fifteen minutes, five accounts an hour from one address, five letters from an address and five to one
in fifteen minutes, and one comment per reader every ten seconds.

| Setting | Property | Environment variable | Default |
| --- | --- | --- | --- |
| Mail server | `blog.mail.host` | `BLOG_MAIL_HOST` | (empty) |
| Port | `blog.mail.port` | `BLOG_MAIL_PORT` | 587, 465, or 25, by `security` |
| How the way to the server is protected: `starttls`, `ssl`, or `none` | `blog.mail.security` | `BLOG_MAIL_SECURITY` | `starttls` |
| Name to give the server when it asks for one | `blog.mail.user` | `BLOG_MAIL_USER` | (empty) |
| Password that goes with the name | `blog.mail.password` | `BLOG_MAIL_PASSWORD` | (empty) |
| Address the letters come from | `blog.mail.from` | `BLOG_MAIL_FROM` | (empty) |

With `starttls` the name and the password are never sent over a connection the server left unprotected, and with
both the certificate must be made out to the server's name. `none` is for a server on the same machine. A letter
that cannot be handed over is said on the page, and the visitor can ask for it again.

## Put It Online

By default only this machine can reach the site, which is what a reverse proxy in front of it needs. Put a proxy
that provides HTTPS on this machine and point your domain at it. [deploy/Caddyfile](deploy/Caddyfile) does this
with [Caddy](https://caddyserver.com/docs/install): replace `example.com` with your domain and run it with
`BLOG_SITE_TRUST_PROXY=true` set for the site, so that the address the proxy reports is used for the limits and
the session cookie is marked as Secure. For example, as a system service:

```sh
export BLOG_SITE_TRUST_PROXY=true       # with the database settings from Run
mvn exec:java -Dblog.main.class=com.zyproject.SiteApplication
caddy run --config deploy/Caddyfile
```

With a CDN or a load balancer in front of Caddy, the address Caddy sees is that proxy's, so every visitor would
count as one place. Then name the ranges that proxy connects from in two places: as `trusted_proxies` in the
Caddyfile and, comma-separated, as `BLOG_SITE_TRUSTED_PROXIES` for the site. Caddy keeps what such a proxy wrote,
and the site steps over those addresses from right to left and takes the first one that is not among them, so an
address a visitor wrote into the list is ignored. Keep the list to the proxy's own addresses: anybody connecting
from a range in it is believed about where a request comes from. Naming ranges without `BLOG_SITE_TRUST_PROXY=true`
is refused. This was checked with Caddy 2.11.9 and a second proxy in front of it.

### On a Server

Build one jar that holds the site and everything it needs, and let systemd run it as a user of its own:

```sh
mvn package -Ppackage-site       # target/javaswing-blog-site.jar
```

With JDK 17 on the server:

```sh
sudo useradd --system --user-group --no-create-home --shell /usr/sbin/nologin javaswing-blog
sudo install -d /opt/javaswing-blog
sudo install -m 0644 target/javaswing-blog-site.jar /opt/javaswing-blog/
sudo install -d /etc/javaswing-blog
sudo install -m 0600 deploy/site.env.example /etc/javaswing-blog/site.env     # then fill it in
sudo install -m 0644 deploy/javaswing-blog.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now javaswing-blog
journalctl -u javaswing-blog -f
```

`/etc/javaswing-blog/site.env` holds the settings of [deploy/site.env.example](deploy/site.env.example). It is
read by systemd alone, so the database password and the mail password go there. The service may write nothing but
its own temporary directory and `/var/log/javaswing-blog`, and is started again five seconds after a failure, so
it waits for the database on its own. It was verified under systemd 252 (Debian 12) only; with an older systemd,
`systemd-analyze verify /etc/systemd/system/javaswing-blog.service` says what it does not understand.

Keep MySQL on `127.0.0.1` and give the site an account with a password of its own, instead of the root account
without one that the container above has. Run Caddy from its repository with `deploy/Caddyfile` on ports 80 and
443. The desktop client and `AdminBootstrap` reach the same database from your own machine through
`ssh -N -L 3306:127.0.0.1:3306 user@server`, which makes it `localhost:3306` there. A new version is the new jar
copied over the old one and `sudo systemctl restart javaswing-blog`; the visitors stay signed in.

The site drops a request whose body is announced but not sent within five seconds, which costs nothing with a
browser and stops an idle connection from keeping a worker waiting. Do not set `BLOG_SITE_BIND=0.0.0.0` unless a
firewall keeps the port closed to everyone but the proxy.

## Build and test

```sh
mvn verify                     # unit tests
mvn -Dblog.it=true verify      # unit tests plus MySQL 8.4 integration tests
mvn package -Ppackage-app      # jpackage app image in target/installer
mvn package -Ppackage-site     # one runnable jar of the site, for a server
```

Testcontainers needs a Docker socket. With colima, export these first:

```sh
export DOCKER_HOST=unix://$HOME/.colima/default/docker.sock
export TESTCONTAINERS_RYUK_DISABLED=true
```

The tests that send letters start GreenMail, a mail server of their own, on ports 18145 to 18152 of this machine.

The original pre-Maven implementation is kept under `src/com/zyproject/` as a reference and is not compiled.

Contributing conventions are in [AGENTS.md](AGENTS.md).
