# Deploying Genesis Drop

Runbook for the production server (about 4 GB RAM, shared with other stacks).
Genesis Drop runs as two containers from `compose.yaml` in the repository root
and uses the **shared MySQL 8.4 container `genesis-mysql`** on the external
Docker network `genesis-shared`. It no longer runs its own MySQL.

```mermaid
flowchart LR
    browser([Browser]) -->|HTTPS| proxy[Host reverse proxy<br/>TLS]
    proxy -->|127.0.0.1:3000| frontend
    subgraph stack [compose project genesis-drop]
        frontend[frontend<br/>nginx: SPA + /api + /ws proxy<br/>96 MB]
        backend[backend<br/>Spring Boot :8100<br/>768 MB, not published]
        volume[(transfer-data<br/>staged files)]
        frontend -->|internal network| backend
        backend --- volume
    end
    subgraph shared [external network genesis-shared]
        mysql[(genesis-mysql<br/>MySQL 8.4<br/>database genesis_drop)]
    end
    backend -->|user genesis_drop| mysql
```

> [!WARNING]
> **Rotate the old database passwords.** Earlier versions of `backend/compose.yaml`
> contained the MySQL user and root passwords in plain text, so they are in the
> Git history. Treat them as leaked: do not reuse them anywhere. This runbook
> creates a new user with a new password on `genesis-mysql`. Once the old stack's
> MySQL is retired (step 9) those old credentials are gone, but if they are used
> anywhere else, change them there too.

Contents:

