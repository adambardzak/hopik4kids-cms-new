# Modul `familyapp` — backend a administrace mobilní aplikace Hopík4Kids

> Zadání modulu, který obsluhuje mobilní aplikaci pro rodiny (repo `../hopik4kids-mobile`).
> Platí pro něj vše z `AGENTS.md` a `prd.md` (moduly, RBAC, audit, migrace, DTO).
> **Kontrakt API je definovaný mobilní aplikací:** `hopik4kids-mobile/src/api/client.ts`
> (endpointy) a `src/api/types.ts` (tvary dat). Když se liší od tohoto dokumentu, platí mobilní
> typy a tento dokument se opraví.

## 1. Co modul dělá

Rodiny s dětmi ze školek plní týdenní pohybové výzvy (kroky, vzdálenost, ruční odškrtnutí),
sbírají body a mění je za odměny od Hopíka a sponzorů. Tým Hopíka v adminu zakládá výzvy,
odměny, sponzory a třídy školek, předává fyzické odměny a řeší rodiny.

## 2. Rozhodnutí

| Téma | Rozhodnutí | Proč |
|---|---|---|
| Kde | Nový modul `cz.hopik4kids.cms.familyapp` v CMS | Sdílí školky (`location`), e-maily, RBAC, audit, deploy. Jedna administrace. |
| Třída | **Skutečná třída ve školce** (např. Berušky), nová entita `kindergarten_class` | Dítě má v žebříčku svoje kamarády. Spravuje se v adminu u školky. |
| Školka | Existující `location`, nový příznak `in_family_app` | Do appky se nabízejí jen školky, kde Hopík funguje. |
| Rodič v appce | Vlastní tabulky `app_*`, **odděleně** od `parent`/`child` z registrací | Jiný účel zpracování (GDPR), jiné údaje. Registrace obsahují RČ, appka jen přezdívky. |
| Přihlášení | E-mail + jednorázový 6místný kód, bez hesla | Shoda s appkou. |
| Token appky | Náhodný neprůhledný token (256 bitů), v DB jen SHA-256 hash, platnost 90 dní, prodlužuje se použitím | Jde okamžitě zneplatnit (odhlášení, smazání účtu). Nikdy se nezamění s admin JWT. |
| Body | Kniha pohybů (`points_ledger`), zůstatek = součet, nikdy se neukládá zvlášť | Auditovatelné, opravitelné záznamem `admin_adjustment`. |
| Vyhodnocení výzev | Na serveru, při každém nahrání denních součtů, idempotentně | Appka jen nahrává data; nejde si body „vyklikat“. |

## 3. Datový model (Flyway V28+)

Všechny entity dědí `BaseEntity` (string `id`, `createdAt`, `updatedAt`).

