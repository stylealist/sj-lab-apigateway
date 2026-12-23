# sj-lab-apigateway — Spring Cloud 기반 MSA API 게이트웨이

`sj-lab-apigateway`는 sj-lab 분산 마이크로서비스 생태계의 단일 진입점(Single Point of Entry) 역할을 수행하는 Spring Cloud Gateway 서비스입니다. 클라이언트 요청의 지능적 라우팅, 로드밸런싱, 중앙 집중식 CORS 제어 및 공통 요청/응답 필터링을 담당합니다.

---

| 구분 | 주소 | 비고 |
|---|---|---|
| **운영 게이트웨이** | `https://api.sj-lab.co.kr` | 클러스터 NodePort 30089 인그레스 경유 |
| **게이트웨이 접속 확인 URL** | `https://api.sj-lab.co.kr/check` | **게이트웨이 자신**이 직접 답하는 확인용 (`HTTP 200`, JSON) |
| **백엔드 라우팅 확인 URL** | `https://api.sj-lab.co.kr/map/check` | 게이트웨이 + 백엔드(mapservice-rest)까지 연결 확인 |
| **로컬 개발 게이트웨이** | `http://localhost:8100` | 로컬 스택 단일 진입점 |
| **로컬 테스트 URL** | `http://localhost:8100/check` · `http://localhost:8100/map/check` | 각각 게이트웨이 단독 / 라우팅 확인용 |

