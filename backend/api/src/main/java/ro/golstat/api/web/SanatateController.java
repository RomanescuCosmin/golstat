package ro.golstat.api.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ping ieftin pentru tinerea treaza a serverului online si pentru verificarea de sanatate Render:
 * nu atinge baza de date, deci raspunde si cand pool-ul e ocupat, dar nu si cand JVM-ul e blocat.
 */
@RestController
public class SanatateController {

    @GetMapping("/api/v1/sanatate")
    public ResponseEntity<String> sanatate() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body("ok");
    }
}
