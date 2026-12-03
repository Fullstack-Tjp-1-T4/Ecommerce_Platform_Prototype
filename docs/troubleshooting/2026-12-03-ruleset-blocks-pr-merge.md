# develop → main PR이 BLOCKED 상태로 merge되지 않음 (ruleset의 Restrict updates)
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: git / 관련 PR·커밋: #8, #9

## 문제 상황
연습 파일 `test_subin.txt`를 지우는 PR #8(jiyeon → develop)은 바로 merge됐다.
이어서 develop → main PR #9를 만들었는데 merge 버튼이 막혀 있었다. 승인 필요 인원은 0명인데도 막혔다.

## 에러 메시지 · 로그
```
$ gh pr view 9 --json mergeable,mergeStateStatus
{"mergeStateStatus":"BLOCKED","mergeable":"MERGEABLE","reviewDecision":""}
```

## 원인
저장소 ruleset `protect-main`의 설정 때문이었다.

| 항목 | 값 |
|---|---|
| 대상 | `~DEFAULT_BRANCH` (당시 기본 브랜치 = main) |
| 규칙 | deletion, non_fast_forward, **update(Restrict updates)**, pull_request(승인 0명) |
| 예외(bypass) | Organization admin |

`update`(Restrict updates) 규칙은 PR merge를 포함한 **모든 업데이트**를 막는다. 예외로 지정된 org admin만 통과할 수 있다.
또 대상이 `~DEFAULT_BRANCH`라서, 기본 브랜치를 develop으로 바꾸면 보호 대상이 develop으로 옮겨 가고 main은 보호가 풀리는 구조였다.

## 시도한 방법
1. `gh api repos/{owner}/{repo}/rulesets/{id}`로 규칙 내용 확인 → 원인 파악
2. admin 권한으로 `gh pr merge --admin`을 쓰면 merge되지만, 이는 규칙 우회라서 쓰지 않음

## 해결 방법
- 팀장이 GitHub 화면에서 #9를 직접 merge했다. (main에서도 `test_subin.txt` 삭제 확인)
- 기본 브랜치를 develop으로 바꿨다.
- ruleset 대상을 `~DEFAULT_BRANCH`에서 `refs/heads/main`, `refs/heads/develop`으로 명시해 두 브랜치 모두 보호되게 했다.
- `update` 규칙은 그대로 남아 있다. 지금은 팀장(org admin)만 develop·main에 merge할 수 있다. "merge는 팀장만" 규칙과 일치한다.

## 배운 점 · 다음에 주의할 것
- ruleset 대상이 `~DEFAULT_BRANCH`이면 기본 브랜치를 바꿀 때 보호 대상도 바뀐다. 보호할 브랜치는 이름으로 지정한다.
- "Restrict updates"는 PR merge도 막는다. 팀원도 merge해야 한다면 이 규칙을 빼고 "Require a pull request" 규칙만 남긴다.
- merge가 막혔을 때 `--admin` 같은 우회는 쓰지 말고 원인을 먼저 확인한다.
