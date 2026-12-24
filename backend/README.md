# 🖥 백엔드 (Spring Boot)

Java 17 · Spring Boot 3.5.16 · Gradle 8.14.8 · MySQL 8.0

<br>

## 🚀 실행 방법 (Windows PowerShell)

### 1. `.env` 만들기

```powershell
cd backend
copy .env.example .env
```

`.env`를 열어 값을 채웁니다. DB 비밀번호처럼 팀이 같이 쓰는 값은 **디스코드**에 공유된 값을 넣습니다. `JWT_SECRET`은 로컬 개발용 임시 값이 들어 있어 그대로 써도 됩니다.
`.env`는 절대 커밋하지 않습니다. (`.gitignore`에 이미 들어 있음)

| 키 | 설명 |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | MySQL 접속 정보 (DB 이름 `shop`) |
| `TOKEN_STORE` | `memory`(기본). 개발 중에는 Redis 없이 memory로 사용합니다. Redis는 배포 단계에서 필요할 때 `redis`로 켭니다. 로그인 실패 횟수 저장소도 같이 바뀝니다 |
| `REDIS_HOST`, `REDIS_PORT` | `TOKEN_STORE=redis`일 때만 사용 (개발 중에는 신경 쓰지 않아도 됨) |
| `JWT_SECRET` | 32바이트(영문·숫자 32자) 이상. 비어 있거나 짧으면 서버가 시작되지 않습니다. `.env.example` 값은 로컬 개발용이므로 **배포 시 반드시 변경** |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | 값이 있으면 서버 시작 시 관리자 계정을 한 번 만듭니다 |
| `CORS_ALLOWED_ORIGINS` | (선택) 프론트 주소, 쉼표로 여러 개. 없으면 `http://localhost:5173`. `.env.example`에는 주석으로만 있습니다. 빈 값으로 두면 모든 주소가 막힙니다 |
| `SWAGGER_ENABLED` | (배포 전용) prod 프로필에서 Swagger를 켤지. 기본 `false` |
| `DEV_USER_PASSWORD` | (선택, dev 프로필 전용) 시연용 회원 `user1~3@test.com`의 비밀번호. 영문·숫자 포함 8~20자. 비우면 만들지 않습니다 |

### 2. MySQL 준비

MySQL 8을 설치한 뒤, MySQL에 접속해서 DB를 만듭니다.

```sql
CREATE DATABASE shop DEFAULT CHARACTER SET utf8mb4;
```

테이블은 서버가 시작될 때 자동으로 만들어집니다. (`ddl-auto: update`)

> `orders` 테이블이 이미 있던 DB는 아래를 한 번 실행합니다. `ddl-auto`는 기존 컬럼의 길이를 늘리지 않아서, 안 하면 개인통관고유부호를 넣은 주문이 500으로 실패합니다.
>
> ```sql
> ALTER TABLE orders MODIFY COLUMN customs_code VARCHAR(1024) NULL;
> ```

### 3. 서버 실행

```powershell
.\gradlew.bat bootRun
```

시연용 회원(`user1~3@test.com`)이 필요하면 `.env`에 `DEV_USER_PASSWORD`를 넣고 dev 프로필로 실행합니다: `.\gradlew.bat bootRun --args="--spring.profiles.active=dev"` (없는 회원만 만들고, prod·test에서는 만들지 않음)

### 4. API 확인 (Swagger)

- http://localhost:8080/swagger-ui.html
- 로그인 API로 받은 `accessToken`을 오른쪽 위 **Authorize** 버튼에 넣으면 로그인이 필요한 API도 시험할 수 있습니다.
  - **토큰 값만** 넣습니다 (`eyJhbGciOi...`). Swagger가 `Authorization: Bearer <토큰>`으로 `Bearer `를 붙여 보냅니다. (HTTP bearer 방식)
  - `Bearer eyJ...`처럼 앞에 `Bearer`까지 넣으면 `Bearer Bearer eyJ...`로 보내져 **401 AUTH_003**이 납니다.
  - 자물쇠 표시: 회원가입·로그인·재발급과 공개 조회 API(카테고리·상품·공동구매 조회, 상품 리뷰 목록)는 자물쇠가 없고 토큰 없이 호출됩니다. 공개 조회 API의 자물쇠는 `SwaggerConfig`가 `SecurityConfig`의 공개 GET 경로(`GET_PUBLIC`) 기준으로 한 번에 뺍니다.

