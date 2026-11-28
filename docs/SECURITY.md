# Shifa OMS — Security notes

## Where secrets live

| Environment | File | Committed? |
|-------------|------|------------|
| Local dev   | `backend/local-secrets.properties` | **No** (git-ignored). Template: `backend/local-secrets.properties.example`. |
| Production  | `/etc/shifa/shifa.env` on the EC2 box (mode `600`, root) | **No**. Template: `deploy/shifa.env.example`. |

Never put a real secret in any file that git tracks, in `application*.yml`, or in a
code default. All real values are injected via environment variables (prod) or the
git-ignored `local-secrets.properties` (dev).

### Code defaults that MUST be overridden in prod
- `app.security.jwt.secret` — defaults to a committed development string. The
  `prod` profile refuses to start on that default (`JwtSecretValidator`). Set
  `JWT_SECRET` to a long random value.
- `app.analytics.customer-key-salt` — defaults to a public string; set
  `ANALYTICS_CUSTOMER_KEY_SALT` once in production and never change it.
- DB credentials, mail password, QuikShipX/Shopify/courier/WhatsApp secrets, the MFA
  encryption key — all blank by default (no default at all in `application-local.yml`
  since 2026-11-28) and supplied via env or the git-ignored local file.
- (The old `app.payment.sandbox.secret` block was removed; no code read it.)

### This repository is public

The GitHub repository is public (checked 2026-11-28), so everything pushed, on every branch and in
every old commit, can be read by anyone. A scan of all history found **no real secret** committed
(no Gmail app password, QuikShipX secret, cloud key or token). Two development values were once
committed in `application-local.yml` and remain in history: the local MySQL root password and a
dev-only MFA encryption key. Both are now only in the git-ignored `local-secrets.properties`;
change the local MySQL password if you want them to be dead values.

Database dumps are real customer data. `.gitignore` now ignores `*backup*.sql`, `*.sql.gz` and
`*.dump` (and `*.ppk`, `*.pfx`, `*.jks`, `id_rsa*`), because a dump left in the repository folder was
swept into a `git stash -u`. Keep dumps outside the repository folder, run `git status` before any
`git stash -u`, `git add -A` or `git add .`, and never push with `--mirror` (it would also push
stashes).

## Secret rotation

Rotate a secret whenever it may have been exposed (committed, logged, shared, or
on staff turnover). General procedure:

1. Generate/obtain a new value in the provider's console.
2. Update the live source of truth — `/etc/shifa/shifa.env` on the server (and
   your local `local-secrets.properties` if used in dev).
3. Restart the backend: `sudo systemctl restart shifa-oms`.
4. Invalidate the old value in the provider's console so it can no longer be used.

### JWT secret
- Generate: `openssl rand -base64 48`
- Set `JWT_SECRET` in `/etc/shifa/shifa.env`, restart.
- Note: rotating this invalidates all existing tokens — users must log in again.

### Gmail app password (`MAIL_PASSWORD`)
1. https://myaccount.google.com/apppasswords — delete the old app password and
   create a new one (16 chars).
2. Update `MAIL_PASSWORD` in `/etc/shifa/shifa.env` (and local file if used).
3. Restart the backend. The old password is already dead once deleted in Google.

### QuikShipX secret (`QUIKSHIPX_USER_SECRET` / `QUIKSHIPX_LIVE_SECRET`)
1. In the QuikShipX dashboard, regenerate the API user secret.
2. Update the value in `/etc/shifa/shifa.env` (and local file if used).
3. Restart the backend.

### Database password (`DB_PASSWORD`)
1. `ALTER USER 'shifa'@'localhost' IDENTIFIED BY '<new-strong-password>';` then
   `FLUSH PRIVILEGES;` in MySQL.
2. Update `DB_PASSWORD` in `/etc/shifa/shifa.env`, restart the backend.

## If a secret was committed to git history
Rotating (above) is the real fix — assume anything in history is compromised.
Scrubbing history (`git filter-repo` / BFG) is optional cleanup and does not
substitute for rotation, since clones/forks may retain the old value.
