# Hopík v2 — profily, tréninky, GPS, feed, XP

> Navazuje na `docs/family-app.md` (v1: rodina, výzvy, body, odměny, školy, party). v2 mění appku
> z „rodiny dětí ze školek“ na pohybovou appku pro kohokoli („napůl česká Strava“) pod značkou **Hopík**.
> Co tu není, platí z v1. Kontrakt API je tento dokument; mobil (`hopik4kids-mobile/src/api`) ho
> zrcadlí. Stav: **implementováno v CMS 2026-12-17** (migrace V39–V40). Co spec nechával otevřené a bylo
> rozhodnuto při implementaci, je označené **[impl]** a shrnuté v §8.

## 1. Rozhodnutí produktu

| Téma | Rozhodnutí |
|---|---|
| Účet | Přihlašuje se dospělý (e-mail + kód jako v1). Účet patří do **domácnosti** (dnešní `app_family`; dva rodiče = jedna domácnost). |
| Profil | Kdo sportuje. Domácnost má profily: **dospělý** (každý přihlášený dospělý max. jeden vlastní), **školkový** a **školní** (děti). Dítě nemá vlastní účet, profily dětí spravuje rodič. Musí existovat ≥ 1 profil (hlídá se při mazání; čerstvě přihlášená domácnost má 0, než projde „Kdo bude sportovat?“). |
| Registrace | Po přihlášení „Kdo bude sportovat?“: založit svůj profil (dospělý) a/nebo profily dětí (školka → může vybrat MŠ, škola → může vybrat ZŠ; škola je u dětí nepovinná). Jen dospělý bez dětí je v pořádku. |
| Body a výzvy | **Každý profil zvlášť**: vlastní body (na odměny), vlastní výzvy, vlastní denní strop. Výzva má **publikum** (`adult`, `kindergarten`, `school`, víc najednou). |
| XP | Za tréninky a pohyb dostává profil **XP** (ne body na odměny). XP → **úroveň** → odemyká **oblečení a doplňky pro Hopíka** (šatník). Platí pro všechny profily. |
| Party | Členem party je **profil** (ne domácnost). Profil až v 5 partách, parta až 30 profilů. Z v1: rodinné členství se převede na dospělý profil, nebo první dětský. |
| Tréninky | Zdroje: **import z Apple Zdraví / Health Connect** (tréninky z hodinek) a **nahrávání v appce s GPS**. Ruční zápis ne. Typy: běh, kolo, chůze, túra, posilovna, jiný. |
| Kdo trénink dělal | Import patří dospělému profilu majitele telefonu. Nahrávání v appce: rodič vybere účastníky (libovolné profily domácnosti). Kroky/vzdálenost/čas tréninku se připíšou všem účastníkům. |
| Feed | Tréninky profilů z **mých part** (všech part všech profilů domácnosti), nejnovější nahoře. Reakce (`strong`, `fire`, `clap`), **žádné komentáře**. |
| Trasa | Ukládáme trasu tréninků s GPS. Ostatním se zobrazí **jen u dospělých profilů** a **bez prvních a posledních 300 m** (ochrana domova). Trasu dětského tréninku vidí jen domácnost. |
| Fotky | Jen dospělé profily, max. 4 na trénink, vidí je jen party. Nahlášení nevhodného obsahu → fronta v adminu, admin maže. |
| Denní kroky | Denní součty z telefonu (v1 `daily_activity`) patří dospělému profilu majitele telefonu. Dětské výzvy se plní tréninky, kterých se dítě účastnilo, a ručním odškrtnutím. |

## 2. Datový model (Flyway V39+)

