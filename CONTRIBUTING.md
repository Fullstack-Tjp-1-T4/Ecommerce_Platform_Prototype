# 🤝 협업 규칙

## 🌿 브랜치 전략

| 브랜치 | 용도 |
|---|---|
| `main` | 최종 제출 / 배포용. **직접 push 금지** |
| `develop` | 개발 통합 브랜치(기본 브랜치). 모든 PR은 여기로 올립니다. **직접 push 금지** |
| 각자 이름 브랜치 | 각자 작업하는 브랜치 (아래 표) |

| 이름 | 작업 브랜치 |
|---|---|
| 임지연 | `jiyeon` |
| 한아름 | `testest` |
| 박수빈 | `subin` |
| 신선일 | `test` |
| 갈휘진 | `hwijin` |

**규칙**
- 각자 **자기 이름 브랜치에서 작업 → `develop`으로 PR → 팀장이 merge**합니다.
- **새 브랜치(`feature/...` 등)는 만들지 않습니다.** 작업이 바뀌어도 같은 브랜치를 계속 씁니다.
- 다른 사람 브랜치에는 커밋하거나 push하지 않습니다.
- force push(`--force`)는 하지 않습니다. 충돌은 `develop`을 merge해서 해결합니다.

<br>

## 🔁 작업 흐름

```bash
# 1. 내 브랜치로 이동하고 develop 최신 내용 반영
git fetch origin
git checkout 내브랜치
git merge origin/develop

# 2. 작업 후 커밋
git add 파일
git commit -m "feat: 기능 설명"

# 3. 원격에 push
git push origin 내브랜치

# 4. GitHub에서 내브랜치 → develop 으로 Pull Request 생성 (merge는 팀장이 합니다)

# 5. PR이 merge되면 다시 1번부터 (develop을 merge한 뒤 다음 작업)
```

> ⚠️ PR을 올리기 전에 `git merge origin/develop`을 한 번 더 해서 충돌이 없는지 확인해 주세요.

> 📝 작업을 마치면 개발일지를 쓰고, 해결한 문제는 트러블슈팅에 기록합니다. (docs/devlog, docs/troubleshooting)

<br>

## ✏️ 커밋 메시지 규칙

```
타입: 작업 내용 (한글 OK)
```

| 타입 | 의미 | 예시 |
|---|---|---|
| `feat` | 새로운 기능 추가 | `feat: 장바구니 담기 기능 추가` |
| `fix` | 버그 수정 | `fix: 결제 금액 계산 오류 수정` |
| `docs` | 문서 수정 | `docs: README 실행 방법 추가` |
| `style` | 코드 포맷팅 (기능 변경 없음) | `style: 들여쓰기 정리` |
| `refactor` | 코드 리팩토링 | `refactor: 주문 로직 함수 분리` |
| `test` | 테스트 코드 | `test: 리뷰 등록 테스트 추가` |
| `chore` | 설정, 패키지 등 기타 | `chore: .gitignore 수정` |

<br>

## 🔍 Pull Request 규칙

- PR 제목은 커밋 메시지 규칙과 동일하게 작성합니다. (예: `feat: 상품 목록 페이지 구현`)
- PR 템플릿의 항목을 채워 주세요.
- **팀원 1명 이상 승인(Approve)** 후 **팀장이** merge합니다.
- 관련 이슈가 있으면 본문에 `Closes #이슈번호`를 적어 주세요. merge되면 이슈가 자동으로 닫힙니다.

<br>

## 📝 이슈 규칙

- 작업을 시작하기 전에 이슈를 먼저 만들고 담당자(Assignee)를 지정합니다.
- 라벨을 붙여 주세요: `feature`, `bug`, `frontend`, `backend`, `payment`, `docs`

<br>

## 🚫 주의사항

- `.env`, API 키, 비밀번호 등 **민감한 정보는 절대 커밋하지 않습니다.**
- 다른 사람이 담당한 파일을 수정해야 하면 미리 말해 주세요.
- 하루 작업이 끝나면 push해서 작업 내용이 로컬에만 남지 않게 합니다.
- API 명세는 Swagger UI(`http://localhost:8080/swagger-ui.html`)로 공유하고, 프론트는 이를 보고 연동합니다.
- DB 비밀번호, JWT 비밀 키 등은 `.env`로 관리하고 GitHub에 올리지 않습니다. 필요한 값은 `.env.example`을 보고 채우고, 실제 값은 디스코드로 공유합니다.
- 개발 환경은 Java 17, Spring Boot 3.x, Node 20 LTS, MySQL 8.0으로 통일합니다.
