# Context pentru agenți — golstat

> Sursa unică de context. Citește ACEST fișier înainte de orice lucru pe golstat;
> completează/actualizează secțiunile când realitatea se schimbă (mai ales snapshot-ul de date).
> Ultima actualizare: 2026-11-30 (numărătoare, amestec, consistență, filtru ligă+sezon, model goluri).

## 1. Ce este golstat

Aplicație de statistici și predicții fotbal, inspirată de Flashscore/Sofascore dar cu accent pe
statistici: calculează „șansa reală în procente" pentru piețe (goluri peste/sub, GG/NG, cornere,
faulturi, cartonașe, egal la pauză/final) din forma ultimelor meciuri, separată pe acasă/deplasare.
Cota afișată = `1/probabilitate` (stil Flashscore), plus cota informativă a furnizorului.

## 2. Arhitectura reală

Gradle multi-modul (rădăcina = `golstat/`), Java 21, React în `frontend/`.

```
API-Football (api-sports.io, plan PRO 7500 req/zi)
   │  ApiFootballClient: cache-first Redis + QuotaGuard (cota zilnică) + backoff limita/minut
   ▼
data-collector (Spring Boot) ── publică JSON pe Kafka (topicuri golstat.*)
   ▼
api (Spring Boot) ── DataIngestListeners → IngestService (upsert idempotent, placeholder-e pt FK)
   ▼
Postgres 18 LOCAL (baza `golstat`) ── REST /api/v1/* ── frontend React
```

- `common` — DTO-uri partajate + `GolstatConstants` (topicuri, endpoint-uri, statusuri meci).
- `stats-engine` — matematică pură (Poisson, Dixon-Coles, Negative Binomial, shrinkage, ferestre
  de formă), fără Spring; API-ul îl apelează prin mapări entitate→sample.
- Piețele pe zile (`/api/v1/piete/zile`) și pagina de meci folosesc ACELAȘI motor — există un
  test de invariant că procentele sunt identice (`PieteZileServiceTest.aceleasiProcenteCaPaginaDeMeci`;
  numărătoarea și filtrul ligă+sezon: `NumaratoarePaginiTest`).

## 3. Producția (cum rulează efectiv)

- **Windows Task Scheduler**, task `golstat-colectare`, la 3 ore, cu **wake-timer din sleep S3**
  (instalat de `scripts/instaleaza-task.ps1`, rulat o dată ca Admin).
- Task-ul rulează `scripts/colectare-oneshot.ps1 -Adoarme`: pornește Docker (doar kafka+redis),
  build incremental al jar-elor, pornește API-ul, rulează colectorul cu profil **`oneshot`**
  (un ciclu și iese), așteaptă drenarea Kafka (lag 0 pe grupul `golstat-api`), loghează cota
  consumată, apoi readoarme laptopul dacă e idle.
- Profilul activ de producție = `backend/data-collector/src/main/resources/application-oneshot.yml`:
  26 de ligi zilnice pe `season: 2026`, backfill cu cursor Redis, `zile-in-urma: 3`,
  `zile-inainte: 30`, rezervă zilnică 1500 din cota 7500, **live dezactivat**.
- Loguri: `scripts/logs/colectare-YYYY-MM-DD.log` (jurnalul ciclului) și
  `colectare-colector-YYYY-MM-DD.log` (ieșirea completă a colectorului, cu stack trace-uri);
  ambele intră în rotația de 14 zile.
- **Scriptul NU reconstruiește jar-ele dacă ele există** — build-ul se face doar la bootstrap, cu
  `--no-daemon`, fiindcă lock-ul global Gradle se ciocnește de daemonul IntelliJ (măsurat: blocaj
  de 19 minute, adică un ciclu programat irosit integral). După orice modificare de cod trebuie
  rulat manual `gradlew.bat :api:bootJar :data-collector:bootJar`; dacă uiți, scriptul scrie
  ATENȚIE în log că jar-ul e mai vechi decât sursele, dar tot rulează codul vechi.
- Task-ul are DOUĂ declanșatoare (orar la 3h + la deblocarea sesiunii, cu 1 min întârziere), deci
  două cicluri chiar se pot suprapune. Colectorul leagă portul 8082, așa că al doilea murea la
  bind cu cod 1 și părea o colectare eșuată. Scriptul are acum o gardă pe fișierul PID: dacă un
  ciclu rulează, al doilea iese curat cu „Sărit".
