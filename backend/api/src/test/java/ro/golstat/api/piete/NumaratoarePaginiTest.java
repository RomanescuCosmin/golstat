package ro.golstat.api.piete;

import ro.golstat.stats.numaratoare.Numaratoare.Mod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.entity.League;
import ro.golstat.api.entity.Team;
import ro.golstat.api.numaratoare.NumaratoareDto;
import ro.golstat.api.numaratoare.NumaratoareDto.SetDto;
import ro.golstat.api.numaratoare.NumaratoarePiataDto;
import ro.golstat.api.numaratoare.PieteNumarate;
import ro.golstat.api.piete.PieteZileDto.CotaPiataDto;
import ro.golstat.api.piete.PieteZileDto.MeciPieteDto;
import ro.golstat.api.preview.MatchPreviewService;
import ro.golstat.api.preview.PrevizualizareMeciDto;
import ro.golstat.common.GolstatConstants;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Numaratoarea prin serviciile reale (calea in bloc {@code /piete} si calea per meci), pe date care oglindesc
 * controlul utilizatorului: Lecce – Atalanta (fixture 210182), „Lecce peste 3.5 cornere” = 19/24, GA 4/5
 * [6,5,10,4,2], GT 5/7 [3,5,6,3,5,4,10], OD 4/5 [7,8,2,4,14], OT 6/7 [4,7,4,8,9,2,7]. Pe langa ele: un meci de
 * cupa si unul din sezonul trecut, cu cornere care ar strica numaratoarea daca ar intra.
 */
class NumaratoarePaginiTest {

    private static final long SERIE_A = 135L;
    private static final long COPPA = 137L;
    private static final int SEZON = 2025;
    private static final long LECCE = 867L;
    private static final long ATALANTA = 499L;
    private static final long MECI = 210182L;

    private DateDeTest date;
    private PieteZileService piete;
    private MatchPreviewService preview;
    private OffsetDateTime acum;
    private long id = 1;
    private long adversar = 1000;

    @BeforeEach
    void setUp() {
        acum = OffsetDateTime.now(ZoneOffset.UTC);
        date = new DateDeTest();
        populeaza();
        date.conecteaza();
        piete = PieteZileServiceTest.piete(date);
        preview = PieteZileServiceTest.preview(date);
    }

    @Test
    void lecceAtalanta_cornereLeccePeste3_5_dupaFiltru_peAmbelePagini() {
        lecce(false, Mod.LOCATIE, 8, 10, List.of(new SetDto("GA", 4, 5), new SetDto("OD", 4, 5)));
        lecce(true, Mod.GENERAL, 11, 14, List.of(new SetDto("GT", 5, 7), new SetDto("OT", 6, 7)));
        lecce(false, Mod.PATRU_SETURI, 19, 24, List.of(new SetDto("GA", 4, 5), new SetDto("GT", 5, 7),
                new SetDto("OD", 4, 5), new SetDto("OT", 6, 7)));
    }

    private void lecce(boolean faraLocatie, Mod mod, int reusite, int total, List<SetDto> seturi) {
        NumaratoareDto pePiete = cota(meciPiete(piete.piete(3, true, faraLocatie, mod)),
                CodPiata.CORNERE_GAZDE_PESTE, 3.5).numaratoare();
        NumaratoareDto peMeci = numaratoare(preview.previzualizare(MECI, true, faraLocatie, mod),
                CodPiata.CORNERE_GAZDE_PESTE, 3.5);

        assertNotNull(pePiete, mod.name());
        assertEquals(reusite, pePiete.reusite(), mod.name());
        assertEquals(total, pePiete.total(), mod.name());
        assertEquals(seturi, pePiete.seturi(), mod.name());
        assertEquals(mod != Mod.GENERAL, pePiete.avertismente().contains("SET_INCOMPLET"), mod.name());
        assertEquals(pePiete, peMeci, "aceeasi numaratoare pe /piete si pe pagina de meci, " + mod);
    }

    @Test
    void piataOaspetilor_GAGTsuntCeAuPrimitGazdele() {
        // Atalanta peste 3.5 cornere: OD/OT ce a obtinut Atalanta (5 in toate), GA/GT ce a primit Lecce (4 la fiecare)
        NumaratoareDto n = cota(meciPiete(piete.piete(3, true, false, Mod.PATRU_SETURI)),
                CodPiata.CORNERE_OASPETI_PESTE, 3.5).numaratoare();

        assertEquals(List.of(new SetDto("GA", 5, 5), new SetDto("GT", 7, 7), new SetDto("OD", 5, 5),
                new SetDto("OT", 7, 7)), n.seturi());
        assertEquals(List.of(new SetDto("GA", 5, 5), new SetDto("OD", 5, 5)),
                cota(meciPiete(piete.piete(3, true)), CodPiata.CORNERE_OASPETI_PESTE, 3.5).numaratoare().seturi());
    }