### 테스트

```powershell
.\gradlew.bat test          # MySQL·Redis 없이 실행됩니다 (H2 + 메모리 토큰 저장소)
.\gradlew.bat clean build   # 컴파일 + 테스트 + jar 생성
```

<br>

## 📁 패키지 구조와 담당자

```
com.shop
├── global                  공통 (임지연) ─ 수정이 필요하면 먼저 팀장에게 말해 주세요
│   ├── config              SecurityConfig, SwaggerConfig, JpaConfig, QuerydslConfig, RedisConfig
│   ├── jwt                 JwtProvider, JwtAuthenticationFilter, EntryPoint, AccessDeniedHandler, TokenStore
│   ├── response            ApiResponse, PageResponse
│   ├── exception           ErrorCode, CommonErrorCode, CustomException, GlobalExceptionHandler
│   ├── entity              BaseTimeEntity
│   └── log                 MdcTraceIdFilter, LoggingInterceptor, WebMvcConfig
└── domain
    ├── member              회원·인증 (임지연)
    ├── category            카테고리 (박수빈)
    ├── product             상품 (박수빈)
    ├── groupbuy            공동구매 등록·조회 (박수빈)
    ├── review              리뷰 (박수빈)
    ├── cart                장바구니 (박수빈)
    ├── order               주문·공동구매 참여·배송 단계 (신선일)
    └── payment             결제 (신선일)
```

각 도메인 안에는 `controller / service / repository / entity / dto / exception` 패키지를 만들어 씁니다. (`domain/member` 참고)

<br>

## 🧩 공통 규칙 사용법

> 상황별 정리(로그인 회원 꺼내기, URL 권한 요청, 탈퇴 검사, traceId로 로그 찾기)는 [docs/backend-common-guide.md](../docs/backend-common-guide.md),
> 프론트 토큰 처리(재발급 인터셉터, 에러 코드별 화면)는 [docs/frontend-auth-guide.md](../docs/frontend-auth-guide.md)를 보세요.

### 1. 공통 응답 `ApiResponse<T>`

모든 API는 아래 형식으로 응답합니다.

```json
{ "success": true,  "code": "200",        "message": "요청 성공",             "data": { } }
{ "success": false, "code": "MEMBER_001", "message": "이미 가입된 이메일입니다.", "data": null }
```

```java
// 1) 그냥 반환 (HTTP 200)
@GetMapping("/{productId}")
public ApiResponse<ProductResponse> getProduct(@PathVariable Long productId) {
    return ApiResponse.success(productService.getProduct(productId));
}

// 2) 상태 코드를 바꿀 때 (예: 생성 201)
@PostMapping
public ResponseEntity<ApiResponse<Long>> create(@Valid @RequestBody ProductCreateRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(productService.create(request)));
}

// 3) 돌려줄 데이터가 없을 때
return ApiResponse.success();
```

### 2. 페이지 응답 `PageResponse<T>`

필드: `content, page(0부터), size, totalElements, totalPages, hasNext`

```java
Page<Product> page = productRepository.findAll(pageable);
return PageResponse.from(page.map(ProductResponse::from));
```

### 3. 에러 코드: 도메인별 enum 만들기

한 파일을 여러 명이 고치면 merge 충돌이 나므로, **각자 자기 도메인 패키지에** `ErrorCode`를 구현한 enum을 만듭니다.
코드 이름은 `도메인_번호` 형식입니다. (`PRODUCT_001`, `GROUP_BUY_001`, `ORDER_001` …)

```java
package com.shop.domain.product.exception;

@Getter
@RequiredArgsConstructor
public enum ProductErrorCode implements ErrorCode {
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "PRODUCT_001", "상품을 찾을 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
```

**지금 정의된 공통·회원·인증 에러 코드** (설계서 12/03판 + 추가분)