- **Postgres-ul real e cel LOCAL (serviciu Windows, Postgres 18, port 5432, DB `golstat`,
  user `postgres`)**. Containerul Docker `golstat-postgres` trebuie să stea OPRIT — ar umbri
  portul 5432 și datele ar ateriza tăcut într-o bază goală; scriptul îl oprește singur.

## 4. Convenții de date

- **`season: 2026` = sezonul 2026/27** (anul de start, convenția API-Football) și include vara
  2026 (Cupa Mondială, amicale, preliminarii). Excepție: ligile pe an calendaristic
  (113 Allsvenskan, 103 Eliteserien) unde 2026 = anul 2026.
- Nu există rezolvare automată a „sezonului curent" — sezoanele sunt literale în YAML. La
  schimbarea de sezon (august 2027) trebuie actualizate toate profilele + adăugate ținte de
  backfill pentru partea deja jucată (regula e documentată în comentariile din
  `application-oneshot.yml`).
- O ligă adăugată la mijloc de sezon are nevoie și de o țintă cu fereastră absolută
  (`from`/`to`, CU ghilimele în YAML, altfel binding-ul crapă), altfel meciurile deja jucate nu
  se aduc niciodată. Cursorul de backfill: cheie Redis `golstat:backfill:<liga>:<sezon>` = DONE.
- Doar meciurile cu status TERMINAL (`FT`, `AET`, `PEN`) primesc detalii per meci
  (evenimente, statistici, formații) și doar ele intră în ferestrele de formă.
- Amicalele (liga 667) se colectează `doar-fixtures: true` — scor și program, FĂRĂ statistici
  per meci și fără îmbogățire de echipe (mii de echipe ar arde cota). E intenționat.
- Coverage-ul declarat de furnizor (`statistics_fixtures`) MINTE pe sezoane noi — colectorul
  sondează până la 3 meciuri terminale reale înainte să renunțe la statisticile unei ligi.
- Răspunsurile GOALE la detaliile unui meci terminat (statistici/evenimente/formații nepublicate
  încă de furnizor) se cache-uiesc SCURT (`ttl-detalii-goale`, 15 min) — nu 24h ca datele pline.
  Fix din 2026-07-20; înainte, golul cache-uit 24h + fereastra de 1 zi pierdeau definitiv
  statisticile meciurilor abia terminate. De aceea acoperirea istorică are găuri (vezi §5).

## 5. Starea datelor (snapshot 2026-07-20, înainte de fix)

- 12.498 fixtures (2024-08 → 2027-05); 3.462 pe season 2025, 9.026 pe season 2026
  (din care 7.078 amicale 667).
- **Acoperire `fixture_team_stats` pe meciuri terminate: ~50% pe 2025, ~5% pe 2026** (procentul
  pe 2026 e diluat de amicale, care nu vor avea niciodată statistici). Cauza istorică = bug-ul
  de cache descris în §4; decizie utilizator: NU se recuperează retroactiv (nu ardem quota pe
  trecut), doar prevenim de-acum încolo. Meciurile noi ar trebui să tindă spre ~100%.
- `fixture_player_stats` e GOL — nicio țintă nu are `statistici-jucatori: true` (cost ~1 req/meci).
- Anomalii minore cunoscute: 4 fixtures cu `season_year=0`, 4 cu status gol, 603 CANC,
  6 reziduale pe 2024.
- Arbitrul e doar text liber în `fixture.referee` (nu există entitate de arbitru).

## 6. Decizii deliberate / probleme cunoscute lăsate așa

Confirmate cu utilizatorul pe 2026-07-20 — NU le „repara" din proprie inițiativă:

1. **Fără backfill retroactiv** al statisticilor lipsă (quota se păstrează pentru prezent).
2. **Ferestrele de formă amestecă competiții și sezoane** — „ultimele 7 meciuri" ale echipei
   includ cupe, amicale, sezonul trecut (`FixtureRepository.findRecentForTeam` nu filtrează pe
   ligă/sezon). Utilizatorul a ales explicit să rămână așa ca IMPLICIT; din 2026-11-13 există comutatorul
   „Doar competiția și sezonul meciului" (`?competitie=curenta`), ales de utilizator în interfață. Din
   2026-11-30 filtrul ia ACEEAȘI ligă ȘI ACELAȘI sezon (`fixture.season_year`), pe ambele căi
   (`FixtureRepository.findRecentForTeamInLeagueSeason` per meci, `FerestreBatchService` în bloc). Filtrele
   alese (competiție, locație) se citesc din localStorage și pe pagina de meci, pe `/piete` și în
   verdictul meciului terminat (`VerdictePiete`), ca toate trei să arate aceleași cifre.
