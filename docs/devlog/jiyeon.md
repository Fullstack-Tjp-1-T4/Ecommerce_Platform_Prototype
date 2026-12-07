# 📓 임지연 개발일지

> 최신 날짜가 맨 위에 오도록 이 줄 아래에 추가합니다. 템플릿은 [README](./README.md)를 참고하세요.

## 2026-12-07 (월)
### 오늘 한 일
- **배포 전 체크리스트**: `backend/README.md`에 추가했다. `JWT_SECRET`은 새 키(서버 여러 대면 같은 키, 바꾸면 기존 토큰 무효), 기본값 없이 없으면 서버 시작 실패, DB·관리자 계정 값은 배포용으로 설정.
- 개발일지 파일을 `docs/devlog/jiyeon.md`로 정리했다.

### 관련 이슈 · PR · 커밋
- 69abcbe 배포 전 체크리스트

### 막힌 점
- MySQL `bootRun`이 `Access denied (using password: NO)`로 실패. `backend/.env` 저장 확인 필요 (미해결)

## 2026-12-04 (금)
### 오늘 한 일
- **설계서(12/03판) 대비 점검**: 회원·인증 범위를 비교했다. 설계와 다른 동작은 없었고, 비밀번호 변경 API·입력값 규칙·테스트·Swagger 설명이 부족했다.
- **비밀번호 변경 API**: `PATCH /api/members/me/password`. 현재 비밀번호가 틀리면 `MEMBER_004`(400, 새 에러 코드). 바꾸면 Refresh Token을 지워서 다른 기기는 다시 로그인해야 한다.
- **입력값 검증**
  - 비밀번호: 영문과 숫자를 포함해 공백 없이 8~20자 (회원가입·비밀번호 변경)
  - 전화번호: `010-1234-5678` 또는 `01012345678`
  - 빈 비밀번호일 때 메시지가 두 개 나오던 것을 하나로 정리 (`@NotBlank` → `@NotNull` + `@Pattern`)
- **테스트 추가 (13개 → 42개)**
  - Mockito 단위 테스트: `AuthService`(가입·로그인·재발급 rotation·로그아웃), `MemberService`(조회·수정·비밀번호 변경)
  - MockMvc: 만료 토큰 `AUTH_002`, 다른 키로 서명·payload 변조 `AUTH_003`, Refresh와 Access를 바꿔 쓰면 `AUTH_003`, 탈퇴 회원 로그인·재발급 차단, `PATCH /me`에 email·role·password를 보내도 바뀌지 않음
- **Swagger**: API마다 상태별 에러 코드 설명(`@ApiResponses`)을 달고, 회원가입·로그인·재발급의 자물쇠 표시를 뺐다(`@SecurityRequirements`). `/v3/api-docs` 검사 테스트도 추가했다.
- **문서**: `backend/README`에 에러 코드 표와 Swagger 작성 팁을 추가했다. 개발일지 파일 이름을 `jiyeon.md`로 바꿨다.
- **결정**
  - 탈퇴 회원의 Access Token은 지금처럼 둔다. 탈퇴 API를 만들 때 블랙리스트에 넣는다.
  - `/api/reviews/**`는 설계대로 USER만 허용한다. (ADMIN은 403)

### 관련 이슈 · PR · 커밋
- d2cc66f 비밀번호 변경 API · 4a5908c 입력값 검증 · ad7322a 단위·토큰 예외 테스트 · 1677ba6 Swagger 정리

### 배운 점
- Java 문자열에 정규식을 넣을 때는 `\d`를 `\\d`로 써야 한다. ([트러블슈팅](../troubleshooting/2026-12-04-java-regex-illegal-escape.md))
- JWT payload는 서명만 되어 있고 암호화가 아니다. role을 바꿔 다시 인코딩해도 서명이 맞지 않아 거부되는 것을 테스트로 확인했다.
- 우리 응답 클래스와 Swagger 어노테이션 이름이 둘 다 `ApiResponse`라서, Swagger 쪽은 전체 이름으로 써야 한다.

### 막힌 점 (해결했으면 트러블슈팅 링크)
- MySQL로 `bootRun` → `Access denied for user 'root'@'localhost' (using password: NO)`. `backend/.env`가 저장되지 않은 것으로 보여 확인 중 (미해결)
- MySQL Installer winget 다운로드 404 → [해결](../troubleshooting/2026-12-03-winget-mysql-installer-404.md)

### 내일 할 일
- `.env` 저장 후 MySQL로 `bootRun` → 테이블 생성 → 관리자 생성 → Swagger 확인
- `jiyeon` → develop PR (팀장 승인 후)
- 회원 탈퇴 API: `DELETE /api/members/me` (비밀번호 확인 + Access Token 블랙리스트 + Refresh Token 삭제)
- 팀 공유: 비밀번호 규칙 변경(프론트B 회원가입 안내 문구), 테스트 DB 방식, FileStorageService 위치