- **`location`** (existující) + `in_family_app boolean not null default false`, `city varchar`.
- **`kindergarten_class`** — `location_id`, `name`, `active`. Unikátní (`location_id`, `name`).
- **`app_family`** — `leaderboard_opt_in`, `public_nickname`.
- **`app_parent`** — `family_id`, `email` (unikátní, malými písmeny), `last_seen_at`.
- **`app_child`** — `family_id`, `nickname` (max 24), `avatar`, `class_id`. **Žádné jméno, datum narození ani RČ.**
- **`app_login_code`** — `email`, `code_hash`, `expires_at` (10 min), `attempts` (max 5), `used_at`.
- **`app_session`** — `parent_id`, `token_hash` (unikátní), `expires_at`, `last_used_at`.
- **`app_push_token`** — `parent_id`, `token` (Expo push token, unikátní), `platform`.
- **`challenge`** — `type` (`steps|distance|manual`), `title`, `description`, `goal_kind` (`total|daily|manual`), `target`, `daily_target`, `required_days`, `starts_on`, `ends_on` (Europe/Prague), `sync_grace_until`, `points`, `sponsor_id`, `status` (`draft|published|archived`).
- **`challenge_progress`** — `challenge_id`, `family_id`, `source`, `current`, `target`, `completed_days`, `status` (`in_progress|completed|failed`), `completed_at`. Unikátní (`challenge_id`, `family_id`).
- **`daily_activity`** — `family_id`, `date`, `steps`, `distance_meters`, `source`. Unikátní (`family_id`, `date`). Jediná zdravotní data, která opustí telefon.
- **`points_ledger`** — `family_id`, `delta`, `reason` (`challenge_completed|redemption|redemption_refund|admin_adjustment`), `challenge_id`, `redemption_id`, `note`, `created_by` (admin user u úprav).
- **`sponsor`** — `name`, `logo_media_id`, `website_url`.
- **`reward`** — `type` (`code|physical`), `title`, `description`, `image_media_id`, `price_points`, `sponsor_id`, `stock_left` (null = neomezeně), `available_until`, `pickup_days` (lhůta na vyzvednutí), `status` (`draft|published|archived`).
- **`reward_code`** — `reward_id`, `code`, `redemption_id` (null = volný). Kódy se nahrávají CSV v adminu.
- **`redemption`** — `reward_id`, `family_id`, `status`, `points_spent`, `code`, `pickup_token_hash`, `pickup_token`, `pickup_deadline`, `handed_over_by`, `handed_over_at`. Token pro QR je uložený dvakrát: SHA-256 hash pro dohledání při skenu a šifrovaně (AES-GCM, klíč jako u RČ), protože appka QR znovu zobrazuje z `GET /app/api/redemptions`.
  Krátký kód k vyzvednutí (`pickup_code`, 8 znaků bez 0/O/1/I/L, zobrazený jako `XXXX-XXXX`) pro případ, že QR nejde naskenovat: uložený šifrovaně + hash pro dohledání, unikátní mezi čekajícími výdeji. Sken (`POST /admin/api/family-app/pickups/scan` s `{token}` nebo `{code}`) je omezený na 30 pokusů za minutu na uživatele a neúspěšné hledání kódu se zapisuje do `audit_log`.

## 4. Pravidla

1. **Denní strop bodů** (`PointsSummary.dailyCap`, konfigurace `app.family.daily-points-cap`): součet `challenge_completed` za den (Europe/Prague) ho nepřekročí; zbytek propadá.
2. **Vyhodnocení výzvy** po `POST /app/api/activity`:
   - `total`: součet `steps`/`distance_meters` za `starts_on..ends_on` ≥ `target`.
   - `daily`: počet dní s hodnotou ≥ `daily_target` ≥ `required_days`.
   - Data nahraná po `sync_grace_until` se do výzvy nepočítají.
   - Při splnění: `status=completed`, záznam v knize bodů. **Jen jednou** (unikátní ledger na `challenge_id`+`family_id`+`reason`).
   - Po `ends_on` + `sync_grace_until` nesplněné → `failed` (noční job).
