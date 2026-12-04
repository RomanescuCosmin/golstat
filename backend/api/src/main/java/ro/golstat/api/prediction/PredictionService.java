package ro.golstat.api.prediction;

import org.springframework.stereotype.Service;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.Team;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.TeamRepository;
import ro.golstat.api.stats.LeagueAverages;
import ro.golstat.api.stats.MatchHistoryService;
import ro.golstat.common.GolstatConstants;
import ro.golstat.stats.form.MatchWindow;
import ro.golstat.stats.goals.ForteAdversari;
import ro.golstat.stats.goals.GoalForm;
import ro.golstat.stats.goals.HalfMarkets;
import ro.golstat.stats.match.MatchContext;
import ro.golstat.stats.match.MatchGoalModel;
import ro.golstat.stats.model.MatchLocation;
import ro.golstat.stats.model.MatchSample;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Produce predictia unui meci viitor ({@code NS}) sau terminat ({@code FT}/{@code AET}/{@code PEN}):
 * construieste forma celor doua echipe ({@link MatchHistoryService}; fara media ligii), o duce in
 * {@link MatchGoalModel} si mapeaza rezultatul in DTO. La
 * meciuri terminate mapper-ul ataseaza si scorul real, pentru validarea predictiei.
 *
 * <p>Forma: gazdele pe ultimele {@value #WINDOW} meciuri de ACASA, oaspetii pe ultimele {@value #WINDOW} din
 * DEPLASARE (regula de la inceputul proiectului).
 */
@Service
public class PredictionService {

    /** Cate meciuri tragem din istoric, ca sa ramana destule dupa filtrul de locatie. */
    static final int HISTORY_FETCH = 40;
    /** Fereastra de forma pe locatie: ultimele 7 acasa / in deplasare. */
    public static final int WINDOW = 7;

    private final FixtureRepository fixtures;
    private final TeamRepository teams;
    private final MatchHistoryService history;

    public PredictionService(FixtureRepository fixtures, TeamRepository teams, MatchHistoryService history) {
        this.fixtures = fixtures;
        this.teams = teams;
        this.history = history;
    }

    /**
     * Predictia unui meci dupa id; goala daca meciul nu exista sau e in desfasurare. Se produce pentru
     * meciuri viitoare ({@code NS}) si pentru cele terminate ({@code FT}/{@code AET}/{@code PEN}) — la
     * cele terminate predictia se compara cu rezultatul real (validarea modelului). Istoricul foloseste
     * doar meciuri dinainte de kickoff, deci predictia retrospectiva e identica cu cea pre-meci.
     */
    public Optional<PredictieMeciDto> predict(long fixtureId) {
        return fixtures.findById(fixtureId)
                .filter(f -> arePredictie(f.getStatusShort()))
                .map(f -> predictFixture(f, teamsById(List.of(f))));
    }

    /** Meciurile viitoare ({@code NS}) si cele terminate au predictie; cele in desfasurare nu (rezultat partial). */
    private static boolean arePredictie(String statusShort) {
        if (statusShort == null) {
            return false;
        }
        return GolstatConstants.FixtureStatus.NOT_STARTED.equals(statusShort)
                || GolstatConstants.FixtureStatus.TERMINAL.contains(statusShort);
    }

    /** Predictiile meciurilor viitoare ({@code NS}) ale unei ligi intr-o zi. */
    public List<PredictieMeciDto> upcoming(long leagueId, LocalDate date) {
        OffsetDateTime from = date.atStartOfDay().atOffset(ZoneOffset.UTC);
        List<Fixture> found =
                fixtures.findUpcoming(leagueId, GolstatConstants.FixtureStatus.NOT_STARTED, from, from.plusDays(1));
        Map<Long, Team> echipe = teamsById(found);
        return found.stream()
                .map(f -> predictFixture(f, echipe))
                .toList();
    }

    /**
     * 1X2 (+ goluri) pentru o LISTA de meciuri, orice status — pentru vederea grupata pe zi.
     * Optimizat sa fie ieftin pe o zi intreaga: istoric FARA rang (evita N+1-ul pe {@code standings},
     * rangul nu intra in modelul 1X2). Meciurile
     * fara echipe/kickoff/liga/sezon se sar. {@code echipe} = harta partajata de la apelant (fara N+1 de echipe).
     */
    public Map<Long, PredictieMeciDto> predictBatch(List<Fixture> fixturi, Map<Long, Team> echipe) {
        Map<Long, List<MatchSample>[]> istorice = new HashMap<>();
        for (Fixture f : fixturi) {
            if (f.getHomeTeamId() == null || f.getAwayTeamId() == null || f.getKickoff() == null
                    || f.getLeagueId() == null || f.getSeasonYear() == null) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<MatchSample>[] perechi = new List[]{
                    history.lastMatchesNoRank(f.getHomeTeamId(), f.getKickoff(), HISTORY_FETCH),
                    history.lastMatchesNoRank(f.getAwayTeamId(), f.getKickoff(), HISTORY_FETCH)};
            istorice.put(f.getId(), perechi);
        }
        Map<Long, PredictieMeciDto> out = new HashMap<>();
        for (Fixture f : fixturi) {
            List<MatchSample>[] perechi = istorice.get(f.getId());
            if (perechi == null) {
                continue;
            }
            List<MatchSample> home = perechi[0];
            List<MatchSample> away = perechi[1];
            MatchContext ctx = buildContext(home, away, false);
            out.put(f.getId(), PredictieMeciMapper.toDto(f, MatchGoalModel.predict(ctx),
                    echipe.get(f.getHomeTeamId()), echipe.get(f.getAwayTeamId())));
        }
        return out;
    }

    /** Un singur query pentru toate echipele meciurilor date (evita N+1). */
    private Map<Long, Team> teamsById(List<Fixture> found) {
        List<Long> ids = found.stream()
                .flatMap(f -> Stream.of(f.getHomeTeamId(), f.getAwayTeamId()))
                .distinct()
                .toList();
        return teams.findAllById(ids).stream()
                .collect(Collectors.toMap(Team::getId, Function.identity()));
    }

    private PredictieMeciDto predictFixture(Fixture f, Map<Long, Team> echipe) {
        List<MatchSample> homeHistory = history.lastMatches(f.getHomeTeamId(), f.getKickoff(), HISTORY_FETCH);
        List<MatchSample> awayHistory = history.lastMatches(f.getAwayTeamId(), f.getKickoff(), HISTORY_FETCH);
        MatchContext ctx = buildContext(homeHistory, awayHistory, false);
        return PredictieMeciMapper.toDto(f, MatchGoalModel.predict(ctx),
                echipe.get(f.getHomeTeamId()), echipe.get(f.getAwayTeamId()));
    }

    /**
     * Forma celor doua echipe si ponderea golurilor din prima repriza in meciurile lor. Public: si lista pe zile
     * ({@code PieteZileService}) il construieste, din istoricul deja incarcat. {@code faraLocatie}: ultimele
     * meciuri ale fiecarei echipe indiferent de teren (modul „Toate meciurile").
     */
    public static MatchContext buildContext(List<MatchSample> homeHistory, List<MatchSample> awayHistory,
                                            boolean faraLocatie) {
        List<MatchSample> gazde = MatchWindow.lastN(homeHistory, WINDOW, faraLocatie ? null : MatchLocation.HOME);
        List<MatchSample> oaspeti = MatchWindow.lastN(awayHistory, WINDOW, faraLocatie ? null : MatchLocation.AWAY);
        return new MatchContext(GoalForm.of(gazde), GoalForm.of(oaspeti),
                HalfMarkets.pondereRepriza1Echipe(gazde, oaspeti));
    }

    /** Media ligii nu mai intra in model (2026-12-01); {@code avg} ramane doar pentru backtest-urile vechi. */
    public static MatchContext buildContext(List<MatchSample> homeHistory, List<MatchSample> awayHistory,
                                            LeagueAverages avg) {
        return buildContext(homeHistory, awayHistory, false);
    }

    /** Ca {@link #buildContext(List, List, boolean)}; {@code avg} si {@code forte} sunt ignorate (backtest-uri). */
    public static MatchContext buildContext(List<MatchSample> homeHistory, List<MatchSample> awayHistory,
                                            LeagueAverages avg, ForteAdversari forte) {
        return buildContext(homeHistory, awayHistory, false);
    }

    /** Ca {@link #buildContext(List, List, boolean)}; {@code avg} si {@code forte} sunt ignorate (backtest-uri). */
    public static MatchContext buildContext(List<MatchSample> homeHistory, List<MatchSample> awayHistory,
                                            LeagueAverages avg, ForteAdversari forte, boolean faraLocatie) {
        return buildContext(homeHistory, awayHistory, faraLocatie);
    }

    /** Ca {@link #buildContext(List, List, boolean)}; {@code avg} e ignorat (backtest-uri). */
    public static MatchContext buildContext(List<MatchSample> homeHistory, List<MatchSample> awayHistory,
                                            LeagueAverages avg, boolean faraLocatie) {
        return buildContext(homeHistory, awayHistory, faraLocatie);
    }
}
