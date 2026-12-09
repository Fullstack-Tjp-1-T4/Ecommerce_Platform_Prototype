# winget으로 MySQL 8.0.43을 설치하면 다운로드가 404로 실패함
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: 환경설정 / 관련 PR·커밋: 없음 (PC 설정)

## 문제 상황
Docker를 쓰지 않기로 해서 MySQL 8을 PC에 직접 설치하려고 `winget install Oracle.MySQL --version 8.0.43`을 실행했다. 패키지는 찾았지만 설치 파일 다운로드에서 실패했다.

## 에러 메시지 · 로그
```
Found MySQL [Oracle.MySQL] Version 8.0.43
Downloading https://cdn.mysql.com//Downloads/MySQLInstaller/mysql-installer-community-8.0.43.0.msi
An unexpected error occurred while executing the command:
Download request status is not success.
0x80190194 : Not found (404).
```

## 원인
MySQL은 새 버전이 나오면 이전 버전 설치 파일을 `Downloads/` 경로에서 `archives/` 경로로 옮긴다. winget 목록(매니페스트)에는 예전 주소가 그대로 남아 있어서 404가 났다.

## 시도한 방법
1. 같은 winget 명령 재시도 → 같은 404
2. MySQL 아카이브 주소에서 같은 파일을 받음 → 성공
3. 받은 파일이 winget 목록의 파일과 같은지 SHA256으로 비교 → 일치. 파일 서명(Oracle)도 확인
4. 설치 프로그램 종료를 `Wait-Process`로 기다리려 했는데 바로 끝남 → 설치 프로그램이 관리자 권한으로 따로 실행되기 때문. 작업 관리자(또는 `Get-Process`)로 종료를 확인했다

## 해결 방법
```powershell
# 1) 아카이브 주소에서 받기
Invoke-WebRequest https://cdn.mysql.com/archives/mysql-installer/mysql-installer-community-8.0.43.0.msi -OutFile "$env:TEMP\mysql-installer-8.0.43.msi"

# 2) SHA256 비교 (winget 목록의 Installer SHA256과 같아야 함)
winget show Oracle.MySQL --version 8.0.43
Get-FileHash "$env:TEMP\mysql-installer-8.0.43.msi" -Algorithm SHA256

# 3) 서명 확인 (Status가 Valid, 서명자가 Oracle이어야 함)
Get-AuthenticodeSignature "$env:TEMP\mysql-installer-8.0.43.msi"

# 4) 설치 (UAC 창 승인 → MySQL Installer에서 Server·Workbench 선택, root 비밀번호는 직접 입력)
msiexec /i "$env:TEMP\mysql-installer-8.0.43.msi"
```
설치 후 확인: 서비스 `MySQL80` 실행 중, 3306 포트 열림, `mysql --version` → 8.0.43

## 배운 점 · 다음에 주의할 것
- winget이 404를 내면 설치 파일이 아카이브로 옮겨진 경우가 많다. 공식 아카이브에서 받되 **SHA256과 서명을 꼭 확인**한다.
- 관리자 권한으로 따로 뜨는 설치 프로그램은 `Wait-Process`로 기다릴 수 없다.
- root 비밀번호는 각자 정하고 `backend/.env`의 `DB_PASSWORD`에만 적는다. 디스코드·문서에 쓰지 않는다.
