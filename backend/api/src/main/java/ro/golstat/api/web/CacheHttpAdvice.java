package ro.golstat.api.web;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.List;

/**
 * Antet {@code Cache-Control} pe GET-urile publice si identice pentru toti vizitatorii: CDN-ul Vercel
 * (care face proxy spre API) poate servi raspunsul direct de la margine si il reface in fundal
 * ({@code stale-while-revalidate}). Browserul primeste {@code max-age=0} (Vercel scoate {@code s-maxage}
 * si {@code stale-while-revalidate} inainte de browser), deci revalideaza mereu prin CDN.
 * Doar raspunsurile 200; erorile, live-ul si tot ce tine de cont nu se marcheaza niciodata.
 * Pornit doar cu {@code golstat.http-cache.activ=true} (profilul prod).
 */
@ControllerAdvice
@ConditionalOnProperty(name = "golstat.http-cache.activ", havingValue = "true")
public class CacheHttpAdvice implements ResponseBodyAdvice<Object> {

    private record Regula(PathPattern cale, String valoare) {
    }

    private static final List<Regula> REGULI = List.of(
            // scorurile se schimba: margine scurta
            regula("/api/v1/meciuri/zi", 10, 30),
            regula("/api/v1/meciuri/urmatoare", 60, 300),
            regula("/api/v1/piete/zile", 60, 300),
            regula("/api/v1/predictii/meciuri/{id}/previzualizare", 60, 300),
            regula("/api/v1/predictii/meciuri/{id}/jucatori", 60, 300),
            regula("/api/v1/statistici/ligi", 300, 900));

    private static Regula regula(String cale, int secundeMargine, int secundeVechi) {
        return new Regula(PathPatternParser.defaultInstance.parse(cale),
                "public, max-age=0, s-maxage=" + secundeMargine + ", stale-while-revalidate=" + secundeVechi);
    }

    static String valoarePentru(String cale) {
        PathContainer container = PathContainer.parsePath(cale);
        return REGULI.stream().filter(r -> r.cale().matches(container)).map(Regula::valoare).findFirst().orElse(null);
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType contentType,
                                  Class<? extends HttpMessageConverter<?>> converterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body instanceof ProblemDetail || !HttpMethod.GET.equals(request.getMethod())) {
            return body;
        }
        if (response instanceof ServletServerHttpResponse s && s.getServletResponse().getStatus() != 200) {
            return body;
        }
        String valoare = valoarePentru(request.getURI().getRawPath());
        if (valoare != null && !response.getHeaders().containsKey(HttpHeaders.CACHE_CONTROL)) {
            response.getHeaders().set(HttpHeaders.CACHE_CONTROL, valoare);
        }
        return body;
    }
}
