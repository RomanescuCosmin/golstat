package ro.golstat.api.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ro.golstat.api.entity.FixturePlayerStats;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface FixturePlayerStatsRepository extends JpaRepository<FixturePlayerStats, FixturePlayerStats.Pk> {

    @Query("select distinct s.fixtureId from FixturePlayerStats s where s.fixtureId in :fixtureIds")
    Set<Long> meciuriCuJucatori(@Param("fixtureIds") Collection<Long> fixtureIds);

    /**
     * Meciurile jucate (minute > 0) pentru echipa data de jucatorii dati, din meciurile date (deja filtrate),
     * cele mai noi primele. Ferestrele pe jucator se taie in cod.
     */
    @Query("""
            select s
            from FixturePlayerStats s, Fixture f
            where f.id = s.fixtureId
              and s.teamId = :teamId
              and s.playerId in :playerIds
              and s.minutes > 0
              and s.fixtureId in :fixtureIds
            order by f.kickoff desc
            """)
    List<FixturePlayerStats> meciuriJucate(@Param("teamId") long teamId,
                                           @Param("playerIds") Collection<Long> playerIds,
                                           @Param("fixtureIds") Collection<Long> fixtureIds);

    /** Cei mai folositi jucatori ai echipei in meciurile date (cand meciul nu are formatie). */
    @Query("""
            select s.playerId from FixturePlayerStats s
            where s.teamId = :teamId and s.fixtureId in :fixtureIds and s.minutes > 0
            group by s.playerId
            order by sum(s.minutes) desc
            """)
    List<Long> ceiMaiFolositi(@Param("teamId") long teamId, @Param("fixtureIds") Collection<Long> fixtureIds);

    /** Agregatul pe sezon al fiecarui jucator al echipei (toate competitiile din sezonul dat). */
    interface SezonJucator {
        Long getPlayerId();

        Long getMeciuri();

        Long getMinute();

        Long getGoluri();

        Long getPase();

        Long getSuturiPoarta();

        Long getFaulturi();

        Long getGalbene();

        Long getRosii();
    }

    @Query("""
            select s.playerId as playerId, count(s) as meciuri, sum(s.minutes) as minute,
                   sum(coalesce(s.goalsTotal, 0)) as goluri, sum(coalesce(s.goalsAssists, 0)) as pase,
                   sum(coalesce(s.shotsOn, 0)) as suturiPoarta, sum(coalesce(s.foulsCommitted, 0)) as faulturi,
                   sum(coalesce(s.cardsYellow, 0)) as galbene, sum(coalesce(s.cardsRed, 0)) as rosii
            from FixturePlayerStats s, Fixture f
            where f.id = s.fixtureId
              and s.teamId = :teamId
              and f.seasonYear = :season
              and s.minutes > 0
              and f.statusShort in :terminal
            group by s.playerId
            """)
    List<SezonJucator> sezonEchipa(@Param("teamId") long teamId,
                                   @Param("season") int season,
                                   @Param("terminal") Collection<String> terminal);
}