| 코드 | HTTP | 메시지 | 비고 |
|---|---|---|---|
| COMMON_001 | 400 | 입력값이 올바르지 않습니다. | 검증 실패 시 "필드: 메시지" |
| COMMON_002 | 500 | 서버 내부 오류입니다. | |
| COMMON_003 | 404 | 요청한 경로를 찾을 수 없습니다. | |
| COMMON_004 | 405 | 지원하지 않는 HTTP 메서드입니다. | |
| MEMBER_001 | 409 | 이미 가입된 이메일입니다. | |
| MEMBER_002 | 404 | 회원을 찾을 수 없습니다. | 탈퇴 회원 포함 |
| MEMBER_003 | 409 | 이미 사용 중인 닉네임입니다. | |
| MEMBER_004 | 400 | 현재 비밀번호가 일치하지 않습니다. | 12/04 추가 (비밀번호 변경) |
| MEMBER_005 | 400 | 관리자 계정은 탈퇴할 수 없습니다. | 12/07 추가 (회원 탈퇴) |
| AUTH_001 | 401 | 이메일 또는 비밀번호가 일치하지 않습니다. | |
| AUTH_002 | 401 | 토큰이 만료되었습니다. | 프론트는 이 코드일 때 reissue |
| AUTH_003 | 401 | 유효하지 않은 토큰입니다. | 변조·로그아웃·재사용된 토큰 |
| AUTH_004 | 403 | 접근 권한이 없습니다. | |
| AUTH_005 | 401 | 로그인이 필요합니다. | 토큰 없음 |
| AUTH_006 | 429 | 로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요. | 12/07 추가. 같은 이메일+IP로 5번 연속 실패 → 10분 차단 |

### 4. 예외 던지기 `CustomException`

```java
Product product = productRepository.findById(productId)
        .orElseThrow(() -> new CustomException(ProductErrorCode.PRODUCT_NOT_FOUND));
```

`GlobalExceptionHandler`가 자동으로 `ApiResponse` 실패 응답으로 바꿔 줍니다. try-catch로 감쌀 필요가 없습니다.

| 상황 | 응답 |
|---|---|
| `CustomException` | 에러 코드의 HTTP 상태 + 코드 |
| `@Valid` 검증 실패 | 400 `COMMON_001`, 메시지 `"필드명: 이유"` (여러 개면 필드 이름순으로 `" / "` 구분) |
| 잘못된 JSON, 타입 불일치, 필수 파라미터 누락 | 400 `COMMON_001` |
| 없는 URL / 지원하지 않는 메서드 | 404 `COMMON_003` / 405 `COMMON_004` |
| 그 외 모든 예외 | 500 `COMMON_002` (error 로그 기록) |

### 5. 로그인한 회원 꺼내기

```java
@PostMapping
public ApiResponse<Long> order(@AuthenticationPrincipal Long memberId, @Valid @RequestBody OrderRequest request) {
    Member member = memberService.findMember(memberId);   // 엔티티가 필요할 때 (없거나 탈퇴면 MEMBER_002)
    ...
}
```

- 로그인하지 않으면 `memberId`는 `null`입니다. (비회원 허용 URL에서만 생길 수 있음)
- 권한은 `ROLE_USER`, `ROLE_ADMIN` 두 가지입니다.
- 탈퇴(`DELETE /api/members/me`)한 회원은 행이 남아 있지만 이메일·닉네임이 `deleted_{id}@withdrawn.local`, `탈퇴회원_{id}`로 바뀝니다. 주문·리뷰 화면에서 작성자 이름이 `탈퇴회원_…`으로 보이는 것은 정상입니다.
- **탈퇴를 막아야 하는 도메인**(예: 진행 중인 주문)은 `MemberWithdrawalValidator`를 구현해 `@Component`로 등록하세요. 탈퇴 처리 전에 호출되고, `CustomException`을 던지면 탈퇴가 취소됩니다.

```java
@Component
@RequiredArgsConstructor
class OrderWithdrawalValidator implements MemberWithdrawalValidator {
    public void validate(Long memberId) {
        if (orderRepository.existsInProgress(memberId)) throw new CustomException(OrderErrorCode.ORDER_IN_PROGRESS);
    }
}
```

### 6. 생성·수정 시각 `BaseTimeEntity`

```java
@Entity
public class Product extends BaseTimeEntity {   // created_at, updated_at 자동 기록
```

### 7. 엔티티 · DTO · 테이블 규칙

- 엔티티는 setter 없이, 기본 생성자 `protected` + 정적 팩토리 메서드(`Member.createUser(...)`)로 만들고, 값 변경은 의미 있는 메서드(`updateProfile`, `withdraw`)로 합니다.
- DTO는 `record`로 만듭니다.
- 테이블·컬럼은 snake_case, 테이블 이름은 단수형입니다. 단 주문 테이블은 예약어를 피해 `orders`로 합니다.
- Java 17 문법만 씁니다. (switch 패턴 매칭 같은 Java 21 문법 금지)
- QueryDSL: `JPAQueryFactory`를 주입받아 씁니다. Q클래스는 빌드하면 `build/generated/sources/annotationProcessor/java/main`에 생깁니다. VSCode에서 Q클래스를 못 찾으면 `.\gradlew.bat compileJava` 후 `Java: Clean Java Language Server Workspace`를 실행하세요.