## 2026-12-03 (목)
### 오늘 한 일
- **폴더 정리**: 같은 이름으로 4단계 겹친 폴더와 `.git` 3개를 정리했다. 팀 저장소를 깨끗하게 클론한 `.git`을 루트로 복사하고, 나머지는 `_to_delete\`로 옮겼다. (PR 머지 후 직접 삭제 예정)
- **JDK 17 설치**: Temurin 17.0.21을 winget으로 설치했다. Gradle은 wrapper(8.14.8)로 쓴다.
- **라벨 생성**: `feature`, `frontend`, `backend`, `payment`, `docs` (`bug`는 원래 있었음)
- **Spring Boot 3.5 결정**: start.spring.io가 4.x만 지원해서 Boot 3.5.16 + springdoc 2.8.17로 맞췄다.
- **연습 파일 정리**: `test_subin.txt` 삭제 PR #8(jiyeon → develop), #9(develop → main) 머지. 기본 브랜치를 develop으로 바꿨다.
- **브랜치 방식 결정**: 각자 이름 브랜치(jiyeon/testest/subin/test/hwijin)에서 작업 → develop으로 PR → 팀장이 merge. 새 브랜치는 만들지 않는다. (CONTRIBUTING 반영)
- **백엔드 초기 세팅** (`jiyeon` 브랜치, 이슈 #7)
  - 공통: `ApiResponse`, `PageResponse`, `ErrorCode` 인터페이스 + 도메인별 enum, `CustomException`, `GlobalExceptionHandler`, `BaseTimeEntity`
  - 보안: JWT(Access 30분·Refresh 14일, HS256), `TokenStore`(memory 기본 / redis), 블랙리스트 로그아웃, CORS, 접근 규칙
  - 회원: 회원가입·로그인·재발급·로그아웃·내 정보 조회/수정·관리자 회원 목록, 관리자 자동 생성
  - 로그: traceId(MDC, `X-Trace-Id`), 요청/응답 로그, 날짜별·ERROR 파일
  - QueryDSL 5.1.0 설정 (`QMember` 생성 확인), Swagger
  - `.gitattributes`(줄바꿈 통일), `.editorconfig`(UTF-8·LF·들여쓰기)
  - `.env.example`의 `JWT_SECRET`에 로컬 개발용 임시 값을 넣었다. (배포 시 반드시 변경)
- **GitHub 설정**: 백엔드 CI(`backend-ci`), CODEOWNERS(폴더별 리뷰어 자동 지정)
  - `backend-ci`를 ruleset 필수 검사로 지정한 뒤, develop·main 대상 **모든 PR**에서 테스트하도록 바꿨다. (백엔드 변경 여부 확인 단계 제거)
  - 액션 버전 업데이트: checkout v7, setup-java v6, upload-artifact v7. Gradle 캐시는 `gradle/actions` 대신 setup-java의 `cache: gradle`을 쓴다. (`gradle/actions` v6부터 캐시 기능이 별도 약관을 따르기 때문)
- **Docker 제거**: 팀이 Docker를 쓰지 않아서 `docker-compose.yml`을 지웠다. DB는 MySQL 8 설치 → `CREATE DATABASE shop DEFAULT CHARACTER SET utf8mb4;` 하나로 정리했다. 개발 중에는 Redis 없이 `TOKEN_STORE=memory`로 쓰고, Redis는 배포 단계에서 필요할 때 켠다. (`RedisTokenStore` 코드는 유지)
- **테스트 결과**: `.\gradlew.bat clean build` 성공, 테스트 13개 모두 통과 (통합 9 + 컨텍스트·QueryDSL 2 + 토큰 저장소 2). MySQL·Redis 없이 실행된다.
- **범위 변경**: 팀 공용 Claude Code 설정(CLAUDE.md, `.claude/` 권한·hook·명령)을 만들었다가, Claude Code 규칙은 각자 관리하기로 해서 저장소에서 뺐다. CI·CODEOWNERS·`.editorconfig`는 팀 공용이라 유지했다.

### 관련 이슈 · PR · 커밋
- 이슈 #7, PR #8, #9
- 6457aba 프로젝트 초기 세팅 · a1d4e9a 공통 응답·예외·로그 · dee1b31 JWT 인증·회원 · 2be0ca9 통합 테스트
- fdc3fe6 CI·CODEOWNERS · 40a0c80 README · 41aa51b 개발일지·트러블슈팅 템플릿

### 배운 점
- 클론한 폴더 안에서 다시 클론하면 폴더가 겹친다. 클론 후 `git remote -v`로 origin을 확인한다.
- JDK를 설치하면 터미널을 다시 켜야 `JAVA_HOME`이 적용된다.
- ruleset 대상이 `~DEFAULT_BRANCH`이면 기본 브랜치를 바꿀 때 보호 대상도 바뀐다. "Restrict updates"는 PR merge도 막는다.
- Windows에서는 `gradlew`의 실행 권한을 `git update-index --chmod=+x`로 직접 넣어야 Mac·Linux에서 실행된다.

### 막힌 점 (해결했으면 트러블슈팅 링크)
- 폴더 중첩 → [해결](../troubleshooting/2026-12-03-nested-project-folders.md)
- JDK·Gradle 없음 → [해결](../troubleshooting/2026-12-03-jdk-not-installed.md)
- start.spring.io 4.x만 지원 → [해결](../troubleshooting/2026-12-03-spring-initializr-boot4-only.md)
- develop → main PR BLOCKED → [해결](../troubleshooting/2026-12-03-ruleset-blocks-pr-merge.md)
- build.gradle BOM → [해결](../troubleshooting/2026-12-03-powershell-utf8-bom-gradle.md)
- hook 한글 메시지 깨짐 → [해결](../troubleshooting/2026-12-03-hook-korean-message-garbled.md) (hook은 이후 제거)

### 내일 할 일
- `jiyeon` push → develop 대상 PR 올리기 (Closes #7), CI 첫 실행 확인
- ruleset에 필수 상태 검사(`backend-ci`) 추가 검토
- MySQL에서 `bootRun` → Swagger로 회원가입 → 로그인 → `/me` 확인
- 팀원 공지: 클론, `.env` 설정, 각자 브랜치 최신화 방법, 공통 규칙
