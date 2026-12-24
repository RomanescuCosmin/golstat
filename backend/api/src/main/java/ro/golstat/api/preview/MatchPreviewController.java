package ro.golstat.api.preview;

import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Expune previzualizarea unui meci. Erorile sunt tratate central in {@code GlobalExceptionHandler}. */
@RestController
@RequestMapping("/api/v1/predictii/meciuri")
@Validated
public class MatchPreviewController {

    private final MatchPreviewService preview;
    private final StatisticiJucatoriService jucatori;
    /** Lipseste doar in feliile de test {@code @WebMvcTest}; atunci se calculeaza direct. */
    private final PrevizualizareCache cache;

    public MatchPreviewController(MatchPreviewService preview, StatisticiJucatoriService jucatori,
                                  ObjectProvider<PrevizualizareCache> cache) {
        this.preview = preview;
        this.jucatori = jucatori;
        this.cache = cache.getIfAvailable();
    }

    /**
     * Previzualizarea unui meci anume; 404 daca nu exista sau nu e viitor. {@code competitie=curenta} =
     * ferestrele de forma doar din competitia si sezonul meciului; implicit {@code toate}. {@code locatie=toate} =
     * ultimele meciuri ale echipelor indiferent de teren; implicit {@code separat} (acasa / deplasare).
     */
    @GetMapping("/{fixtureId}/previzualizare")
    public PrevizualizareMeciDto previzualizare(@PathVariable @Min(1) long fixtureId,
                                                @RequestParam(defaultValue = "toate") String competitie,
                                                @RequestParam(defaultValue = "separat") String locatie) {
        boolean doarCompetitia = "curenta".equalsIgnoreCase(competitie);
        boolean faraLocatie = "toate".equalsIgnoreCase(locatie);
        return cache != null ? cache.previzualizare(fixtureId, doarCompetitia, faraLocatie)
                : preview.previzualizare(fixtureId, doarCompetitia, faraLocatie);
    }

    /**
     * Suturile pe poarta si faulturile jucatorilor ambelor echipe (ultimele meciuri jucate de fiecare),
     * cu aceleasi filtre ca previzualizarea: {@code competitie=curenta}, {@code locatie=toate}.
     */
    @GetMapping("/{fixtureId}/jucatori")
    public StatisticiJucatoriDto jucatori(@PathVariable @Min(1) long fixtureId,
                                          @RequestParam(defaultValue = "toate") String competitie,
                                          @RequestParam(defaultValue = "separat") String locatie) {
        boolean doarCompetitia = "curenta".equalsIgnoreCase(competitie);
        boolean faraLocatie = "toate".equalsIgnoreCase(locatie);
        return cache != null ? cache.jucatori(fixtureId, doarCompetitia, faraLocatie)
                : jucatori.pentruMeci(fixtureId, doarCompetitia, faraLocatie);
    }
}