- **`app_profile`** — `family_id`, `parent_id` (jen u dospělého: čí je; unikátní), `kind` (`ADULT|KINDERGARTEN|SCHOOL`), `nickname` (max 24), `avatar`, `school_id` (u školkového MŠ nebo null, u školního ZŠ nebo null, u dospělého vždy null), `xp`, `level`, `archived_at`. Migrace: každé `app_child` → profil (`KINDERGARTEN`/`SCHOOL` podle druhu školy, bez školy `KINDERGARTEN`), id zachovat, `app_child` se zruší. Dospělé profily nevznikají automaticky (appka se zeptá). **[impl]** `archived_at` je jen rezervovaný sloupec, profil se maže (§3.8).
- Klíč `family_id` → `profile_id` v **`points_ledger`, `challenge_progress`, `redemption`, `app_crew_member`** (unikátnosti převést). Migrace historie v1: body a výzvy rodiny → nejstarší dětský profil (pilot, testeři). **[impl]** `points_ledger`, `challenge_progress` a `app_crew_member` `family_id` ztratí; `redemption` si ho nechá (domácnost, výdej, anonymizace) a `profile_id` přibude (null = profil mezitím smazán). `app_crew.owner_family_id` → `owner_profile_id`. Rodina bez dětí, která už má body/výzvy/výměny/partu, dostane při migraci dospělý profil nejstaršího rodiče (přezdívka = `public_nickname`, jinak „Já“), aby se nic neztratilo.
- **`daily_activity`** zůstává po domácnosti a datu, ale nese `parent_id` (čí telefon); vyhodnocení v1 výzev typu steps/distance jde do dospělého profilu toho rodiče (když existuje). **[impl]** Unikátní je (`parent_id`, `date`), ne (`family_id`, `date`): dva rodiče se dvěma telefony by se jinak přepisovali. Stará data dostanou nejstaršího rodiče domácnosti. Bez dospělého profilu se součty jen uloží.
- **`challenge`** + `audiences` (množina `ADULT|KINDERGARTEN|SCHOOL`, neprázdná) a nové typy: `workout_count` (počet tréninků, volitelně `workout_types`), `workout_minutes` (součet minut), `workout_distance` (součet metrů, volitelně typy). `goal_kind` `total|daily|manual` jako v1. **[impl]** v1 výzvy dostanou všechna tři publika; v adminu chybějící `audiences` = všichni, prázdné = 400. `workout_types` jde i u `workout_minutes`. Minuty tréninku = `moving_sec`, jinak `duration_sec`, celé minuty dolů.
- **`workout`** — `family_id`, `source` (`HEALTHKIT|HEALTH_CONNECT|APP`), `external_id` (id záznamu ve Zdraví; unikátní s `family_id`, dedup importu), `type` (`RUN|RIDE|WALK|HIKE|GYM|OTHER`), `started_at`, `ended_at`, `duration_sec`, `moving_sec`, `distance_m`, `elevation_gain_m`, `avg_heart_rate`, `max_heart_rate`, `calories`, `title` (max 80), `route` (encoded polyline, null bez GPS), `route_bbox`, `created_by_parent_id`, `deleted_at`.
- **`workout_participant`** — `workout_id`, `profile_id`, `xp_awarded`. Unikátní dvojice.
- **`workout_photo`** — `workout_id`, `media_id` (stávající media úložiště), `position`, `removed_at`, `removed_by`.
  **[impl]** `route_bbox` je text `"minLat,minLng,maxLat,maxLng"`.
- **`workout_reaction`** — `workout_id`, `profile_id` (kdo reaguje, vždy profil domácnosti čtenáře), `kind` (`STRONG|FIRE|CLAP`). Unikátní trojice.
- **`content_report`** — `workout_id`, `photo_id` (null = celý trénink), `reported_by_parent_id`, `reason` (`INAPPROPRIATE|SPAM|PRIVACY|OTHER`), `note`, `status` (`OPEN|REMOVED|DISMISSED`), `resolved_by`.
- **`wardrobe_item`** — `key` (stabilní, appka podle něj kreslí), `slot` (`HAT|GLASSES|SCARF|SHIRT|SHOES|COLOR`), `name`, `unlock_level`, `active`. Seed ~20 položek (viz §6). **[impl]** Seed = přesně 11 klíčů z §6, další přidá admin.
- **`profile_outfit`** — `profile_id`, `slot`, `item_key`. Unikátní (`profile_id`, `slot`).

## 3. Pravidla

