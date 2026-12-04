package ro.golstat.api.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ro.golstat.api.entity.FixtureLineupPlayer;

import java.util.Collection;
import java.util.List;

public interface FixtureLineupPlayerRepository extends JpaRepository<FixtureLineupPlayer, FixtureLineupPlayer.Pk> {

    List<FixtureLineupPlayer> findByFixtureId(Long fixtureId);

    List<FixtureLineupPlayer> findByFixtureIdAndTeamId(Long fixtureId, Long teamId);

    List<FixtureLineupPlayer> findByTeamIdAndFixtureIdIn(Long teamId, Collection<Long> fixtureIds);

    /** Bulk delete (executat imediat), ca INSERT-urile replace-ului sa vina garantat DUPA. */
    @Modifying
    @Query("delete from FixtureLineupPlayer p where p.fixtureId = :fixtureId")
    void deleteByFixtureId(@Param("fixtureId") long fixtureId);
}