### 8. 공개 URL(비회원 허용) 추가 요청

지금 비회원이 호출할 수 있는 URL은 아래와 같습니다. 나머지는 모두 로그인이 필요합니다.

| 대상 | 규칙 |
|---|---|
| `/api/auth/signup`, `/api/auth/login`, `/api/auth/reissue` | 누구나 |
| Swagger, `/error` | 누구나 |
| `GET /api/categories`, `GET /api/products/**`(상품 리뷰 목록 포함), `GET /api/group-buys/**` | 누구나 (조회만) |
| `/api/admin/**` | ADMIN |
| `/api/reviews/**` (리뷰 작성·수정·삭제) | USER (ADMIN은 403). 수정·삭제는 작성자만 (리뷰 서비스에서 확인) |
| 그 외 전부 (장바구니·주문·결제·내 정보·로그아웃) | 로그인 (USER·ADMIN) |

API별 실제 권한은 `SecurityAccessTest`가 확인합니다. 새 API를 만들면 그 테스트 목록에도 한 줄 추가해 주세요.

`SecurityConfig`는 직접 고치지 말고, **URL과 HTTP 메서드, 이유**를 적어 팀장에게 디스코드로 요청해 주세요.

### 9. Swagger 문서 작성 팁

- 공개 API(토큰 없이 호출)에는 `@SecurityRequirements`(빈 값)를 붙이면 Swagger UI에서 자물쇠 표시가 빠집니다.
- 에러 응답은 `@ApiResponses`에 HTTP 상태별로 **어떤 code가 오는지** description에 적습니다. 예시는 `AuthController`, `MemberController`를 보세요.
  우리 응답 클래스 이름도 `ApiResponse`라서, Swagger 어노테이션은 `@io.swagger.v3.oas.annotations.responses.ApiResponse`처럼 전체 이름으로 씁니다.

<br>

## 🌿 브랜치 규칙

- `main`: 발표·제출용입니다. `develop`에서만 머지합니다.
- `develop`: 개발 통합 브랜치입니다. **PR 대상은 `develop`입니다.**
- 각자 **자기 이름 브랜치**에서만 작업합니다. 작업마다 새 브랜치를 만들지 않습니다.

| 이름 | 브랜치 |
|---|---|
| 임지연 | `jiyeon` |
| 한아름 | `testest` |
| 박수빈 | `subin` |
| 신선일 | `test` |
| 갈휘진 | `hwijin` |

```powershell
git fetch origin
git checkout 내브랜치
git merge origin/develop     # 작업 전에 develop 최신 내용 반영
# ... 작업 · 커밋 ...
git push origin 내브랜치      # 그다음 GitHub에서 develop으로 PR (리뷰 1명 이상 승인 후 팀장이 merge)
```

PR이 merge되면 다시 `git merge origin/develop`을 하고 다음 작업을 시작합니다. 다른 사람 브랜치에는 커밋·push하지 않습니다.

<br>

## ✏️ 커밋 규칙

`타입: 작업 내용` 형식입니다. 타입은 [CONTRIBUTING.md](../CONTRIBUTING.md)와 같습니다.

`feat` 기능 · `fix` 버그 · `docs` 문서 · `style` 포맷 · `refactor` 리팩토링 · `test` 테스트 · `chore` 설정

<br>

## 🔐 비밀 정보 규칙

- `.env`는 커밋하지 않습니다. 새로 필요한 값이 생기면 `.env.example`에 **키 이름과 주석만** 추가합니다.
- DB 비밀번호 등 실제 값은 디스코드로 공유합니다. 코드, 문서, 개발일지에 쓰지 않습니다.
- `.env.example`의 `JWT_SECRET`은 로컬 개발용 임시 값입니다. 배포 환경에서는 반드시 새 값(32바이트 이상)으로 바꿉니다.

<br>

## 🚢 배포 전 체크리스트

배포 서버에는 `.env.example`이나 개발용 `.env`를 복사하지 않습니다. 아래 값은 **배포 서버의 환경변수**로 넣습니다.