1. **XP za trénink:** 1 XP za minutu pohybu (`moving_sec`, jinak `duration_sec`), max 120 XP za trénink, max 240 XP za profil a den (Europe/Prague). +50 XP za splněnou výzvu. Úroveň: `level = floor(sqrt(xp / 50)) + 1` (L2 = 50 XP, L3 = 200, L5 = 800, L10 = 4 050).
   **[impl]** Den = den začátku tréninku (import starších tréninků se počítá do jejich dne). Denní strop se rozdává tréninkům dne podle času začátku a při každé změně (import, smazání) se přepočítá znovu, takže smazání uvolní strop pro pozdější trénink téhož dne. +50 XP za výzvu je mimo denní strop (ruční výzvy i výzvy z kroků). `xp` profilu = součet XP z nesmazaných tréninků + 50 × splněné výzvy, počítá se vždy znovu ze zdrojů. `nextLevelXp` = `50 × level²` (od kolika XP začíná další úroveň).
2. **Import tréninků:** `POST /app/api/workouts/import` s dávkou; dedup podle `external_id`. Trénink kratší než 3 min nebo delší než 12 h se odmítne. Smazaný (`deleted_at`) se znovu neimportuje.
   **[impl]** Odmítnutá položka (krátká, dlouhá, neznámý typ, z budoucnosti víc než 10 min, bez `externalId`, nesmyslné hodnoty, neplatná trasa, duplicita v dávce) se jen započte do `skipped`, dávka se neodmítá. Dávka max 100 položek (jinak 400 `TOO_MANY_ITEMS`). Import patří jen **mému** dospělému profilu: `profileId` jiného profilu → 400 `INVALID_PROFILE`, bez dospělého profilu → 409 `ADULT_PROFILE_REQUIRED`, bez `profileId` = můj dospělý profil. Zdroj: volitelné `source` v těle (`healthkit` | `health_connect`, výchozí `healthkit`) — kontrakt ho neměl.
   **[impl] Stejný trénink ze dvou zdrojů** (nahraný v appce a zároveň na hodinkách, nebo kopie, kterou do Zdraví zapsala jiná appka): položka, která se s nesmazaným tréninkem téhož dospělého profilu (nebo s dřívější položkou dávky) překrývá aspoň o polovinu kratšího z nich, se přeskočí (`skipped`). Typ se nekontroluje (hodinky můžou běh vzít jako chůzi). V dávce vyhrává nejbohatší kopie (s trasou, pak s tepem, pak delší). Nahrávka z appky si nechá trasu, časy i XP a doplní si z hodinek jen chybějící tep a kalorie a `external_id` (další import ji pozná už podle id). Trénink nahraný v appce se nikdy neodmítá.
3. **Výzvy z tréninků:** po uložení/importu se přepočítají výzvy účastníků (stejný idempotentní mechanismus jako v1); `sync_grace_until` platí.
   **[impl]** Výzva se vyhodnocuje jen profilům, jejichž druh je v jejím publiku. Tréninky se počítají podle dne začátku (Europe/Prague) v rozsahu výzvy. `steps`/`distance` se plní jen dospělému profilu z telefonu jeho rodiče. Postup z tréninku nahraného v appce má `source: "manual"` (mobilní `DataSource` jiné hodnoty nezná).
4. **Trasa pro ostatní:** server vrací `route` jen vlastní domácnosti v plné podobě; ostatním jen u dospělých účastníků a oříznutou o 300 m na obou koncích (když je trasa kratší než 1 km, nevrací se vůbec).
   **[impl]** „Jen u dospělých účastníků“ = trasu ostatní dostanou, jen když jsou **všichni** účastníci dospělí; trénink rodiče s dítětem trasu mimo domácnost nemá. Ořez je po délce trasy (haversine), body na hranách 300 m se dopočítají na úsečce.
5. **Viditelnost tréninku:** domácnost vždy; jinak jen čtenář, jehož některý profil je v partě s některým účastníkem. Jinak 404.
6. **Mazání:** domácnost smí smazat svůj trénink (soft delete, odebere XP a přepočítá výzvy). Smazání účtu/domácnosti maže tréninky, fotky, reakce, hlášení.
   **[impl]** Přepočítají se rozběhnuté výzvy (postup může klesnout); **splněná výzva zůstává splněná** i s body a +50 XP (v1: splnění je konečné, body mohly být utracené). Smazání účtu jednoho rodiče smaže jeho dospělý profil, jeho denní součty a hlášení, která podal; domácnost bez rodiče se smaže celá včetně souborů fotek. Když domácnost smaže svůj trénink (nebo zmizí poslední účastník), smažou se hned i jeho fotky (soubory), trasa a název; řádek zůstane jen kvůli dedupu importu. Admin při odebrání po nahlášení fotky a trasu nechává kvůli posouzení.
