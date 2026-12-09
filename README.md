# 🛒 전자상거래 플랫폼 프로토타입

> 상품 조회부터 장바구니, 주문, 결제까지 이어지는 전자상거래 플랫폼 프로토타입입니다.
> 해외 한정판 상품을 **공동구매**해서 해외 배송비 부담을 줄이는 서비스를 만듭니다.

<br>

## 📌 프로젝트 개요

| 항목 | 내용 |
|---|---|
| 프로젝트명 | 전자상거래 플랫폼 프로토타입 |
| 주제 | 해외 한정판 상품 공동구매로 해외 배송비 부담을 줄이는 전자상거래 플랫폼 |
| 팀 | 4팀 (해외직구팀) |
| 기간 | 2026.12.02 ~ 2027.01.07 |
| 인원 | 5명 |

<br>

## 👥 팀원 및 역할

| 이름 | 역할 | 담당 업무 | GitHub |
|---|---|---|---|
| 임지연 | 팀장 | 백엔드1: 회원·인증·보안, 공통 설정(`global`, `domain/member`) | [@jiyeon04040404](https://github.com/jiyeon04040404) |
| 한아름 | 부팀장 | 프론트엔드 B: 회원·주문·결제 화면, 프론트 공통 | [@niconiko490-gif](https://github.com/niconiko490-gif) |
| 박수빈 | 팀원 | 백엔드2: 카테고리·상품·공동구매 등록·조회·리뷰 | [@zxcv0513](https://github.com/zxcv0513) |
| 신선일 | 팀원 | 백엔드3: 주문·결제·공동구매 참여·배송 단계 | [@RubyKim-Pomeranian](https://github.com/RubyKim-Pomeranian) |
| 갈휘진 | 팀원 | 프론트엔드 A: 상품·리뷰 화면, 와이어프레임·디자인 가이드 | [@dkdjfls](https://github.com/dkdjfls) |

<br>

## 🛠 기술 스택

| 구분 | 기술 |
|---|---|
| Frontend | React, TypeScript, Vite, Tailwind CSS (Node 20 LTS) |
| Backend | Java 17, Spring Boot 3.5.x, Gradle, Spring Security + JWT(jjwt 0.12.6), Spring Data JPA, QueryDSL 5.1.0, Swagger(springdoc 2.8.x) |
| Database | MySQL 8.0 (Redis는 배포 단계에서 필요할 때 사용) |
| 결제 | 추후 결정 |
| 배포 | 추후 결정 |
| 협업 | GitHub, Discord |

<br>

## ✨ 주요 기능

### 1. 제품 및 주문 관리
- [ ] 상품 목록 및 상세 페이지
- [ ] 장바구니 및 주문 처리
- [ ] 사용자 리뷰 및 평점 시스템

### 2. 결제 및 보안
- [ ] 결제 게이트웨이 연동
- [x] 보안 인증 및 암호화 (회원가입·로그인·JWT)
- [ ] 트랜잭션 및 로그 관리

### 3. 프론트엔드 인터페이스
- [ ] UI/UX 디자인 및 프로토타입
- [ ] 반응형 웹 디자인 최적화
- [ ] 실시간 데이터 반영 및 상태 관리

<br>

## 📁 프로젝트 구조

```
Ecommerce_Platform_Prototype/
├── backend/              # Spring Boot API 서버 (자세한 내용: backend/README.md)
│   └── src/main/java/com/shop/
│       ├── global/       # 공통: 설정, JWT, 공통 응답, 예외, 로그
│       └── domain/       # 기능별: member, category, product, groupbuy, review, order, payment
├── frontend/             # React 웹 (프론트 팀 작성 예정)
├── docs/
│   ├── devlog/           # 개발일지 (사람별 파일)
│   └── troubleshooting/  # 트러블슈팅 (문제 1건당 파일 1개)
└── CONTRIBUTING.md       # 협업 규칙
```

<br>

## 🚀 실행 방법

```bash
# 저장소 클론
git clone https://github.com/Fullstack-Tjp-1-T4/Ecommerce_Platform_Prototype.git
cd Ecommerce_Platform_Prototype
```

**백엔드** (Windows PowerShell 기준, JDK 17·MySQL 8 필요)

1. MySQL 8을 설치하고 DB를 만듭니다: `CREATE DATABASE shop DEFAULT CHARACTER SET utf8mb4;`
2. 서버를 실행합니다. 개발 중에는 Redis 없이 memory로 사용합니다. (Redis는 배포 단계에서 필요할 때 켭니다)

```powershell
cd backend
copy .env.example .env      # .env를 열어 DB 비밀번호 등 채우기 (JWT_SECRET은 로컬용 기본값 그대로 OK)
.\gradlew.bat bootRun       # 서버 실행 → http://localhost:8080/swagger-ui.html
```

자세한 내용은 [backend/README.md](./backend/README.md)를 참고해 주세요.

**프론트엔드**: 프론트 초기 세팅 후 작성 예정

<br>

## 🤝 협업 규칙

자세한 내용은 [CONTRIBUTING.md](./CONTRIBUTING.md)를 참고해 주세요.

- `main`, `develop` 브랜치에는 직접 push하지 않습니다.
- 각자 **자기 이름 브랜치**에서 작업한 뒤 `develop`으로 PR을 올립니다.
- 프론트 PR은 올리기 전에 `frontend` 폴더에서 `npm run build`가 성공하는지 확인합니다. (PR에서 `frontend-ci`가 같은 검사를 합니다)
- PR은 팀원 1명 이상의 승인을 받은 뒤 **팀장이 merge**합니다.
