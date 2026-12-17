# Modul `familyapp` — backend a administrace mobilní aplikace Hopík4Kids

> **Hopík v2:** profily, tréninky, GPS, feed, XP a šatník popisuje [`docs/app-v2.md`](app-v2.md), který tento
> dokument doplňuje a v těchto bodech mění: body, výzvy, výměny a party patří od migrace V39 **profilu**, ne
> rodině (rodina = domácnost), `app_child` nahradil `app_profile`, denní součty nesou rodiče (telefon).
> Kde se dokumenty liší, platí app-v2.md.
>
> Zadání modulu, který obsluhuje mobilní aplikaci pro rodiny (repo `../hopik4kids-mobile`).
> Platí pro něj vše z `AGENTS.md` a `prd.md` (moduly, RBAC, audit, migrace, DTO).
> **Kontrakt API je definovaný mobilní aplikací:** `hopik4kids-mobile/src/api/client.ts`
> (endpointy) a `src/api/types.ts` (tvary dat). Když se liší od tohoto dokumentu, platí mobilní
> typy a tento dokument se opraví.

## 1. Co modul dělá

Rodiny s dětmi plní týdenní pohybové výzvy (kroky, vzdálenost, ruční odškrtnutí), sbírají body a
mění je za odměny od Hopíka a sponzorů. Dítě může mít vybranou mateřskou nebo základní školu (ze
všech v ČR), rodiny se mohou spojit do part a soutěžit spolu. Tým Hopíka v adminu zakládá výzvy,
odměny a sponzory, předává fyzické odměny, hlídá import škol a řeší rodiny a party.

## 2. Rozhodnutí

| Téma | Rozhodnutí | Proč |
|---|---|---|
| Kde | Nový modul `cz.hopik4kids.cms.familyapp` v CMS | Sdílí e-maily, RBAC, audit, deploy. Jedna administrace. |
| Škola dítěte | **Všechny MŠ a ZŠ z rejstříku škol MŠMT** (tabulka `school`), nebo „nechodí do školy“ (`null`). Výběr v appce: město → škola | Seznamy tříd nejde udržovat; rejstřík je úplný a veřejný. Hopíkova `location` slouží dál jen Hopíkovi, appka ji nepoužívá. |
| Parta | Rodina založí nebo se přidá (zvací kód) do až 5 part po max. 30 rodinách | Kamarádi, sousedi… vidí přezdívky dětí a vlastní žebříček. Bez chatu, nic k moderování. |
| Rodič v appce | Vlastní tabulky `app_*`, **odděleně** od `parent`/`child` z registrací | Jiný účel zpracování (GDPR), jiné údaje. Registrace obsahují RČ, appka jen přezdívky. |
| Přihlášení | E-mail + jednorázový 6místný kód, bez hesla | Shoda s appkou. |
| Token appky | Náhodný neprůhledný token (256 bitů), v DB jen SHA-256 hash, platnost 90 dní, prodlužuje se použitím | Jde okamžitě zneplatnit (odhlášení, smazání účtu). Nikdy se nezamění s admin JWT. |
| Body | Kniha pohybů (`points_ledger`), zůstatek = součet, nikdy se neukládá zvlášť | Auditovatelné, opravitelné záznamem `admin_adjustment`. |
| Vyhodnocení výzev | Na serveru, při každém nahrání denních součtů, idempotentně | Appka jen nahrává data; nejde si body „vyklikat“. |

## 3. Datový model (Flyway V28+)

Všechny entity dědí `BaseEntity` (string `id`, `createdAt`, `updatedAt`).

- **`school`** — místo výuky MŠ/ZŠ z rejstříku škol. `id` = ID místa z rejstříku (`p_izo`, stabilní mezi
  importy i prostředími), `kind` (`KINDERGARTEN|PRIMARY`), `izo`, `red_izo`, `name`, `street`, `city`,
  `district` (okres), `city_key` (kód okresu + slug města, např. `CZ0323-plzen`; celá Praha `CZ0100-praha`),
  `search_text` (název + ulice + město bez diakritiky pro hledání v adminu), `active`. Nikdy se nemaže. Žádné osobní
  údaje (ředitel, telefony, e-maily se neimportují). Viz §11.
