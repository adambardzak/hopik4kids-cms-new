# Hopík4Kids – přehled licencí a původu kódu (podklad pro CUIP)

Stav k 14. 12. 2026. Vygenerováno skenem závislostí; **nejde o právní posudek**.

## 1. Co aplikace tvoří

| Část | Technologie | Repozitář |
|---|---|---|
| Backend (API, fakturace, registrace, směny, výkazy) | Java 21, Spring Boot 3.4, PostgreSQL, Flyway | `hopik4kids-custom-cms/backend` |
| Administrace | Next.js 15, React 19, TypeScript, Tailwind | `hopik4kids-custom-cms/frontend` |
| Veřejný web | Next.js | `hopik4kids` (samostatné repo) |

Žádná no-code/low-code platforma (Lovable, Bolt, Replit apod.) – běžné repozitáře v Gitu (GitHub), vlastní hosting (VPS v Docker kontejnerech, frontend na Vercelu). Celou aplikaci lze vyexportovat (`git clone`) a provozovat kdekoli, kde běží Docker a PostgreSQL (`docker-compose.prod.yml`, `DEPLOY.md`).

## 2. Licence závislostí (SBOM)

Kompletní seznamy jsou v tomto adresáři:
- `sbom-backend.cdx.json`, `sbom-frontend.cdx.json`, `sbom-website.cdx.json` – SBOM ve formátu CycloneDX,
- `backend-licenses.xml` – licence jednotlivých Java knihoven.

Souhrn:

- **Backend: 187 knihoven**, převážně Apache 2.0 (~130), MIT, BSD, Eclipse (EPL/EDL).
- **Frontend (admin): ~115 balíčků** – MIT 101, Apache 2.0 6, ISC 3, ostatní po jednom.
- **Web: ~60 balíčků** – MIT 41, ISC 9, Apache 2.0 4, ostatní po jednom.
- **Žádná GPL ani AGPL knihovna** (silný copyleft) tam, kde bychom ji distribuovali nebo provozovali jako součást aplikace.

### Položky, na které se vyplatí podívat

| Knihovna | Licence | Poznámka |
|---|---|---|
| OpenPDF (generování PDF faktur) | LGPL 2.1 **nebo** MPL 2.0 (duální) | Používáme beze změny jako knihovnu; lze zvolit MPL 2.0 (slabý copyleft jen na samotné soubory knihovny). Náš kód se zveřejňovat nemusí. |
| Logback | EPL 1.0 **nebo** LGPL 2.1 (duální) | Používáme beze změny. Lze zvolit EPL. |
| JNA | LGPL 2.1+ **nebo** Apache 2.0 (duální) | Tranzitivní závislost; lze zvolit Apache 2.0. |
| `jakarta.*`, `jakarta.mail`, `javax.activation` | EPL 2.0 / EDL / „GPL2 with Classpath Exception" | Classpath Exception výslovně umožňuje použití v proprietárním software. |
| H2 databáze | MPL 2.0 / EPL 1.0 | Pouze testovací scope, v produkčním jaru není (ověřeno). |
| JUnit | EPL | Pouze testy, v produkčním jaru není (ověřeno). |
| `sharp-libvips` (Next.js optimalizace obrázků) | LGPL 3.0 | Dynamicky linkovaná binárka dodávaná s Next.js, nepatrně relevantní. |
| `caniuse-lite` | CC-BY-4.0 | Datový balíček pro build, vyžaduje uvedení autora. |
| `ffmpeg@0.0.4` (web) | **licence neuvedena** | V `package.json` webu, ale v kódu se nepoužívá → doporučuji odstranit. |

Závěr: **nejsou tu žádné non-commercial licence ani silný copyleft**. Slabý copyleft (LGPL/MPL/EPL) se u knihoval týká jen jejich samotných souborů, ne našeho kódu, pokud je neupravujeme (neupravujeme).

## 3. Licence samotného kódu

V repozitářích není soubor `LICENSE` → kód je **proprietární („všechna práva vyhrazena")** a repozitáře jsou soukromé. `package.json` obou frontendů je označen jako `UNLICENSED` (u soukromého projektu správně).

## 4. Původ kódu a AI

Ověřeno z repozitáře:
- Git historie admin repa: 183 commitů, všechny pod jedním autorem (Adam Bardzák). Část commitů nese `Co-Authored-By: Claude` (záznam o použití AI).
- Vývoj probíhal formou **AI-assisted coding** – nástroj **Claude Code (Anthropic)** v terminálu nad vlastním repozitářem, s řízením a kontrolou vývojářem (zadání, produktová specifikace `prd.md`, review, nasazení a testování provedl člověk).

K doplnění autorem (z repa to nejde zjistit): konkrétní tarif/předplatné Claude a případné další AI nástroje (např. Copilot, ChatGPT).

Co AI-generovaný kód znamená:
- Anthropic podle svých obchodních podmínek nenárokuje práva k výstupům – práva k výstupům mají uživatelé (ověřit aktuální znění podmínek k danému tarifu).
- Kontrola shody generovaného kódu s veřejným kódem (code provenance) **nebyla provedena**. Lze ji doplnit nástrojem pro hledání shody (např. ScanCode, FOSSA, Black Duck).
- Autorskoprávní ochrana AI-generovaných částí závisí na míře lidského tvůrčího přínosu; tvůrčí přínos je tu značný (architektura, doménový model, zadání, úpravy), ale to už je otázka pro právníka.

## 5. Odpovědi na otázky z konzultace (stručně)

1. **Jaká AI?** Claude Code (Anthropic), AI-assisted coding. Tarif doplnit.
2. **AI-assisted / AI-generated / no-code?** AI-assisted coding, žádné no-code.
3. **Kdo kód tvoří?** Vývojář řízený zadáním + AI; k tomu open-source knihovny (viz SBOM).
4. **Open-source knihovny a licence?** Viz bod 2 a SBOM. Převážně Apache/MIT/BSD/EPL.
5. **Copyleft / non-commercial?** Žádný silný copyleft (GPL/AGPL) ani non-commercial. Slabý copyleft (LGPL/MPL/EPL) jen u nezměněných knihoven, většinou s možností zvolit permisivní variantu.
6. **Uzavřený komerční software?** Ano, nic v závislostech tomu nebrání.
7. **Export a provoz nezávisle na AI platformě?** Ano – běžný Git, Docker, PostgreSQL; AI nástroj k běhu aplikace není potřeba.
8. **Audit původu a licencí?** SBOM a přehled licencí hotový; zbývá případný sken shody kódu s open-source (SCA/IP audit).

## 6. Doporučené kroky

- Odstranit `ffmpeg` z `package.json` webu (nepoužívaný balíček bez licence).
- Doplnit do repa soubor `LICENSE` s „All rights reserved" a držitelem práv.
- Písemná smlouva o dílo / licenční smlouva mezi vývojářem a Hopík4Kids s.r.o. (přechod majetkových práv, § 58 autorského zákona).
- Případně nechat provést sken shody kódu (SCA) před dalším komerčním využitím.
