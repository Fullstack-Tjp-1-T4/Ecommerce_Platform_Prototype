# 💳 프론트 결제 연동 안내 (토스페이먼츠)

> 작성: 박수빈(백엔드B, 백엔드C 이어받음) · 기준: 2026-12-10 subin (develop과 같은 주문·결제 코드)
> API 상세(요청·응답 필드)는 Swagger(`http://localhost:8080/swagger-ui.html`)의 **주문**·**결제** 항목에서 확인하세요.
> 이 문서는 **주문 → 토스 결제창 → 결제 승인** 순서와 실패·취소 처리, 지금 `Payment.tsx`·`PaymentSuccess.tsx`에서 바꿀 점을 정리합니다.
> 응답 형식(`{ success, code, message, data }`)과 토큰 붙이는 법은 [frontend-auth-guide.md](frontend-auth-guide.md)를 참고하세요.

## 목차
1. [전체 흐름](#1-전체-흐름)
2. [① 주문 생성 `POST /api/orders`](#2--주문-생성-post-apiorders)
3. [② 토스 결제창 열기](#3--토스-결제창-열기)
4. [③ 결제 승인 `POST /api/payments/confirm`](#4--결제-승인-post-apipaymentsconfirm)
5. [실패·취소 처리](#5-실패취소-처리)
6. [지금 코드에서 바꿀 점](#6-지금-코드에서-바꿀-점)
7. [로컬에서 시험하기](#7-로컬에서-시험하기)
8. [주문 상태와 결제 상태](#8-주문-상태와-결제-상태)

---

## 1. 전체 흐름

```
[주문서 /order] ──① POST /api/orders──▶ 백엔드: 주문 생성(주문 상태 PENDING), 금액 계산
        │  응답: orderId, orderNumber, orderName, totalPrice
        ▼
[결제 /payment] ──② 토스 결제창 requestPayment(orderId=orderNumber, amount=totalPrice)
        │
        ├─ 성공 → /payment/success?paymentKey=…&orderId=…&amount=…
        │            ──③ POST /api/payments/confirm──▶ 백엔드: 금액 비교·수량 차감·토스 승인 → 주문 PAID, 결제 DONE
        │
        └─ 실패·닫기 → /payment/fail?code=…&message=…&orderId=…  (또는 USER_CANCEL 예외)
                     → 필요하면 POST /api/orders/{orderId}/cancel 로 PENDING 주문 정리
```

핵심 세 가지:
- **금액은 백엔드가 정합니다.** 프론트에서 계산한 `total`·쿠폰 금액이 아니라 ① 응답의 `totalPrice`를 결제창에 넘기세요. (백엔드에는 쿠폰 기능이 없습니다)
- **토스 `orderId`는 프론트에서 만들지 않습니다.** ① 응답의 `orderNumber`를 그대로 씁니다.
- **결제는 ③을 불러야 끝납니다.** 토스 성공 페이지로 돌아온 것만으로는 승인 전이라, ③이 실패하면 결제가 완료되지 않습니다.

세 API 모두 **로그인이 필요합니다** (`Authorization: Bearer {accessToken}`). 토큰이 없으면 401 `AUTH_005`.

---

## 2. ① 주문 생성 `POST /api/orders`

주문서에서 "결제하기"를 누를 때 부릅니다. 배송지는 이때 보냅니다.

**요청**
```json
{
  "items": [
    { "groupBuyId": 3, "quantity": 1 },
    { "groupBuyId": 5, "quantity": 2 }
  ],
  "receiverName": "홍길동",
  "receiverPhone": "010-1234-5678",
  "address": "서울특별시 중구 세종대로 110, 101동 101호"
}
```
- `items`: 장바구니 주문이면 여러 개, 상세 페이지 바로 주문이면 1개. **같은 `groupBuyId`는 한 번만** (수량을 합쳐서)
- `receiverPhone`: `010-1234-5678` 또는 `01012345678` 모두 됩니다.
- 수량은 이때 확인만 하고, **실제 차감은 ③ 결제 승인 때** 합니다.

**응답 201** (값은 예시)
```json
{
  "success": true, "code": "200", "message": "요청 성공",
  "data": {
    "orderId": 12,
    "orderNumber": "ORD20261210150446-K7QX2M9A",
    "orderName": "한정판 러닝화 외 1건",
    "totalPrice": 172000,
    "status": "PENDING"
  }
}
```
| 필드 | 쓰는 곳 |
|---|---|
| `orderId` (숫자) | 주문 상세·취소·구매 확정 API 경로 (`/api/orders/{orderId}`) |
| `orderNumber` (문자열) | 토스 결제창 `orderId`, ③ 승인 요청 `orderId` |
| `orderName` | 토스 결제창 `orderName` (100자 이하로 잘려서 옴) |
| `totalPrice` | 토스 결제창 `amount.value`, 화면의 최종 결제 금액 |

금액 = 공동구매 단가 × 수량 + 공동구매마다 1인당 배송비. (1인당 배송비는 지금 인원 구간의 배송비, 아래 "인원 구간별 배송비" 참고)

**주요 에러**
| code | HTTP | 화면 처리 |
|---|---|---|
| `COMMON_001` | 400 | 입력값 오류. `message`를 그대로 보여 주기 (예: "receiverPhone: …") |
| `GROUP_BUY_004` | 400 | "모집이 끝난 공동구매예요." → 상세·장바구니로 (마감 시각이 지났거나 한정 수량이 다 팔려 마감됨) |
| `GROUP_BUY_001` | 404 | 공동구매 없음 |
| `ORDER_002` | 409 | "남은 수량이 부족해요." → 수량 줄이기 |
| `GROUP_BUY_007` | 409 | 1인당 최대 구매 수량 초과. `message`를 그대로 보여 주기 (예: "… (1인 최대 3개, 이미 결제한 수량 2개)") → 수량 줄이기 |

---

## 3. ② 토스 결제창 열기

`@tosspayments/tosspayments-sdk`(v2)는 지금 코드 그대로 씁니다. **넘기는 값만** ① 응답으로 바꿉니다.

```ts
const order = await apiPost<OrderCreateResponse>("/api/orders", body);

// 성공·실패 페이지에서 쓸 값 저장 (sessionStorage)
savePendingPayment({
  orderId: order.orderId,          // 숫자: 취소 API용
  orderNumber: order.orderNumber,  // 문자열: 토스 orderId
  amount: order.totalPrice,
  methodLabel: selected.label,
});

const tossPayments = await loadTossPayments(TOSS_CLIENT_KEY);
const payment = tossPayments.payment({ customerKey: ANONYMOUS });
await payment.requestPayment({
  method: selected.method,                              // "CARD" 등
  amount: { currency: "KRW", value: order.totalPrice }, // 백엔드 금액
  orderId: order.orderNumber,                           // 백엔드 주문 번호
  orderName: order.orderName,
  successUrl: `${window.location.origin}/payment/success`,
  failUrl: `${window.location.origin}/payment/fail`,
});
```
- 결제수단은 **카드·간편결제처럼 바로 끝나는 것만** 됩니다. 가상계좌처럼 입금 대기가 생기는 결제는 ③에서 `PAYMENT_003`으로 실패하고 바로 환불(취소)됩니다.
- 클라이언트 키(`VITE_TOSS_CLIENT_KEY`, `test_ck_…`)와 백엔드 시크릿 키(`TOSS_SECRET_KEY`, `test_sk_…`)는 **같은 토스 테스트 계정의 한 쌍**이어야 합니다.

---

## 4. ③ 결제 승인 `POST /api/payments/confirm`

토스가 `successUrl`로 돌려보내면 주소에 `paymentKey`·`orderId`·`amount`가 붙어 옵니다. **그대로** 백엔드에 보내세요.

**요청**
```json
{
  "paymentKey": "tgen_20261210150512abcD1",
  "orderId": "ORD20261210150446-K7QX2M9A",
  "amount": 172000
}
```
- 백엔드는 `amount`를 믿지 않고 주문 금액과 비교합니다. 프론트의 sessionStorage 비교는 화면 안내용으로만 남겨도 됩니다.

**응답 200** (값은 예시)
```json
{
  "success": true, "code": "200", "message": "요청 성공",
  "data": {
    "orderId": 12,
    "orderNumber": "ORD20261210150446-K7QX2M9A",
    "orderStatus": "PAID",
    "amount": 172000,
    "method": "카드",
    "paymentStatus": "DONE",
    "approvedAt": "2026-12-10T15:05:20"
  }
}
```
- `orderStatus`는 **주문 상태**(승인 직후 `PAID`), `paymentStatus`는 **결제 상태**(승인 직후 `DONE`)입니다. 둘은 값 목록이 다릅니다. ([8장](#8-주문-상태와-결제-상태))
- 성공하면 백엔드가 **결제한 공동구매를 장바구니에서 지웁니다.** 장바구니 개수 표시를 쓰고 있다면 다시 불러 주세요.
- **같은 요청을 다시 보내도 안전합니다** (새로고침·React StrictMode로 두 번 호출). 같은 `paymentKey`면 다시 승인하지 않고 그 주문의 결제 결과를 200으로 돌려줍니다. (상태 값은 **지금 상태**라, 그사이 취소됐다면 `orderStatus: "CANCELED"`·`paymentStatus: "CANCELED"`로 옵니다)

**주요 에러**: 승인이 실패하면 주문 상태가 `FAILED`가 되고(결제 정보는 만들어지지 않음), **다시 결제하려면 ① 주문부터 새로** 만들어야 합니다.
| code | HTTP | 뜻 | 화면 처리 |
|---|---|---|---|
| `PAYMENT_001` | 400 | 금액 불일치 (주소 조작 등) | "결제 정보가 올바르지 않아요." |
| `GROUP_BUY_004` | 400 | 결제하는 사이 공동구매가 마감됨 (마감 시각이 지났거나, **한정 수량이 다 팔려 바로 마감**됨) | "모집이 끝났어요." |
| `ORDER_002` | 409 | 결제하는 사이 남은 수량이 내 주문 수량보다 적어짐 (아직 다 팔리지는 않음) | "남은 수량이 부족해요." |
| `ORDER_009` | 409 | 주문한 뒤 다른 참여자의 취소로 인원이 구간 경계 아래로 줄어 1인 배송비가 올라감. 토스 승인을 부르지 않아 돈은 나가지 않음 | "참여 인원이 바뀌어 배송비가 달라졌어요." → 주문부터 새로 (새 배송비로 계산됨) |
| `GROUP_BUY_007` | 409 | 같은 공동구매의 다른 주문을 먼저 결제해서 1인당 최대 구매 수량을 넘게 됨 (결제 대기 주문 여러 개를 따로 결제한 경우 등). 토스 승인을 부르지 않아 돈은 나가지 않음 | `message` 보여 주고 수량을 줄여 새로 주문 |
| `PAYMENT_002` | 409 | 이미 다른 결제로 처리된 주문 | 주문 내역으로 이동 |
| `PAYMENT_003` | 502 | 토스 승인 실패 (`message`에 토스 사유 포함) | `message` 보여 주고 다시 시도 |
| `ORDER_001` / `ORDER_004` | 404 / 403 | 주문 없음 / 내 주문 아님 | 오류 안내 |

> 토스에서 승인은 됐는데 백엔드 처리 중 오류가 나면, 백엔드가 토스 결제를 자동으로 취소합니다. 프론트는 에러 메시지만 보여 주면 됩니다.

---

## 5. 실패·취소 처리

| 상황 | 토스가 하는 일 | 프론트 처리 |
|---|---|---|
| 사용자가 결제창을 닫음 | `requestPayment`가 `code: "USER_CANCEL"` 예외를 던짐 (failUrl로 안 감) | 결제 페이지에 그대로 있기. 주문 상태가 아직 `PENDING`이라 같은 `orderNumber`로 다시 결제창을 열 수 있습니다. (토스가 `DUPLICATED_ORDER_ID` 등으로 막으면 주문을 새로 만들기) |
| 카드 거절 등 결제창에서 실패 | `failUrl?code=…&message=…&orderId=…`로 이동 | `message` 보여 주기. "다시 결제하기"는 같은 주문으로 결제창을 다시 열거나, 주문서로 돌아가 새로 주문 |
| ③ 승인 실패 (위 표) | — | 주문 상태가 `FAILED`라 **새 주문 필요**. 주문서(`/order`)나 장바구니로 안내 |
| 결제 안 하고 그만둠 | — | (선택) `POST /api/orders/{orderId}/cancel`로 `PENDING` 주문 취소. 안 해도 수량은 차감되지 않아 문제는 없음 |

**PENDING 주문 취소** (본문 생략 가능)
```
POST /api/orders/12/cancel
→ 200, data = 주문 상세 { "status": "CANCELED", ..., "payment": null }
```
- 주문 상세에서 주문 상태는 `status`, 결제 상태는 `payment.status`입니다. 결제 전 주문은 `payment`가 `null`입니다.
- 결제 완료(주문 `PAID`) 주문도 **공동구매 마감 전까지는** 같은 API로 취소·전액 환불됩니다. 응답은 `status: "CANCELED"`, `payment.status: "CANCELED"`. 마감 뒤에는 409 `ORDER_005`.
- 목표 인원 미달로 공동구매가 실패하면 **백엔드 스케줄러가 자동 환불**합니다. 프론트가 할 일은 없습니다.
  - 장바구니 주문에서 일부 공동구매만 실패하면 그 상품만 환불되어, 주문은 `PAID` 그대로이고 결제는 `PARTIAL_CANCELED`, `refundedAmount`에 환불 금액이 들어갑니다. 모든 상품이 환불되면 주문 `CANCELED`, 결제 `CANCELED`.

### 한정 수량이 다 팔리면 바로 마감 (C29)

- 마지막 수량이 결제되는 순간 공동구매가 **마감 시각을 기다리지 않고 바로 마감**됩니다. 결과는 마감 시각 마감과 같습니다.
  - 참여 인원 ≥ 목표 인원이면 `SUCCESS`, 아니면 `FAILED`가 되고 자동 환불됩니다.
  - 마지막으로 결제한 사람의 승인 응답은 평소처럼 200 `PAID`입니다.
- 마감되면:
  - 장바구니 담기, 주문 생성, 결제 승인이 모두 `GROUP_BUY_004`가 됩니다.
  - 결제 완료 주문의 참여 취소는 409 `ORDER_005`입니다(마감 뒤라서).
  - 그 전에 만들어 둔 결제 대기 주문도 승인하면 `GROUP_BUY_004`가 나고, 돈은 나가지 않습니다(토스 승인을 부르지 않음).
- **`endAt`(예정 마감 시각)은 바뀌지 않습니다.** 마감 여부는 공동구매 `status`로 판단해 주세요.
  - `status`가 `OPEN`이 아니면 D-day·남은 시간 대신 "마감" 표시
  - 장바구니 항목은 `purchasable: false`로 옵니다.
- 수량은 다 팔렸는데 참여 인원이 목표에 못 미치면(한 사람이 여러 개 구매) `FAILED`입니다.
  - 마지막 결제자도 승인 직후 1분 안에 자동 환불될 수 있습니다.
  - 1인당 구매 수량 제한(아래)이 생긴 뒤 등록한 공동구매에서는 생기지 않습니다. 제한 이전 데이터를 위해 남겨 둔 규칙입니다.

### 1인당 구매 수량 제한 (`maxPerMember`)

- 공동구매마다 **회원 1명이 결제할 수 있는 최대 수량** `maxPerMember`가 있습니다. 관리자가 등록할 때 정합니다.
  - 범위: 1 이상, `floor(한정 수량 ÷ 목표 인원)` 이하. 그래서 한정 수량이 다 팔리면 참여 인원은 항상 목표 이상(`SUCCESS`)입니다.
- 응답 위치: 공동구매 상세·목록, 상품 카드·상품 상세의 `groupBuy`, 장바구니 항목(`items[].maxPerMember`)
- 화면:
  - 상품 상세·장바구니에 "1인 최대 N개" 표시
  - 수량 선택 상한은 `min(maxPerMember, remainingQuantity)`
- 셈 기준: **결제 완료한 수량**(취소·환불된 것 제외)만 셉니다. 결제 대기 주문은 세지 않습니다.
  - 장바구니 담기·수량 변경: 이미 결제한 수량 + 장바구니 수량 > N 이면 409 `GROUP_BUY_007`
  - 주문 생성: 이미 결제한 수량 + 주문 수량 > N 이면 409 `GROUP_BUY_007`
  - 결제 승인(최종 판단): 이미 결제한 수량 + 이 주문 수량 > N 이면 409 `GROUP_BUY_007`, 주문 `FAILED`, 돈은 나가지 않음
- 관리자 공동구매 등록 `POST /api/admin/group-buys` 본문에 `maxPerMember`(필수)를 넣어야 합니다.
  - 없거나 0 이하면 400 `COMMON_001`, 상한을 넘으면 400 `GROUP_BUY_006` (`message`에 "최대 N개" 포함)

### 인원 구간별 배송비 (참여 인원이 많을수록 1인 배송비가 낮아짐)

- 공동구매마다 **인원 구간별 1인 배송비**가 있습니다. 관리자가 등록할 때 정하고, 등록 후에는 바뀌지 않습니다.
  - 구간: 10명 미만 / 10~19명 / 20명 이상. 인원이 많은 구간일수록 같거나 낮습니다.
- **결제할 때:** 그 시점 인원 구간(본인 포함)의 배송비로 결제합니다. 주문 생성 응답의 `totalPrice`를 그대로 토스 결제창에 쓰면 됩니다.
  - 예: 9명이 참여 중이면 10번째로 참여하는 사람은 10~19명 구간 배송비
  - 이미 결제한 공동구매에 추가로 주문하면 인원이 늘지 않으므로 지금 구간 배송비
- **마감할 때(목표 달성 `SUCCESS`):** 최종 인원으로 구간을 확정해 `finalShippingFee`에 저장합니다.
  - 확정 배송비보다 더 낸 참여자는 **차액만 자동 부분 환불**됩니다(스케줄러, 보통 1분 안).
    - 주문은 `PAID`(구매 확정했으면 `CONFIRMED`) 그대로, 결제는 `PARTIAL_CANCELED`
    - 주문 상세 `items[].shippingRefundAmount`, `refundedAmount`에 환불 금액이 들어갑니다. "배송비 차액 환불"로 보여 주세요.
  - 덜 낸 참여자(결제 뒤 다른 사람이 취소해 인원이 줄어든 경우)에게 추가 청구는 하지 않습니다.
- **승인할 때 배송비가 올라갔으면** 409 `ORDER_009`입니다(위 표). 새로 주문하면 새 배송비로 계산됩니다.
- 응답 필드 (공동구매 상세·목록, 상품 카드·상품 상세의 `groupBuy`)

| 필드 | 뜻 |
|---|---|
| `shippingFeeTiers` | `[{minParticipants, maxParticipants, shippingFee}]` 세 줄. 마지막 구간 `maxParticipants`는 `null` |
| `perPersonShippingFee` | 지금 새로 참여하면 내는 1인 배송비 (확정됐으면 확정 배송비). `savedShippingFee`·`savingRate`도 이 값 기준 |
| `nextTierParticipantsNeeded`, `nextTierShippingFee` | "N명 더 모이면 1인 배송비 X원" 표시용. 마지막 구간이거나 모집 중이 아니면 `null` |
| `finalShippingFee` | 확정 배송비. 목표 달성 마감 전·실패면 `null` |

- 장바구니 `items[].perPersonShippingFee`는 지금 주문하면 낼 배송비(예상값)입니다. 실제 금액은 주문 생성 응답 기준입니다.
- 관리자 공동구매 등록 `POST /api/admin/group-buys` 본문에 `shippingFeeTier1`(10명 미만)·`shippingFeeTier2`(10~19명)·`shippingFeeTier3`(20명 이상)를 넣어야 합니다(필수, 0 이상).
  - 없으면 400 `COMMON_001`, 인원이 많은 구간이 더 비싸면 400 `GROUP_BUY_008`
  - `totalShippingFee`(해외 배송비 총액)는 안내용으로만 남고 계산에는 쓰지 않습니다.

---

## 6. 지금 코드에서 바꿀 점

### `Order.tsx`
- 지금은 `/payment?total=…&coupon=…`으로 금액만 넘깁니다. → **주문서에서 ① `POST /api/orders`를 부르고**, 응답(`orderId`·`orderNumber`·`orderName`·`totalPrice`)을 결제 페이지로 넘겨 주세요. (sessionStorage 또는 `navigate(..., { state })`)
- 배송지 입력값을 `receiverName`·`receiverPhone`·`address`로 보내야 합니다. 주문할 공동구매 목록(`groupBuyId`·`quantity`)도 필요합니다.

### `Payment.tsx`
| 지금 | 바꿀 것 |
|---|---|
| `createOrderId()`로 프론트에서 주문번호 생성 | 삭제. ① 응답의 `orderNumber` 사용 |
| `?total=`·`?coupon=`으로 금액 계산 (기본값 800000) | ① 응답의 `totalPrice` 사용. 쿠폰 줄은 백엔드에 없으니 빼거나 0으로 |
| `orderName: "주문 상품"` 고정 | ① 응답의 `orderName` |
| `customerKey: ANONYMOUS` ("로그인 기능이 생기면 교체") | 그대로 둬도 됩니다. (결제위젯·빌링을 쓰지 않으면 ANONYMOUS로 충분) |
| 키가 없을 때 임시 결제창 → `markPurchased()` 후 `/signup`으로 이동 | 임시 결제창은 백엔드 결제가 되지 않습니다. 시연용으로 남긴다면 "테스트 키를 넣어 주세요" 안내로 바꾸는 것을 추천 |
| `USER_CANCEL`이면 `clearPendingPayment()` | 주문이 PENDING이라 같은 주문으로 다시 결제할 수 있게 **저장값을 지우지 않는 편**이 낫습니다 |

### `PaymentSuccess.tsx`
- 26행 `TODO`: **여기서 ③ `POST /api/payments/confirm`을 부르세요.** 지금은 sessionStorage만 비교하고 "결제가 완료되었습니다"를 보여 줘서, 실제로는 승인되지 않은 결제가 완료로 보입니다.
- 화면 상태를 **승인 중 → 성공 / 실패** 세 가지로 나눠 주세요. 승인 응답이 오기 전에는 "결제 확인 중…"을 보여 주세요.
- 성공 화면의 주문번호·금액·결제수단은 ③ 응답(`orderNumber`·`amount`·`method`)으로 보여 주세요.
- `clearPendingPayment()`·`markPurchased()`는 **승인 성공 뒤에만** 부르세요.
- StrictMode에서 effect가 두 번 돌아도 백엔드가 같은 결과를 돌려주므로 괜찮지만, 요청을 한 번만 보내려면 `useRef`로 막아 주세요.

```ts
// PaymentSuccess.tsx 예시
const sent = useRef(false);
const [state, setState] = useState<"loading" | "ok" | "fail">("loading");
const [result, setResult] = useState<PaymentConfirmResponse | null>(null);
const [errorMessage, setErrorMessage] = useState("");

useEffect(() => {
  if (sent.current) return;
  sent.current = true;
  const paymentKey = params.get("paymentKey");
  const orderId = params.get("orderId");
  const amount = Number(params.get("amount"));
  if (!paymentKey || !orderId || !amount) { setState("fail"); return; }

  apiPost<PaymentConfirmResponse>("/api/payments/confirm", { paymentKey, orderId, amount })
    .then((res) => { setResult(res); setState("ok"); clearPendingPayment(); markPurchased(); })
    .catch((e) => { setErrorMessage(getErrorMessage(e)); setState("fail"); });
}, [params]);
```

### `PaymentFail.tsx`
- `retryPath`가 `?total=`·`?coupon=`으로 돌아가는데, 바뀐 결제 페이지에 맞춰 **저장해 둔 주문으로 다시 결제**하거나 **주문서로 돌아가게** 바꿔 주세요.

### `paymentStorage.ts`
- `PendingPayment`에 `orderId`(숫자, 취소용)와 `orderNumber`(문자열, 토스용)를 둘 다 담아 주세요. `coupon`은 필요 없으면 빼도 됩니다.

### 타입 (예: `api/orders.ts`)
```ts
export type OrderStatus = "PENDING" | "PAID" | "CONFIRMED" | "CANCELED" | "FAILED"; // 주문 상태
export type PaymentStatus = "DONE" | "PARTIAL_CANCELED" | "CANCELED";               // 결제 상태 (토스 상태 이름과 같음)

export type OrderCreateRequest = {
  items: { groupBuyId: number; quantity: number }[];
  receiverName: string;
  receiverPhone: string;
  address: string;
};
export type OrderCreateResponse = {
  orderId: number;
  orderNumber: string;
  orderName: string;
  totalPrice: number;
  status: OrderStatus;   // 생성 직후 "PENDING"
};
export type PaymentConfirmResponse = {
  orderId: number;
  orderNumber: string;
  orderStatus: OrderStatus;     // 승인 직후 "PAID"
  amount: number;
  method: string;
  paymentStatus: PaymentStatus; // 승인 직후 "DONE"
  approvedAt: string;
};
```

---

## 7. 로컬에서 시험하기

1. 토스 개발자센터에서 **테스트 키 한 쌍**을 받습니다. (`test_ck_…` / `test_sk_…`)
2. 백엔드 `backend/.env`에 `TOSS_SECRET_KEY=test_sk_…`, 프론트 `frontend/.env.local`에 `VITE_TOSS_CLIENT_KEY=test_ck_…`, `VITE_API_BASE_URL=http://localhost:8080`
   - 시크릿 키가 비어 있으면 ③에서 502 `PAYMENT_003`이 납니다.
3. 백엔드를 dev 프로필로 띄우면 시연 회원 `user1~3@test.com`과 모집 중 공동구매가 있습니다. user1으로 로그인해 장바구니 → 주문 → 결제를 해 보세요.
4. 테스트 키 결제는 실제로 돈이 나가지 않습니다. 결과는 토스 개발자센터의 테스트 결제 내역과 `GET /api/orders/me`에서 확인할 수 있습니다.

---

## 8. 주문 상태와 결제 상태

**주문 상태와 결제 상태는 다른 값입니다.** `PAID`는 주문 상태에만, `DONE`은 결제 상태에만 있습니다.

| 주문 상태 (`OrderStatus`) | 뜻 |
|---|---|
| `PENDING` | 결제 대기: 주문만 만들고 승인 전 |
| `PAID` | 결제 완료: 공동구매에 참여한 상태 (일부 상품만 환불된 경우도 `PAID`) |
| `CONFIRMED` | 구매 확정: 구매자가 확정했거나, 배송 완료 7일 뒤 자동 확정 |
| `CANCELED` | 취소·환불: 구매자 취소 또는 공동구매 실패로 전부 환불 |
| `FAILED` | 승인 실패: 다시 결제하려면 주문을 새로 만듦 |

| 결제 상태 (`PaymentStatus`) | 뜻 |
|---|---|
| `DONE` | 승인 완료 |
| `PARTIAL_CANCELED` | 일부 환불 (장바구니 주문 중 실패한 공동구매만 환불) |
| `CANCELED` | 전액 취소·환불 |

응답마다 필드 이름이 다릅니다.

| API | 주문 상태 필드 | 결제 상태 필드 |
|---|---|---|
| `POST /api/orders` (주문 생성) | `status` | 없음 |
| `POST /api/payments/confirm` (결제 승인) | `orderStatus` | `paymentStatus` |
| `GET /api/orders/{orderId}`, `POST /api/orders/{orderId}/cancel` (주문 상세) | `status` | `payment.status` (결제 전이면 `payment: null`) |
| `GET /api/orders/me` (내 주문 목록) | `status` | 없음 |
