# 외부 상품 API(Discogs) 연동 가이드

> 작성: 임지연(백엔드A) · 기준: 2026-12-11 `feat/external-products`, 2026-12-13 가져오기 추가 `feat/external-product-import`
> 대상: 외부 상품 **저장 기능**을 만들 백엔드B(박수빈), 화면에 출처를 표시할 프론트 담당

관리자 **미리보기(조회)** 와 **가져오기(우리 상품으로 등록)** 가 있다. 저장은 2장 규칙(CC0 필드와 출처만)을 따른다.

## 1. 지금 있는 API (ADMIN 전용)

| API | 설명 |
|---|---|
| `GET /api/admin/external-products?keyword=&page=&format=` | 검색 목록. `page`는 0부터(최대 199), `format`은 `Vinyl`(기본)·`CD`·`Cassette`. 가격 없음 |
| `GET /api/admin/external-products/{externalId}` | 단건 상세. 참고 가격(USD)·매물 수·무게·연도·레이블·Discogs 웹 주소 포함. 10분 캐시 |
| `POST /api/admin/external-products/{externalId}/import` | 가져오기. 요청 `{categoryId(필수), itemCondition(기본 NEW), description(선택)}` → 201 `{productId, name, originCountry, externalSource, externalId}` |

- 목록·상세에 `imported`(이미 가져왔는지)와 `productId`가 붙는다.
- 가져오기 흐름: 미리보기 → 가져오기(이미지 없이 상품 생성) → `POST /api/admin/products/{productId}/images`로 직접 찍은 사진 업로드 → 공동구매 등록(`originCountry`는 가져오기 응답 값 사용)
- 가져오기는 서버가 외부 상세를 다시 읽어 저장한다(10분 캐시). 이름 등 요청 값은 받지 않는다.
- 같은 외부 상품을 또 가져오면 409 `EXTERNAL_005`, 응답 `data.productId`에 기존 상품 ID.
- 상품 상세(`GET /api/products/{productId}`)에 `externalSource`·`externalUrl`이 있다. 값이 있으면 화면에 5장의 출처 표시를 넣는다. 직접 등록한 상품은 null.

- 실물만: `formats[].name`이 전부 Vinyl·CD·Cassette인 것만 돌려준다. `File`(디지털)이 하나라도 있거나 DVD·Box Set 등이 섞이면 뺀다.
- 이미지가 비었거나 Discogs 자리표시 이미지(`spacer.gif`)면 뺀다. (목록의 `excludedCount`, 서버 로그에 이유별 개수)
- 상품명은 "아티스트 - 앨범". Discogs의 동명이인 꼬리표 "(2)"는 아티스트 부분에서만 뗀다.
- `originCountry`: 자주 나오는 국가는 한글(US→미국, Japan→일본, UK→영국, Germany→독일, France→프랑스, Europe→유럽 등), 매핑에 없으면 원문. 원문은 `country`에 그대로 있다.
- 에러: `EXTERNAL_001`(404 없음·미리보기 대상 아님), `EXTERNAL_002`(429 요청 한도), `EXTERNAL_003`(502 통신 실패·타임아웃), `EXTERNAL_004`(503 토큰 없음·잘못된 토큰·지원하지 않는 소스), `EXTERNAL_005`(409 이미 가져온 외부 상품)
- 설정: `backend/.env`의 `DISCOGS_TOKEN`, `EXTERNAL_PRODUCT_SOURCE`(기본 `discogs`). 토큰이 없으면 이 API만 503이고 서버는 정상으로 뜬다.
- 코드: `com.shop.domain.external` (`ExternalProductClient` 인터페이스 ← `DiscogsProductClient`. 다른 소스는 같은 인터페이스로 추가)

## 2. 저장 규칙 (가장 중요)

**이미지·가격은 Discogs Restricted Data라 상품으로 저장하거나 고객 화면에 노출하지 않음. 저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만.**

- 미리보기 응답의 이미지(`imageUrl`, `imageUrls`)와 가격(`referencePriceUsd`, `numForSale`)은 **관리자 참고용**이다. 그래서 미리보기 API는 ADMIN 전용으로 둔다.
- 상품 이미지는 관리자가 직접 촬영·업로드한다. (Discogs 이미지 URL을 `thumbnailUrl`에 넣거나 내려받아 저장하지 않는다)
- 판매가는 관리자가 공동구매를 열 때 원화로 직접 입력한다. (USD 참고가를 환산해 자동으로 넣지 않는다)