7. **Fotky:** jen pokud je mezi účastníky dospělý profil; max 4; JPEG/HEIC → JPEG, zmenšit na 2048 px, EXIF (vč. GPS) odstranit.
   **[impl]** Server (Java ImageIO) dekóduje **JPEG a PNG**; HEIC odmítne 400 `UNSUPPORTED_IMAGE`, appka posílá JPEG (převod při výběru fotky). Max 15 MB. Orientace z EXIF se před odstraněním EXIF promítne do pixelů. Výstup: nový JPEG (kvalita 0,85) bez jakýchkoli metadat. Bez dospělého účastníka 403 `PHOTOS_ADULT_ONLY`, pátá fotka 409 `TOO_MANY_PHOTOS`.
   **[impl] Soukromí fotek (V41):** soubory leží v soukromém adresáři (`app.family.photo-dir`, mimo `/media`), API vrací podepsanou URL `GET /app/photos/{id}.jpg?e=<expirace>&s=<podpis>` (HMAC-SHA256, klíč odvozený z `JWT_SECRET`), bez session. Platí aspoň 24 h; expirace se zaokrouhluje nahoru na 6 h, takže URL je hodiny stejná a appka ji může cachovat. Špatný/prošlý podpis, odebraná fotka nebo smazaný trénink → 404. Admin dostane URL s `a=1`, ta ukáže i fotku odebranou po nahlášení. Odpověď `Cache-Control: private, max-age=21600`. Fotky nahrané před V41 (`media_id`) zůstávají ve veřejném media úložišti.
8. **[impl] Profily a záložní profil v1:** v1 endpointy, které dostaly `profileId` (body, výzvy, odměny, party), bez něj použijí nejstarší dětský profil domácnosti (jinak nejstarší profil), aby fungovala appka, která je teď v obchodech. Domácnost bez profilu: čtení vrací prázdno/nuly, zápisy 400 `PROFILE_REQUIRED`. Profil cizí domácnosti = 404 `PROFILE_NOT_FOUND`. Profil smí měnit a mazat celá domácnost, jen cizí dospělý profil patří jeho rodiči (403 `NOT_MY_PROFILE`). Smazání profilu: opustí party (vlastnictví přejde jako v v1), smaže se jeho kniha bodů, postup, reakce, oblečení a účast v trénincích; trénink bez účastníků se soft-smaže; výměny zůstanou domácnosti bez profilu.
9. **[impl] Víc dospělých v domácnosti (V41):** rodič vytvoří kód (`POST /me/household/invite`, 6 znaků jako kód party, platí 24 h, jednorázový, nový nahradí starý; v domácnosti max 4 dospělí, jinak 409 `HOUSEHOLD_FULL`). Druhý dospělý se přihlásí svým e-mailem a kód zadá (`POST /me/household/join`). Jeho domácnost se přestěhuje celá: profily (i děti), tréninky, denní součty a výměny; stará domácnost zanikne. Připojit se smí jen ten, kdo je ve své domácnosti sám (jinak 409 `LEAVE_FIRST`), dohromady max 10 dětí (409 `TOO_MANY_CHILDREN`) a bez aktivního předplatného ze storu (409 `ACTIVE_SUBSCRIPTION`, předplatné patří id domácnosti); ruční přístup z adminu se převezme. Import, který mají obě domácnosti (stejné `external_id`), u příchozího ztratí `external_id`. Špatný, prošlý nebo použitý kód 404 `INVITE_NOT_FOUND`, vlastní domácnost 409 `ALREADY_MEMBER`; kódy sdílí rate limit s kódy part. Odchod: `DELETE /me/household/members/{parentId}` (sám sebe = odejít, jiného dospělého = odebrat); dospělý odejde do nové vlastní domácnosti se svým dospělým profilem, tréninky, kde byl jediným účastníkem, svými denními součty a výměnami svého profilu; společné tréninky zůstanou v původní domácnosti (účast mu zůstane). Poslední dospělý odejít nemůže (409 `LAST_PARENT`, místo toho smazat účet). `GET /me` vrací `members: [{id, email, isMe}]` (jen vlastní domácnosti).
10. **[impl] Push z part:** reakce na trénink mé domácnosti od profilu z jiné domácnosti → push rodičům domácnosti tréninku („{přezdívka} reaguje na váš trénink“, tělo emoji + název tréninku nebo typ, `url` `/workout/{id}`); od jednoho profilu k jednomu tréninku nejvýš jednou za 24 h (v paměti serveru). Nový člen party → push všem ostatním domácnostem party („Nový člen party {název}“, `url` `/parta/{id}`). Vlastní domácnost push nedostává. Android kanál `crew`.