    @Test
    void toateCompetitiile_numaratoareaIaSiCupaSiSezonulTrecut_peAmbelePagini() {
        // Lecce acasa, din orice competitie: cupa (1), Serie A (6, 5, 10, 4, 2), sezonul trecut (0) → peste 3.5 = 4/7
        NumaratoareDto pePiete = cota(meciPiete(piete.piete(3, false, false, Mod.LOCATIE)),
                CodPiata.CORNERE_GAZDE_PESTE, 3.5).numaratoare();
        NumaratoareDto peMeci = numaratoare(preview.previzualizare(MECI, false, false, Mod.LOCATIE),
                CodPiata.CORNERE_GAZDE_PESTE, 3.5);

        assertEquals(new SetDto("GA", 4, 7), pePiete.seturi().get(0));
        assertEquals(pePiete, peMeci);
    }

    @Test
    void toateNumaratorileIdenticeIntrePagini_siPeFiltre() {
        for (boolean doarCompetitia : new boolean[]{false, true}) {
            for (boolean faraLocatie : new boolean[]{false, true}) {
                MeciPieteDto m = meciPiete(piete.piete(3, doarCompetitia, faraLocatie));
                PrevizualizareMeciDto p = preview.previzualizare(MECI, doarCompetitia, faraLocatie);
                Map<String, NumaratoareDto> peMeci = p.numaratoare().stream()
                        .filter(n -> !PieteNumarate.ORICARE_REPRIZA.contains(n.piata()))
                        .collect(Collectors.toMap(n -> n.piata() + "@" + n.linie(), NumaratoarePiataDto::numaratoare));
                List<CotaPiataDto> cuNumaratoare = m.piete().stream().filter(c -> c.numaratoare() != null).toList();

                assertFalse(cuNumaratoare.isEmpty());
                assertEquals(cuNumaratoare.size(), peMeci.size());
                for (CotaPiataDto c : cuNumaratoare) {
                    assertEquals(c.numaratoare(), peMeci.get(c.piata() + "@" + c.linie()),
                            c.piata() + " " + c.linie() + " competitie=" + doarCompetitia + " locatie=" + faraLocatie);
                }
            }
        }
    }

    @Test
    void doarCompetitia_aceleasiProcenteCaPaginaDeMeci() {
        MeciPieteDto m = meciPiete(piete.piete(3, true, false));
        PrevizualizareMeciDto p = preview.previzualizare(MECI, true, false);

        verificaLinii(m, CodPiata.CORNERE_PESTE, p.statistici().cornere());
        verificaLinii(m, CodPiata.CARTONASE_PESTE, p.statistici().cartonase());
        assertEquals(p.statistici().echipe().cornere().gazde().stream()
                        .filter(l -> l.linie() == 3.5).findFirst().orElseThrow().probabilitate(),
                cota(m, CodPiata.CORNERE_GAZDE_PESTE, 3.5).probabilitate(), 1e-12,
                "cornerele gazdelor (cu amestec) identice pe ambele pagini");
    }

    @Test
    void doarCompetitia_exclude_cupaSiSezonulTrecut() {
        PrevizualizareMeciDto toate = preview.previzualizare(MECI, false, false);
        PrevizualizareMeciDto competitia = preview.previzualizare(MECI, true, false);

        // ultimul meci al lui Lecce in toate competitiile e cel de cupa (acum − 1 zi), cu 1 corner
        assertEquals(acum.minusDays(1).toLocalDate(), toate.formaGazde().general().meciuri().get(0).data());
        assertTrue(competitia.formaGazde().general().meciuri().stream()
                .noneMatch(f -> f.data().equals(acum.minusDays(1).toLocalDate())
                        || f.data().equals(acum.minusDays(400).toLocalDate())));
        assertEquals(7, competitia.formaGazde().general().meciuri().size());
    }

    // ---------------- date ----------------

    private void populeaza() {
        date.ligi.add(liga(SERIE_A, "Serie A"));
        date.ligi.add(liga(COPPA, "Coppa Italia"));
        date.echipe.add(echipa(LECCE, "Lecce"));
        date.echipe.add(echipa(ATALANTA, "Atalanta"));

        // Lecce, cele mai noi primele: [3 D, 5 D, 6 A, 3 D, 5 A, 4 D, 10 A], apoi mai vechi 4 A, 2 A
        int[] cornereLecce = {3, 5, 6, 3, 5, 4, 10, 4, 2};
        boolean[] lecceAcasa = {false, false, true, false, true, false, true, true, true};
        for (int i = 0; i < cornereLecce.length; i++) {
            long a = adversar++;
            meciIstoric(SERIE_A, SEZON, lecceAcasa[i] ? LECCE : a, lecceAcasa[i] ? a : LECCE, 2 + 2L * i,
                    lecceAcasa[i] ? cornereLecce[i] : 4, lecceAcasa[i] ? 4 : cornereLecce[i]);
        }
        // Atalanta, cornere PRIMITE: [4 A, 7 D, 4 A, 8 D, 9 A, 2 D, 7 A], apoi mai vechi 4 D, 14 D; ale ei: 5
        int[] primiteAtalanta = {4, 7, 4, 8, 9, 2, 7, 4, 14};
        boolean[] atalantaAcasa = {true, false, true, false, true, false, true, false, false};
        for (int i = 0; i < primiteAtalanta.length; i++) {
            long a = adversar++;
            meciIstoric(SERIE_A, SEZON, atalantaAcasa[i] ? ATALANTA : a, atalantaAcasa[i] ? a : ATALANTA, 3 + 2L * i,
                    atalantaAcasa[i] ? 5 : primiteAtalanta[i], atalantaAcasa[i] ? primiteAtalanta[i] : 5);
        }
        // meciuri de liga intre alte echipe, ca rata ligii sa existe (≥ 20 de meciuri cu cornere)
        for (int i = 0; i < 6; i++) {
            meciIstoric(SERIE_A, SEZON, adversar++, adversar++, 5 + i, 6, 3);
        }
        // trebuie ignorate de numaratoare si de filtrul „doar competitia si sezonul”
        meciIstoric(COPPA, SEZON, LECCE, adversar++, 1, 1, 9);
        meciIstoric(SERIE_A, SEZON - 1, LECCE, adversar++, 400, 0, 9);
        meciIstoric(SERIE_A, SEZON - 1, adversar++, ATALANTA, 401, 0, 0);

        Fixture viitor = fixture(MECI, SERIE_A, SEZON, LECCE, ATALANTA, acum.plusDays(1),
                GolstatConstants.FixtureStatus.NOT_STARTED);
        date.meciuri.add(viitor);
    }

