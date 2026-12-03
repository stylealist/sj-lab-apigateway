package com.example.apigatewayservice.config;

import java.util.List;
import java.util.Map;

import org.springframework.cloud.gateway.config.GlobalCorsProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.reactive.config.CorsRegistration;
import org.springframework.web.reactive.config.CorsRegistry;
import org.springframework.web.reactive.config.WebFluxConfigurer;

/**
 * {@code spring.cloud.gateway.globalcors} 의 {@code [/**]} 설정을 이 게이트웨이가 직접 처리하는
 * 컨트롤러({@code GET /check})에도 똑같이 적용한다.
 *
 * <p><b>왜 필요한가</b>: 게이트웨이의 globalcors 는 라우팅용 핸들러({@code RoutePredicateHandlerMapping})
 * 와 웹소켓용 {@code SimpleUrlHandlerMapping}({@code add-to-simple-url-handler-mapping}) 에만
 * 붙는다. 즉 {@code @RestController} 가 답하는 요청에는 CORS 헤더가 붙지 않아, 브라우저에서 부르면
 * 응답은 오는데 {@code Access-Control-Allow-Origin} 이 없어 차단된다. 그래서 같은 설정을 읽어
 * 컨트롤러 쪽에도 입혀 준다 — 오리진 목록이 두 군데로 갈라지지 않도록 <b>값을 복사하지 않고
 * application.yml 을 그대로 읽는다.</b></p>
 *
 * <p>게이트웨이가 전역 {@code CorsWebFilter} 를 두지 않기 때문에 헤더가 두 번 붙을 걱정은 없다.</p>
 */
@Configuration
public class ControllerCorsConfig implements WebFluxConfigurer {

    /**
     * application.yml 에는 {@code '[/**]'} 로 적지만 Spring Boot 가 바인딩할 때 대괄호를 벗겨
     * {@code /**} 키로 들어온다. 바인딩 방식이 바뀌어도 동작하도록 두 가지를 모두 찾는다.
     */
    private static final List<String> GLOBAL_CORS_KEYS = List.of("/**", "[/**]");

    private final GlobalCorsProperties globalCorsProperties;

    public ControllerCorsConfig(GlobalCorsProperties globalCorsProperties) {
        this.globalCorsProperties = globalCorsProperties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        CorsConfiguration globalConfig = findGlobalCorsConfiguration();
        if (globalConfig == null) {
            return;
        }

        CorsRegistration registration = registry.addMapping("/**");
        if (globalConfig.getAllowedOrigins() != null) {
            registration.allowedOrigins(toArray(globalConfig.getAllowedOrigins()));
        }
        if (globalConfig.getAllowedOriginPatterns() != null) {
            registration.allowedOriginPatterns(toArray(globalConfig.getAllowedOriginPatterns()));
        }
        if (globalConfig.getAllowedMethods() != null) {
            registration.allowedMethods(toArray(globalConfig.getAllowedMethods()));
        }
        if (globalConfig.getAllowedHeaders() != null) {
            registration.allowedHeaders(toArray(globalConfig.getAllowedHeaders()));
        }
        if (globalConfig.getExposedHeaders() != null) {
            registration.exposedHeaders(toArray(globalConfig.getExposedHeaders()));
        }
        if (globalConfig.getAllowCredentials() != null) {
            registration.allowCredentials(globalConfig.getAllowCredentials());
        }
        if (globalConfig.getMaxAge() != null) {
            registration.maxAge(globalConfig.getMaxAge());
        }
    }

    private CorsConfiguration findGlobalCorsConfiguration() {
        Map<String, CorsConfiguration> corsConfigurations = globalCorsProperties.getCorsConfigurations();
        for (String key : GLOBAL_CORS_KEYS) {
            CorsConfiguration corsConfiguration = corsConfigurations.get(key);
            if (corsConfiguration != null) {
                return corsConfiguration;
            }
        }
        return null;
    }

    private static String[] toArray(List<String> values) {
        return values.toArray(new String[0]);
    }
}