3. **HT lipsă e tratat ca 0-0** în `MatchSampleMapper` — piața „egal pauză" numără meciurile
  fără scor de pauză ca egaluri. Cunoscut, neschimbat.
4. **`ScheduleFilter` (filtrul „jumătatea de jos a clasamentului") e calculat dar necablat** —
   rangul adversarului se populează dar nu influențează niciun procent afișat.
5. **LIVE e dezactivat în producție** — scoruri/statusuri se actualizează doar la ciclul de 3h.
   Polling-ul live (15s) există doar pe profilul `local` (proces pornit manual, continuu).
6. Statusurile speciale (ABD, AWD, WO, SUSP, INT, BT) nu sunt în `GolstatConstants.FixtureStatus`
   și nu primesc tratament dedicat.

**Două surse diferite, două lipsuri diferite** (important la „fără date"): `fixture_team_stats`
(cornere, faulturi, cartonașe, șuturi, posesie) și `fixture_event` (goluri, cartonașe, schimbări,
VAR) vin din endpoint-uri separate ale furnizorului și pot lipsi independent. La ligile cu
acoperire parțială (tipic Liga I 2026, care declară `statistics_fixtures=false`) se întâmplă des
să avem evenimentele dar nu statisticile. De aceea **cartonașele se numără din cronologie când
statisticile lipsesc** (`MatchPreviewService.cartonase` + `FixtureEventRepository.countCards`);
verificat pe 6920 de meciuri cu ambele surse: coincide în 6903 (99,75%). Cornerele și faulturile
NU se pot recupera așa — nu există ca evenimente; când furnizorul nu le are, chiar nu le știm.

Regulă de afișare (fix 2026-07-21): pe pagina de meci, procentul modelat al unei piețe NU se
afișează când ferestrele de locație ale ambelor echipe sunt goale pe piața respectivă — fără
meciuri cu cornere/cartonașe/faulturi măsurate, modelul ar da doar media ligii (procent
fals-sigur, ex. „86%"). Se afișează „—", fără verdict ✓/✗ (`RandLinie`/`RandGg` în
`SectiuneStatistici.tsx`). Pagina `/piete` filtrează deja la sursă: piețele cu eșantion 0 nu se
trimit (`PieteZileService.adaugaLinii`).

## 6b. Modelul pe piețe (2026-11-13, confirmat cu utilizatorul)

- **Fereastra: ultimele 7 meciuri pe locație** — gazdele pe ultimele 7 de ACASĂ, oaspeții pe ultimele 7
  din DEPLASARE. Regula utilizatorului de la începutul proiectului; o variantă cu 40 de meciuri pe toate
  locațiile a fost respinsă explicit. Nu o schimba.
- **Goluri (din 2026-11-30)**: `λ gazde = (marcate gazde acasă + primite oaspeți în deplasare) / 2`,
  FĂRĂ forța adversarilor (`ForteAdversari`/`ForteAdversariService` au rămas doar pentru teste/backtest;
  `PredictionService.buildContext` ignoră argumentul `forte`), trase spre media ligii pe locație cu
  shrinkage k=60, factor 1.0, RHO=0 (fără corecție Dixon-Coles efectivă), apoi calibrare Platt per piață
  (`CalibrareGoluri`). Reprizele: λ meci × ponderea golurilor din repriza 1 în ligă (`s1`, din
  `FixtureRepository.goluriPauza` → `LeagueAverages.pondereRepriza1`, tras spre 0.4387 cu K=50), prin
  `HalfMarkets.din(MatchPrediction)` — deja plafonate ≤ meci. Backtest: `BacktestGoluriTest`.
- **Counturi**: `λ = MediaLigiiPeLocație × atac × slăbiciuneAdversar` (`AttackDefence`, K=3) pentru
  cornere/faulturi/cartonașe (`TeamCountModel`, totalul = λ gazde +
  λ oaspeți) și cornere pe reprize. Predicția (1X2) și analiza pe piețe folosesc ACELAȘI model de goluri.
- **Aspect**: secțiunea de statistici e o listă de piețe (pictogramă, nume, cifra principală, „›") care
  deschide detaliul — modul de afișare cerut de utilizator după „Golden Chat App" (doar afișarea, NU
  culorile aurii; culorile rămân cele golstat). `/piete` are selector de perioadă (azi … 7 zile).
- **Cartonașe = regula pariurilor**: `fixture_team_stats.cartonase` se calculează din incidente la ingest
  (galben + roșu + al doilea galben, fără staff) — furnizorul numără eliminarea după două galbene ca
  galben + galben + roșu (3 în loc de 2). Fără incidente se folosesc galbene + roșii.
- **Date bzzoiro în MySQL** (`golstat_bzz`, profil `mysql`): 15 competiții pe sezonul curent, cu reprize
  (`fixture_team_half_stats`) și arbitri; importul one-shot e în `application-import.yml`
  (moduri `doar-reprize`, `doar-incidente`).

## 6b'. Numărătoarea, amestecul și plasa de consistență (2026-11-30, decizii ale utilizatorului)

- **NUMĂRĂTOAREA** (regula utilizatorului, afișată lângă fiecare procent ca „19/24"): 4 seturi de câte
  cel mult 7 meciuri — GA gazdele acasă, GT gazdele toate, OD oaspeții în deplasare, OT oaspeții toate —
  DOAR din liga și sezonul meciului (`league_id` + `season_year`), terminate (FT/AET/PEN), kickoff strict
  înainte, fără rundele „Qualification…". Meciurile fără datele pieței se sar și se ia următorul. Piețe de
  meci: reușite pe cele 4 seturi / total. Piețe de echipă: în GA/GT ce a OBȚINUT echipa, în OD/OT ce a
  PRIMIT adversarul (invers la piețele oaspeților). Cartonașele = regula aplicației
  (`StatsHistoryService.totalCartonase`). E independentă de comutatoarele de fereastră.
  Cod: `stats-engine` `ro.golstat.stats.numaratoare.Numaratoare` (pur, testat; controlul Lecce–Atalanta
  19/24 în `NumaratoareTest` și prin serviciile reale în `api` `NumaratoarePaginiTest`), `api`
  `ro.golstat.api.numaratoare` (`MeciNumarat`, `PieteNumarate` = pariul fiecărui `CodPiata`,
  `NumaratoareMeci`, `IncarcareNumaratoare`, `RataLigii`). Referință: `BacktestNumaratoareTest`.
- **Avertismente** (⚠ în interfață): set cu sub 7 meciuri, set sub 5 din 7 (la seturi incomplete se
  compară rata), procentul afișat diferă cu peste 15 puncte de numărătoare, niciun meci. **Eșantion mic: piața
  NU se ascunde niciodată** — se calculează cu ce există și se scrie „eșantion de 3 meciuri".
- **Amestecul** (aprobat după backtest; constante în `BlendNumaratoare`): cornere GAZDE =
  0.75·model + 0.25·C10, cornere OASPEȚI = 0.5·model + 0.5·C10, cartonașe total = 0.75·model + 0.25·C10, cu
  `C10 = (reușite + 10·rata_ligii) / (meciuri + 10)`; rata ligii = frecvența pariului în liga+sezonul
  meciului, înainte de meci (gazdele la piețele gazdelor, oaspeții la ale oaspeților), cerută ≥ 20 de meciuri
  cu date, altfel rămâne modelul. Restul piețelor = modelul.
- **Consistența** (`stats-engine` `market/Consistenta`, aplicată în `AjustarePiete`): gol R1/R2 peste x ≤
  meci peste x, golurile unei echipe peste x ≤ meci peste x, orice set de linii necrescător. O corecție =
  WARN în log („Consistenta piete, meciul …") — semn că un model a deraiat.
- Ordinea, IDENTICĂ pe ambele pagini: `StatisticiAvansateBuilder.build` → `AjustarePiete.aplica`
  (amestec + consistență) → `PieteMeci.cote` (aplatizarea comună) + numărătoarea pe fiecare cotă.
  `PrevizualizareMeciDto.numaratoare` și `CotaPiataDto.numaratoare` au aceeași cheie (piață, linie).
  Testul de invariant: `NumaratoarePaginiTest` (toate combinațiile de filtre).

## 6c. Autentificare (2026-11-26)

Conturile se deschid dintr-o **fereastră modală** (`AutentificareModal`, din `ContUtilizator` în header),
nu dintr-o pagină. Login-ul NU protejează încă nimic: toate GET-urile rămân publice; stabilește doar
identitatea pentru funcții viitoare pe utilizator.

- **Backend** (`ro.golstat.api.auth`, `web/SecurityConfig`): Spring Security 6.5 + sesiune pe server în
  JDBC (`spring_session*`, merge pe Postgres și MySQL, fără Redis). Cookie `GOLSTAT_SID` HttpOnly,
  SameSite=Strict, Secure. CSRF double-submit (`XSRF-TOKEN` + header `X-XSRF-TOKEN`) pe toate POST-urile,
  inclusiv login. Parole Argon2id; politica NIST (12–128 caractere, nu din `parole-comune.txt`).
- **Email existent la „Cont nou”** → 409 `email-existent`, mesaj clar, fără email (decizia utilizatorului,
  2026-11-26: UX mai clar în schimbul enumerării, limitată la 5 înregistrări/oră per IP).
- **Anti-enumerare** rămâne la parolă uitată / retrimitere (mereu 202) și login (același 401; „email
  neconfirmat” 403 doar după parola corectă). Confirmarea emailului cere și parola (un cont
  pre-înregistrat de altcineva cu adresa ta nu se poate activa doar din link); toate linkurile de
  confirmare trimise rămân valide până la expirare sau până la prima confirmare.
- **Tokenuri din email**: în DB doar SHA-256, folosire unică, în fragmentul URL (`/#confirmare=`,
  `/#resetare=`), citite o dată în `main.tsx` și șterse din URL. Resetarea deconectează toate sesiunile.
- **Limite** în memorie (`LimitariAuth`), 429 + `Retry-After`. IP-ul vine din `X-Forwarded-For` doar de la
  proxy-ul local (Vite cu `xfwd`, `server.tomcat.remoteip.internal-proxies` = loopback).

Variabile de mediu (NICIODATĂ în fișiere commit-uite):

| Variabilă | Implicit | Rol |
|---|---|---|
| `GOLSTAT_MAIL_MOD` | `smtp` | `log` = linkurile apar în log (doar dezvoltare locală) |
| `GOLSTAT_MAIL_USERNAME` | — | contul Gmail (și expeditorul) |
| `GOLSTAT_MAIL_PASSWORD` | — | parola de aplicație Gmail (myaccount.google.com/apppasswords) |
| `GOLSTAT_FRONTEND_URL` | `http://localhost:5173` | baza linkurilor din email |
| `GOLSTAT_COOKIE_SECURE` | `true` | `false` doar pentru teste cu curl/PowerShell pe http |

Fără credențiale SMTP aplicația pornește, dar emailurile de cont nu pleacă (eroare în log, tokenul nu
apare niciodată în log). În producție variabilele se setează la nivel de utilizator Windows ca să le
moștenească și task-ul programat; după schimbări de cod rebuild `gradlew.bat :api:bootJar`.

## 7. Cum rulezi și verifici

```powershell
# Build + toate testele (din rădăcina golstat/)
.\gradlew.bat build

# Un ciclu de colectare manual, identic cu producția (necesită API_FOOTBALL_KEY în env)
powershell -File scripts\colectare-oneshot.ps1        # fără -Adoarme ca să nu-ți adoarmă PC-ul

# Frontend
cd frontend; npm test; npm run dev
```

Verificarea acoperirii statisticilor (psql local, DB `golstat`):

```sql
SELECT f.league_id, count(*) AS terminate,
       count(*) FILTER (WHERE EXISTS (
           SELECT 1 FROM fixture_team_stats s WHERE s.fixture_id = f.id)) AS cu_stats
FROM fixture f
WHERE f.status_short IN ('FT','AET','PEN')
  AND f.kickoff > now() - interval '3 days'
  AND f.league_id <> 667
GROUP BY 1 ORDER BY 1;
```

Verificarea cache-ului de goluri (Redis din docker):
`docker exec golstat-redis redis-cli TTL "<cheie golstat:af:cache:/fixtures/statistics...>"` —
pe un meci abia terminat fără statistici, TTL ≤ 900s, nu ~86400.

Browser-ul automatizat NU ajunge la localhost — verifică demo-urile prin curl/PowerShell.

## 8. Ce să NU faci

- NU porni containerul `golstat-postgres` (`docker compose up -d` FĂRĂ argumente îl pornește!) —
  folosește `docker compose up -d kafka redis`.
- NU lărgi lista de ligi / nu activa `statistici-jucatori` fără calcul de cotă (bugetele sunt
  în comentariile din `application-oneshot.yml` și `docs/plan-implementare.md`).
- NU șterge Redis fără să înțelegi costul: cursoarele de backfill marcate DONE previn
  re-colectări de ~9600 requesturi.
- NU adăuga ținte de backfill pentru ligile deja colectate pe 2025 (lista în
  `OneshotProfileConfigTest.alreadyCollectedLeaguesAreNotScheduledAgain`).
- NU rula `git commit/push` din scripturi automate; workflow-ul e cu branch-uri GS-NN + PR.
