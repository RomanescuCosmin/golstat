package ro.golstat.api.preview;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureLineupPlayer;
import ro.golstat.api.entity.FixturePlayerStats;
import ro.golstat.api.entity.Player;
import ro.golstat.api.prediction.PredictionNotFoundException;
import ro.golstat.api.preview.StatisticiJucatoriDto.JucatorStatDto;
import ro.golstat.api.repository.FixtureLineupPlayerRepository;
import ro.golstat.api.repository.FixturePlayerStatsRepository;
import ro.golstat.api.repository.FixtureRepository;
import ro.golstat.api.repository.PlayerRepository;
import ro.golstat.common.GolstatConstants;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Suturi pe poarta si faulturi pe jucator, pe ultimele {@value #FEREASTRA} meciuri jucate de fiecare.
 * Jucatorii: formatia anuntata a meciului, altfel toti cei care au jucat in ultimele {@value #FEREASTRA}
 * meciuri ale echipei. Urmeaza filtrele paginii: {@code faraLocatie=false} = gazdele doar din meciurile jucate acasa,
 * oaspetii doar din deplasare; {@code doarCompetitia} = doar competitia si sezonul meciului.
 */
@Service
public class StatisticiJucatoriService {

    static final int FEREASTRA = 7;
    private static final int ZILE_ISTORIC = 365;
    private static final int ISTORIC_MAXIM = 120;

    private final FixtureRepository fixtures;
    private final FixturePlayerStatsRepository playerStats;
    private final FixtureLineupPlayerRepository lineupPlayers;
    private final PlayerRepository players;

    public StatisticiJucatoriService(FixtureRepository fixtures, FixturePlayerStatsRepository playerStats,
                                     FixtureLineupPlayerRepository lineupPlayers, PlayerRepository players) {
        this.fixtures = fixtures;
        this.playerStats = playerStats;
        this.lineupPlayers = lineupPlayers;
        this.players = players;
    }

    public StatisticiJucatoriDto pentruMeci(long fixtureId) {
        return pentruMeci(fixtureId, false, true);
    }

    public StatisticiJucatoriDto pentruMeci(long fixtureId, boolean doarCompetitia, boolean faraLocatie) {
        Fixture meci = fixtures.findById(fixtureId).orElseThrow(() -> new PredictionNotFoundException(fixtureId));
        return new StatisticiJucatoriDto(
                echipa(meci, meci.getHomeTeamId(), doarCompetitia, faraLocatie ? null : Boolean.TRUE),
                echipa(meci, meci.getAwayTeamId(), doarCompetitia, faraLocatie ? null : Boolean.FALSE),
                FEREASTRA);
    }

    /** {@code acasa}: true = doar meciurile echipei acasa, false = doar in deplasare, null = oricare. */
    private List<JucatorStatDto> echipa(Fixture meci, Long teamId, boolean doarCompetitia, Boolean acasa) {
        if (teamId == null || meci.getKickoff() == null) {
            return List.of();
        }
        OffsetDateTime de = meci.getKickoff().minusDays(ZILE_ISTORIC);
        List<Long> istoric = fixtures.findRecentForTeam(teamId, GolstatConstants.FixtureStatus.TERMINAL,
                        meci.getKickoff(), PageRequest.of(0, ISTORIC_MAXIM)).stream()
                .filter(f -> f.getKickoff() != null && !f.getKickoff().isBefore(de))
                .filter(f -> acasa == null || acasa.equals(teamId.equals(f.getHomeTeamId())))
                .filter(f -> !doarCompetitia || (Objects.equals(f.getLeagueId(), meci.getLeagueId())
                        && Objects.equals(f.getSeasonYear(), meci.getSeasonYear())))
                .map(Fixture::getId)
                .toList();
        List<Long> recente = istoric.subList(0, Math.min(FEREASTRA, istoric.size()));

        List<FixtureLineupPlayer> anuntata = lineupPlayers.findByFixtureIdAndTeamId(meci.getId(), teamId);
        Map<Long, Boolean> titulari = new LinkedHashMap<>();
        if (!anuntata.isEmpty()) {
            anuntata.forEach(p -> titulari.put(p.getPlayerId(), !Boolean.TRUE.equals(p.getIsSubstitute())));
        } else if (!recente.isEmpty()) {
            playerStats.ceiMaiFolositi(teamId, recente).forEach(id -> titulari.put(id, false));
        }
        if (titulari.isEmpty() || istoric.isEmpty()) {
            return List.of();
        }

        Map<Long, List<FixturePlayerStats>> peJucator = new HashMap<>();
        for (FixturePlayerStats s : playerStats.meciuriJucate(teamId, titulari.keySet(), istoric)) {
            List<FixturePlayerStats> l = peJucator.computeIfAbsent(s.getPlayerId(), k -> new ArrayList<>());
            if (l.size() < FEREASTRA) {
                l.add(s);
            }
        }

        Map<Long, String> nume = players.findAllById(titulari.keySet()).stream()
                .filter(p -> p.getName() != null)
                .collect(Collectors.toMap(Player::getId, Player::getName));
        Map<Long, FixtureLineupPlayer> dinFormatii = new HashMap<>();
        anuntata.forEach(p -> dinFormatii.put(p.getPlayerId(), p));
        if (!recente.isEmpty()) {
            lineupPlayers.findByTeamIdAndFixtureIdIn(teamId, recente)
                    .forEach(p -> dinFormatii.putIfAbsent(p.getPlayerId(), p));
        }

        List<JucatorStatDto> out = new ArrayList<>();
        for (Map.Entry<Long, Boolean> j : titulari.entrySet()) {
            List<FixturePlayerStats> m = peJucator.getOrDefault(j.getKey(), List.of());
            if (m.isEmpty()) {
                continue;
            }
            FixtureLineupPlayer f = dinFormatii.get(j.getKey());
            String numeJucator = nume.getOrDefault(j.getKey(), f == null ? null : f.getPlayerName());
            out.add(statistica(j.getKey(), numeJucator, f == null ? null : f.getPosition(), j.getValue(), m));
        }
        out.sort(Comparator.comparingDouble(JucatorStatDto::suturiPoartaMedie).reversed()
                .thenComparing(Comparator.comparingDouble(JucatorStatDto::faulturiMedie).reversed()));
        return out;
    }

    static JucatorStatDto statistica(long playerId, String nume, String pozitie, boolean titular,
                                     List<FixturePlayerStats> meciuri) {
        int n = meciuri.size();
        int minute = 0;
        int suturi = 0;
        int faulturi = 0;
        int cuSut = 0;
        int cuFault = 0;
        int cuDoua = 0;
        for (FixturePlayerStats s : meciuri) {
            int sp = s.getShotsOn() == null ? 0 : s.getShotsOn();
            int fc = s.getFoulsCommitted() == null ? 0 : s.getFoulsCommitted();
            minute += s.getMinutes() == null ? 0 : s.getMinutes();
            suturi += sp;
            faulturi += fc;
            cuSut += sp >= 1 ? 1 : 0;
            cuFault += fc >= 1 ? 1 : 0;
            cuDoua += fc >= 2 ? 1 : 0;
        }
        return new JucatorStatDto(playerId, nume, pozitie, titular, n,
                rotunjit((double) minute / n), rotunjit((double) suturi / n), cuSut,
                rotunjit((double) faulturi / n), cuFault, cuDoua);
    }

    private static double rotunjit(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
