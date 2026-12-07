# 🛠 트러블슈팅

개발하다 막혔던 문제와 해결 방법을 **문제 1건당 파일 1개**로 기록합니다.
같은 문제를 다른 팀원이 겪었을 때 바로 찾아볼 수 있게 하는 것이 목적입니다.

## 작성 방법

1. 문제를 해결하면 바로 이 폴더에 `YYYY-MM-DD-짧은-제목.md` 파일을 만듭니다. (제목은 영어 소문자와 하이픈 권장, 예: `2026-12-03-jdk-not-installed.md`)
2. 아래 템플릿을 채웁니다. 에러 메시지는 그대로 붙여 넣고, 백엔드는 로그의 traceId도 함께 적습니다.
3. 아래 **전체 목록** 표 맨 아래에 한 줄을 추가합니다.
4. 비밀번호·토큰·`.env` 값은 절대 쓰지 않습니다.
5. 커밋은 `docs: 트러블슈팅 - 제목` 처럼 따로 남깁니다.

## 템플릿

```markdown
# 제목 (한 줄로 무엇이 문제였는지)
- 날짜: / 작성자: / 분야: backend · frontend · git · 환경설정 / 관련 PR·커밋:

## 문제 상황
무엇을 하다가 어떤 일이 생겼는지

## 에러 메시지 · 로그
(그대로 붙여 넣기. 백엔드는 traceId 포함)

## 원인

## 시도한 방법
1. 시도 → 결과

## 해결 방법
(최종 코드나 명령어)

## 배운 점 · 다음에 주의할 것
```

## 전체 목록

| 날짜 | 제목 | 작성자 | 분야 | 링크 |
|---|---|---|---|---|
| 2026-12-03 | 프로젝트 폴더가 같은 이름으로 여러 단계 겹치고 .git이 3개 생김 | 임지연 | git · 환경설정 | [링크](./2026-12-03-nested-project-folders.md) |
| 2026-12-03 | PC에 JDK·Gradle이 없어서 백엔드 빌드를 할 수 없음 | 임지연 | 환경설정 | [링크](./2026-12-03-jdk-not-installed.md) |
| 2026-12-03 | start.spring.io에서 Spring Boot 3.x를 고를 수 없음 (4.x만 지원) | 임지연 | backend · 환경설정 | [링크](./2026-12-03-spring-initializr-boot4-only.md) |
| 2026-12-03 | develop → main PR이 BLOCKED 상태로 merge되지 않음 | 임지연 | git | [링크](./2026-12-03-ruleset-blocks-pr-merge.md) |
| 2026-12-03 | PowerShell로 수정한 build.gradle에 BOM이 붙어 빌드 실패 | 임지연 | backend · 환경설정 | [링크](./2026-12-03-powershell-utf8-bom-gradle.md) |
| 2026-12-03 | Claude Code hook의 한글 안내 메시지가 깨져서 보임 | 임지연 | 환경설정 | [링크](./2026-12-03-hook-korean-message-garbled.md) |
| 2026-12-03 | winget으로 MySQL 8.0.43을 설치하면 다운로드가 404로 실패함 | 임지연 | 환경설정 | [링크](./2026-12-03-winget-mysql-installer-404.md) |
| 2026-12-04 | 정규식 상수를 만들었더니 컴파일 에러 "illegal escape character" | 임지연 | backend | [링크](./2026-12-04-java-regex-illegal-escape.md) |
