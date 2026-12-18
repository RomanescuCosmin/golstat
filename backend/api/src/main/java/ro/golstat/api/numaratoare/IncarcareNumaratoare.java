package ro.golstat.api.numaratoare;

import ro.golstat.stats.numaratoare.Numaratoare;
import org.springframework.data.domain.PageRequest;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamHalfStats;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.FixtureTeamHalfStatsRepository;
import ro.golstat.api.repository.FixtureTeamStatsRepository;
import ro.golstat.api.stats.CountSampleMapper;
import ro.golstat.common.GolstatConstants;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Incarcarea datelor de numaratoare din baza: istoricul ambelor echipe dupa filtrul de competitie (calea per meci)
 * si meciurile ligilor pentru rata ligii (ambele cai, un singur query pentru toate ligile).
 */
public final class IncarcareNumaratoare {

    /** Un sezon are cel mult ~46 de etape; luam cu rezerva, numaratoarea foloseste doar primele 7 cu date. */
    static final int ISTORIC_SEZON = 60;
    private static final int BUCATA = 1000;
    private static final List<String> TERMINAL = List.copyOf(GolstatConstants.FixtureStatus.TERMINAL);

    private IncarcareNumaratoare() {
    }

    public static String cheieLiga(Long liga, Integer sezon) {
        return liga + ":" + sezon;
    }

    /**
     * {@code toateCompetitiile} = filtrul „Toate competitiile“: ultimele meciuri ale echipelor din orice competitie;
     * altfel doar din liga+sezonul meciului (filtrul „Doar competitia“).
     */
    public static NumaratoareMeci pentruMeci(FixtureRepository fixtures, FixtureTeamStatsRepository teamStats,
                                             FixtureTeamHalfStatsRepository halfStats, Fixture meci,
                                             Numaratoare.Mod mod, boolean toateCompetitiile) {
        if (meci.getLeagueId() == null || meci.getSeasonYear() == null || meci.getKickoff() == null) {
            return new NumaratoareMeci(meci.getHomeTeamId(), meci.getAwayTeamId(), List.of(), List.of(), null, mod);
        }
        List<Fixture> gazde = istoricEchipa(fixtures, meci.getHomeTeamId(), meci, toateCompetitiile);
        List<Fixture> oaspeti = istoricEchipa(fixtures, meci.getAwayTeamId(), meci, toateCompetitiile);
        List<Long> ids = Stream.concat(gazde.stream(), oaspeti.stream()).map(Fixture::getId).distinct().toList();
        Map<Long, Map<Long, FixtureTeamStats>> statistici = statistici(teamStats, ids);
        Map<Long, Map<String, FixtureTeamHalfStats>> reprize = ids.isEmpty()
                ? Map.of() : CountSampleMapper.reprizePerMeci(halfStats.findByFixtureIdIn(ids));
        return new NumaratoareMeci(meci.getHomeTeamId(), meci.getAwayTeamId(),
                meciuri(gazde, statistici, reprize), meciuri(oaspeti, statistici, reprize), null, mod);
    }

    private static List<Fixture> istoricEchipa(FixtureRepository fixtures, long echipa, Fixture meci,
                                               boolean toateCompetitiile) {
        if (toateCompetitiile) {
            return fixtures.findRecentForTeam(echipa, TERMINAL, meci.getKickoff(), PageRequest.of(0, ISTORIC_SEZON))
                    .stream()
                    .filter(f -> MeciNumarat.eligibilOriceCompetitie(f, meci.getKickoff()))
                    .toList();
        }
        return fixtures.findRecentForTeamInLeagueSeason(echipa, meci.getLeagueId(), meci.getSeasonYear(), TERMINAL,
                        meci.getKickoff(), PageRequest.of(0, ISTORIC_SEZON)).stream()
                .filter(f -> MeciNumarat.eligibil(f, meci.getLeagueId(), meci.getSeasonYear(), meci.getKickoff()))
                .toList();
    }

