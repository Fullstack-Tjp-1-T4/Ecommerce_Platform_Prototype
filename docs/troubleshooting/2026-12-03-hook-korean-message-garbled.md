# Claude Code hook의 한글 안내 메시지가 깨져서 보임
- 날짜: 2026-12-03 / 작성자: 임지연 / 분야: 환경설정 / 관련 PR·커밋: -

> ℹ️ 같은 날 범위 변경으로 팀 공용 Claude Code 설정(`.claude/`, hook)은 저장소에서 제거했다. Claude Code 규칙은 팀원 각자 관리한다. 아래는 그 전에 겪은 문제의 기록이다.

## 문제 상황
팀 규칙을 지키게 하는 hook(`.claude/hooks/guard.pl`)을 만들었다. 규칙 위반 명령은 막혔지만, Claude에게 보이는 한글 안내 메시지가 깨져 있었다.
메시지를 고치는 중에는 perl 문법 에러도 났다.

## 에러 메시지 · 로그
```
PreToolUse:Bash hook error: [perl "${CLAUDE_PROJECT_DIR}/.claude/hooks/guard.pl"]:
[í ê·ì¹] ì´ PCì ë´ ìì ë¸ëì¹ê° ìì§ ë±ë¡ëì§ ìììµëë¤. (이하 생략)
```
```
Global symbol "$action할" requires explicit package name ... at .claude/hooks/guard.pl line 159.
Name "file::로" used only once: possible typo at .claude/hooks/guard.pl line 103.
```

## 원인
1. 스크립트에 `use utf8;`이 없어서 perl이 소스의 한글을 "UTF-8 바이트 묶음"으로 읽었다. 출력할 때 `:encoding(UTF-8)`로 한 번 더 인코딩되면서 **이중 인코딩**되어 깨졌다.
2. `use utf8;`을 넣자 한글이 변수 이름에 쓸 수 있는 글자가 되었다. 그래서 `"$action할"`은 `$action할`이라는 변수로 읽혔다. 또 `"$file'로"`의 `'`는 perl의 옛날 패키지 구분자(`$file::로`)로 해석되었다.

## 시도한 방법
1. `use utf8;` 추가 → 메시지는 정상, 대신 위 문법 에러 발생
2. 변수 이름을 중괄호로 감싸기 → 해결
3. git 명령 결과(파일 이름)도 `Encode::decode('UTF-8', ...)`로 글자로 바꿔 한글 파일 이름에 대비

## 해결 방법
```perl
use utf8;                 # 소스의 한글을 글자로 다룬다
use Encode qw(decode);
binmode STDERR, ':encoding(UTF-8)';

deny("... ${action}할 수 없습니다 ...");             # $action할 → ${action}할
deny("... 'git restore --staged ${file}'로 ...");     # $file'로 → ${file}'로
```

`perl -wc .claude/hooks/guard.pl` → `syntax OK`. 시나리오 시험 27개가 모두 기대대로 동작했다.

## 배운 점 · 다음에 주의할 것
- 한글이 들어간 perl 스크립트는 `use utf8;`과 출력 인코딩을 함께 설정한다.
- 문자열 안에서 변수 바로 뒤에 한글이나 `'`가 오면 `${변수}`로 감싼다.
- hook은 Claude Code를 다시 켜지 않아도 바로 적용된다. 시험할 명령 안에 막히는 문구(`git add -f .env` 등)가 있으면 그 시험 명령 자체가 막힌다. 시험은 스크립트 파일로 만들어 실행한다.