## 4. API pro appku (`/app/api/**`, session jako v1)

Tvary (TypeScript, jak je čte mobil):

```ts
type ProfileKind = 'adult' | 'kindergarten' | 'school';
interface Profile { id; kind: ProfileKind; nickname; avatar; isMine: boolean /* můj dospělý profil */;
  schoolId: string | null; school: School | null; xp: number; level: number;
  nextLevelXp: number; outfit: Partial<Record<WardrobeSlot, string>> /* slot → item key */ }
type WorkoutType = 'run' | 'ride' | 'walk' | 'hike' | 'gym' | 'other';
interface Workout { id; type: WorkoutType; source: 'healthkit' | 'health_connect' | 'app';
  startedAt; endedAt; durationSec; movingSec: number | null; distanceM: number | null;
  elevationGainM: number | null; avgHeartRate: number | null; calories: number | null; title: string | null;
  route: string | null /* encoded polyline, viz §3.4 */; participants: { profileId; nickname; avatar; kind; xp: number }[];
  photos: { id; url }[]; reactions: { strong: number; fire: number; clap: number };
  myReactions: ('strong' | 'fire' | 'clap')[]; isMine: boolean /* moje domácnost */ }
type WardrobeSlot = 'hat' | 'glasses' | 'scarf' | 'shirt' | 'shoes' | 'color';
interface WorkoutPage { items: Workout[]; nextBefore: string | null /* startedAt posledního, null = konec */ }
interface CrewMember { profileId; nickname; avatar; kind: ProfileKind; isMine: boolean /* profil mé domácnosti */;
  isOwner: boolean; points: number; xpThisMonth: number }
```

Všechny výčty jsou v JSON malými písmeny (druhy profilů, typy a zdroje tréninků, sloty, reakce, důvody nahlášení).
`Challenge` má navíc `audiences: ProfileKind[]` a `workoutTypes: WorkoutType[] | null`, `type` může být
`workout_count|workout_minutes|workout_distance`. `ChallengeProgress` má `profileId` místo `familyId`.
**[impl]** `PointsLedgerEntry` má `profileId` (a dál `familyId` domácnosti), `Redemption` má navíc `profileId`.
`participants[].xp` = XP, které účastník za trénink dostal (po stropech). `myReactions` = reakce kteréhokoli
profilu mé domácnosti. `Workout` nevrací `maxHeartRate` (není v kontraktu, ukládá se a admin ho vidí).

