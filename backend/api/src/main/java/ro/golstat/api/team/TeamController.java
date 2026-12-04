package ro.golstat.api.team;

import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Expune pagina unei echipe. Erorile sunt tratate central in {@code GlobalExceptionHandler}. */
@RestController
@RequestMapping("/api/v1/echipe")
@Validated
public class TeamController {

    private final TeamService teams;

    public TeamController(TeamService teams) {
        this.teams = teams;
    }

    /** Pagina echipei; 404 doar daca echipa nu exista. Liga/sezonul sunt optionale (altfel derivate). */
    @GetMapping("/{teamId}")
    public PaginaEchipaDto echipa(@PathVariable @Min(1) long teamId,
                                  @RequestParam(required = false) Long leagueId,
                                  @RequestParam(required = false) Integer sezon) {
        return teams.pagina(teamId, leagueId, sezon);
    }

    /** Toate rezultatele echipei din sezon (implicit sezonul ultimului meci), toate competitiile. */
    @GetMapping("/{teamId}/rezultate")
    public List<PaginaEchipaDto.MeciForma> rezultate(@PathVariable @Min(1) long teamId,
                                                     @RequestParam(required = false) Integer sezon) {
        return teams.toateRezultatele(teamId, sezon);
    }

    /** Meciurile programate ale echipei, cele mai apropiate primele. */
    @GetMapping("/{teamId}/urmatoare")
    public List<PaginaEchipaDto.MeciScurt> urmatoare(@PathVariable @Min(1) long teamId) {
        return teams.meciuriViitoare(teamId);
    }

    /** Lotul echipei cu totalurile pe sezon (goluri, pase decisive, suturi pe poarta, faulturi, cartonase). */
    @GetMapping("/{teamId}/jucatori")
    public List<JucatorSezonDto> jucatori(@PathVariable @Min(1) long teamId,
                                          @RequestParam(required = false) Integer sezon) {
        return teams.jucatori(teamId, sezon);
    }
}