1. [What changes](#1-what-changes)
2. [Before you start](#2-before-you-start)
3. [Back up the old installation](#3-back-up-the-old-installation)
4. [Create the database and user](#4-create-the-database-and-user)
5. [Copy the existing data](#5-copy-the-existing-data)
6. [Configure](#6-configure)
7. [Switch over](#7-switch-over)
8. [Check it works](#8-check-it-works)
9. [Afterwards](#9-afterwards)
10. [Rollback](#10-rollback)
11. [Backups](#11-backups)
12. [Troubleshooting](#12-troubleshooting)

## 1. What changes

| | Before | After |
|---|---|---|
| Compose file | `backend/compose.yaml` (project usually `backend`) | `compose.yaml` in the repo root, project `genesis-drop` |
| Database | own `mysql` container + `mysql-data` volume | shared `genesis-mysql`, database `genesis_drop`, user `genesis_drop` |
| Schema | Hibernate `ddl-auto=update` | Flyway migrations at startup, Hibernate only validates |
| Backend port | `127.0.0.1:8100` published | not published; only the frontend container reaches it |
| Frontend | `127.0.0.1:3000` | `127.0.0.1:3000` (unchanged, so the host proxy needs no change) |
| Secrets | partly in `compose.yaml` | only in `.env` (not in Git) |

Existing accounts, passwords, passkeys, devices and transfer history are kept.
Nobody has to register again. Devices from the old version get a device key the
next time their owner signs in with a passkey; until then the user sees the
"Set up this browser" screen after a password sign-in and can pick "Use an
existing passkey".

## 2. Before you start

- `genesis-mysql` (MySQL 8.4) is running and attached to the `genesis-shared`
  network: `docker network inspect genesis-shared --format '{{range .Containers}}{{.Name}} {{end}}'`
- Docker Compose v2.24 or newer (`docker compose version`): `compose.yaml` uses
  `env_file` with `required`.
- About 1 GB of free RAM for the two containers (limits: backend 768 MB,
  frontend 96 MB), and disk for staged transfers (files up to 512 MB each, kept
  for 24 hours). The send screen can send up to 20 files in one action; each
  file is still its own upload, at the same 512 MB limit.
- Find the old stack's names; they are used below:

  ```bash
  docker ps --format '{{.Names}}\t{{.Label "com.docker.compose.project"}}\t{{.Image}}'
  ```

  Below, `OLD_PROJECT` is the old compose project (usually `backend`) and
  `OLD_MYSQL` is its MySQL container (usually `backend-mysql-1`).

## 3. Back up the old installation

With the old stack still running, dump its whole database. The script writes
`backup/genesis-drop-full-<time>.sql` (readable only by you) and never changes the
source.

```bash
deploy/export-auth-tables.sh mysql OLD_MYSQL genesis_drop --all
```

Also keep a second copy of just the sign-in tables (users, devices, passkeys):

```bash
deploy/export-auth-tables.sh mysql OLD_MYSQL genesis_drop
```

Copy both files off the server. If the old installation ran on an H2 file
instead of MySQL (a `genesis-drop.mv.db` file), back it up with
`deploy/export-auth-tables.sh h2 <path>.mv.db <h2.jar> --all`, then stop:
moving H2 data into MySQL is not covered by this runbook.

## 4. Create the database and user

1. Generate a password: `openssl rand -base64 33`
2. Make a private copy of the setup script with it, run it as root on
   `genesis-mysql`, then delete the copy. Do not commit the edited file.

   ```bash
   install -m 600 deploy/mysql-setup.sql /tmp/gd-setup.sql
   ```

   Replace `CHANGE_ME` in `/tmp/gd-setup.sql` with the password (editor or `sed -i`), then:

   ```bash
   docker exec -i genesis-mysql mysql -uroot -p < /tmp/gd-setup.sql
   ```

   ```bash
   shred -u /tmp/gd-setup.sql
   ```

The script only creates the `genesis_drop` database (utf8mb4) and the
`genesis_drop` user with rights on that database alone (no `DROP`). It is safe
to run again; it never drops anything and does not change an existing user's
password.

## 5. Copy the existing data

Import the old data into the **empty** `genesis_drop` database **before the
new backend starts for the first time**. On its first start Flyway sees the
existing tables, records them as version 1 (the old schema) and applies the
upgrades on top. If the new backend has already started on an empty database,
see [Troubleshooting](#12-troubleshooting).

1. Dump without `DROP TABLE` statements, so the import can never remove anything:

   ```bash
   docker exec OLD_MYSQL sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --skip-add-drop-table --no-tablespaces --set-gtid-purged=OFF --hex-blob --default-character-set=utf8mb4 genesis_drop' > backup/genesis_drop-import.sql
   ```

2. Check the target is empty (expect `0`):

   ```bash
   docker exec -it genesis-mysql mysql -uroot -p -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='genesis_drop'"
   ```

3. Import:

   ```bash
   docker exec -i genesis-mysql mysql -uroot -p --default-character-set=utf8mb4 genesis_drop < backup/genesis_drop-import.sql
   ```

4. Compare row counts with the old database (run the same query against
   `OLD_MYSQL`):

   ```bash
   docker exec -it genesis-mysql mysql -uroot -p -e "SELECT (SELECT COUNT(*) FROM genesis_drop.user_tb) users, (SELECT COUNT(*) FROM genesis_drop.device_tb) devices, (SELECT COUNT(*) FROM genesis_drop.passkey_credential_tb) passkeys, (SELECT COUNT(*) FROM genesis_drop.transfer_record_tb) transfers"
   ```

Files that were waiting for an offline device live in the old stack's
`transfer-data` volume and expire within 24 hours. They are not copied; tell
users to re-send anything that was pending during the switch.

## 6. Configure

```bash
cp .env.example .env
chmod 600 .env
```

Fill in `.env`:

| Variable | Value |
|---|---|
| `DB_PASSWORD` | the password from step 4 |
| `JWT_SECRET` | a new value from `openssl rand -base64 48` (never the old one) |
| `WEBAUTHN_ORIGINS` | `https://gdrop.genesis-young.com` (every origin users open the app on, comma-separated) |

Leave the other lines commented unless you need a non-default value. Do not
leave a variable present but empty: an empty value overrides the default.
A new `JWT_SECRET` signs everyone out once; passkeys and passwords are not
affected.

The host reverse proxy must keep forwarding to `127.0.0.1:3000`, pass the
`Host` header, set `X-Forwarded-For` and `X-Forwarded-Proto`, allow WebSocket
upgrades on `/ws`, and allow request bodies of at least 520 MB.

## 7. Switch over

The new frontend uses the same host port as the old one, so stop the old stack
first. Use `stop`, not `down -v`, so its containers and volumes stay available
for rollback:

```bash
docker compose -p OLD_PROJECT stop
```

Build and start the new stack from the repository root. Flyway migrates the
database during startup:

```bash
docker compose up -d --build
```

```bash
docker compose logs -f backend
```

On the first start after the import, expect lines like:

```
Creating Schema History table `genesis_drop`.`flyway_schema_history` with baseline ...
Migrating schema `genesis_drop` to version "2 - multiple credentials per device"
Migrating schema `genesis_drop` to version "3 - device keys pairing recovery audit"
Successfully applied 2 migrations to schema `genesis_drop`, now at version v3
Tomcat started on port 8100
```

## 8. Check it works

1. Both containers are healthy (the backend takes up to 90 seconds):

   ```bash
   docker compose ps
   ```

2. The frontend and the API answer through nginx:

   ```bash
   curl -fsS http://127.0.0.1:3000/healthz
   ```

   ```bash
   curl -fsS -X POST -H 'Origin: https://gdrop.genesis-young.com' -H 'Content-Type: application/json' -d '{}' http://127.0.0.1:3000/api/webauthn/login/options
   ```

   The second command prints JSON with a `challenge`. A 403 means
   `WEBAUTHN_ORIGINS` does not contain that origin.

3. The backend port is not reachable from the host (expect a connection error):

   ```bash
   curl -sS --max-time 3 http://127.0.0.1:8100/actuator/health
   ```

4. In a browser, on the public address:
   - sign in with an existing passkey (username can stay empty);
   - open **Security**: passkeys, devices and recovery codes load;
   - on a second browser or computer: password sign-in, then **Approve from
     another signed-in device**, approve on the first; then send a file each way.

## 9. Afterwards

- Ask users to open **Security** and generate recovery codes, and to add a
  second passkey.
- After a week without problems, retire the old stack. This deletes its
  containers but keeps its volumes; delete those only once you no longer need
  the rollback path and you have checked the backup from step 3 restores:

  ```bash
  docker compose -p OLD_PROJECT down
  ```

- `ALLOW_PASSWORD_ENROLLMENT=true` (default) lets someone who knows a user's
  password add a passkey for that account. Once users have passkeys or recovery
  codes, consider setting it to `false` in `.env` and running
  `docker compose up -d`.

## 10. Rollback

The upgrade only adds columns, indexes and tables, and makes
`passkey_credential_tb.device_id` nullable without its unique index. The old
version was tested against the migrated schema and still runs and signs users in.

**A. Back to the old stack and its own database** (fastest; anything done after
the switch, such as new passkeys, devices and transfers, is not in that database):

```bash
docker compose stop
```

```bash
docker compose -p OLD_PROJECT start
```

**B. Old version on the migrated `genesis_drop` database** (keeps changes made
after the switch): run the old backend image with
`DB_URL=jdbc:mysql://genesis-mysql:3306/genesis_drop?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&serverTimezone=UTC`,
`DB_USER=genesis_drop` and the new `DB_PASSWORD`, attached to the
`genesis-shared` network. The old version ignores the new tables and columns.
Its Hibernate `ddl-auto=update` may add columns, but nothing it does removes
data.

Before upgrading again after rollback B, check that the old version did not
put back the unique index on `device_id`:

```bash
docker exec -it genesis-mysql mysql -uroot -p -e "SHOW INDEX FROM genesis_drop.passkey_credential_tb WHERE Non_unique = 0 AND Column_name = 'device_id'"
```

If that lists an index, drop that index only (an index, not data), using the
`Key_name` it printed:

```bash
docker exec -it genesis-mysql mysql -uroot -p -e "ALTER TABLE genesis_drop.passkey_credential_tb DROP INDEX <Key_name>"
```

Never run Flyway `clean`, and do not drop or truncate tables to "start over".
To reset to the pre-upgrade state, restore the step 3 dump into a new, empty
database instead.

## 11. Backups

Back up the database daily, for example from cron as root, keeping 14 days:

```bash
cd /path/to/genesis-drop && deploy/export-auth-tables.sh mysql genesis-mysql genesis_drop --all && find backup -name 'genesis-drop-full-*.sql' -mtime +14 -delete
```

`genesis-mysql` must have `MYSQL_ROOT_PASSWORD` in its environment for the
script to run unattended; otherwise use a dedicated read-only backup user. The
`genesis-drop_transfer-data` volume only holds files waiting at most 24 hours
for an offline device and does not need backing up.

Restore into a new, empty database (never over the live one), then point
`MYSQL_DATABASE` at it after checking it:

```bash
docker exec -it genesis-mysql mysql -uroot -p -e "CREATE DATABASE genesis_drop_restore CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
```

```bash
docker exec -i genesis-mysql mysql -uroot -p genesis_drop_restore < backup/genesis-drop-full-<time>.sql
```

The `genesis_drop` user needs the same grants on the restored database (see the `GRANT` line in `deploy/mysql-setup.sql`).

## 12. Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Backend exits with `JWT_SECRET is not set` | Fill `JWT_SECRET` in `.env`. |
| `Communications link failure` / `UnknownHostException: genesis-mysql` | The backend is not on the `genesis-shared` network, or MySQL is down. Check `SHARED_DB_NETWORK` and `docker network inspect genesis-shared`. |
| `Access denied for user 'genesis_drop'` | `DB_PASSWORD` does not match the password set in step 4. |
| Flyway `Validate failed` or Hibernate `Schema-validation: missing column` | The database was changed by hand or by another version. Do not "fix" it by dropping tables; restore a backup into a new database and compare. |
| The new backend started on an empty database before the import | Flyway created empty tables at version 3. Do not import into it. Create a new empty database, for example `genesis_drop_v2` (utf8mb4), grant it with `GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON genesis_drop_v2.* TO 'genesis_drop'@'%'`, import into it, set `MYSQL_DATABASE=genesis_drop_v2` in `.env`, then run `docker compose up -d`. |
| Passkey prompt fails with "not allowed" or "origin" errors | `WEBAUTHN_ORIGINS` must contain the exact origin users open (scheme, host, port). Leave `WEBAUTHN_RP_ID=auto` unless you know you need to pin it. |
| Uploads fail with 413 | The host reverse proxy limits request size; allow at least 520 MB. |
| Live updates stop ("Connecting…") | The host proxy does not upgrade WebSocket connections on `/ws`. |
| Permission denied writing `/tmp/genesis-drop` | The backend runs as uid 10001. A volume created by an older image may be owned by root: `docker run --rm -v genesis-drop_transfer-data:/data alpine chown -R 10001:10001 /data`. |