| Metoda | Cesta | Pozn. |
|---|---|---|
| GET | `/me` | jako v1 + `profiles: Profile[]` (`children` zůstává do doby, než mobil přejde, pak se odstraní); **[impl]** + `members: {id, email, isMe}[]` (§3.9) |
| POST | `/me/household/invite` | **[impl]** → `{code, expiresAt}` (201), §3.9 |
| POST | `/me/household/join` `{code}` | **[impl]** → `Me` mé nové domácnosti, §3.9 |
| DELETE | `/me/household/members/{parentId}` | **[impl]** odejít / odebrat dospělého, 204, §3.9 |
| POST | `/me/profiles` `{kind, nickname, avatar, schoolId}` | `adult` jen jednou na přihlášeného (409 `ADULT_PROFILE_EXISTS`); `schoolId` u dětí nepovinné, když je, musí být správného druhu (MŠ u školkového, ZŠ u školního, jinak 400 `INVALID_SCHOOL`); u dospělého vždy null (400) |
| PUT | `/me/profiles/{id}` | totéž; `kind` nelze měnit z/do `adult` (400 `KIND_CHANGE_NOT_ALLOWED`) |
| DELETE | `/me/profiles/{id}` | ne poslední profil (409 `LAST_PROFILE`) |
| GET | `/points?profileId=`, `/points/ledger?profileId=` | body profilu |
| GET | `/challenges?profileId=` | výzvy podle publika profilu; `progress` v `/challenges/{id}/progress?profileId=` |
| POST | `/challenges/{id}/complete` `{profileId}` | ruční výzva |
| POST | `/rewards/{id}/redeem` `{profileId}` | z bodů profilu; `/redemptions?profileId=` |
| GET | `/crews?profileId=` | party profilu; `POST /crews` `{profileId, name}` a `/crews/join` `{profileId, code}`; `POST /crews/{id}/leave` `{profileId}`; členové party = profily (`CrewMember`); vlastník = profil, kick `DELETE /crews/{id}/members/{profileId}` (domácnost vlastníka). Profil až v 5 partách, parta až 30 profilů. **[impl]** `Crew.isOwner` = vlastnící profil je z mé domácnosti; zvací kód mění domácnost vlastníka |
| GET | `/leaderboard?scope=crew&crewId=&metric=points|xp` | v partě lze řadit podle bodů nebo XP za měsíc; jeden řádek na profil (`id` = `profileId`, `name` = přezdívka) |
| GET | `/leaderboard?scope=school&profileId=` | školy ve městě školy profilu, `title` = město; dospělý nebo bez školy → `{title: null, entries: []}`; `isMine` = škola profilu. Bez `profileId` jako v1 (první dítě se školou). **[impl]** Skóre = průměr bodů na **aktivní dětský profil** (v měsíci splnil výzvu nebo trénoval), `activeFamilies` = počet aktivních profilů, práh `leaderboard-min-families` platí pro profily |
| POST | `/workouts/import` `{profileId, source?, items: [{externalId, type, startedAt, endedAt, durationSec, movingSec?, distanceM?, elevationGainM?, avgHeartRate?, maxHeartRate?, calories?, route?}]}` | → `{imported, skipped}` (§3.2; `source` **[impl]**) |
| POST | `/workouts` `{participantIds, type, startedAt, endedAt, durationSec, movingSec, distanceM, elevationGainM?, route, title?}` | nahráno v appce → `Workout` (201); účastníci jen z domácnosti (400 `INVALID_PARTICIPANTS`), max 12 |
| GET | `/workouts?profileId=&before=` | moje tréninky → `WorkoutPage` (stránkování podle `startedAt`, `before` = `startedAt < before`, 20); **[impl]** bez `profileId` celá domácnost |
| GET | `/workouts/{id}` | detail (§3.5) |
| PATCH | `/workouts/{id}` `{title?, type?}` | jen vlastní; **[impl]** `title` null/prázdný název smaže, změna typu přepočítá výzvy |
| DELETE | `/workouts/{id}` | jen vlastní |
| POST | `/workouts/{id}/photos` multipart `file` | → `{id, url}` (201); jen §3.7; **[impl]** `url` podepsaná, viz §3.7 |
| DELETE | `/workouts/{id}/photos/{photoId}` | jen vlastní |
| PUT | `/workouts/{id}/reactions/{kind}` `{profileId}` | idempotentní, 204; `profileId` = kdo z mé domácnosti reaguje |
| DELETE | `/workouts/{id}/reactions/{kind}?profileId=` | idempotentní, 204 (`profileId` v query, DELETE nemá tělo) |
| GET | `/feed?before=` | tréninky z part domácnosti (§1) včetně vlastních → `WorkoutPage`, 20 na stránku |
| POST | `/reports` `{workoutId, photoId?, reason, note?}` | 204; `reason` `inappropriate|spam|privacy|other`; jen viditelný obsah (jinak 404); **[impl]** `note` max 500 |
| GET | `/wardrobe` | `{items: [{key, slot, name, unlockLevel}]}` (jen aktivní) |
| PUT | `/me/profiles/{id}/outfit` `{slot, itemKey: string | null}` | → `Profile`; jen odemčené (403 `ITEM_LOCKED`); **[impl]** neznámý/skrytý klíč nebo jiný slot 400 `INVALID_ITEM`, `null` slot uvolní |

Chyby jako v1 (`{ error: { code, message } }`).

## 5. Admin

