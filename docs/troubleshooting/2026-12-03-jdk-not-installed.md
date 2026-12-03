# PC에 JDK·Gradle이 없어서 백엔드 빌드를 할 수 없음
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: 환경설정 / 관련 PR·커밋: 6457aba

## 문제 상황
Spring Boot 프로젝트를 만들고 `.\gradlew.bat clean build`를 돌리려는데 `java`가 없었다. Gradle도 설치되어 있지 않았다.
JDK를 설치한 직후에도, 이미 열려 있던 터미널(Claude Code)에서는 `java`를 찾지 못했다.

## 에러 메시지 · 로그
```
$ java -version
bash: java: command not found

PS> Get-Command java
Get-Command : The term 'java' is not recognized ...
```

## 원인
- JDK 17이 설치되어 있지 않았다. (`JAVA_HOME`도 없음)
- Windows 환경변수(`JAVA_HOME`, `Path`)는 **새로 연 프로그램부터** 적용된다. 설치 전에 켜 둔 터미널과 그 안에서 띄운 프로그램은 예전 값을 그대로 쓴다.

## 시도한 방법
1. `winget install --id EclipseAdoptium.Temurin.17.JDK -e` → 설치 성공, `JAVA_HOME`과 `Path`가 시스템 환경변수에 등록됨
2. 같은 터미널에서 `java -version` → 여전히 못 찾음
3. 레지스트리의 값을 다시 읽어 와서 실행 → 정상

## 해결 방법
```powershell
winget install --id EclipseAdoptium.Temurin.17.JDK -e
# 새 터미널을 열거나, 지금 터미널에서 환경변수를 다시 읽기
$env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME','Machine')
$env:Path = [Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')
java -version     # openjdk version "17.0.21.1"
```

Gradle은 따로 설치하지 않는다. 프로젝트에 들어 있는 **Gradle Wrapper**(`gradlew.bat`)가 정해진 버전(8.14.8)을 자동으로 내려받는다.

## 배운 점 · 다음에 주의할 것
- JDK 설치 후에는 **터미널·VSCode·Claude Code를 껐다가 다시 켠다.**
- Gradle은 설치하지 않고 항상 `.\gradlew.bat`으로 실행한다. 팀원 모두 같은 Gradle 버전을 쓰게 된다.
