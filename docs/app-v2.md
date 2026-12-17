# Hopík v2 — profily, tréninky, GPS, feed, XP

> Navazuje na `docs/family-app.md` (v1: rodina, výzvy, body, odměny, školy, party). v2 mění appku
> z „rodiny dětí ze školek“ na pohybovou appku pro kohokoli („napůl česká Strava“) pod značkou **Hopík**.
> Co tu není, platí z v1. Kontrakt API je tento dokument; mobil (`hopik4kids-mobile/src/api`) ho
> zrcadlí. Stav: návrh 2026-12-17, rozhodnutí produktu níže jsou závazná.

## 1. Rozhodnutí produktu

| Téma | Rozhodnutí |
|---|---|
| Účet | Přihlašuje se dospělý (e-mail + kód jako v1). Účet patří do **domácnosti** (dnešní `app_family`; dva rodiče = jedna domácnost). |
| Profil | Kdo sportuje. Domácnost má profily: **dospělý** (každý přihlášený dospělý max. jeden vlastní), **školkový** a **školní** (děti). Dítě nemá vlastní účet, profily dětí spravuje rodič. Musí existovat ≥ 1 profil. |
| Registrace | Po přihlášení „Kdo bude sportovat?“: založit svůj profil (dospělý) a/nebo profily dětí (školka → vybrat MŠ, škola → vybrat ZŠ). Jen dospělý bez dětí je v pořádku. |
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

- **`app_profile`** — `family_id`, `parent_id` (jen u dospělého: čí je; unikátní), `kind` (`ADULT|KINDERGARTEN|SCHOOL`), `nickname` (max 24), `avatar`, `school_id` (MŠ u školkového, ZŠ u školního, jinak null), `xp`, `level`, `archived_at`. Migrace: každé `app_child` → profil (`KINDERGARTEN`/`SCHOOL` podle druhu školy, bez školy `KINDERGARTEN`), id zachovat. Dospělé profily nevznikají automaticky (appka se zeptá).
- Klíč `family_id` → `profile_id` v **`points_ledger`, `challenge_progress`, `redemption`, `app_crew_member`** (unikátnosti převést). Migrace historie v1: body a výzvy rodiny → nejstarší dětský profil (pilot, testeři).
- **`daily_activity`** zůstává po domácnosti a datu, ale nese `parent_id` (čí telefon); vyhodnocení v1 výzev typu steps/distance jde do dospělého profilu toho rodiče (když existuje).
- **`challenge`** + `audiences` (množina `ADULT|KINDERGARTEN|SCHOOL`, neprázdná) a nové typy: `workout_count` (počet tréninků, volitelně `workout_types`), `workout_minutes` (součet minut), `workout_distance` (součet metrů, volitelně typy). `goal_kind` `total|daily|manual` jako v1.
- **`workout`** — `family_id`, `source` (`HEALTHKIT|HEALTH_CONNECT|APP`), `external_id` (id záznamu ve Zdraví; unikátní s `family_id`, dedup importu), `type` (`RUN|RIDE|WALK|HIKE|GYM|OTHER`), `started_at`, `ended_at`, `duration_sec`, `moving_sec`, `distance_m`, `elevation_gain_m`, `avg_heart_rate`, `max_heart_rate`, `calories`, `title` (max 80), `route` (encoded polyline, null bez GPS), `route_bbox`, `created_by_parent_id`, `deleted_at`.
- **`workout_participant`** — `workout_id`, `profile_id`, `xp_awarded`. Unikátní dvojice.
- **`workout_photo`** — `workout_id`, `media_id` (stávající media úložiště), `position`, `removed_at`, `removed_by`.
- **`workout_reaction`** — `workout_id`, `profile_id` (kdo reaguje, vždy profil domácnosti čtenáře), `kind` (`STRONG|FIRE|CLAP`). Unikátní trojice.
- **`content_report`** — `workout_id`, `photo_id` (null = celý trénink), `reported_by_parent_id`, `reason` (`INAPPROPRIATE|SPAM|PRIVACY|OTHER`), `note`, `status` (`OPEN|REMOVED|DISMISSED`), `resolved_by`.
- **`wardrobe_item`** — `key` (stabilní, appka podle něj kreslí), `slot` (`HAT|GLASSES|SCARF|SHIRT|SHOES|COLOR`), `name`, `unlock_level`, `active`. Seed ~20 položek (viz §6).
- **`profile_outfit`** — `profile_id`, `slot`, `item_key`. Unikátní (`profile_id`, `slot`).

## 3. Pravidla

