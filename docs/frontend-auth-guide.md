# 🔑 프론트 인증 연동 안내

> 작성: 임지연(백엔드A) · 기준: 2026-12-08 develop (응답 예시는 테스트 서버의 실제 응답을 그대로 옮김)
> API 상세(요청·응답 필드)는 Swagger(`http://localhost:8080/swagger-ui.html`)에서 확인하세요. 이 문서는 **토큰을 어떻게 다루는지**와 자주 쓰는 응답 모양을 정리합니다.

## 목차
1. [응답 형식](#1-응답-형식)
2. [로그인과 토큰 저장](#2-로그인과-토큰-저장)
3. [요청에 토큰 붙이기](#3-요청에-토큰-붙이기)
4. [토큰 만료(AUTH_002) 처리: axios 인터셉터](#4-토큰-만료auth_002-처리-axios-인터셉터)
5. [로그아웃·비밀번호 변경·탈퇴 후 처리](#5-로그아웃비밀번호-변경탈퇴-후-처리)
6. [에러 코드별 화면 처리](#6-에러-코드별-화면-처리)
7. [에러 문의할 때: X-Trace-Id](#7-에러-문의할-때-x-trace-id)
8. [상품 목록 응답 (공동구매 포함)](#8-상품-목록-응답-공동구매-포함)

---

## 1. 응답 형식

모든 API는 같은 모양입니다. 실제 값은 **`data` 안에** 있습니다. **화면 분기는 HTTP 상태보다 `code`로** 하세요.

```json
{ "success": true,  "code": "200",      "message": "요청 성공",          "data": { } }
{ "success": false, "code": "AUTH_005", "message": "로그인이 필요합니다.", "data": null }
```

```js
// axios: response.data가 위 JSON 전체, 실제 값은 response.data.data
const res = await api.get('/api/products');
const page = res.data.data; // { content, page, size, totalElements, totalPages, hasNext }
```

에러 응답 예시 (실패하면 `data`는 항상 `null`):

```json
// 401 토큰 없이 로그인 API 호출
{ "success": false, "code": "AUTH_005", "message": "로그인이 필요합니다.", "data": null }

// 401 로그인 실패
{ "success": false, "code": "AUTH_001", "message": "이메일 또는 비밀번호가 일치하지 않습니다.", "data": null }

// 400 입력값 오류: 여러 칸이 틀리면 필드 이름순으로 " / "로 이어 붙임
{
  "success": false,
  "code": "COMMON_001",
  "message": "email: 이메일 형식이 올바르지 않습니다. / password: 비밀번호는 영문과 숫자를 포함해 공백 없이 8~20자로 입력해 주세요.",
  "data": null
}

// 404 없는 카테고리로 상품 목록 조회
{ "success": false, "code": "CATEGORY_001", "message": "카테고리를 찾을 수 없습니다.", "data": null }
```

- 실패하면 `message`는 사용자에게 그대로 보여 줘도 되는 문장입니다.
- 입력값 오류(`COMMON_001`)의 `message`는 `"필드명: 이유"` 형식입니다. 칸이 여러 개면 필드 이름순으로 `" / "`로 이어 붙습니다. `message.split(' / ')`로 나눈 뒤 `:` 앞으로 어느 입력칸인지 알 수 있습니다.

## 2. 로그인과 토큰 저장

`POST /api/auth/login` `{ "email", "password" }` →

```json
{
  "success": true, "code": "200", "message": "요청 성공",
  "data": {
    "grantType": "Bearer",
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9...",
    "accessTokenExpiresIn": 1796713696000
  }
}
```

- 재발급(`POST /api/auth/reissue` `{ refreshToken }`)도 `data`가 같은 모양입니다. 두 토큰 모두 새 값으로 바꿔 저장합니다.
- 회원 정보(닉네임·권한 등)는 로그인 응답에 없습니다. 로그인 후 `GET /api/members/me`로 받습니다.

| 토큰 | 유효 시간 | 이 프로젝트 저장 위치 (`client.ts saveTokens`) |
|---|---|---|
| Access Token | 15분 | Refresh와 같은 곳 |
| Refresh Token | 로그인 상태 유지 안 함 **30분** / 유지 **7일** | 유지 안 함: `sessionStorage` (탭을 닫으면 로그아웃) / 유지: `localStorage` |

- 로그인·소셜 로그인 요청에 `rememberMe`(true/false, 없으면 false)를 보냅니다. 재발급해도 처음 선택이 이어집니다 (Refresh Token 안의 `rem`).
- 재발급 때 Refresh Token도 새로 나오므로, 쓰는 동안은 계속 연장되고 유지 안 함이면 30분 동안 요청이 없을 때 로그아웃됩니다.
- 기간은 서버 환경변수 `JWT_ACCESS_TOKEN_VALIDITY`·`JWT_REFRESH_TOKEN_VALIDITY`·`JWT_REFRESH_TOKEN_REMEMBER_VALIDITY`로 바꿀 수 있습니다.
- `accessTokenExpiresIn`·`refreshTokenExpiresIn`은 만료 **시각**(epoch 밀리초)입니다. 남은 시간이 아닙니다.
- 이 프로젝트 프론트(`client.ts`)는 401 `AUTH_002`(토큰 만료)를 받으면 `/api/auth/reissue`를 한 번 부르고 원래 요청을 다시 보냅니다. 재발급도 실패하면 토큰을 지우고 `/login?redirect=…`로 보냅니다.
- `localStorage`는 XSS(악성 스크립트)에 읽힐 수 있습니다. **`v-html`·`dangerouslySetInnerHTML`로 사용자 입력을 그리지 마세요.** (httpOnly 쿠키 방식은 서버 변경이 필요해서 지금은 쓰지 않습니다)
- 새로고침 직후에는 Access Token이 없으니, 앱 시작 시 Refresh Token이 있으면 `/api/auth/reissue`를 한 번 부르고 시작합니다.
- 로그인 실패는 이메일이 없든 비밀번호가 틀리든 모두 `AUTH_001`입니다. "이메일 또는 비밀번호가 일치하지 않습니다." 한 문장만 보여 주세요.

## 3. 요청에 토큰 붙이기

```js
// api.js
import axios from 'axios';

export const api = axios.create({ baseURL: 'http://localhost:8080' });

api.interceptors.request.use((config) => {
  const accessToken = tokenStore.getAccessToken(); // 메모리
  if (accessToken) {
    config.headers.Authorization = `Bearer ${accessToken}`; // "Bearer " 뒤에 공백 한 칸
  }
  return config;
});
```

- 로그인·회원가입·재발급과 상품·공동구매 조회(GET)는 토큰 없이도 됩니다. 토큰을 붙여도 문제는 없습니다.
- 개발 서버 주소는 `http://localhost:5173`만 CORS가 허용돼 있습니다. 다른 포트를 쓰면 백엔드에 알려 주세요.

**Swagger에서 시험할 때** (`http://localhost:8080/swagger-ui.html`)
- 오른쪽 위 **Authorize**에는 **토큰 값만** 넣습니다 (`eyJhbGciOi...`). Swagger가 `Bearer `를 붙여 보냅니다.
- `Bearer eyJ...`까지 넣으면 `Bearer Bearer eyJ...`가 되어 **401 `AUTH_003`**이 납니다.
- 코드(axios)에서는 반대로 **직접 `Bearer `를 붙여야** 합니다 (위 예시).
- 자물쇠가 없는 API(회원가입·로그인·재발급, 카테고리·상품·공동구매 조회, 상품 리뷰 목록)는 토큰 없이 호출됩니다. 자물쇠가 있으면 토큰이 필요합니다.

## 4. 토큰 만료(AUTH_002) 처리: axios 인터셉터

흐름: 요청 → 401 `AUTH_002` → `POST /api/auth/reissue` `{ refreshToken }` → 새 토큰 저장 → **원래 요청 다시 보내기**

⚠️ **재발급은 동시에 한 번만** 해야 합니다.
Refresh Token은 **한 번 쓰면 버려지는 방식**(rotation)입니다. 화면 하나에서 요청 3개가 동시에 만료되어 재발급을 3번 부르면, 첫 번째만 성공하고 나머지 2번은 이미 쓴 토큰이라 `AUTH_003`이 됩니다. 그러면 로그아웃된 것처럼 처리돼 버립니다.
그래서 진행 중인 재발급 Promise를 하나만 만들고, 나머지 요청은 그 결과를 기다리게 합니다.

```js
// api.js (계속)
let refreshPromise = null; // 진행 중인 재발급 (동시에 하나만)

async function reissue() {
  const refreshToken = localStorage.getItem('refreshToken');
  if (!refreshToken) throw new Error('NO_REFRESH_TOKEN');
  // api가 아닌 axios로 부른다 (인터셉터를 다시 타서 무한 반복되는 것 방지)
  const { data } = await axios.post('http://localhost:8080/api/auth/reissue', { refreshToken });
  tokenStore.setAccessToken(data.data.accessToken);
  localStorage.setItem('refreshToken', data.data.refreshToken); // 새 Refresh Token으로 꼭 바꿔 저장
  return data.data.accessToken;
}

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const original = error.config;
    const code = error.response?.data?.code;

    if (code !== 'AUTH_002' || original._retry) {
      return Promise.reject(error);
    }
    original._retry = true; // 같은 요청은 한 번만 다시 보낸다

    try {
      if (!refreshPromise) {
        refreshPromise = reissue().finally(() => { refreshPromise = null; });
      }
      const newAccessToken = await refreshPromise;
      original.headers.Authorization = `Bearer ${newAccessToken}`;
      return api(original);
    } catch (e) {
      // 재발급 실패 (Refresh 만료 AUTH_002, 이미 사용·로그아웃 AUTH_003 등) → 로그인 화면으로
      tokenStore.clear();
      localStorage.removeItem('refreshToken');
      window.location.href = '/login?expired=1';
      return Promise.reject(e);
    }
  },
);
```

- 재발급하지 않는 401: `AUTH_003`(잘못된 토큰), `AUTH_005`(토큰 없음) → 바로 로그인 화면으로 보냅니다.
- 로그인 화면으로 보낼 때 원래 주소를 `?redirect=`로 넘기면 로그인 후 돌아갈 수 있습니다.

## 5. 로그아웃·비밀번호 변경·탈퇴 후 처리

| 동작 | API | 성공 후 프론트 |
|---|---|---|
| 로그아웃 | `POST /api/auth/logout` (토큰 필요, body 없음) | 두 토큰 모두 삭제 → 메인 또는 로그인 화면. 서버는 Refresh 삭제 + 지금 Access 사용 중지 |
| 비밀번호 변경 | `PATCH /api/members/me/password` `{ currentPassword, newPassword }` | 서버가 Refresh를 지웁니다. **지금 Access는 30분 안에 만료**되고 재발급이 안 되므로, "다시 로그인해 주세요" 안내 후 두 토큰 삭제 → 로그인 화면을 권장 |
| 회원 탈퇴 | `DELETE /api/members/me` `{ password }` | 서버가 Refresh 삭제 + Access 사용 중지. 두 토큰 삭제 → 메인 화면 |

⚠️ **DELETE에 body 보내기**: axios는 두 번째 인자가 body가 아니라 설정입니다.

```js
// ✅ 맞음
await api.delete('/api/members/me', { data: { password } });

// ❌ 틀림: body가 비어서 400 COMMON_001
await api.delete('/api/members/me', { password });
```

- 로그아웃 API가 실패해도(이미 만료 등) 프론트의 토큰은 지우고 로그아웃 화면으로 보내면 됩니다.
- 비밀번호 규칙: 영문·숫자를 포함해 공백 없이 8~20자. 회원가입·비밀번호 변경 화면 안내 문구를 이 문장으로 맞춰 주세요.

## 6. 에러 코드별 화면 처리

| 코드 | HTTP | 화면 처리 (권장) |
|---|---|---|
| COMMON_001 | 400 | 입력칸 아래에 `message` 표시 (`"필드명: 이유"`에서 필드명으로 위치 찾기) |
| COMMON_002 | 500 | "잠시 후 다시 시도해 주세요." + **X-Trace-Id** 표시 (7번) |
| COMMON_003 / 004 | 404 / 405 | 개발 중 실수(주소·메서드). 콘솔 확인 |
| MEMBER_001 | 409 | 회원가입: 이메일 칸에 "이미 가입된 이메일입니다." |
| MEMBER_002 | 404 | 회원 정보 없음(탈퇴 등) → 토큰 삭제 후 로그인 화면 |
| MEMBER_003 | 409 | 닉네임 칸에 "이미 사용 중인 닉네임입니다." |
| MEMBER_004 | 400 | 비밀번호 변경·탈퇴: "현재 비밀번호가 일치하지 않습니다." |
| MEMBER_005 | 400 | 탈퇴: 관리자 계정은 탈퇴 버튼을 숨기거나 메시지 표시 |
| AUTH_001 | 401 | 로그인 폼 아래에 메시지 (어느 칸이 틀렸는지 구분하지 않음) |
| AUTH_002 | 401 | 자동 재발급 (4번). 화면에는 안 보임 |
| AUTH_003 | 401 | 토큰 삭제 → 로그인 화면 |
| AUTH_004 | 403 | "접근 권한이 없습니다." (USER가 관리자 API(`/api/admin/**`) 호출, ADMIN이 리뷰 작성·수정·삭제) |
| AUTH_005 | 401 | 로그인 화면으로 (원래 주소 `redirect`로 전달) |
| AUTH_006 | 429 | 로그인 폼에 `message` 표시, 로그인 버튼을 잠시 비활성화. 같은 이메일·같은 기기(IP)로 5번 연속 실패하면 10분 동안 막힙니다 |

- 상품·공동구매·장바구니·리뷰·주문 에러 코드(`CATEGORY_…`, `PRODUCT_…`, `GROUP_BUY_…`, `CART_…`, `REVIEW_…`)는 해당 담당자에게 문구를 확인하세요. 기본은 `message`를 토스트로 보여 주면 됩니다.

## 7. 에러 문의할 때: X-Trace-Id

모든 응답(에러 포함)의 헤더 `X-Trace-Id`에 8자리 값이 있습니다. 서버 로그에서 그 요청만 찾을 수 있는 번호입니다.

```js
api.interceptors.response.use(undefined, (error) => {
  const traceId = error.response?.headers['x-trace-id']; // axios는 헤더 이름을 소문자로 줌
  console.error(`[API 에러] ${error.response?.data?.code} traceId=${traceId}`);
  return Promise.reject(error);
});
```

- 500 에러 화면에 "문의 번호: a1b2c3d4"처럼 보여 주면, 사용자·팀원이 그 번호만 알려 줘도 원인을 찾을 수 있습니다.
- 백엔드에 버그를 알릴 때: **API 주소, 시각, X-Trace-Id**를 같이 보내 주세요. (토큰이나 비밀번호는 보내지 마세요)
- 브라우저 개발자 도구 → Network → 요청 선택 → Response Headers에서도 볼 수 있습니다.

## 8. 상품 목록 응답 (공동구매 포함)

`GET /api/products?categoryId=1&page=0` (토큰 없이 호출 가능) →

```json
{
  "success": true, "code": "200", "message": "요청 성공",
  "data": {
    "content": [
      {
        "productId": 1,
        "categoryId": 1,
        "categoryName": "피규어",
        "name": "건담 RX-78-2",
        "thumbnailUrl": "https://example.com/gundam.png",
        "itemCondition": "NEW",
        "discontinued": false,
        "avgRating": 0.0,
        "reviewCount": 0,
        "createdAt": "2026-12-08T15:38:16.299409",
        "groupBuy": {
          "groupBuyId": 1,
          "status": "OPEN",
          "originCountry": "일본",
          "itemPrice": 45000,
          "perPersonShippingFee": 10000,
          "targetCount": 2,
          "participantCount": 0,
          "achievementRate": 0,
          "remainingQuantity": 10,
          "endAt": "2026-12-10T23:59:00",
          "dDay": 3
        }
      },
      {
        "productId": 2,
        "categoryId": 1,
        "categoryName": "피규어",
        "name": "자쿠 II",
        "thumbnailUrl": null,
        "itemCondition": "USED",
        "discontinued": false,
        "avgRating": 0.0,
        "reviewCount": 0,
        "createdAt": "2026-12-08T15:38:16.304422",
        "groupBuy": null
      }
    ],
    "page": 0,
    "size": 12,
    "totalElements": 2,
    "totalPages": 1,
    "hasNext": false
  }
}
```

| 필드 | 설명 |
|---|---|
| `page` | 현재 페이지 (**0부터**). 요청 파라미터 `page`도 0부터 |
| `size` | 한 페이지 개수 (기본 12) |
| `hasNext` | 다음 페이지가 있으면 `true` (더 보기 버튼에 사용) |
| `productId`, `categoryId` | ID 필드 이름은 `id`가 아니라 `xxxId` |
| `thumbnailUrl` | 대표 이미지. 없으면 `null` → 기본 이미지 표시 |
| `itemCondition` | `NEW`(신상) / `USED`(중고) |
| `avgRating` | 평균 평점 (리뷰가 없으면 `0.0`), `reviewCount`는 리뷰 수 |
| `groupBuy` | 대표 공동구매. **없으면 `null`**이므로 카드에서 꼭 null 확인 |
| `groupBuy.status` | `OPEN`(모집 중) / `SUCCESS`(목표 달성 마감) / `FAILED`(목표 미달 마감) |
| `groupBuy.itemPrice` | 공동구매 상품 1개 가격 (원). 목록에는 별도 "판매가"가 없습니다 |
| `groupBuy.perPersonShippingFee` | 1인당 배송비 (배송비 총액 ÷ 목표 인원, 올림) |
| `groupBuy.achievementRate` | 모집률 % (참여 인원 ÷ 목표 인원 × 100) |
| `groupBuy.remainingQuantity` | 남은 수량 |
| `groupBuy.endAt` / `dDay` | 마감 시각 / 오늘부터 마감일까지 남은 날 (0이면 오늘 마감, 지났으면 음수) |

- 시각 필드(`createdAt`, `endAt`)는 시간대 없는 한국 시각 문자열입니다 (`"2026-12-10T23:59:00"`).
- 검색·필터·정렬 파라미터(`keyword`, `categoryId`, `itemCondition`, `discontinued`, `groupBuyStatus`, `sortBy` 등)는 Swagger의 Product 항목을 확인하세요.
