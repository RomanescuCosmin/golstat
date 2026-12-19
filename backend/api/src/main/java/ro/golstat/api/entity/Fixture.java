package ro.golstat.api.entity;

import java.time.OffsetDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "fixture", indexes = {
        @Index(name = "ix_fixture_gazde_kickoff", columnList = "home_team_id, kickoff"),
        @Index(name = "ix_fixture_oaspeti_kickoff", columnList = "away_team_id, kickoff"),
        @Index(name = "ix_fixture_liga_sezon_kickoff", columnList = "league_id, season_year, kickoff"),
        @Index(name = "ix_fixture_kickoff", columnList = "kickoff")
})
@Getter
@Setter
@NoArgsConstructor
public class Fixture {

    @Id
    private Long id;
    private String referee;
    private String timezone;
    private OffsetDateTime kickoff;
    private Long leagueId;
    private Integer seasonYear;
    private String round;
    private Long venueId;

    private String statusLong;
    private String statusShort;
    private Integer statusElapsed;

    private Long homeTeamId;
    private Long awayTeamId;

    private Integer goalsHome;
    private Integer goalsAway;
    private Integer scoreHtHome;
    private Integer scoreHtAway;
    private Integer scoreFtHome;
    private Integer scoreFtAway;
    private Integer scoreEtHome;
    private Integer scoreEtAway;
    private Integer scorePenHome;
    private Integer scorePenAway;
}
