# Deploying CareCircle

This guide takes CareCircle from this laptop to a public HTTPS address. It uses one small AWS EC2 server running everything with Docker Compose. From the end of step 6, every merge to `main` deploys automatically.

**Cost:** about **$10–15/month** for a `t4g.small` server, plus ~$1 for its disk. New AWS accounts often get free credits. Set up the billing alarm in step 2 *before* creating anything.

```
your laptop ──git push──▶ GitHub ──(CI: test, build images)──▶ ghcr.io ──(SSH: pull + restart)──▶ EC2
                                                                                                   │
                         visitors ──HTTPS──▶ carecircle.<your-ip>.sslip.io ────────────────────────┘
```

---

## 1. Put the code on GitHub (about 10 minutes)

1. Create a free account at https://github.com/signup.
2. Create a repository: **New repository**, name it `carecircle`, choose **Public** (recruiters can read it), and **don't** add a README (the project has one).
3. Connect this project and push it. In Terminal:
   ```bash
   cd ~/Desktop/CareCircle
   git branch -M main
   git remote add origin https://github.com/YOUR-GITHUB-NAME/carecircle.git
   git push -u origin main
   ```
   GitHub asks you to sign in. The easiest way is to install the GitHub CLI (`brew install gh`, then `gh auth login`).
4. Open the **Actions** tab. The CI run starts by itself: backend, frontend, then end-to-end, then "Build images and deploy". The deploy job will push the images and print *"nothing was deployed"*, because there's no server yet.
5. In `README.md`, replace `YOUR-GITHUB-NAME` (in the badge) with your user name, then commit and push.

## 2. Create the AWS account, safely (about 15 minutes)

1. Sign up at https://aws.amazon.com/free (it needs a credit card).
2. Turn on **MFA** for the root user: account menu → *Security credentials* → *Assign MFA device*.
3. **Billing alarm:** *Billing and Cost Management* → *Budgets* → *Create budget* → *Monthly cost budget* of **$20**, with your email. You'll get a warning long before any surprise.
4. Choose a region near you (top right), for example **Canada (Central) ca-central-1**, and keep using it.

## 3. Launch the server (about 10 minutes)

*EC2* → *Launch instance*:

| Setting | Value |
| --- | --- |
| Name | `carecircle` |
| Image | **Ubuntu Server 24.04 LTS**, architecture **64-bit (Arm)** |
| Instance type | **t4g.small** (2 GB RAM). Use t4g.medium if it runs out of memory. |
| Key pair | *Create new key pair* → `carecircle`, type ED25519, `.pem`. Your browser downloads it: keep it safe. |
| Network | *Create security group*. Allow **SSH from My IP**, **HTTP from anywhere**, **HTTPS from anywhere** |
| Storage | 20 GB gp3 |

Then **Elastic IPs** → *Allocate* → *Associate* it with the instance. Now the server's address never changes. Note it down, for example `203.0.113.7`.

## 4. Prepare the server (about 10 minutes)

```bash
mv ~/Downloads/carecircle.pem ~/.ssh/ && chmod 600 ~/.ssh/carecircle.pem
ssh -i ~/.ssh/carecircle.pem ubuntu@203.0.113.7
```

On the server:

```bash
# Docker
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu && exit     # log out so the group applies, then ssh in again

# The app's folder and settings
mkdir ~/carecircle && cd ~/carecircle
nano .env
```

Paste in the contents of [.env.example](.env.example) and fill it in:

- three secrets: run `openssl rand -base64 48` three times and paste one result into each;
- `SITE_ADDRESS=carecircle.203-0-113-7.sslip.io` (your IP with dashes). sslip.io turns an IP address into a free name, so Caddy can get an HTTPS certificate. If you buy a domain later, point it at the IP and put it here instead;
- `PUBLIC_URL=https://` followed by the same name;
- `BACKEND_IMAGE=ghcr.io/your-github-name/carecircle-backend:latest`, and `WEB_IMAGE=…/carecircle-web:latest` (lowercase user name).

Then lock the file down: `chmod 600 .env`.

**Make the images public** so the server can download them without a password: on GitHub, open your profile → **Packages** → `carecircle-backend` → *Package settings* → *Change visibility* → **Public**. Do the same for `carecircle-web`.

## 5. First start (about 5 minutes)

From your laptop, copy the compose file across:

```bash
scp -i ~/.ssh/carecircle.pem ~/Desktop/CareCircle/docker-compose.prod.yml ubuntu@203.0.113.7:carecircle/
```

On the server:

```bash
cd ~/carecircle
docker compose -f docker-compose.prod.yml up -d
docker compose -f docker-compose.prod.yml ps        # all "running"; postgres/redis/rabbitmq "healthy"
docker compose -f docker-compose.prod.yml logs -f backend   # wait for "Started CareCircleApplication", Ctrl+C
```

Open `https://carecircle.203-0-113-7.sslip.io`. The first visit can take ~30 seconds while Caddy gets the certificate. You should see the login page with **Log in to the demo**.

## 6. Automatic deploys (about 5 minutes)

So that GitHub Actions can log into the server, create a key pair that's only for deploying. On your laptop:

```bash
ssh-keygen -t ed25519 -f ~/.ssh/carecircle-deploy -N "" -C "github-actions-deploy"
ssh-copy-id -i ~/.ssh/carecircle-deploy.pub -o "IdentityFile ~/.ssh/carecircle.pem" ubuntu@203.0.113.7
```

On GitHub: repository → *Settings* → *Secrets and variables* → *Actions* → *New repository secret*:

| Secret | Value |
| --- | --- |
| `EC2_HOST` | `203.0.113.7` |
| `EC2_SSH_KEY` | the **whole** contents of `~/.ssh/carecircle-deploy` (the private key, starting `-----BEGIN OPENSSH PRIVATE KEY-----`) |

Now merge or push anything to `main`. CI tests it, builds the images, copies the compose file, and runs `docker compose pull && up -d` on the server. The job log ends with the deploy step instead of "skipped".

Finally, update the **Live demo** line in `README.md` with your URL.

---

## Day to day

| Task | Command (on the server, in `~/carecircle`) |
| --- | --- |
| See what's running | `docker compose -f docker-compose.prod.yml ps` |
| API logs (incl. fake SMS) | `docker compose -f docker-compose.prod.yml logs -f backend` |
| Back up the database | `docker compose -f docker-compose.prod.yml exec postgres pg_dump -U carecircle carecircle > backup-$(date +%F).sql` |
| Restart everything | `docker compose -f docker-compose.prod.yml restart` |

**Real text messages:** create a Twilio account, then set `SMS_PROVIDER=twilio` and the three `TWILIO_` values in `.env`, and run `up -d` again. The demo's phone numbers are fictional 555-01xx numbers, so its texts fail harmlessly (and are recorded as FAILED).

**Stopping the cost:** *EC2* → terminate the instance, **and** release the Elastic IP (an unattached Elastic IP is billed).

## What's protected

- Only ports 80 and 443 are public (plus SSH from your IP). Postgres, Redis, RabbitMQ and the API are on Docker's private network.
- HTTPS everywhere. Caddy renews certificates automatically.
- Secrets live only in the server's `.env` (mode 600) and in GitHub secrets, never in the repository. The API refuses to start in production with the development JWT secret.
- Containers run as non-root users. Health details and stack traces are hidden in production.
