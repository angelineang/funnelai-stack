# FunnelAI stack

This folder is the GitHub repository root. One private repo must contain all of these paths:

- `antcore/` — Java 8 Spring Boot API
- `funnelai/` — Vite React portal
- `docker-compose.yml`
- `.github/workflows/deploy.yml`

`antcore` and `funnelai` on this PC stay in `C:\Users\User\Desktop\antcore` and `C:\Users\User\Desktop\funnelai`. The copies inside this folder are directory junctions to those folders, so the source is not duplicated. Push **this** folder. Do not create a separate GitHub repo for each app.

A push to `main` SSHes to the Alibaba ECS and runs:

```bash
cd /opt/funnelai
git fetch origin
git reset --hard origin/main
docker compose up -d --build
```

The workflow does not print secrets. `/opt/funnelai/.env` stays on the server and is not committed.

## GitHub Actions secrets

Set these on the private repository (Settings → Secrets and variables → Actions):

| Name | Value |
|---|---|
| `ECS_HOST` | ECS public IP |
| `ECS_USER` | SSH user, usually `root` |
| `ECS_SSH_KEY` | Private key that can SSH to the ECS. Paste the key, not the public half. |

Do not put API keys, the Stripe secret, or `.env` in GitHub.

## One-time server prep

Run this on the ECS once, before the first pipeline deploy. Replace `OWNER/funnelai-stack` with the GitHub repo. Keep the existing `.env`. Do not commit it.

```bash
# 1. Key that GitHub Actions uses to SSH in.
#    Generate it on your PC, put the PRIVATE key in the ECS_SSH_KEY secret,
#    and append only the PUBLIC key on the server:
mkdir -p /root/.ssh
chmod 700 /root/.ssh
echo 'PASTE_GITHUB_ACTIONS_PUBLIC_KEY' >> /root/.ssh/authorized_keys
chmod 600 /root/.ssh/authorized_keys

# 2. Deploy key so this server can git fetch the private repo.
ssh-keygen -t ed25519 -f /root/.ssh/funnelai_github -N ""
cat /root/.ssh/funnelai_github.pub
# Add that public key in GitHub: Settings → Deploy keys → Add deploy key (read-only).

cat >> /root/.ssh/config << 'EOF'
Host github.com
  HostName github.com
  User git
  IdentityFile /root/.ssh/funnelai_github
  IdentitiesOnly yes
EOF
chmod 600 /root/.ssh/config
ssh-keyscan -t ed25519 github.com >> /root/.ssh/known_hosts

# 3. Replace /opt/funnelai with a clone. Keep the current .env and the Docker volume.
cd /opt
cp -a funnelai/.env /root/funnelai.env.bak
mv funnelai funnelai.manual
git clone git@github.com:OWNER/funnelai-stack.git funnelai
cp /root/funnelai.env.bak /opt/funnelai/.env
chmod 600 /opt/funnelai/.env
```

If the running stack stored passwords only inside `funnelai.manual/docker-compose.yml`, copy those values into `/opt/funnelai/.env` before the pipeline runs. Required names: `POSTGRES_PASSWORD`, `OPENAI_API_KEY`. Optional names already used by the app: `POSTGRES_DB`, `POSTGRES_USER`, `APP_PUBLIC_BASE_URL`, `APP_MOCK_AI`, `APP_MOCK_META`, `APP_MOCK_PAYMENT`, `APP_MOCK_SOCIAL`, `META_VERIFY_TOKEN`, `META_ACCESS_TOKEN`, `META_APP_SECRET`, `META_PHONE_NUMBER_ID`, `META_PAGE_ACCESS_TOKEN`, `META_PAGE_ID`, `META_IG_BUSINESS_ID`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PRICE_STARTER`, `STRIPE_PRICE_GROWTH`, `STRIPE_PRICE_PRO`. AI Engine BYOK keys are AES-256-GCM encrypted at rest: add `MODEL_KEY_ENCRYPTION_KEY` (long random value, never change/remove it afterwards) to `/opt/funnelai/.env`; until it is set, encryption derives from `META_APP_SECRET` and rows re-encrypt automatically once the dedicated key appears.

Leave `STRIPE_SECRET_KEY` empty until a real Stripe account exists. Checkout then marks STARTER, GROWTH, or AGENCY active for 30 days and does not charge a card.

Do not start the stack by hand after this. Push to `main` and let GitHub Actions run `docker compose up -d --build`. The Postgres data volume `funnelai_pgdata` is outside the git folder and is kept.
