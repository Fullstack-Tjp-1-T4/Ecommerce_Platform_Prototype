# PowerShell로 build.gradle을 수정했더니 Gradle이 "Unexpected character: '?'"로 실패
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: backend · 환경설정 / 관련 PR·커밋: 6457aba

## 문제 상황
`build.gradle`의 test 설정 한 줄을 PowerShell(`Get-Content` → `.Replace()` → `Set-Content -Encoding utf8`)로 바꾼 뒤 `.\gradlew.bat`을 실행하자 빌드 파일을 읽지 못했다.

## 에러 메시지 · 로그
```
* Where:
Build file 'D:\...\backend\build.gradle' line: 1

* What went wrong:
Could not compile build file 'D:\...\backend\build.gradle'.
> startup failed:
  build file '...\build.gradle': 1: Unexpected character: '?' @ line 1, column 1.
     ?plugins {
     ^
```

## 원인
Windows PowerShell 5.1의 `Set-Content -Encoding utf8`(그리고 `Out-File -Encoding utf8`)은 파일 맨 앞에 **BOM**(`EF BB BF`, 눈에 안 보이는 3바이트)을 붙인다.
Gradle(Groovy)은 이 BOM을 글자로 읽어서 첫 줄 문법 에러를 낸다.

```
$ head -c3 build.gradle | od -An -tx1
 ef bb bf
```

## 시도한 방법
1. 에러 위치가 1번 줄 1번 칸 → 파일 맨 앞을 바이트로 확인 → BOM 발견

## 해결 방법
BOM 3바이트를 지웠다. (Git Bash)

```bash
sed -i '1s/^\xEF\xBB\xBF//' build.gradle
head -c3 build.gradle | od -An -tx1     # 70 6c 75 ("plu") 로 시작하면 정상
```

## 배운 점 · 다음에 주의할 것
- Windows PowerShell 5.1에서 `Set-Content -Encoding utf8`로 소스 파일을 쓰지 않는다. VSCode나 Claude의 파일 편집 기능을 쓴다.
- 꼭 PowerShell로 써야 하면 `[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))`처럼 BOM 없는 UTF-8을 쓴다.
- `.editorconfig`에 `charset = utf-8`(BOM 없음)을 넣어 두었다. VSCode는 EditorConfig 확장을 설치하면 적용된다.