3. **Ruční výzva** (`manual`): `POST /app/api/challenges/{id}/complete` → splněno, body.
4. **Výměna odměny** v jedné transakci: kontrola zůstatku a skladu, `stock_left - 1`, záznam `redemption` v knize (záporný), u `code` přidělení volného `reward_code`, u `physical` vygenerování `pickup_token` a `pickup_deadline`.
5. **Propadlé vyzvednutí** (noční job): `pending_pickup` po `pickup_deadline` → `expired`, vrácení bodů (`redemption_refund`), `stock_left + 1`.
6. **Smazání účtu** (`DELETE /app/api/me`): smaže rodiče, sezení, push tokeny, děti a denní aktivitu. Pokud v rodině nezůstane rodič, smaže i rodinu a knihu bodů. Nevyzvednuté odměny propadnou (vrátí se na sklad). Záznamy o výměnách zůstanou kvůli účetnictví, ale bez vazby na rodinu (`family_id` a token se vymažou). Zapíše se do `audit_log` (bez osobních údajů).
7. **Rate limit**: `request-code` max 1× za 30 s a 5× za hodinu na e-mail, 20× za hodinu na IP. `verify` max 5 pokusů na kód.
8. **Přihlášení pro recenzenty App Store / Google Play**: `app.family.review-email` + `app.family.review-code` (env `FAMILY_REVIEW_EMAIL` / `FAMILY_REVIEW_CODE`, volitelné, bez výchozí hodnoty; prázdné = vypnuto). Pro tento e-mail `request-code` nic neposílá (odpověď stejná), `verify` přijme pevný kód (porovnání v konstantním čase, max 10 pokusů za hodinu), rate limity platí. Kód se nikdy neloguje.
9. **Žebříček** (`GET /app/api/leaderboard?scope=class|kindergarten`): skóre = průměr bodů za výzvy (`challenge_completed`, po denním stropu) získaných v aktuálním kalendářním měsíci (Europe/Prague) na **aktivní** rodinu. Aktivní = v měsíci má aspoň jeden záznam `daily_activity` nebo splněnou výzvu. Rodina se počítá celá v každé třídě, kde má dítě (dvě děti ve dvou třídách = rodina v obou třídách); ve školce jen jednou. Třídy jen aktivní, školky jen `in_family_app`; skrytá třída se do své školky počítá dál. **Soukromí:** třída nebo školka s méně než `app.family.leaderboard-min-families` (výchozí 3) aktivními rodinami se v žebříčku nezobrazí, aby z průměru nešly vyčíst body jedné rodiny; její rodiny se ale dál počítají do školky, pokud ta práh splní. Skóre se zaokrouhlí na celé body, stejné skóre = stejné pořadí (1, 1, 3). Rodiny se nikdy nezobrazují.
10. **Archivace běžící výzvy**: rodinám výzva hned zmizí, proto se jejich nesplněný postup ve stejné transakci označí jako `failed` (splněný zůstává). Zapíše se do `audit_log` i s počtem.

## 5. API pro appku — `/app/api/**`

Autentizace hlavičkou `Authorization: Bearer <token>`, filtr `FamilyAuthFilter` jen na `/app/api/**`
kromě `/app/api/auth/**`. Chyby `{ error: { code, message } }`. Kolekce vrací **pole** (appka nepotřebuje stránkování).

| Metoda | Cesta | Appka (`ApiClient`) |
|---|---|---|
| POST | `/app/api/auth/request-code` `{email}` | `auth.requestCode` |
| POST | `/app/api/auth/verify` `{email, code}` → `{accessToken}` | `auth.verifyCode` |
| POST | `/app/api/auth/sign-out` | `auth.signOut` |
| DELETE | `/app/api/me` | `auth.deleteAccount` |
| GET | `/app/api/me` → `{parent, family, children}`, `family.subscription` viz §10 | `me.get` |
| POST | `/app/api/me/children` | `me.addChild` |
| DELETE | `/app/api/me/children/{id}` | `me.removeChild` |
| PUT | `/app/api/me/leaderboard` `{optIn, publicNickname}` | `me.setLeaderboardOptIn` |
| GET | `/app/api/kindergartens` | `directory.kindergartens` |
| GET | `/app/api/kindergartens/{id}/classes` | `directory.classes` |
| GET | `/app/api/challenges` (aktivní) | `challenges.listActive` |
| GET | `/app/api/challenges/{id}` | `challenges.get` |
| GET | `/app/api/challenges/{id}/progress` | `challenges.progress` |
| POST | `/app/api/challenges/{id}/complete` | `challenges.markManuallyCompleted` |
| POST | `/app/api/activity` `[DailyActivity]` (max 31 dní) | `activity.upload` |
| GET | `/app/api/points` | `points.summary` |
| GET | `/app/api/points/ledger` | `points.ledger` |
| GET | `/app/api/rewards`, `/app/api/rewards/{id}` | `rewards.list/get` |
| POST | `/app/api/rewards/{id}/redeem` | `rewards.redeem` |
| GET | `/app/api/redemptions` | `rewards.redemptions` |
| GET | `/app/api/sponsors/{id}` | `sponsors.get` |
| GET | `/app/api/leaderboard?scope=` | `leaderboard.get` |
| POST | `/app/api/push-tokens` `{token, platform}` | `notifications.registerPushToken` |

