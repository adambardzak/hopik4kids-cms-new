# Deploy — Hopík4Kids CMS

## Přehled

| Část | Kam | URL |
|------|-----|-----|
| Backend API | VPS (46.62.209.17), Docker + nginx + TLS | `https://api.hopik4kids.cz` |
| Admin frontend | Vercel (GitHub auto-deploy) | `https://admin.hopik4kids.cz` |
| Veřejný web | jinde (`hopik4kids.cz`) | volá `api.hopik4kids.cz` |
| Databáze | VPS, izolovaný Postgres kontejner (interní) | — |

## DNS (nutné)

```
api.hopik4kids.cz.    A   46.62.209.17          # backend na VPS
admin.hopik4kids.cz.  →   Vercel (CNAME dle Vercelu)   # PŘESMĚROVAT z VPS na Vercel
```

## Backend (VPS)

Kód: `~/hopik-cms` (git clone z GitHubu). Secrets: `~/hopik-cms/.env` (NENÍ v gitu).

```bash
cd ~/hopik-cms
git pull
docker compose -f docker-compose.prod.yml up -d --build   # deploy / update
docker logs -f hopik-cms-backend                            # log
curl -s localhost:18095/actuator/health                     # health
```

- Backend: `127.0.0.1:18095` → nginx `api.hopik4kids.cz` (TLS certbot).
- Postgres: interní (docker síť), data ve volume `hopik_cms_pgdata`.
- Media: volume `hopik_cms_media` → `/data/media`.

### TLS (po DNS)
```bash
sudo certbot --nginx -d api.hopik4kids.cz
```

## Admin frontend (Vercel)

1. Vercel → New Project → import GitHub repo `adambardzak/hopik4kids-cms-new`.
2. **Root Directory: `frontend`** (monorepo!).
3. Framework: Next.js (auto).
4. Environment Variables:
   - `BACKEND_URL = https://api.hopik4kids.cz`   (server-side BFF cíl)
5. Deploy. Pak Domains → přidat `admin.hopik4kids.cz` + nastavit DNS dle Vercelu.

## Secrets (uložené mimo git, v ~/hopik-cms/.env)

- `PERSONAL_ID_KEY`, `JWT_SECRET`, `REGISTRATION_API_KEY`, `DB_PASSWORD`, `BOOTSTRAP_OWNER_PASSWORD`
- **REGISTRATION_API_KEY** musí dostat i veřejný web (`hopik4kids.cz`) jako server-only env,
  aby mohl posílat registrace na `POST /api/registrations` (hlavička `X-Registration-Key`).

## Owneři (první přihlášení)

Vytvořeni v DB. Hesla změnit po prvním loginu.

## Test prostředí (větev `test`)

Nové funkce se vyvíjejí ve větvi `test` a na produkci (`main`) jdou až po schválení.

| Část | Kam | URL |
|------|-----|-----|
| Backend (test) | stejný VPS, vlastní kontejnery + prázdná DB | `https://test-api.hopik4kids.cz` |
| Admin (test) | Vercel preview větve `test` | adresa z Vercelu |
| E-maily | Mailpit (nic neodchází ven) | `ssh -L 8025:127.0.0.1:18097 deploy@46.62.209.17` → http://localhost:8025 |

- Compose: `docker-compose.test.yml` (projekt `hopik-cms-test`, porty 18096/18097, vlastní volumes).
- Kód: `~/hopik-cms-test` (clone, větev `test`). Secrets: `~/hopik-cms-test/.env` (NENÍ v gitu, vzor `deploy/env.test.example`).
- Deploy testu: `cd ~/hopik-cms-test && git pull && docker compose -f docker-compose.test.yml up -d --build`.
- DNS: `test-api.hopik4kids.cz. A 46.62.209.17`, pak nginx site z `deploy/nginx-test-api.hopik4kids.cz.conf` + `certbot --nginx -d test-api.hopik4kids.cz`.
- Vercel: pro Preview větve `test` nastavit `BACKEND_URL = https://test-api.hopik4kids.cz`.


## Balíčky (moduly) podle tarifu

Jádro (programy, místa, tým, registrace, souhlasy, čekací listina, hromadné e-maily) běží vždy.
Zbytek jde vypnout proměnnou `CMS_MODULES_DISABLED` v `.env` backendu (čárkou oddělené klíče):

| Klíč | Balíček | Obsah |
|---|---|---|
| `schedule` | Provoz | rozvrh, docházka, záznamy z lekcí, směny, výkazy práce |
| `billing` | Finance | fakturace, párování plateb, doklady |
| `content` | Web a obsah | aktuality, dokumenty, marketing, PR plán |
| `app` | Aplikace Hopík (neprodává se) | výzvy, odměny, domácnosti, šatník… |

Vypnutý balíček zmizí z menu a jeho API vrací 404 `MODULE_DISABLED`. Je to záměrně konfigurace
a ne přepínač v UI: vlastník zákazníka si nesmí zapnout, co nemá v tarifu.
Příklad: `CMS_MODULES_DISABLED=billing,app`, pak `docker compose up -d`.

Balíček `app` (rodinná aplikace) je jen pro Hopík4Kids a není součástí produktu. Každá další
instance má mít `CMS_MODULES_DISABLED=app` (plus případně další vypnuté balíčky).