- **`school_import`** — běh importu: `source` (`REGISTER|UPLOAD`), `status` (`RUNNING|SUCCEEDED|FAILED`), `kinds`,
  počty (`kindergartens`, `primary_schools`, `inserted`, `updated`, `deactivated`), `message`, `triggered_by`.
- **`app_crew`** — parta: `name` (jen ze seznamu 30 jmen), `invite_code` (6 znaků bez 0/O/1/I/L, unikátní),
  `owner_family_id`.
- **`app_crew_member`** — `crew_id` (smazání party maže členy), `family_id`, `created_at` = kdy se přidala.
  Unikátní (`crew_id`, `family_id`).
- **`app_family`** — `leaderboard_opt_in`, `public_nickname`.
- **`app_parent`** — `family_id`, `email` (unikátní, malými písmeny), `last_seen_at`.
- **`app_child`** — `family_id`, `nickname` (max 24), `avatar`, `school_id` (null = nechodí do školy / neuvedeno).
  **Žádné jméno, datum narození ani RČ.**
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
6. **Smazání účtu** (`DELETE /app/api/me`): smaže rodiče, sezení, push tokeny, děti a denní aktivitu; rodina opustí všechny party (pravidla viz 11). Pokud v rodině nezůstane rodič, smaže i rodinu a knihu bodů. Nevyzvednuté odměny propadnou (vrátí se na sklad). Záznamy o výměnách zůstanou kvůli účetnictví, ale bez vazby na rodinu (`family_id` a token se vymažou). Zapíše se do `audit_log` (bez osobních údajů).
7. **Rate limit**: `request-code` max 1× za 30 s a 5× za hodinu na e-mail, 20× za hodinu na IP. `verify` max 5 pokusů na kód.
8. **Přihlášení pro recenzenty App Store / Google Play**: `app.family.review-email` + `app.family.review-code` (env `FAMILY_REVIEW_EMAIL` / `FAMILY_REVIEW_CODE`, volitelné, bez výchozí hodnoty; prázdné = vypnuto). Pro tento e-mail `request-code` nic neposílá (odpověď stejná), `verify` přijme pevný kód (porovnání v konstantním čase, max 10 pokusů za hodinu), rate limity platí. Kód se nikdy neloguje.
9. **Žebříček** (`GET /app/api/leaderboard?scope=school` nebo `?scope=crew&crewId=`), odpověď
   `{ scope, title, entries: [{ rank, id, name, subtitle, score, activeFamilies, isMine }] }`. Body = body za výzvy
   (`challenge_completed`, po denním stropu) v aktuálním kalendářním měsíci (Europe/Prague). Stejné skóre = stejné
   pořadí (1, 1, 3).
   - **`school`**: školy (MŠ i ZŠ dohromady) ve městě (`city_key`) prvního dítěte rodiny, které má školu; `title` =
     město, bez školy `title: null, entries: []`. Skóre školy = průměr bodů na **aktivní** rodinu (aktivní = v měsíci
     má aspoň jeden záznam `daily_activity` nebo splněnou výzvu), zaokrouhlený na celé body. Rodina se počítá v každé
     škole, kam chodí některé její dítě (dvě děti ve dvou školách = v obou). `subtitle` = ulice, `isMine` = škola
     některého mého dítěte. **Soukromí:** škola s méně než `app.family.leaderboard-min-families` (výchozí 3)
     aktivními rodinami se nezobrazí, aby z průměru nešly vyčíst body jedné rodiny. Rodiny se nikdy nezobrazují.
   - **`crew`**: `crewId` je povinné, rodina musí být v partě (jinak 404 `CREW_NOT_FOUND`). Jeden řádek na členskou
     rodinu: `name` = přezdívky dětí spojené „, “ (bez dětí „Člen party“), `subtitle` null, skóre = body rodiny,
     `activeFamilies` 1, `title` = jméno party. **Bez prahu** — členové se sdílet rozhodli.