- [ ] **`JWT_SECRET`을 새 키로 설정**
  - `.env.example`의 값은 GitHub에 공개된 개발용이라, 그대로 쓰면 누구나 토큰을 위조할 수 있습니다.
  - 32바이트 이상의 무작위 값을 새로 만듭니다. (아래 명령은 48바이트 → Base64 64자) 예 (PowerShell): `$b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)`
  - 서버가 여러 대면 **모든 서버에 같은 키**를 넣습니다. 다르면 한 서버에서 받은 토큰이 다른 서버에서 거부됩니다.
  - 키를 바꾸면 **이미 발급된 토큰이 모두 무효**가 되어 전원 다시 로그인해야 합니다. 바꿀 때는 미리 공지합니다.
- [ ] **`JWT_SECRET`이 없으면 서버가 시작되지 않는지 확인**
  - prod 프로필에서는 `JWT_SECRET`에 기본값을 두지 않습니다.
  - `application-prod.yml`은 `${JWT_SECRET}`(기본값 없음)이라 환경변수가 없으면 시작되지 않습니다. 값이 있어도 32바이트보다 짧으면 `JwtProvider`가 시작할 때 에러를 냅니다.
  - prod 프로필에서 `JWT_SECRET`이 `.env.example`의 개발용 키와 같으면 서버가 시작되지 않습니다. (`DevJwtSecretGuard`, 해시로 비교)
- [ ] **`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 배포용 값으로 설정**: root 대신 `shop` DB 권한만 있는 계정을 씁니다. `DB_URL`에 **`serverTimezone=Asia/Seoul`**을 꼭 넣습니다. (예: `.env.example`의 `DB_URL` 형식)
- [ ] **`CUSTOMS_CODE_PUBLIC_KEY`를 운영용 RSA 공개키로 설정** (개인통관고유부호 암호화)
  - 2048비트 이상 공개키를 Base64 한 줄로 넣습니다. 없거나 저장소의 개발·테스트용 키면 서버가 시작되지 않습니다.
  - 개인키는 서버에 두지 않고 따로 보관합니다. 잃어버리면 저장한 원문을 다시 읽을 수 없습니다.
  - 키는 서버 밖에서 만들고, 화면에 출력하지 않고 파일로 저장합니다.
    ```bash
    umask 077
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out customs-private.pem
    openssl pkey -in customs-private.pem -pubout -outform DER | openssl base64 -A > customs-public.b64
    openssl pkcs8 -topk8 -nocrypt -in customs-private.pem -outform DER | openssl base64 -A > customs-private.b64
    ```
- [ ] **서버 시간은 한국 시간(Asia/Seoul)으로 고정됩니다** (`ServerTimeZone`)
  - 배포 서버·컨테이너가 UTC여도 앱이 시작할 때 JVM 기본 시간대를 Asia/Seoul로 바꿉니다. 따로 `-Duser.timezone`을 줄 필요는 없습니다.
  - JVM 기본 시간대, 주입받은 `Clock`(`LocalDateTime.now(clock)`), DB 저장(`hibernate.jdbc.time_zone`), JSON(`spring.jackson.time-zone`)이 모두 한국 시각입니다.
  - 확인: 서버 로그의 시각이 한국 시각인지 봅니다.
- [ ] **`ADMIN_EMAIL`, `ADMIN_PASSWORD`를 배포용 값으로 설정**: 로컬과 다른 값을 쓰고, 비밀번호는 회원 규칙(영문·숫자 포함 8~20자)을 따릅니다.
- [ ] **`SPRING_PROFILES_ACTIVE=prod`로 실행**: `application-prod.yml`이 켜지고, `DB_URL`·`DB_USERNAME`·`DB_PASSWORD`·`JWT_SECRET`·`CORS_ALLOWED_ORIGINS`가 없으면 서버가 시작되지 않습니다.
- [ ] **`CORS_ALLOWED_ORIGINS`에 실제 프론트 주소만** 넣습니다. (예: `https://shop.example.com`, `*` 불가)
- [ ] **Swagger는 꺼 둡니다**: prod에서는 `SWAGGER_ENABLED`를 넣지 않으면 꺼집니다. 필요할 때만 `true`.
- [ ] 배포용 실제 값은 저장소·문서에 쓰지 않고, 배포 담당자만 관리합니다.