    private void meciIstoric(long liga, int sezon, long gazde, long oaspeti, long zileInUrma, int corG, int corO) {
        Fixture f = fixture(id++, liga, sezon, gazde, oaspeti, acum.minusDays(zileInUrma),
                GolstatConstants.FixtureStatus.FINISHED);
        f.setGoalsHome((int) (zileInUrma % 3));
        f.setGoalsAway((int) (zileInUrma % 2));
        f.setScoreFtHome(f.getGoalsHome());
        f.setScoreFtAway(f.getGoalsAway());
        f.setScoreHtHome(0);
        f.setScoreHtAway((int) (zileInUrma % 2));
        date.meciuri.add(f);
        date.statistici.add(stat(f.getId(), gazde, corG, (int) (zileInUrma % 4)));
        date.statistici.add(stat(f.getId(), oaspeti, corO, 2));
        if (!date.echipe.stream().anyMatch(t -> t.getId() == gazde)) {
            date.echipe.add(echipa(gazde, "Echipa " + gazde));
        }
        if (!date.echipe.stream().anyMatch(t -> t.getId() == oaspeti)) {
            date.echipe.add(echipa(oaspeti, "Echipa " + oaspeti));
        }
    }

    private static Fixture fixture(long id, long liga, int sezon, long gazde, long oaspeti, OffsetDateTime kickoff,
                                   String status) {
        Fixture f = new Fixture();
        f.setId(id);
        f.setLeagueId(liga);
        f.setSeasonYear(sezon);
        f.setHomeTeamId(gazde);
        f.setAwayTeamId(oaspeti);
        f.setKickoff(kickoff);
        f.setStatusShort(status);
        return f;
    }

    private static FixtureTeamStats stat(long fixtureId, long echipa, int cornere, int galbene) {
        FixtureTeamStats s = new FixtureTeamStats();
        s.setFixtureId(fixtureId);
        s.setTeamId(echipa);
        s.setCornerKicks(cornere);
        s.setFouls(12);
        s.setYellowCards(galbene);
        s.setRedCards(0);
        s.setShotsTotal(10);
        s.setShotsOnGoal(4);
        return s;
    }

    private static League liga(long id, String nume) {
        League l = new League();
        l.setId(id);
        l.setName(nume);
        return l;
    }

    private static Team echipa(long id, String nume) {
        Team t = new Team();
        t.setId(id);
        t.setName(nume);
        return t;
    }

    // ---------------- aserții ----------------

    private static MeciPieteDto meciPiete(PieteZileDto rezultat) {
        return rezultat.zile().stream().flatMap(z -> z.meciuri().stream())
                .filter(m -> m.fixtureId() == MECI).findFirst().orElseThrow();
    }

    private static CotaPiataDto cota(MeciPieteDto meci, CodPiata cod, Double linie) {
        Optional<CotaPiataDto> gasit = meci.piete().stream()
                .filter(c -> c.piata() == cod && linie.equals(c.linie()))
                .findFirst();
        assertTrue(gasit.isPresent(), "lipseste piata " + cod + " " + linie);
        return gasit.get();
    }

    private static NumaratoareDto numaratoare(PrevizualizareMeciDto p, CodPiata cod, double linie) {
        return p.numaratoare().stream().filter(n -> n.piata() == cod && n.linie() == linie)
                .findFirst().orElseThrow().numaratoare();
    }

    private static void verificaLinii(MeciPieteDto meci, CodPiata cod,
                                      ro.golstat.api.preview.StatisticiAvansateDto.PiataDto piata) {
        piata.linii().forEach(l -> assertEquals(l.probabilitate(), cota(meci, cod, l.linie()).probabilitate(), 1e-12,
                cod + " " + l.linie()));
    }
}