10. **Archivace běžící výzvy**: rodinám výzva hned zmizí, proto se jejich nesplněný postup ve stejné transakci označí jako `failed` (splněný zůstává). Zapíše se do `audit_log` i s počtem.
11. **Party** (`app.family.crew-max-per-family`, výchozí 5; max. 30 rodin v partě):
    - Založit jde jen se jménem ze seznamu (`GET /app/api/crews/names`, 30 jmen), jinak 400 `INVALID_CREW_NAME`.
      Zakladatel je vlastník. Rodina už v 5 partách → 409 `CREW_LIMIT` (při založení i přidání).
    - Přidání zvacím kódem: velikost písmen, mezery a pomlčky se ignorují. Neznámý kód 404 `CREW_NOT_FOUND`, už člen
      té party 409 `ALREADY_IN_CREW`, plná parta 409 `CREW_FULL`. Náhled i přidání dohromady max. 10× za minutu na
      rodinu (`app.family.crew-code-per-minute`, pak 429), aby nešly kódy hádat.
    - Členové vidí u ostatních jen přezdívky a avatary dětí a jejich body za měsíc (stejné jako v žebříčku).
      Člen bez dětí má `children: []`.
    - Odejde-li vlastník, vlastníkem se stane člen, který je v partě nejdéle; odejde-li poslední, parta se smaže.
      Stejně se chová smazání účtu (rodina opustí všechny party) a odebrání člena v adminu.
    - Jen vlastník odebírá členy (sám sebe ne, 400 `CANNOT_REMOVE_SELF`) a mění zvací kód (starý přestane platit);
      jinak 403 `NOT_CREW_OWNER`. Kdo v partě není, dostane na její endpointy 404 `CREW_NOT_FOUND`.

## 5. API pro appku — `/app/api/**`

Autentizace hlavičkou `Authorization: Bearer <token>`, filtr `FamilyAuthFilter` jen na `/app/api/**`
kromě `/app/api/auth/**`. Chyby `{ error: { code, message } }`. Kolekce vrací **pole** (appka nepotřebuje stránkování).

Tvary dat:

- **Child** (všude, i v `GET /app/api/me`): `{ id, familyId, nickname, avatar, schoolId: string|null,
  school: { id, kind: "kindergarten"|"primary", name, street: string|null, city } | null }`. Škola musí existovat a
  být aktivní (400 `INVALID_SCHOOL`); dítě, které už má školu mezitím zmizelou z rejstříku, si ji při úpravě může nechat.
- **Města:** shoda bez ohledu na velikost písmen a diakritiku, každé slovo dotazu musí být začátkem některého slova
  názvu („plz“ → Plzeň, „hradec“ i „kral“ → Hradec Králové). Nejdřív města začínající dotazem, pak podle počtu škol.
  Prázdné `q` = 20 měst s nejvíc školami. `id` = `city_key`, `district` = okres (rozliší stejnojmenné vesnice).
- **Školy města:** jen aktivní, MŠ i ZŠ dohromady, podle názvu (česká collation), celé město najednou (Praha ~1 100).
  Neznámé `cityId` = prázdné pole.
- **Crew:** `{ id, name, inviteCode, isOwner, memberCount, maxMembers: 30, members: [{ familyId, isMe, isOwner,
  children: [{ nickname, avatar }], points }] }`, členové podle bodů sestupně.

