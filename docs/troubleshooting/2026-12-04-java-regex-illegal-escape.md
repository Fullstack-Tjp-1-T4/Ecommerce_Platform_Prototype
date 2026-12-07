# 정규식 상수를 만들었더니 컴파일 에러 "illegal escape character"
- 날짜: 2026-12-04 / 작성자: 임지연 / 분야: backend / 관련 PR·커밋: 4a5908c

## 문제 상황
비밀번호·전화번호 검증용 정규식을 `MemberPatterns` 상수로 만들고 `./gradlew test`를 돌렸더니 컴파일이 실패했다.

## 에러 메시지 · 로그
```
MemberPatterns.java:7: error: illegal escape character
    public static final String PASSWORD = "^(?=.*[A-Za-z])(?=.*\d)\S{8,20}$";
                                                                ^
```

## 원인
Java 문자열 안에서 `\`는 이스케이프 문자다. `\d`, `\S`는 Java가 모르는 이스케이프라서 에러가 난다.
정규식의 `\d`를 문자열로 쓰려면 `\\d`처럼 역슬래시를 두 번 써야 한다.
(정규식 테스트 사이트에서 복사한 식을 그대로 붙여 넣으면 자주 생긴다.)

## 시도한 방법
1. `sed`로 `\d` → `\\d`를 한꺼번에 바꾸려 함 → `sed`도 `\S`를 정규식(공백이 아닌 문자)으로 해석해서 파일 전체가 망가짐
2. `sed`를 쓰지 않고 에디터에서 직접 고쳐서 해결

## 해결 방법
```java
public static final String PASSWORD = "^(?=.*[A-Za-z])(?=.*\\d)\\S{8,20}$";
public static final String PHONE = "^01[016789]-?\\d{3,4}-?\\d{4}$";
```
어노테이션에서도 같다: `@Pattern(regexp = ".*\\S.*")`

## 배운 점 · 다음에 주의할 것
- Java 문자열의 정규식은 `\`를 두 번 쓴다. (`\d` → `\\d`, `\s` → `\\s`, `\.` → `\\.`)
- 역슬래시가 들어간 내용을 `sed`로 일괄 치환하지 않는다. 에디터의 찾기·바꾸기를 쓴다.
- 정규식은 꼭 테스트로 확인한다. (`AuthFlowIntegrationTest`의 "7-1" 테스트)