## 6. Administrace — `/admin/api/family-app/**` + sekce v Next.js adminu

| Sekce | Co umí | Role |
|---|---|---|
| **Školky a třídy** | Zapnout školku pro appku, spravovat třídy | owner, admin |
| **Výzvy** | Koncept → zveřejnit → archivovat, náhled, počet zapojených a splněných rodin | owner, admin |
| **Odměny** | CRUD, obrázek (Media), sklad, import kódů z CSV, počet volných kódů | owner, admin |
| **Sponzoři** | CRUD s logem | owner, admin |
| **Výdej odměn** | Seznam čekajících, naskenování QR z appky / zadání kódu → předáno | owner, admin, trainer |
| **Rodiny** | Hledání podle e-mailu, děti, body, ruční úprava bodů s poznámkou, smazání | owner, admin |
| **Předplatné** (v detailu rodiny) | Stav, přístup zdarma do data s poznámkou, zrušení, posledních 10 událostí z obchodu | owner, admin |
| **Přehled** (`GET /admin/api/family-app/stats`) | Rodiny celkem, aktivní za týden/měsíc, splněné výzvy a udělené body za týden/měsíc, výměny za měsíc podle stavu, čekající výdeje, aktivní předplatná z obchodu a přístupy zdarma | owner, admin |

Každý zápis jde do `audit_log`. Trenér nevidí e-maily rodin, jen přezdívku dítěte a třídu u výdeje.

## 7. Notifikace (Expo Push)

Backend posílá přes `https://exp.host/--/api/v2/push/send` po dávkách max. 100, na pozadí a až po
commitu transakce; chyba odeslání se jen zaloguje. Kanály odpovídají appce (`challenges`, `reminders`,
`rewards`), každá zpráva má `data.url` s cestou v appce. Neplatné tokeny (`DeviceNotRegistered`) se mažou.

| Kdy | Kanál | `data.url` |
|---|---|---|
| Zveřejnění výzvy, která už začala; jinak job v 8:00 v den začátku (`challenge.announced_at`, jednou) | `challenges` | `/challenges/<id>` |
| Job v 9:00: do konce lhůty vyzvednutí zbývají < 2 dny (`redemption.reminder_sent_at`, jednou) | `rewards` | `/rewards/redemptions` |

Zapnutí: `app.family.push.enabled` (`FAMILY_PUSH_ENABLED`, výchozí `false`), volitelně `EXPO_ACCESS_TOKEN`.
Texty vykají. Upozornění „odměna připravena k vyzvednutí“ zatím není (odměna je připravena hned po výměně).

## 8. Fáze

1. **Základ:** migrace, přihlášení kódem, sezení, `me`, děti, školky a třídy, admin „Školky a třídy“. Appka přepne auth/me/directory na skutečné API.
2. **Výzvy a body:** výzvy, nahrávání aktivity, vyhodnocení, kniha bodů, noční job, admin „Výzvy“ a „Rodiny“.
3. **Odměny:** sponzoři, odměny, kódy, výměna, výdej QR, propadání, admin „Odměny“, „Sponzoři“, „Výdej“.
4. **Doladění:** žebříček, push notifikace, přehled, smazání účtu end-to-end, zátěžové a bezpečnostní testy.

## 9. Otevřené otázky

- Kdo předává fyzické odměny, když „třída“ je třída školky (trenér na lekci, učitelka, nebo výdejní místo)? Výdej zatím umí trenér i admin.
- Hodnota denního stropu bodů a délka lhůty na vyzvednutí.
- Kdo zakládá třídy: tým Hopíka v adminu, nebo si je mohou založit rodiče („Moje třída tu chybí“)?

