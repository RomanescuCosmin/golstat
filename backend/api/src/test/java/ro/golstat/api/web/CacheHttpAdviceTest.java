package ro.golstat.api.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ro.golstat.api.piete.PieteCache;
import ro.golstat.api.piete.PieteController;
import ro.golstat.api.piete.PieteZileDto;
import ro.golstat.api.piete.PieteZileService;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = {PieteController.class, SanatateController.class},
        properties = "golstat.http-cache.activ=true")
@Import({SecurityConfig.class, PieteCache.class, CalculFundal.class, CacheHttpAdvice.class})
class CacheHttpAdviceTest {

    @Autowired MockMvc mvc;
    @MockitoBean PieteZileService piete;

    @Test
    void getPublic_primesteCacheLaMargine() throws Exception {
        when(piete.piete(anyInt(), anyBoolean(), anyBoolean())).thenReturn(new PieteZileDto(List.of()));

        mvc.perform(get("/api/v1/piete/zile"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=0, s-maxage=60, stale-while-revalidate=300"));
    }

    @Test
    void eroare_nuSeMarcheaza() throws Exception {
        String antet = mvc.perform(get("/api/v1/piete/zile?zile=99"))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getHeader("Cache-Control");
        assertThat(antet).doesNotContain("public");
    }

    @Test
    void sanatate_raspundeFaraCache() throws Exception {
        mvc.perform(get("/api/v1/sanatate"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void reguli_liveSiContNuAuCache() {
        assertThat(CacheHttpAdvice.valoarePentru("/api/v1/meciuri/zi")).contains("s-maxage=10");
        assertThat(CacheHttpAdvice.valoarePentru("/api/v1/predictii/meciuri/12/previzualizare")).contains("s-maxage=60");
        assertThat(CacheHttpAdvice.valoarePentru("/api/v1/meciuri/live")).isNull();
        assertThat(CacheHttpAdvice.valoarePentru("/api/v1/meciuri/12")).isNull();
        assertThat(CacheHttpAdvice.valoarePentru("/api/v1/auth/eu")).isNull();
    }
}
