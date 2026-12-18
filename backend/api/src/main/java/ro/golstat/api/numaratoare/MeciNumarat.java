package ro.golstat.api.numaratoare;

import ro.golstat.api.entity.Fixture;
import ro.golstat.api.entity.FixtureTeamHalfStats;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.api.stats.StatsHistoryService;
import ro.golstat.common.GolstatConstants;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Un meci trecut cu tot ce numara regula NUMARATOARE, pe gazde (G) si oaspeti (O); {@code null} = lipsa
 * datei respective. Cartonasele urmeaza regula aplicatiei ({@link StatsHistoryService#totalCartonase}).
 */
public record MeciNumarat(long id, OffsetDateTime kickoff, long gazde, long oaspeti,
                          Integer gG, Integer gO, Integer htG, Integer htO,
                          Integer corG, Integer corO, Integer fauG, Integer fauO, Integer cartG, Integer cartO,
                          Integer cor1G, Integer cor1O, Integer cor2G, Integer cor2O) {

    /**
     * Eligibil pentru numaratoarea unui meci din {@code liga}/{@code sezon} cu kickoff {@code inainte}: terminat,
     * aceeasi liga si acelasi sezon, strict inainte, fara rundele de baraj („Qualification…”).
     */
    public static boolean eligibil(Fixture f, Long liga, Integer sezon, OffsetDateTime inainte) {
        return liga != null && sezon != null
                && liga.equals(f.getLeagueId()) && sezon.equals(f.getSeasonYear())
                && eligibilOriceCompetitie(f, inainte)
                && (f.getRound() == null || !f.getRound().startsWith("Qualification"));
    }

    /**
     * Filtrul „Toate competitiile“: orice meci terminat dinainte, inclusiv calificarile — aceleasi meciuri ca
     * fereastra modelului.
     */
    public static boolean eligibilOriceCompetitie(Fixture f, OffsetDateTime inainte) {
        return f.getHomeTeamId() != null && f.getAwayTeamId() != null && f.getKickoff() != null
                && f.getStatusShort() != null && GolstatConstants.FixtureStatus.TERMINAL.contains(f.getStatusShort())
                && f.getKickoff().isBefore(inainte);
    }

    /**
     * @param statistici {@code teamId → statistici} ale acestui meci
     * @param reprize    {@code "teamId:repriza" → statistici} ale acestui meci
     */
    public static MeciNumarat din(Fixture f, Map<Long, FixtureTeamStats> statistici,
                                  Map<String, FixtureTeamHalfStats> reprize) {
        long g = f.getHomeTeamId();
        long o = f.getAwayTeamId();
        FixtureTeamStats sg = statistici.get(g);
        FixtureTeamStats so = statistici.get(o);
        return new MeciNumarat(f.getId(), f.getKickoff(), g, o,
                f.getScoreFtHome() != null ? f.getScoreFtHome() : f.getGoalsHome(),
                f.getScoreFtAway() != null ? f.getScoreFtAway() : f.getGoalsAway(),
                f.getScoreHtHome(), f.getScoreHtAway(),
                sg != null ? sg.getCornerKicks() : null, so != null ? so.getCornerKicks() : null,
                sg != null ? sg.getFouls() : null, so != null ? so.getFouls() : null,
                sg != null ? StatsHistoryService.totalCartonase(sg) : null,
                so != null ? StatsHistoryService.totalCartonase(so) : null,
                cornere(reprize, g, 1), cornere(reprize, o, 1), cornere(reprize, g, 2), cornere(reprize, o, 2));
    }

    private static Integer cornere(Map<String, FixtureTeamHalfStats> reprize, long echipa, int repriza) {
        FixtureTeamHalfStats r = reprize.get(echipa + ":" + repriza);
        return r != null ? r.getCornerKicks() : null;
    }

    /** Meciul privit de echipa data (S = echipa, O = adversarul ei). */
    public Vedere vedere(long echipa) {
        Vedere v = new Vedere(gG, gO, htG, htO, corG, corO, fauG, fauO, cartG, cartO, cor1G, cor1O, cor2G, cor2O);
        return echipa == gazde ? v : v.intoarsa();
    }

    public record Vedere(Integer gS, Integer gO, Integer htS, Integer htO, Integer corS, Integer corO,
                         Integer fauS, Integer fauO, Integer cartS, Integer cartO,
                         Integer cor1S, Integer cor1O, Integer cor2S, Integer cor2O) {

        public Vedere intoarsa() {
            return new Vedere(gO, gS, htO, htS, corO, corS, fauO, fauS, cartO, cartS, cor1O, cor1S, cor2O, cor2S);
        }
    }
}
