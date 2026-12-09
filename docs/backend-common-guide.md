# 🧰 백엔드 공통 기능 사용 안내 (백엔드 팀원용)

> 작성: 임지연(백엔드A, 회원·인증·보안·공통) · 기준: 2026-12-07 develop
> 코드 예시가 자세히 있는 부분은 [backend/README](../backend/README.md)에 있고, 여기서는 **어떤 상황에 무엇을 쓰는지**와 README에 없는 내용을 정리합니다.
> 공통 코드(`com.shop.global`)나 `SecurityConfig`를 바꿔야 하면 직접 고치지 말고 디스코드로 임지연에게 요청해 주세요.

## 목차
1. [로그인한 회원 꺼내기](#1-로그인한-회원-꺼내기)
2. [에러 코드 만들고 예외 던지기](#2-에러-코드-만들고-예외-던지기)
3. [응답 형식 ApiResponse · PageResponse](#3-응답-형식-apiresponse--pageresponse)
4. [공개 URL · ADMIN URL 등록](#4-공개-url--admin-url-등록)
5. [회원 탈퇴 막기 MemberWithdrawalValidator](#5-회원-탈퇴-막기-memberwithdrawalvalidator)
6. [공통·회원·인증 에러 코드](#6-공통회원인증-에러-코드)
7. [traceId로 로그 찾기](#7-traceid로-로그-찾기)
8. [테스트에서 토큰 만들기](#8-테스트에서-토큰-만들기)
9. [현재 시각과 시간대: Clock](#9-현재-시각과-시간대-clock)

---

## 1. 로그인한 회원 꺼내기

```java
@PostMapping
public ApiResponse<Long> createOrder(@AuthenticationPrincipal Long memberId, @Valid @RequestBody OrderCreateRequest request) {
    return ApiResponse.success(orderService.create(memberId, request));
}
```

| 상황 | 쓰는 것 |
|---|---|
| 회원 ID만 필요 (저장할 때 FK 등) | `@AuthenticationPrincipal Long memberId` |
| 회원 엔티티가 필요 | `memberService.findMember(memberId)` |
| 비회원도 호출하는 URL | `memberId`가 `null`일 수 있으니 null 확인 |

- `findMember`는 **없는 회원이거나 탈퇴한 회원이면 `MEMBER_002`(404)** 를 던집니다. 따로 `isDeleted()`를 확인할 필요가 없습니다.
- 탈퇴 회원의 행은 남아 있어서 주문·리뷰의 FK는 깨지지 않습니다. 대신 이메일·닉네임이 `deleted_{id}@withdrawn.local`, `탈퇴회원_{id}`로 바뀝니다. 화면에 `탈퇴회원_12`처럼 보이는 것은 정상입니다.
- `memberRepository`를 다른 도메인에서 직접 쓰지 말고 `MemberService`를 통해 주세요. (탈퇴 회원 처리가 한곳에 모이도록)
- 권한 확인이 필요하면 URL 규칙(4번)을 쓰고, 코드 안에서 role을 꺼내 비교하지 않습니다.

## 2. 에러 코드 만들고 예외 던지기

자세한 예시: [README 3. 에러 코드](../backend/README.md#3-에러-코드-도메인별-enum-만들기) · [README 4. 예외 던지기](../backend/README.md#4-예외-던지기-customexception)

1. 자기 도메인의 `exception` 패키지에 `ErrorCode`를 구현한 enum을 만듭니다. (`OrderErrorCode` 등, 코드 이름은 `ORDER_001` 형식)
2. 서비스에서 `throw new CustomException(OrderErrorCode.ORDER_NOT_FOUND);`
3. `GlobalExceptionHandler`가 `{ success:false, code, message, data:null }`로 바꿔 줍니다. try-catch는 필요 없습니다.

HTTP 상태 고르는 기준

| 상태 | 언제 |
|---|---|
| 400 | 요청 값은 형식상 맞지만 규칙 위반 (재고 초과, 기간 오류 등) |
| 403 | 로그인했지만 **남의 것**을 바꾸려 함 (본인 리뷰·장바구니가 아님) |
| 404 | 대상이 없음 |
| 409 | 중복 (이미 리뷰 작성, 이미 참여) |

- 예상하지 못한 예외는 500 `COMMON_002`로 바뀌고, 응답에는 **예외 이름·SQL·스택트레이스가 나가지 않습니다.** 원인은 서버 로그(7번)에서 찾습니다.
- `CustomException`의 메시지는 사용자에게 그대로 보입니다. 내부 정보(SQL, ID 목록 등)를 넣지 마세요.

## 3. 응답 형식 ApiResponse · PageResponse

자세한 예시: [README 1. 공통 응답](../backend/README.md#1-공통-응답-apiresponset) · [README 2. 페이지 응답](../backend/README.md#2-페이지-응답-pageresponset)

| 상황 | 반환 |
|---|---|
| 조회·수정 (200) | `ApiResponse.success(data)` |
| 생성 (201) | `ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(id))` |
| 돌려줄 데이터 없음 | `ApiResponse.success()` |
| 목록 | `ApiResponse.success(PageResponse.from(page.map(XxxResponse::from)))` |

- 엔티티를 그대로 응답하지 말고 `record` DTO로 바꿔서 응답합니다. (비밀번호 등 노출 방지)
- 페이지 크기는 서비스마다 상한을 두는 것을 권장합니다. 예: 관리자 회원 목록은 `size` 최대 50 (`AdminMemberController`)
- `Pageable`의 `sort` 파라미터를 그대로 받으면, 없는 필드 이름이 들어왔을 때 500이 납니다. 정렬은 서버에서 정해 주는 것을 권장합니다.

## 4. 공개 URL · ADMIN URL 등록

지금 규칙 (`global/config/SecurityConfig.java`의 `filterChain`)

| URL | 권한 |
|---|---|
| `/api/auth/signup`, `/api/auth/login`, `/api/auth/reissue` | 누구나 |
| `GET /api/categories`, `GET /api/products/**`(상품 리뷰 목록 포함), `GET /api/group-buys/**` | 누구나 (조회만) |
| `/api/admin/**` | ADMIN |
| `/api/reviews/**` | USER (ADMIN은 403). 수정·삭제는 작성자만 (리뷰 서비스에서 확인) |
| 그 외 전부 (장바구니·주문·결제 등) | 로그인 필요 (USER·ADMIN 모두) |

- 리뷰 작성은 설계서 7장 기준 USER 전용입니다.
- API별 권한은 `global/config/SecurityAccessTest`가 확인합니다. 새 API를 만들면 목록에 한 줄 추가해 주세요.

- **관리자 API**는 URL을 `/api/admin/...`으로 시작하게 만들면 **설정을 바꾸지 않아도** ADMIN만 호출됩니다. (예: `AdminGroupBuyController`의 `/api/admin/group-buys`)
- **비회원 공개 URL**이나 **USER만 허용** 같은 새 규칙이 필요하면 `SecurityConfig`를 직접 고치지 말고, 디스코드로 임지연에게 아래 3가지를 보내 주세요.
  1. HTTP 메서드 + URL (예: `GET /api/categories/**`)
  2. 누가 호출하는지 (비회원 / USER만 / ADMIN만)
  3. 이유
- 반영하면 [README 8. 공개 URL](../backend/README.md#8-공개-url비회원-허용-추가-요청) 표도 같이 고칩니다.
- 에러 응답은 자동입니다: 토큰 없음 401 `AUTH_005`, 만료 401 `AUTH_002`, 잘못된 토큰 401 `AUTH_003`, 권한 없음 403 `AUTH_004`.

## 5. 회원 탈퇴 막기 MemberWithdrawalValidator

"진행 중인 주문이 있으면 탈퇴 불가"처럼 **다른 도메인 상태 때문에 탈퇴를 막아야 할 때** 씁니다. (백엔드C 주문 연동 예정)

```java
package com.shop.domain.order.service;

@Component
@RequiredArgsConstructor
public class OrderWithdrawalValidator implements MemberWithdrawalValidator {

    private final OrderRepository orderRepository;

    @Override
    public void validate(Long memberId) {
        if (orderRepository.existsInProgressByMemberId(memberId)) {   // 메서드 이름은 예시
            throw new CustomException(OrderErrorCode.ORDER_IN_PROGRESS);
        }
    }
}
```

- 자기 패키지에 `@Component`로 만들기만 하면 됩니다. member 코드는 고치지 않아도 `MemberService.withdraw()`가 자동으로 호출합니다.
- 비밀번호 확인 → 관리자 확인 → **validator 전부** → 탈퇴 처리 순서입니다. 예외를 던지면 회원 정보와 토큰이 하나도 바뀌지 않습니다. (테스트: `MemberWithdrawalIntegrationTest`)
- validator 안에서는 **조회만** 하세요. 다른 데이터를 바꾸면 탈퇴 순서가 꼬일 수 있습니다.
- 에러 코드는 자기 도메인 enum에 만들고, 프론트에 코드와 문구를 알려 주세요. (프론트는 탈퇴 화면에서 그 메시지를 그대로 보여 줍니다)

## 6. 공통·회원·인증 에러 코드

전체 표: [README 에러 코드 표](../backend/README.md#3-에러-코드-도메인별-enum-만들기)

12/07에 추가된 것

| 코드 | HTTP | 메시지 | 언제 |
|---|---|---|---|
| MEMBER_005 | 400 | 관리자 계정은 탈퇴할 수 없습니다. | 회원 탈퇴 |
| AUTH_006 | 429 | 로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요. | 같은 이메일+IP로 5번 연속 로그인 실패 → 10분 차단 (다른 IP는 영향 없음) |

다른 도메인 코드(CATEGORY·PRODUCT·GROUP_BUY·CART·REVIEW·ORDER·PAYMENT)는 각 도메인 `exception` 패키지와 Swagger에서 확인합니다.

## 7. traceId로 로그 찾기

- 요청마다 8자리 traceId가 만들어지고, **모든 응답 헤더 `X-Trace-Id`**(에러 포함)와 **그 요청의 모든 로그 줄**에 같은 값이 들어갑니다.
- 로그 형식: `2026-12-07 14:38:11.856 INFO  [a1b2c3d4] [http-nio-8080-exec-1] c.s.g.l.LoggingInterceptor - [REQ] GET /api/products`
- 파일 위치 (`backend/` 기준, 커밋 안 됨)
  - `logs/app.2026-12-07.log`: 전체 (14일 보관)
  - `logs/error.2026-12-07.log`: ERROR만 (30일 보관). 500 에러의 스택트레이스는 여기에 있습니다.

```powershell
# backend 폴더에서: 프론트가 알려 준 traceId로 그 요청의 로그만 보기
Select-String -Path logs\app.*.log -Pattern "\[a1b2c3d4\]"
# 오늘 500 에러만 보기
Get-Content logs\error.$(Get-Date -Format yyyy-MM-dd).log
```

- Swagger로 테스트할 때도 응답 헤더에서 `x-trace-id`를 볼 수 있습니다.
- 로그에 `password=…`, `token=…`, `Authorization: Bearer …`, JWT 모양 문자열이 들어가면 자동으로 `****`로 가려집니다. (`MaskingMessageConverter`) 그래도 **요청 DTO를 통째로 로그에 남기지 마세요.**

## 8. 테스트에서 토큰 만들기

통합 테스트에서 로그인 API를 거치지 않고 토큰이 필요하면 `JwtProvider`를 주입받아 만듭니다.

```java
@Autowired JwtProvider jwtProvider;

String userToken = jwtProvider.createAccessToken(memberId, Role.USER);
mockMvc.perform(get("/api/cart-items").header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken));
```

- 테스트는 `@ActiveProfiles("test")`로 H2 + 메모리 토큰 저장소를 씁니다. MySQL·Redis가 없어도 됩니다.
- 메모리 토큰 저장소와 로그인 실패 기록은 **테스트 메서드가 끝날 때마다 자동으로 비워집니다** (`support/InMemoryStoreCleanupListener`). 그래서 테스트끼리 로그인 실패 횟수(한도 5번)나 로그아웃 기록이 섞이지 않습니다. 따로 비우는 코드는 필요 없습니다.
- 예시: `AdminMemberIntegrationTest`, `MemberWithdrawalIntegrationTest`

## 9. 현재 시각과 시간대: Clock

**서버 시간은 한국 시간(Asia/Seoul)으로 고정**돼 있습니다 (`global/config/ServerTimeZone`).
- 배포 서버나 CI가 UTC여도 앱이 시작할 때 JVM 기본 시간대를 Asia/Seoul로 바꿉니다. `main()`과 테스트(`@SpringBootTest`) 모두 적용됩니다.
- DB(`hibernate.jdbc.time_zone`, `DB_URL`의 `serverTimezone`)와 JSON(`spring.jackson.time-zone`)도 Asia/Seoul입니다.

**현재 시각은 모두 주입받은 `Clock`으로 구합니다 (`LocalDateTime.now(clock)`).**

```java
@Service
@RequiredArgsConstructor
public class SomeService {
    private final Clock clock; // ClockConfig: Clock.system(Asia/Seoul)

    public void doSomething() {
        LocalDateTime now = LocalDateTime.now(clock);
        ...
    }
}
```

- 이유: 테스트에서 시간을 움직일 수 있습니다 (`TestClockConfig`의 `MutableClock.advance()`). Clock 없이 시스템 시각을 읽으면 테스트 시계와 서버 시각이 어긋나 기간 검사가 엇갈립니다.
- 테스트: `@Import(TestClockConfig.class)` 후 `MutableClock`을 주입받습니다. 시계는 고정된 날짜에서 시작하므로 테스트 데이터 시각은 `LocalDateTime.now(clock)` 기준으로 만듭니다.
- 시간대 확인 테스트: `ServerTimeZoneTest`, `ServerTimeZoneIntegrationTest` (`./gradlew test -Duser.timezone=UTC`로 돌려도 통과)