## 3. Product/GroupBuy 매핑 (가져오기 구현 기준)

| 외부 응답 | 우리 필드 | 비고 |
|---|---|---|
| `name` | Product.name | "아티스트 - 앨범" (CC0) |
| `imageUrl`, `imageUrls` | **저장하지 않음, 관리자가 직접 업로드** | Restricted Data. Product.thumbnailUrl·imageUrls는 업로드한 사진으로 채운다 |
| `format`, `labels`, `releaseYear` | Product.description (관리자가 설명을 비우면 자동 작성) | "형식 / 레이블 / 연도", 예: "Vinyl, LP / Fondle 'Em Records / 1997" (CC0) |
| (없음) | Product.categoryId, itemCondition | 관리자가 고름 (음반 카테고리, NEW) |
| `originCountry` | GroupBuy.originCountry | 한글, 컬럼 길이 50 안 (국가는 CC0) |
| `referencePriceUsd`, `numForSale` | **저장하지 않음** | Restricted Data(마켓 데이터). 관리자가 itemPrice를 원화로 입력할 때 참고만 |
| `estimatedWeightGrams` | 저장하지 않음 | totalShippingFee 정할 때 참고 |
| `source`, `externalId`, `sourceUrl` | product.external_source(20) / external_id(50) / external_url(500), 모두 NULL 허용 | 유니크 `uk_product_external(external_source, external_id)`. 직접 등록 상품은 모두 NULL이라 영향 없음 |
| (없음) | targetCount, maxCount, maxPerMember, 기간, 배송비 | 관리자 입력 |

## 4. Discogs API 이용 약관 요약 (우리가 지킬 것)

원문: https://support.discogs.com/hc/en-us/articles/360009334593-API-Terms-of-Use (2025-05-27 개정본 기준. 바뀔 수 있으니 저장 기능 만들 때 다시 확인)

1. **데이터 구분**
   - CC0(자유 사용): 발매 제목·날짜·형식·식별자·크레딧, 아티스트 이름, 레이블 이름 등
   - Restricted Data(상업적 사용·제3자 전달 금지): **마켓 데이터(가격·매물·판매 이력)**, **이미지**, 회원 데이터
2. **신선도·저장**: Discogs 사이트보다 6시간 넘게 오래된 데이터를 보여 주면 안 되고, 서비스에 필요한 것보다 오래 캐시·저장하면 안 된다.
   → CC0 필드라도 DB에 저장해 고객에게 보여 주면 **6시간 안에 갱신**하는 방법(스케줄러로 다시 조회 등)을 같이 정해야 한다.
3. **요청 한도**: 인증 요청 분당 60회. 키를 여러 개 만들어 한도를 피하면 안 된다. (로컬·EC2가 같은 토큰을 쓰면 한도를 나눠 쓴다)
4. **금지된 상업적 이용 예시**: API·데이터를 제3자에게 팔거나 넘기기, Discogs가 무료로 주는 데이터에 요금 받기, Discogs 밖 사이트로 트래픽을 몰기 위한 사용, Discogs 마켓을 우회하는 사용. 애매하면 Discogs 헬프센터에 문의한다.
5. **User-Agent**: 앱 이름이 드러나는 User-Agent를 보낸다. (우리: `Team4GroupBuy/1.0 +https://team4-shop.duckdns.org`)

## 5. 출처 표시·비제휴 고지 (화면에 넣을 문구)

화면 작업은 프론트 담당과 따로 정한다. 문구는 아래를 그대로 쓴다.

**출처 표시**: Discogs 데이터(상품명·형식·국가·연도·레이블 등)를 보여 주는 곳 **바로 옆**에

```html
<a href="{sourceUrl}">Data provided by Discogs.</a>
```

- 링크는 그 데이터가 있는 discogs.com 페이지(`sourceUrl`, 예: `https://www.discogs.com/release/104277-...`)
- `rel="nofollow"` 등 검색 순위 전달을 막는 속성을 쓰지 않는다. (새 탭으로 열 때 `rel="noopener"`는 괜찮다)

**비제휴 고지**: 앱의 공개 화면(푸터 등)이나 이용약관·안내 문서에 눈에 띄게

> This application uses Discogs’ API but is not affiliated with, sponsored or endorsed by Discogs. ‘Discogs’ is a trademark of Zink Media, LLC.

- Discogs 로고·이름을 우리 서비스가 제휴·보증받은 것처럼 쓰지 않는다.
