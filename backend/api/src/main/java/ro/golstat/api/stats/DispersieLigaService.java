package ro.golstat.api.stats;

import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import ro.golstat.api.entity.FixtureTeamStats;
import ro.golstat.common.GolstatConstants;
import ro.golstat.stats.counts.DispersieLiga;
import ro.golstat.stats.counts.DispersiiCount;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dispersiile Negative Binomial pe liga (cornere, cartonase), estimate cu {@link DispersieLiga} din toate
 * meciurile terminate din DB. Doua query-uri (meciuri + statistici pe echipa), recalculat o data pe zi.
 * Fara date sau la eroare → {@link DispersiiCount#IMPLICITE}.
 */
@Service
public class DispersieLigaService {

    private static final Logger log = LoggerFactory.getLogger(DispersieLigaService.class);

    private static final List<String> TERMINAL = List.of(
            GolstatConstants.FixtureStatus.FINISHED,
            GolstatConstants.FixtureStatus.FINISHED_AET,
            GolstatConstants.FixtureStatus.FINISHED_PEN
    );

    private record Calcul(LocalDate zi, DispersieLiga.Rezultat rezultat) {
    }

    private final EntityManager em;
    private volatile Calcul calcul;

    public DispersieLigaService(EntityManager em) {
        this.em = em;
    }

    public DispersiiCount pentru(Long liga) {
        DispersieLiga.Rezultat r = rezultat();
        return r != null ? r.pentru(liga) : DispersiiCount.IMPLICITE;
    }

    private DispersieLiga.Rezultat rezultat() {
        LocalDate azi = LocalDate.now(ZoneOffset.UTC);
        Calcul c = calcul;
        if (c != null && c.zi().equals(azi)) {
            return c.rezultat();
        }
        synchronized (this) {
            if (calcul != null && calcul.zi().equals(azi)) {
                return calcul.rezultat();
            }
            try {
                calcul = new Calcul(azi, DispersieLiga.estimeaza(meciuri()));
                return calcul.rezultat();
            } catch (RuntimeException e) {
                log.warn("Dispersiile pe liga nu s-au putut estima, raman cele implicite", e);
                return null;
            }
        }
    }

    private List<DispersieLiga.Meci> meciuri() {
        Map<Long, Map<Long, FixtureTeamStats>> statistici = new HashMap<>();
        List<Object[]> randuri = em.createQuery("""
                        select s.fixtureId, s.teamId, s.cornerKicks, s.cartonase, s.yellowCards, s.redCards
                        from FixtureTeamStats s
                        join Fixture f on f.id = s.fixtureId
                        where f.statusShort in :terminal
                        """, Object[].class)
                .setParameter("terminal", TERMINAL)
                .getResultList();
        for (Object[] r : randuri) {
            FixtureTeamStats s = new FixtureTeamStats();
            s.setFixtureId((Long) r[0]);
            s.setTeamId((Long) r[1]);
            s.setCornerKicks((Integer) r[2]);
            s.setCartonase((Integer) r[3]);
            s.setYellowCards((Integer) r[4]);
            s.setRedCards((Integer) r[5]);
            statistici.computeIfAbsent(s.getFixtureId(), k -> new HashMap<>()).putIfAbsent(s.getTeamId(), s);
        }

        List<Object[]> fixtures = em.createQuery("""
                        select f.id, f.leagueId, f.seasonYear, f.kickoff, f.homeTeamId, f.awayTeamId, f.round, l.type
                        from Fixture f
                        left join League l on l.id = f.leagueId
                        where f.statusShort in :terminal
                          and f.kickoff is not null
                          and f.homeTeamId is not null
                          and f.awayTeamId is not null
                        """, Object[].class)
                .setParameter("terminal", TERMINAL)
                .getResultList();
        List<DispersieLiga.Meci> out = new ArrayList<>(fixtures.size());
        for (Object[] f : fixtures) {
            out.add(meci((Long) f[0], (Long) f[1], (Integer) f[2], (OffsetDateTime) f[3], (Long) f[4], (Long) f[5],
                    (String) f[6], (String) f[7], statistici.getOrDefault((Long) f[0], Map.of())));
        }
        return out;
    }

    /** Meciurile de campionat (fara calificari) dau reziduuri; cartonasele dupa regula aplicatiei. */
    public static DispersieLiga.Meci meci(long id, Long liga, Integer sezon, OffsetDateTime kickoff, long gazde,
                                          long oaspeti, String runda, String tipLiga,
                                          Map<Long, FixtureTeamStats> statistici) {
        FixtureTeamStats g = statistici.get(gazde);
        FixtureTeamStats o = statistici.get(oaspeti);
        boolean ambele = g != null && o != null;
        boolean campionat = "League".equals(tipLiga) && (runda == null || !runda.startsWith("Qualification"));
        return new DispersieLiga.Meci(id, liga, sezon, kickoff.toEpochSecond(), gazde, oaspeti, campionat,
                ambele ? g.getCornerKicks() : null, ambele ? o.getCornerKicks() : null,
                ambele ? StatsHistoryService.totalCartonase(g) : null,
                ambele ? StatsHistoryService.totalCartonase(o) : null);
    }
}