| Metoda | Cesta | Appka (`ApiClient`) |
|---|---|---|
| POST | `/app/api/auth/request-code` `{email}` | `auth.requestCode` |
| POST | `/app/api/auth/verify` `{email, code}` → `{accessToken}` | `auth.verifyCode` |
| POST | `/app/api/auth/sign-out` | `auth.signOut` |
| DELETE | `/app/api/me` | `auth.deleteAccount` |
| GET | `/app/api/me` → `{parent, family, children}`, `family.subscription` viz §10 | `me.get` |
| POST | `/app/api/me/children` `{nickname, avatar, schoolId}` → Child (201) | `me.addChild` |
| PUT | `/app/api/me/children/{id}` `{nickname, avatar, schoolId}` → Child (jen vlastní dítě, jinak 404) | `me.updateChild` |
| DELETE | `/app/api/me/children/{id}` | `me.removeChild` |
| PUT | `/app/api/me/leaderboard` `{optIn, publicNickname}` | `me.setLeaderboardOptIn` |
| GET | `/app/api/cities?q=` → `[{id, name, district, schoolCount}]` (max 20) | `directory.cities` |
| GET | `/app/api/schools?cityId=` → `[{id, kind, name, street, city}]` | `directory.schools` |
| GET | `/app/api/crews` → `Crew[]` (naposledy přidaná poslední) | `crews.list` |
| GET | `/app/api/crews/names` → `string[]` | `crews.names` |
| POST | `/app/api/crews` `{name}` → Crew (201) | `crews.create` |
| GET | `/app/api/crews/preview?code=` → `{name, memberCount, maxMembers}` | `crews.preview` |
| POST | `/app/api/crews/join` `{code}` → Crew | `crews.join` |
| POST | `/app/api/crews/{id}/leave` → 204 | `crews.leave` |
| DELETE | `/app/api/crews/{id}/members/{familyId}` → 204 (vlastník) | `crews.removeMember` |
| POST | `/app/api/crews/{id}/invite-code` → Crew s novým kódem (vlastník) | `crews.rotateInviteCode` |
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
| GET | `/app/api/leaderboard?scope=school` / `?scope=crew&crewId=` (§4.9) | `leaderboard.get` |
| POST | `/app/api/push-tokens` `{token, platform}` | `notifications.registerPushToken` |

## 6. Administrace — `/admin/api/family-app/**` + sekce v Next.js adminu

| Sekce | Co umí | Role |
|---|---|---|
| **Školy** | Počty MŠ/ZŠ, poslední import a jeho výsledek, „Aktualizovat z rejstříku“ (na pozadí), nahrání CSV z isv.gov.cz/rssz po druzích, hledání (název/ulice/město bez diakritiky) s počtem dětí v appce | owner, admin |
| **Party** | Seznam part (jméno, členové, založení), detail s rodinami (přezdívky dětí, odkaz na rodinu, body za měsíc), smazání party, odebrání člena | owner, admin |
| **Výzvy** | Koncept → zveřejnit → archivovat, náhled, počet zapojených a splněných rodin | owner, admin |
| **Odměny** | CRUD, obrázek (Media), sklad, import kódů z CSV, počet volných kódů | owner, admin |
| **Sponzoři** | CRUD s logem | owner, admin |
| **Výdej odměn** | Seznam čekajících, naskenování QR z appky / zadání kódu → předáno | owner, admin, trainer |
| **Rodiny** | Hledání podle e-mailu, děti a jejich školy, party rodiny, body, ruční úprava bodů s poznámkou, smazání | owner, admin |
| **Předplatné** (v detailu rodiny) | Stav, přístup zdarma do data s poznámkou, zrušení, posledních 10 událostí z obchodu | owner, admin |
| **Přehled** (`GET /admin/api/family-app/stats`) | Rodiny celkem, aktivní za týden/měsíc, splněné výzvy a udělené body za týden/měsíc, výměny za měsíc podle stavu, čekající výdeje, aktivní předplatná z obchodu a přístupy zdarma | owner, admin |

Každý zápis jde do `audit_log` (import škol `familyapp.schools.import`, party `familyapp.crew.delete` a
`familyapp.crew.remove_member`). Výdej odměn ukazuje u dítěte přezdívku a školu. Hopíkova správa míst (`location`)
se appky netýká.

Admin API: `GET /admin/api/family-app/schools/summary`, `GET /admin/api/family-app/schools?q=&page=&pageSize=`,
`POST /admin/api/family-app/schools/import` (202, 409 `IMPORT_RUNNING`), `POST /admin/api/family-app/schools/import/upload`
(multipart `file` + `kind` kindergarten|primary; odmítnutý soubor 400 `IMPORT_FAILED`), `GET /admin/api/family-app/crews`,
`GET|DELETE /admin/api/family-app/crews/{id}`, `DELETE /admin/api/family-app/crews/{id}/members/{familyId}`.
Detail rodiny má `crews: [{id, name, isOwner, memberCount}]` a u dětí `schoolId/schoolName/schoolKind/schoolStreet/schoolCity`.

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

