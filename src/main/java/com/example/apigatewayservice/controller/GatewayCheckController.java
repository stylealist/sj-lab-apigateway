package com.example.apigatewayservice.controller;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import reactor.core.publisher.Mono;

/**
 * 게이트웨이 자신의 접속 확인 엔드포인트.
 *
 * <p>종전에는 {@code /map/check}(mapservice-rest)로만 확인할 수 있어, 그 응답이 돌아오지 않을 때
 * 게이트웨이가 죽은 것인지 백엔드가 죽은 것인지 구분되지 않았다. 이 엔드포인트는 라우팅을 타지 않고
 * 게이트웨이가 직접 답하므로 "게이트웨이는 살아 있다"만 따로 확인할 수 있다.
 * 허브(sj-lab-hub) 첫 화면이 이 응답의 키를 그대로 읽는다.</p>
 *
 * <p><b>라우팅보다 먼저 잡히는 이유</b>: Spring Cloud Gateway 의 {@code RoutePredicateHandlerMapping}
 * 은 order 가 1({@code spring.cloud.gateway.handler-mapping.order} 기본값)이고, WebFlux 의
 * {@code RequestMappingHandlerMapping} 은 order 가 0 이다. 숫자가 작은 쪽이 먼저이므로 컨트롤러가
 * 이긴다. 또한 {@code application.yml} 에 {@code /check} 를 받는 라우트가 없으므로 {@code lb://} 로
 * 넘어갈 일도 없다. 혹시 {@code /check} 로 시작하는 라우트를 나중에 추가하더라도 이 컨트롤러가
 * 먼저 잡는다는 점을 기억할 것.</p>
 *
 * <p>CORS 헤더는 {@code ControllerCorsConfig} 가 {@code globalcors} 의 {@code [/**]} 설정을
 * 컨트롤러에도 입혀 준다(게이트웨이의 globalcors 는 라우팅 핸들러에만 적용되기 때문).</p>
 */
@RestController
public class GatewayCheckController {

    /** 예: 2026-12-03T12:34:56 — ISO-8601 로컬 시각(초까지). */
    private static final DateTimeFormatter CHECKED_AT_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static final String STATUS_UP = "UP";

    private static final String CONNECTED_MESSAGE = "[SJ-LAB] API 게이트웨이에 정상적으로 연결되었습니다.";

    /** Eureka 등록명과 같은 값이어야 하므로 설정에서 읽는다(기본 apigateway-service). */
    private final String serviceName;

    public GatewayCheckController(@Value("${spring.application.name:apigateway-service}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping(value = "/check", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> check() {
        // 허브 화면이 키 이름을 그대로 읽으므로 키를 바꾸지 말 것.
        // 순서를 유지하려고 LinkedHashMap 을 쓴다(사람이 눈으로 볼 응답이다).
        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("service", serviceName);
        responseBody.put("status", STATUS_UP);
        responseBody.put("message", CONNECTED_MESSAGE);
        responseBody.put("checkedAt", LocalDateTime.now().format(CHECKED_AT_FORMATTER));
        return Mono.just(responseBody);
    }
}