    /**
     * Din istoricul (orice competitie, cele mai noi primele) deja incarcat al unei echipe, meciurile eligibile
     * pentru numaratoarea lui {@code meci} dupa filtrul de competitie — calea in bloc, fara query-uri.
     */
    public static List<MeciNumarat> dinIstoric(List<Fixture> istoric, Fixture meci, boolean toateCompetitiile,
                                               Map<Long, Map<Long, FixtureTeamStats>> statistici,
                                               Map<Long, Map<String, FixtureTeamHalfStats>> reprize) {
        return meciuri(istoric.stream()
                .filter(f -> toateCompetitiile
                        ? MeciNumarat.eligibilOriceCompetitie(f, meci.getKickoff())
                        : MeciNumarat.eligibil(f, meci.getLeagueId(), meci.getSeasonYear(), meci.getKickoff()))
                .limit(ISTORIC_SEZON)
                .toList(), statistici, reprize);
    }

    /** Rata ligii pentru fiecare pereche liga+sezon (doar backtest-uri; aplicatia nu mai foloseste rata ligii). */
    public static Map<String, RataLigii> rate(FixtureRepository fixtures, FixtureTeamStatsRepository teamStats,
                                              Collection<Fixture> meciuri, OffsetDateTime inainte) {
        List<Long> ligi = meciuri.stream().map(Fixture::getLeagueId).filter(Objects::nonNull).distinct().toList();
        List<Integer> sezoane = meciuri.stream().map(Fixture::getSeasonYear).filter(Objects::nonNull).distinct().toList();
        if (ligi.isEmpty() || sezoane.isEmpty()) {
            return Map.of();
        }
        List<String> chei = meciuri.stream().map(f -> cheieLiga(f.getLeagueId(), f.getSeasonYear())).toList();
        Map<String, List<Fixture>> perLiga = new HashMap<>();
        for (Fixture f : fixtures.findTerminalInLeagueSeasons(ligi, sezoane, TERMINAL, inainte)) {
            String cheie = cheieLiga(f.getLeagueId(), f.getSeasonYear());
            if (chei.contains(cheie) && MeciNumarat.eligibil(f, f.getLeagueId(), f.getSeasonYear(), inainte)) {
                perLiga.computeIfAbsent(cheie, k -> new ArrayList<>()).add(f);
            }
        }
        Map<Long, Map<Long, FixtureTeamStats>> statistici = statistici(teamStats,
                perLiga.values().stream().flatMap(List::stream).map(Fixture::getId).distinct().toList());
        Map<String, RataLigii> out = new HashMap<>();
        perLiga.forEach((cheie, lista) -> out.put(cheie, new RataLigii(meciuri(lista, statistici, Map.of()))));
        return out;
    }

    private static List<MeciNumarat> meciuri(List<Fixture> lista, Map<Long, Map<Long, FixtureTeamStats>> statistici,
                                             Map<Long, Map<String, FixtureTeamHalfStats>> reprize) {
        return lista.stream()
                .map(f -> MeciNumarat.din(f, statistici.getOrDefault(f.getId(), Map.of()),
                        reprize.getOrDefault(f.getId(), Map.of())))
                .toList();
    }

    private static Map<Long, Map<Long, FixtureTeamStats>> statistici(FixtureTeamStatsRepository teamStats,
                                                                     List<Long> ids) {
        Map<Long, Map<Long, FixtureTeamStats>> out = new HashMap<>();
        for (int i = 0; i < ids.size(); i += BUCATA) {
            teamStats.findByFixtureIdIn(ids.subList(i, Math.min(i + BUCATA, ids.size()))).stream()
                    .filter(s -> s.getFixtureId() != null && s.getTeamId() != null)
                    .forEach(s -> out.computeIfAbsent(s.getFixtureId(), k -> new HashMap<>())
                            .putIfAbsent(s.getTeamId(), s));
        }
        return out;
    }
}