> ⚠️ **게이트웨이 루트(`/`) 접속 시 주의**:
> 게이트웨이 기본 루트(`https://api.sj-lab.co.kr/`)는 라우팅 룰이 정의되어 있지 않아 404가 발생합니다.
> 게이트웨이가 살아 있는지는 **[https://api.sj-lab.co.kr/check](https://api.sj-lab.co.kr/check)**,
> 백엔드까지 연결되는지는 **[https://api.sj-lab.co.kr/map/check](https://api.sj-lab.co.kr/map/check)** 로 확인하십시오.
> 두 주소를 나눠 둔 이유는, `/map/check` 하나만 있으면 응답이 없을 때 **게이트웨이가 죽은 것인지 백엔드가 죽은 것인지 구분되지 않기** 때문입니다.

---

## 1. 서비스 역할 및 핵심 책임

- **단일 진입점 및 지능형 라우팅**: 모든 외부 클라이언트(웹 프론트, 모바일 등)의 API 요청을 단일 호스트(`api.sj-lab.co.kr` / `:8100`)로 수신하여 목적지 마이크로서비스로 전달합니다.
- **동적 서비스 디스커버리 연동**: Spring Cloud Netflix Eureka와 연동하여 개별 서비스의 물리적 IP와 포트를 하드코딩하지 않고 서비스 ID(`lb://SERVICE-ID`) 기반 클라이언트 사이드 로드밸런싱을 수행합니다.
- **중앙 집중식 CORS 정책 관리**: 분산된 개별 백엔드 서비스 대신 게이트웨이 계층에서 공통 CORS 정책을 일괄 처리하여 도메인 간 리소스 공유 보안과 헤더 일관성을 보장합니다.
- **공통 트래픽 로깅 및 필터 파이프라인**: 전역 필터(`GlobalFilter`) 및 라우트별 커스텀 필터를 통해 인입되는 HTTP 트래픽의 모니터링, 처리 시간 측정, 진단 로그를 남깁니다.

---

## 2. 기술 스택

- **언어 및 프레임워크**: Java 17, Spring Boot 3.3.2, Spring Cloud 2023.0.3 (Spring Cloud Gateway, Spring WebFlux)
- **서비스 디스커버리 & 로드밸런싱**: Spring Cloud Netflix Eureka Client, Spring Cloud LoadBalancer
- **네트워크 런타임**: Project Reactor Netty (Non-blocking Reactive I/O)
- **배포 환경**: Docker, Kubernetes (NodePort 30089), Helm, Jenkins CI, ArgoCD (GitOps)

---

## 3. 라우팅 구조 및 트래픽 처리 프로세스

### 3.1 요청 흐름도

```
[클라이언트 브라우저] (sj-lab.co.kr / :4000)
       │
       ▼ HTTPS / HTTP 요청
[sj-lab-apigateway] (:8100)
  ├── 1. Global Pre Filter (요청 수신 및 추적 로깅)
  ├── 2. Global CORS Filter (Origin 검증 및 헤더 주입)
  ├── 3. Route Matching & Eureka Service Resolution
  │      ├─ /map/**         ──> lb://MAPSERVICE-REST     (지도/시설물 GeoJSON API)
  │      ├─ /auth/**        ──> lb://SJ-LAB-AUTHSERVER   (인증/JWT 발급)
  │      ├─ /scheduler/**   ──> lb://SJ-LAB-SCHEDULER    (공공데이터 수집 배치)
  │      ├─ /open-api/**    ──> lb://SJ-LAB-OPENAPI      (공개 API 카탈로그·중계·키)
  │      ├─ /estate/**      ──> lb://SJ-LAB-ESTATE       (부동산 실거래 조회 API)
  │      ├─ /admin/**       ──> lb://SJ-LAB-ADMIN        (관리자 페이지 조회 API)
  │      └─ /fast-api-ai/** ──> lb://FAST-API-AI         (FastAPI AI/RAG 서비스)
  └── 4. Global Post Filter (응답 코드 로깅 및 DedupeResponseHeader 정리)
       │
       ▼ 로드밸런싱 포워딩
[해당 마이크로서비스 Pod]
```

### 3.2 투명 경로 전달(Transparent Path Forwarding)
- 게이트웨이는 URL prefix를 벗겨내지 않고 수신된 context-path를 그대로 백엔드에 전달합니다.
- 모든 백엔드 서비스는 자신의 도메인 접두어(`/map`, `/auth` 등)를 애플리케이션 context-path로 내장하고 있어, 게이트웨이 경유 여부와 무관하게 로컬 단독 테스트 및 통합 테스트 시 동일한 API 경로를 유지할 수 있습니다.

---

## 4. 핵심 엔지니어링 구현 상세

### 4.1 선언적 라우팅 구성 (Configuration-Driven Routing)
라우팅 룰을 자바 코드가 아닌 `application.yml`의 `spring.cloud.gateway.routes` 선언으로 표준화하여 관리합니다. 새 서비스 추가나 라우트 조건 변경 시 코드 재컴파일 없이 설정 갱신만으로 배포할 수 있습니다.

```yaml
spring:
  cloud:
    gateway:
      routes:
        - id: block-internal        # 서비스끼리만 부르는 주소는 밖에서 404
          uri: no://op
          order: -1
          predicates:
            - Path=/*/internal/**
          filters:
            - SetStatus=404
        - id: mapservice-rest
          uri: lb://MAPSERVICE-REST
          predicates:
            - Path=/map/**
        - id: sj-lab-openapi
          uri: lb://SJ-LAB-OPENAPI
          predicates:
            - Path=/open-api/**
        - id: sj-lab-authserver
          uri: lb://SJ-LAB-AUTHSERVER
          predicates:
            - Path=/auth/**
        - id: sj-lab-scheduler
          uri: lb://SJ-LAB-SCHEDULER
          predicates:
            - Path=/scheduler/**
        - id: sj-lab-estate
          uri: lb://SJ-LAB-ESTATE
          predicates:
            - Path=/estate/**
        - id: sj-lab-admin
          uri: lb://SJ-LAB-ADMIN
          predicates:
            - Path=/admin/**
        - id: fast-api-ai
          uri: lb://FAST-API-AI
          predicates:
            - Path=/fast-api-ai/**
```

**서비스 내부 주소 막기(2026-12-23)**: 각 서비스의 `/<context>/internal/**` 는 관리자 서버가 Eureka 로 서버를 직접 찾아 부르는 주소입니다(외부 연동 호출 기록). 게이트웨이는 맨 앞 라우트(`order: -1`)에서 이 경로를 404 로 답하고, 모든 요청에 `X-Sj-Lab-Gateway` 헤더를 붙입니다. 서비스는 그 헤더가 보이면 다시 404 로 답해, `/estate/./internal/...` 처럼 경로 규칙을 비껴간 주소도 막습니다. `X-Forwarded-*` 는 서비스가 `forward-headers-strategy: framework` 로 지워 버려 표식으로 쓸 수 없습니다.

### 4.2 중앙 집중식 글로벌 CORS 제어 및 중복 방지
프론트엔드(`localhost:3000`, `localhost:4000`, `sj-lab.co.kr`, `www.sj-lab.co.kr`)의 교차 출처 리소스 요청을 게이트웨이 계층에서 안전하게 처리합니다.
- 파일 다운로드 지원을 위해 `Content-Disposition` 헤더를 `exposed-headers`에 명시.
- **공개 API(`/open-api/**`)만 오리진을 개방**합니다(2026-09-30). 남의 웹사이트에서도 부를 수 있어야 하기 때문이며,
  `allowedOrigins: "*"` + `allowCredentials: false` + `GET`·`OPTIONS` 만 허용하고 요청 헤더는 `Content-Type`·`X-API-Key`로 한정합니다.
  그 밖의 경로(`/map/**`, `/auth/**` 등)는 종전처럼 위 세 오리진만 허용되며 허용되지 않은 Origin 은 `403`입니다.
  설정 맵에서 **`'[/open-api/**]'` 블록이 `'[/**]'` 보다 먼저 와야 합니다** — `UrlBasedCorsConfigurationSource`가
  맵을 순서대로 훑어 처음 맞는 패턴을 쓰기 때문에, 뒤에 두면 `'[/**]'`가 먼저 잡혀 외부 오리진이 다시 403이 됩니다.
- 백엔드 서비스와 게이트웨이 간 중복 발생할 수 있는 CORS 헤더를 `default-filters`의 `DedupeResponseHeader=Access-Control-Allow-Origin Access-Control-Allow-Credentials, RETAIN_FIRST`로 정리하여 브라우저의 다중 헤더 거부 오류를 방지.

### 4.3 게이트웨이 자체 접속 확인 엔드포인트 (`GET /check`)
게이트웨이가 **라우팅을 거치지 않고 직접** 응답하는 유일한 엔드포인트입니다(`GatewayCheckController`).
허브(`sj-lab-hub`) 첫 화면이 이 응답을 읽어 "API 게이트웨이가 살아 있다"를 표시합니다.

```json
{
  "service": "apigateway-service",
  "status": "UP",
  "message": "[SJ-LAB] API 게이트웨이에 정상적으로 연결되었습니다.",
  "checkedAt": "2026-12-03T12:34:56"
}
```

- **키 이름은 화면이 그대로 읽으므로 바꾸지 마십시오.** `service`는 `spring.application.name`(Eureka 등록명)에서 읽고, `checkedAt`은 ISO-8601 로컬 시각(초 단위)입니다.
- **라우팅보다 먼저 잡히는 근거**: Spring Cloud Gateway의 `RoutePredicateHandlerMapping`은 order가 `1`(`spring.cloud.gateway.handler-mapping.order` 기본값)이고 WebFlux의 `RequestMappingHandlerMapping`은 order가 `0`이므로 컨트롤러가 우선합니다. 추가로 `/check`를 받는 라우트 자체가 없어 `lb://`로 넘어갈 일도 없습니다.
- **CORS 주의**: `globalcors` 설정은 라우팅 핸들러(및 웹소켓용 `SimpleUrlHandlerMapping`)에만 적용되고 `@RestController` 응답에는 붙지 않습니다. 그래서 `ControllerCorsConfig`가 `globalcors`의 `[/**]` 설정을 **그대로 읽어** 컨트롤러에도 입혀 줍니다 — 오리진 목록을 자바 코드에 복사하지 마십시오. 허용 오리진을 바꿀 곳은 `application.yml` 한 곳뿐입니다.
- 허브 dev server(`http://localhost:3000`)에서 이 API를 호출하므로 `[/**]` 블록의 `allowedOrigins`에 해당 주소가 포함되어 있습니다.

### 4.4 Spring WebFlux 기반의 논블로킹(Non-blocking) 파이프라인
Netty 기반의 이벤트 루프 모델을 사용하여 스레드 블로킹 없이 대규모 동시 연결을 최소한의 시스템 리소스로 처리합니다.

---

## 5. 실행 및 개발 환경

### 로컬 빌드 및 실행
```powershell
# Maven 빌드
mvnw.cmd clean package

# 로컬 프로파일 실행 (Eureka: localhost:8761 연동, 포트 8100)
mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local
```

> **주의**: 로컬 환경 구동 시 반드시 `-Dspring-boot.run.profiles=local`을 지정해야 `localhost:8761`의 Eureka 서버와 정상 통신합니다.

> **빌드 시 JDK 주의**: 이 프로젝트는 Java 17 기준이며 Lombok(1.18.x)을 씁니다. JDK 25 등 상위 버전이 기본으로 잡혀 있으면 Lombok 애노테이션 처리가 동작하지 않아 `cannot find symbol: variable log` 류의 컴파일 오류가 납니다. 그때는 `JAVA_HOME`을 JDK 17로 지정해 빌드하십시오.

> **실행 중 재빌드 주의**: 게이트웨이를 `java -jar target\sj-lab-apigateway.jar`로 띄워 둔 채 `package`를 돌리면, 실행 중인 JVM이 해당 jar를 잡고 있어 `spring-boot:repackage`가 `Unable to rename ... to ....jar.original`로 실패합니다. 이때 **`target`의 jar는 의존성이 빠진 상태로 덮어써져 재기동이 불가능**해지므로, 재빌드 전에 실행 중인 프로세스를 먼저 종료하십시오.

### 라우팅 및 CORS 동작 검증
```powershell
# 게이트웨이 자체 확인 (라우팅을 타지 않음)
Invoke-WebRequest -Uri "http://localhost:8100/check" -Headers @{Origin="http://localhost:3000"}

# 백엔드까지의 라우팅 확인
Invoke-WebRequest -Uri "http://localhost:8100/map/admin-area/sido" -Headers @{Origin="http://localhost:4000"}
```