1. **XP za trénink:** 1 XP za minutu pohybu (`moving_sec`, jinak `duration_sec`), max 120 XP za trénink, max 240 XP za profil a den (Europe/Prague). +50 XP za splněnou výzvu. Úroveň: `level = floor(sqrt(xp / 50)) + 1` (L2 = 50 XP, L3 = 200, L5 = 800, L10 = 4 050).
2. **Import tréninků:** `POST /app/api/workouts/import` s dávkou; dedup podle `external_id`. Trénink kratší než 3 min nebo delší než 12 h se odmítne. Smazaný (`deleted_at`) se znovu neimportuje.
3. **Výzvy z tréninků:** po uložení/importu se přepočítají výzvy účastníků (stejný idempotentní mechanismus jako v1); `sync_grace_until` platí.
4. **Trasa pro ostatní:** server vrací `route` jen vlastní domácnosti v plné podobě; ostatním jen u dospělých účastníků a oříznutou o 300 m na obou koncích (když je trasa kratší než 1 km, nevrací se vůbec).
5. **Viditelnost tréninku:** domácnost vždy; jinak jen čtenář, jehož některý profil je v partě s některým účastníkem. Jinak 404.
6. **Mazání:** domácnost smí smazat svůj trénink (soft delete, odebere XP a přepočítá výzvy). Smazání účtu/domácnosti maže tréninky, fotky, reakce, hlášení.
7. **Fotky:** jen pokud je mezi účastníky dospělý profil; max 4; JPEG/HEIC → JPEG, zmenšit na 2048 px, EXIF (vč. GPS) odstranit.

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
```

| Metoda | Cesta | Pozn. |
|---|---|---|
| GET | `/me` | jako v1 + `profiles: Profile[]` (`children` zůstává do doby, než mobil přejde, pak se odstraní) |
| POST | `/me/profiles` `{kind, nickname, avatar, schoolId}` | `adult` jen jednou na přihlášeného (409 `ADULT_PROFILE_EXISTS`), `schoolId` povinné a správného druhu u dětí (400) |
| PUT | `/me/profiles/{id}` | totéž; `kind` nelze měnit z/do `adult` |
| DELETE | `/me/profiles/{id}` | ne poslední profil (409 `LAST_PROFILE`) |
| GET | `/points?profileId=`, `/points/ledger?profileId=` | body profilu |
| GET | `/challenges?profileId=` | výzvy podle publika profilu; `progress` v `/challenges/{id}/progress?profileId=` |
| POST | `/challenges/{id}/complete` `{profileId}` | ruční výzva |
| POST | `/rewards/{id}/redeem` `{profileId}` | z bodů profilu; `/redemptions?profileId=` |
| GET | `/crews?profileId=` | party profilu; `POST /crews` a `/crews/join` berou `profileId`; členové party = profily (`profileId`, `nickname`, `avatar`, `kind`, `isMine`, `isOwner`, `points`, `xpThisMonth`) |
| GET | `/leaderboard?scope=crew&crewId=&metric=points|xp` | v partě lze řadit podle bodů nebo XP za měsíc |
| POST | `/workouts/import` `{profileId, items: [{externalId, type, startedAt, endedAt, durationSec, movingSec?, distanceM?, elevationGainM?, avgHeartRate?, maxHeartRate?, calories?, route?}]}` | → `{imported, skipped}` |
| POST | `/workouts` `{participantIds, type, startedAt, endedAt, durationSec, movingSec, distanceM, elevationGainM?, route, title?}` | nahráno v appce → `Workout` |
| GET | `/workouts?profileId=&before=` | moje tréninky (stránkování podle `startedAt`, 20) |
| GET | `/workouts/{id}` | detail (§3.5) |
| PATCH | `/workouts/{id}` `{title?, type?}` | jen vlastní |
| DELETE | `/workouts/{id}` | jen vlastní |
| POST | `/workouts/{id}/photos` multipart `file` | → `{id, url}`; jen §3.7 |
| DELETE | `/workouts/{id}/photos/{photoId}` | jen vlastní |
| PUT / DELETE | `/workouts/{id}/reactions/{kind}` `{profileId}` | idempotentní |
| GET | `/feed?before=` | tréninky z part domácnosti (§1) včetně vlastních, 20 na stránku |
| POST | `/reports` `{workoutId, photoId?, reason, note?}` | 204 |
| GET | `/wardrobe` | `{items: [{key, slot, name, unlockLevel}]}` |
| PUT | `/me/profiles/{id}/outfit` `{slot: itemKey | null}` | jen odemčené (403 `ITEM_LOCKED`) |

## 5. Admin

- Výzvy: publikum (zaškrtávací), nové typy z §2.
- **Tréninky:** seznam (filtr typ, zdroj, datum), detail s mapou, smazání.
- **Nahlášený obsah:** fronta `OPEN`, náhled, „Odstranit“ (fotka/trénink skryty, autor bez upozornění) / „V pořádku“.
- Rodiny → **Domácnosti**: profily, XP, úrovně, body po profilech, tréninky.
- Přehled: aktivní profily (dospělí/děti), tréninky za týden, nahlášení k vyřízení.
- Šatník: položky, úroveň odemčení, aktivní.

## 6. Šatník (seed)

Klíče, které appka umí nakreslit (SVG vrstvy přes Hopíka): `color-sun` (L1), `color-sky` (L1), `cap-red` (L2), `headband-green` (L3), `glasses-round` (L4), `scarf-striped` (L5), `color-berry` (L6), `cap-backwards` (L7), `glasses-sport` (L8), `medal-gold` (L10), `crown` (L15). Další přidá admin, appka neznámý klíč ignoruje.

## 7. Mobil (jen pro orientaci, mimo CMS)

Přepínač profilů v hlavičce; onboarding „Kdo bude sportovat?“; tab **Tréninky** (feed part + moje), nahrávání GPS (`expo-location` na pozadí + Live Activity, výběr účastníků), detail s mapou (`react-native-maps`), import ze Zdraví (HealthKit workouts + routes, Health Connect ExerciseSession + route), šatník v dětském koutku i pro dospělé. Nový nativní build.
