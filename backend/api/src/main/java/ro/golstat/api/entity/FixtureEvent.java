package ro.golstat.api.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "fixture_event", indexes = {
        @Index(name = "ix_fixture_event_fixture", columnList = "fixture_id"),
        @Index(name = "ix_fixture_event_echipa_tip", columnList = "team_id, type")
})
@Getter
@Setter
@NoArgsConstructor
public class FixtureEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long fixtureId;
    private Long teamId;
    private Long playerId;
    private Long assistId;
    private Integer timeElapsed;
    private Integer timeExtra;
    private String type;
    private String detail;
    private String comments;
}