## 10. Předplatné (RevenueCat)

Měsíční předplatné rodiny přes App Store / Google Play, prodávané přes RevenueCat. Zatím **jen
infrastruktura**: paywall je vypnutý a nic se podle předplatného neomezuje (co bude placené, není
rozhodnuté).

- **Data:** `app_family.premium_store_until` (zaplaceno v obchodě do, z webhooku),
  `premium_manual_until` + `premium_manual_note` (přístup zdarma z adminu). Webhooky v
  `app_subscription_event` (`event_id` unikátní, `family_id` null pro neznámou rodinu, `payload` jsonb).
- **Pravidlo přístupu:** `!premium.enabled || store_until > now || manual_until > now`.
- **Kontrakt appky:** `GET /app/api/me` → `family.subscription`:
  `{ active: boolean, required: boolean, until: string | null, source: "store" | "manual" | null }`.
  `required` = paywall zapnutý, `active` = pravidlo výše, `until` = pozdější z obou dat (ISO, může být
  v minulosti), `source` = odkud je aktivní přístup (při shodě vyhrává obchod), `null` bez aktivního.
- **Identita v RevenueCat:** appka přihlašuje do RevenueCat **id rodiny** jako `app_user_id`, takže oba
  rodiče sdílí jedno předplatné. Webhook hledá rodinu v `app_user_id`, pak `original_app_user_id`, pak `aliases`.
- **Webhook** `POST /app/api/subscriptions/revenuecat`: bez sezení rodiny, hlavička
  `Authorization: Bearer <REVENUECAT_WEBHOOK_SECRET>` (porovnání v konstantním čase). Prázdný secret = 404,
  špatný = 401, chybí `event.id`/`event.type` = 400, jinak vždy 200 (RevenueCat opakuje vše kromě 2xx).
  Opakovaný `event.id` = 200 bez změny. Typy:
  - `INITIAL_PURCHASE`, `RENEWAL`, `UNCANCELLATION`, `PRODUCT_CHANGE`, `NON_RENEWING_PURCHASE`,
    `SUBSCRIPTION_EXTENDED`, `TEMPORARY_ENTITLEMENT_GRANT` → `premium_store_until = expiration_at_ms`
    (bez expirace, např. doživotní nákup, se nic nemění a zaloguje se),
  - `EXPIRATION` → `premium_store_until = expiration_at_ms` (v minulosti, přístup končí),
  - `CANCELLATION` → beze změny (přístup trvá do expirace),
  - `BILLING_ISSUE`, `TRANSFER`, `TEST` a neznámé → jen uložit.
  Neznámá rodina → událost se uloží bez rodiny, 200. Sandbox události (TestFlight) se počítají stejně.
- **Admin:** `PUT /admin/api/family-app/families/{id}/premium` `{until: "YYYY-MM-DD" | null, note}` —
  přístup zdarma do konce dne `until` (Europe/Prague, včetně, max 5 let), `null` ho zruší. Zapisuje se do
  `audit_log` (`familyapp.premium.grant` / `.revoke`, bez poznámky). Detail rodiny má `subscription`
  (navíc `storeUntil`, `manualUntil`, `manualNote`) a `subscriptionEvents` (posledních 10), seznam rodin
  `subscriptionActive` + `subscriptionSource`, přehled `subscriptionsRequired`, `storeSubscriptionsActive`,
  `manualGrantsActive`.
- **Konfigurace:** `app.family.premium.enabled` (`FAMILY_PREMIUM_ENABLED`, výchozí `false`),
  `app.family.premium.revenuecat-webhook-secret` (`REVENUECAT_WEBHOOK_SECRET`, prázdné = webhook vypnutý).
  V RevenueCat: Integrations → Webhooks → URL `https://<api>/app/api/subscriptions/revenuecat`,
  Authorization header `Bearer <secret>`.
