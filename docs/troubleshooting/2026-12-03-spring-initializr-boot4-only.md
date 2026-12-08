# start.spring.io에서 Spring Boot 3.x를 고를 수 없음 (4.x만 지원)
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: backend · 환경설정 / 관련 PR·커밋: 6457aba

## 문제 상황
지시서에는 Spring Boot 3.3.x로 되어 있었는데, 최신 3.5.x로 올리기로 정했다. 그런데 start.spring.io(Spring Initializr)에서 프로젝트를 만들려고 보니 Boot 4.x 버전만 선택할 수 있었다.
또 Boot 버전을 올리면 Swagger(springdoc) 버전도 맞춰야 했다.

## 에러 메시지 · 로그
```
start.spring.io 선택 가능한 Boot 버전: 4.2.0, 4.1.3, 4.0.10 (+ SNAPSHOT)
→ 3.5.x 없음
```

## 원인
- start.spring.io는 지원 기간이 남은 최신 버전만 보여 준다. 3.x는 목록에서 빠졌다.
- springdoc 2.6.0은 Boot 3.3용이다. Boot 3.5에서는 springdoc 2.8.x를 써야 한다.

## 시도한 방법
1. Maven Central에서 최신 버전 확인 → Spring Boot 3.5.16, springdoc-openapi 2.8.17 (2.8.17은 Boot 3.5.13 기준으로 빌드됨)
2. start.spring.io에서 4.0.10 프로젝트를 받아 **Gradle Wrapper 파일만** 가져옴 → wrapper가 Gradle 9.9.3으로 되어 있음
3. Boot 3.5와 확실히 호환되는 Gradle 8.14.8로 고정 → 배포 파일이 실제로 받아지는지 확인(HTTP 200)
4. `gradle-wrapper.properties`만 바꾼 뒤 `.\gradlew.bat wrapper --gradle-version 8.14.8`로 wrapper 스크립트·jar도 8.14.8 것으로 다시 만듦
   → 실행 중 `The system cannot find the batch label specified - exitWithErrorLevel` 메시지가 나옴. 실행 중인 `gradlew.bat`을 wrapper 작업이 덮어써서 생기는 메시지이고, 결과 파일은 정상이었다 (`.\gradlew.bat --version` → Gradle 8.14.8, exit 0)

## 해결 방법
`build.gradle`은 직접 작성했다.

```groovy
plugins {
    id 'org.springframework.boot' version '3.5.16'
    id 'io.spring.dependency-management' version '1.1.7'
}
ext {
    jjwtVersion = '0.12.6'
    springdocVersion = '2.8.17'   // Spring Boot 3.5.x 호환
    querydslVersion = '5.1.0'
}
```

```
# backend/gradle/wrapper/gradle-wrapper.properties
distributionUrl=https\://services.gradle.org/distributions/gradle-8.14.8-bin.zip
```

`.\gradlew.bat clean build` 성공, 테스트 13개 모두 통과.

## 배운 점 · 다음에 주의할 것
- 라이브러리 버전을 올릴 때는 함께 쓰는 라이브러리(springdoc 등)의 호환 버전을 먼저 확인한다.
- Spring Boot 버전은 팀 공통이므로 바꾸면 README·디스코드로 모두에게 알린다.
- wrapper 버전은 `gradle-wrapper.properties`만 바꾸지 말고 `gradlew wrapper --gradle-version`으로 다시 만든다.