1. **Základ:** migrace, přihlášení kódem, sezení, `me`, děti, výběr školy. Appka přepne auth/me/directory na skutečné API.
   (Ve V38 nahradil původní výběr Hopíkových školek rejstřík škol a party.)
2. **Výzvy a body:** výzvy, nahrávání aktivity, vyhodnocení, kniha bodů, noční job, admin „Výzvy“ a „Rodiny“.
3. **Odměny:** sponzoři, odměny, kódy, výměna, výdej QR, propadání, admin „Odměny“, „Sponzoři“, „Výdej“.
4. **Doladění:** žebříček, push notifikace, přehled, smazání účtu end-to-end, zátěžové a bezpečnostní testy.

## 9. Otevřené otázky

- Kde se předávají fyzické odměny, když děti chodí do libovolných škol? Výdej je zatím jen v kanceláři (owner, admin).
- Hodnota denního stropu bodů a délka lhůty na vyzvednutí.
- Zkrácené názvy z rejstříku jsou často obecné („Mateřská škola“, „Základní škola a mateřská škola“ u ~60 % míst);
  appka je rozlišuje ulicí. Stačí to, nebo brát plný název?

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

## 11. Import rejstříku škol (MŠMT)

Zdroj: veřejné (nedokumentované) API za https://isv.gov.cz/rssz/ (`app.family.schools.register-url`).

1. `GET /lov/druh-ssz` → id druhu podle kódu (`A00` Mateřská škola, `B00` Základní škola; bere se platná položka).
2. `POST /sub/export/MISTA_VYUKY/CSV` s `{"druhSkoly":["<id>"],"zobrazit":"PLATNE"}`, jednou za druh (~11 MB, UTF-8 s BOM,
   `;`, všechna pole v uvozovkách, uvnitř mohou být i konce řádků). Export obsahuje i jiná zařízení téže organizace
   (jídelna L11, družina…) a u „ZŠ a MŠ“ i místa druhého druhu; bere se jen řádek, jehož `Druh/Typ` je kód
   importovaného druhu.
3. Jeden řádek `school` na místo výuky (`ID místa (p_izo)`; duplicitní řádky se slijí). `name` = zkrácený název
   organizace, jinak plný (bílé znaky se srovnají). `street` = `Místo - Ulice` + č.p./č.or. („Lazaretní 1290/25“), bez
   ulice `Místo - Část obce` + číslo. `city` = `Místo - Obec` bez upřesnění za čárkou nebo „ - “ („Praha 9 - Vinoř“,
   „Hradec Králové - katastrální území Kluky“), bez „obec “ a římské části („Děčín VIII“ → Děčín); nesmyslné hodnoty
   (parcely, k.ú.) nahradí obec školy. Cokoli v pražských obvodech CZ0101–CZ010A je **Praha** (jedno město, okres
   „Hlavní město Praha“). `district` = název okresu podle kódu `Území` (statická tabulka 77 okresů z `/lov/okres`).
4. Upsert podle id v jedné transakci; místa druhu, která v novém importu chybí, dostanou `active=false` (děti si je
   nechají, v appce se už nenabízí).
5. **Pojistka:** druh s méně než `app.family.schools.min-rows-per-kind` (výchozí 1 000) místy nebo jiná hlavička CSV →
   import se zruší bez jediné změny a zapíše se jako `FAILED` s důvodem.

Kdy běží: při startu, když je tabulka prázdná (na pozadí, start serveru nečeká; `app.family.schools.import-on-startup`),
měsíčně cronem `FAMILY_SCHOOLS_IMPORT_CRON` (výchozí `0 0 4 1 * *`, 1. den v měsíci ve 4:00 Europe/Prague) a z adminu
(„Aktualizovat z rejstříku“). Když API nejde, admin nahraje CSV vyexportované ručně z isv.gov.cz/rssz (stejný formát,
jeden druh na soubor; limit uploadu 25 MB). Běží vždy jen jeden import; běh přerušený restartem se při startu označí
`FAILED`. Ověřeno 17. 12. 2026: 7 162 MŠ + 5 796 ZŠ, 3 646 měst, import do prázdné databáze ~10 s.