- Výzvy: publikum (zaškrtávací), nové typy z §2.
- **Tréninky:** seznam (filtr typ, zdroj, datum), detail s mapou, smazání.
- **Nahlášený obsah:** fronta `OPEN`, náhled, „Odstranit“ (fotka/trénink skryty, autor bez upozornění) / „V pořádku“.
- Rodiny → **Domácnosti**: profily, XP, úrovně, body po profilech, tréninky.
- Přehled: aktivní profily (dospělí/děti), tréninky za týden, nahlášení k vyřízení.
- Šatník: položky, úroveň odemčení, aktivní.

**[impl]** Admin API (owner, admin; zápisy do `audit_log`):
`GET /admin/api/family-app/workouts?type=&source=&from=&to=&deleted=&page=&pageSize=` (dny Europe/Prague včetně,
smazané jen s `deleted=true`), `GET|DELETE /admin/api/family-app/workouts/{id}` (detail s celou trasou a
`routeBbox`; smazání = soft delete s přepočtem XP a výzev, `familyapp.workout.delete`),
`GET /admin/api/family-app/reports?status=open|removed|dismissed|all`, `POST /admin/api/family-app/reports/{id}/remove`
(nahlášená fotka → `removed_at`, jinak soft delete tréninku; zavře i ostatní otevřená nahlášení téhož obsahu,
`familyapp.report.remove`), `POST .../reports/{id}/dismiss` (`familyapp.report.dismiss`), `GET|POST
/admin/api/family-app/wardrobe`, `PUT .../wardrobe/{id}` (klíč jen při založení, `^[a-z0-9]+(-[a-z0-9]+)*$`,
max 40; položka se nemaže, jen skryje). Úprava bodů `POST /families/{id}/points` vyžaduje `profileId`. Detail
domácnosti: `profiles` (XP, úroveň, body), `workouts` (posledních 50), `balance` všech profilů, řádky knihy bodů
a výzev s `profileId`/`profileNickname`. Přehled navíc `adultProfiles`, `childProfiles`,
`activeAdultProfilesWeek`, `activeChildProfilesWeek`, `workoutsWeek`, `openReports`, `profilesInCrews` (místo
`familiesInCrews`). Mapa v detailu tréninku je SVG polyline bez mapových dlaždic.

## 6. Šatník (seed)

Klíče, které appka umí nakreslit (SVG vrstvy přes Hopíka): `color-sun` (L1), `color-sky` (L1), `cap-red` (L2), `headband-green` (L3), `glasses-round` (L4), `scarf-striped` (L5), `color-berry` (L6), `cap-backwards` (L7), `glasses-sport` (L8), `medal-gold` (L10), `crown` (L15). Další přidá admin, appka neznámý klíč ignoruje.

**[impl]** Sloty seedu: `color-*` COLOR, `cap-*`, `headband-green` a `crown` HAT, `glasses-*` GLASSES,
`scarf-striped` SCARF, `medal-gold` SHIRT (medaile na krku; samostatný slot spec nemá).

## 7. Mobil (jen pro orientaci, mimo CMS)

Přepínač profilů v hlavičce; onboarding „Kdo bude sportovat?“; tab **Tréninky** (feed part + moje), nahrávání GPS (`expo-location` na pozadí + Live Activity, výběr účastníků), detail s mapou (`react-native-maps`), import ze Zdraví (HealthKit workouts + routes, Health Connect ExerciseSession + route), šatník v dětském koutku i pro dospělé. Nový nativní build.

## 8. Rozhodnuto při implementaci a otevřené otázky

Rozhodnutí **[impl]** jsou u pravidel výše (§2, §3.1–3.8, §4, §5, §6). Odchylky od původního návrhu kontraktu:

- Import nese navíc volitelné `source` (jinak nejde poznat Apple Zdraví od Health Connect).
- HEIC server nepřevádí (v Javě bez nativní knihovny nejde), appka posílá JPEG.
- Smazání tréninku nevrací splněnou výzvu zpět (body už mohly být utracené).
- `daily_activity` je unikátní po rodiči a dni, ne po domácnosti a dni.

Otevřené:

- Výchozí `source` importu (`healthkit`) je odhad pro appku, která pole ještě neposílá; Android by ho měl poslat vždy.
