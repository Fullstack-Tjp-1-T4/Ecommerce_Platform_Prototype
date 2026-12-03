# 프로젝트 폴더가 같은 이름으로 여러 단계 겹치고 .git이 3개 생김
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: git · 환경설정 / 관련 PR·커밋: -

## 문제 상황
백엔드 초기 세팅을 시작하려고 보니 `D:\Fullstack_Tpj\Ecommerce_Platform_Prototype` 안에 같은 이름의 폴더가 계속 들어 있었다.
11/20에 저장소 클론과 PR 연습을 하면서, 이미 클론한 폴더 안에서 또 클론한 것으로 보인다.

```
Ecommerce_Platform_Prototype\                        ← 1단계 (.git 없음)
└── Ecommerce_Platform_Prototype\                    ← 2단계 [.git] origin = 개인 저장소, team = 팀 저장소
    └── Ecommerce_Platform_Prototype\                ← 3단계 [.git] origin = 팀 저장소, main
        └── Ecommerce_Platform_Prototype\            ← 4단계 [.git] origin = 팀 저장소, jiyeon 브랜치
```

어느 폴더가 "진짜" 프로젝트인지 알 수 없었고, 바깥 저장소의 `git status`에는 안쪽 폴더가 untracked로 보였다.

## 에러 메시지 · 로그
```
$ git status        (2단계)
On branch feature/test-pr
Untracked files:
        Ecommerce_Platform_Prototype/
```

## 원인
- 클론한 폴더 안에서 다시 `git clone`을 실행하면 같은 이름의 폴더가 한 단계 안쪽에 또 생긴다.
- 2단계는 개인 저장소(fork)를 클론한 것이라 origin이 팀 저장소가 아니었다.

## 시도한 방법
1. 폴더마다 `git remote -v`, `git branch -a`, `git log`, `git status`를 비교 → 3단계가 팀 저장소 main을 깨끗하게 클론한 상태임을 확인
2. 세 저장소 모두 push 안 된 커밋이 있는지 `git log --branches --not --remotes`로 확인 → 0개 (지워도 잃는 커밋 없음)
3. 공통 파일(`.github/`, `CONTRIBUTING.md`, `.gitignore`)을 `diff`로 비교 → 모두 같음. README만 버전이 다름(연습 수정)

## 해결 방법
바로 지우지 않고 `_to_delete\`로 옮긴 뒤, 3단계의 `.git`을 **복사**해서 1단계를 프로젝트 루트로 만들었다.

```powershell
$R = 'D:\Fullstack_Tpj\Ecommerce_Platform_Prototype'
New-Item -ItemType Directory "$R\_to_delete"
Move-Item "$R\Ecommerce_Platform_Prototype"                   "$R\_to_delete\level2"
Move-Item "$R\_to_delete\level2\Ecommerce_Platform_Prototype" "$R\_to_delete\level3"
Move-Item "$R\_to_delete\level3\Ecommerce_Platform_Prototype" "$R\_to_delete\level4"
robocopy "$R\_to_delete\level3\.git" "$R\.git" /E /COPY:DAT   # 복사 (원본은 백업으로 남김)
git restore .                                                 # 추적 파일을 HEAD에서 꺼냄
git fetch --prune origin
```

확인: `git rev-parse --show-toplevel`, `git status`(clean), `git remote -v`(팀 저장소), `git fsck`(exit 0)
`_to_delete/`는 `.gitignore`에 넣고, PR이 develop에 머지된 뒤 직접 지우기로 했다.

> 참고: robocopy는 파일을 복사하면 종료 코드 1을 돌려준다. 실패가 아니라 "복사 성공"이라는 뜻이다. (8 이상이 실패)

## 배운 점 · 다음에 주의할 것
- `git clone`은 **프로젝트를 담을 바깥 폴더**에서 한 번만 한다. 클론한 폴더 안에서 다시 클론하지 않는다.
- 클론 후에는 `git remote -v`로 origin이 팀 저장소(`Fullstack-Tjp-1-T4/...`)인지 확인한다.
- 폴더 정리는 지우기 전에 옮겨 두고(`_to_delete`), push 안 된 커밋이 없는지 먼저 확인한다.
