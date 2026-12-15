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
| `GET /api/admin/external-products/auto-imports?page=&size=` | 스케줄러가 자동으로 가져온 상품 목록(최근 것부터). `{productId, name, thumbnailUrl, externalSource, externalId, externalUrl, originCountry, importedAt}`. 외부 API 호출 없음 (6장) |
| `GET /api/admin/external-products/gone?page=&size=` | 외부에서 없어져(실제 404 2번 연속) 판매 중단한 상품 목록. `{productId, name, externalSource, externalId, discontinued, goneAt, openGroupBuyCount}`. 외부 API 호출 없음 (7장) |

- 목록·상세에 `imported`(이미 가져왔는지)와 `productId`가 붙는다.
- 가져오기 흐름: 미리보기 → 가져오기(이미지 없이 상품 생성) → `POST /api/admin/products/{productId}/images`로 직접 찍은 사진 업로드 → 공동구매 등록(`originCountry`는 가져오기 응답 값 사용)
- 가져오기는 서버가 외부 상세를 다시 읽어 저장한다(10분 캐시). 이름 등 요청 값은 받지 않는다.
- 같은 외부 상품을 또 가져오면 409 `EXTERNAL_005`, 응답 `data.productId`에 기존 상품 ID.
- 상품 상세(`GET /api/products/{productId}`)에 `externalSource`·`externalUrl`이 있다. 값이 있으면 화면에 5장의 출처 표시를 넣는다. 직접 등록한 상품은 null.

- 실물만: `formats[].name`이 전부 Vinyl·CD·Cassette인 것만 돌려준다. `File`(디지털)이 하나라도 있거나 DVD 등이 섞이면 뺀다. `Box Set`은 Vinyl·CD·Cassette와 함께 있을 때만 통과한다(Box Set만 있으면 뺀다).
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
| (없음) | Product.categoryId, itemCondition | 관리자가 고름 (음반·미디어 카테고리, NEW) |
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

## 6. 자동 가져오기 스케줄러 (2026-12-13 `feat/external-auto-import`)

서버가 주기적으로 Discogs에서 상품을 골라 **우리 상품으로 저장**하고, 직접 그린 커버 이미지를 썸네일로 붙인다. **공동구매는 열지 않는다.** 공동구매 자동 오픈은 백엔드B 담당이다.

- 켜기: 서버 `.env`에 `EXTERNAL_AUTO_IMPORT_ENABLED=true`를 넣고 재시작한다. 기본은 false이고 테스트도 false다.
- 주기: 서버 시작 5분 뒤 1번, 그 뒤로는 앞 실행이 끝나고 6시간마다 1번.
- 한 번 실행
  1. 새로 저장할 수를 정한다: min(5, 40 − 자동 가져온 상품 수). 0이면 외부 API를 부르지 않는다.
  2. "음반·미디어" 카테고리(`EXTERNAL_AUTO_IMPORT_CATEGORY`로 바꿀 수 있음)가 없으면 만든다.
  3. 키워드(`EXTERNAL_AUTO_IMPORT_KEYWORDS`, 기본 `limited edition,japan press,anniversary edition,colored vinyl`) × 형식(Vinyl→CD→Cassette) × 페이지(0~4)를 돌려 가며 검색한다.
  4. 이미 가져온 상품은 뺀다.
  5. 상품마다 `ExternalProductImportService` 가져오기, `ProductImageService` 커버 업로드, 자동 표시 저장을 **한 트랜잭션**으로 한다. 상품 하나가 실패하면 그 상품만 되돌리고(저장한 커버 파일도 지움) 다음 상품으로 넘어간다.
- Discogs 호출 제한
  - 한 번 실행에 최대 15회(검색과 상세 모두 셈)까지만 부른다. 관리자 미리보기와 토큰 한도(분당 60회)를 같이 쓰기 때문이다.
  - 429(`EXTERNAL_002`)나 토큰 오류(`EXTERNAL_004`)가 오면 그 실행은 바로 멈춘다.
- 중복 방지
  - 같은 서버에서 실행이 겹치면 두 번째 실행은 바로 돌아온다.
  - 재시작해서 다시 돌아도 `uk_product_external` 유니크 제약과 `imported` 표시 때문에 같은 외부 상품이 두 번 저장되지 않는다.
- 로그 `[외부 자동 가져오기] 끝`: 필요 수, 저장 수, 검색 횟수(항목 수), 외부 호출 수, 건너뛴 이유별 개수(`ALREADY_IMPORTED`, `DUPLICATE_IN_RUN`, 에러 코드), 중단 이유(`CALL_LIMIT`·`RATE_LIMITED`·`NOT_CONFIGURED`)
- 커버 이미지: 600×600 PNG를 Java2D로 그린다(`CoverImageRenderer`). Discogs 이미지는 쓰지 않는다(2장).
  - 배경색은 형식별로 다르다.
  - 가운데에 "아티스트 - 앨범"을 넣는다. 최대 5줄이고, 넘치면 "…"로 줄인다.
  - 아래쪽에 "형식 · 연도"를 넣는다.
  - 서버 기본 폰트(SansSerif)로 그린다. 그 폰트가 못 그리는 글자(한글 폰트가 없는 서버의 한글 등)는 빼고, 남는 글자가 없으면 "Untitled"로 쓴다.

**자동 가져온 상품 구분·조회 (공동구매 자동 오픈을 붙일 때)**

- 표 `external_auto_import(external_auto_import_id, product_id UNIQUE, external_source, external_id, origin_country NULL, created_at)`. product 테이블은 바꾸지 않았다.
  - `product.external_source`가 있고 이 표에도 있으면 자동 가져온 상품이다.
  - `product.external_source`만 있으면 관리자가 직접 가져온 상품이다.
- 코드
  - `ExternalAutoImportRepository.findAllProductIds()`: 오래된 것부터, `List<Long>`
  - `existsByProductId(productId)`
  - `ExternalAutoImportService.getAutoImportedProducts(pageable)`
- API: `GET /api/admin/external-products/auto-imports`
- SQL 예: 공동구매가 아직 없는 자동 상품

  ```sql
  select a.product_id from external_auto_import a
  where not exists (select 1 from group_buy g where g.product_id = a.product_id)
  order by a.external_auto_import_id;
  ```

- 가격은 Discogs 가격(Restricted Data)을 쓰지 말고 원화로 정한다. 원산지는 가져올 때 저장한 한글 국가 `origin_country`(목록 API의 `originCountry`)를 쓴다. Discogs를 다시 부를 필요가 없다. null이면(국가 없음) "기타" 등으로 정한다.

**약관 6시간 갱신**: 7장 갱신 스케줄러(`EXTERNAL_PRODUCT_REFRESH_ENABLED`)를 먼저 켠 뒤에 자동 가져오기를 켠다.

## 7. 6시간 갱신 스케줄러 (2026-12-13 `feat/external-product-refresh`)

4장 2번 약관(고객에게 보여 주는 Discogs 데이터는 6시간 안에 갱신)을 지키는 스케줄러다. 자동·수동으로 가져온 외부 상품을 모두 다시 읽는다.

- **켜기**
  - 서버 `.env`에 `EXTERNAL_PRODUCT_REFRESH_ENABLED=true`를 넣고 재시작한다. 기본값은 false다.
  - 자동 가져오기와는 따로 켠다. 수동으로 가져온 상품도 갱신해야 하므로, 외부 상품이 하나라도 있으면 켜 둔다.
- **주기와 대상**
  - 서버 시작 10분 뒤 1번, 그 뒤로는 1시간마다 돈다.
  - 마지막 갱신이 5시간을 넘은 ACTIVE 상품을, 한 번도 안 읽은 것부터 오래된 순으로 최대 10개 고른다. 외부 호출은 한 번 실행에 최대 10회다.
  - 1시간에 10개씩이므로 6시간에 60개까지 감당한다. 6시간을 넘긴 상품이 있으면 경고 로그를 남긴다. 늘어나면 `max-products-per-run`이나 `interval`을 조정한다.
- **갱신 상태 표** `external_product_sync`
  - 컬럼: `product_id` UNIQUE, `external_source`, `external_id`, `synced_name`, `synced_description` TEXT, `status`(ACTIVE/GONE), `last_checked_at`, `last_changed_at`, `not_found_count`, `fail_count`, `gone_at`, `created_at`
  - product 테이블은 바꾸지 않는다.
  - 가져올 때(수동·자동) 한 줄을 만든다. 이 기능 전에 가져온 상품은 실행할 때마다 줄을 채운다(backfill). 이렇게 채운 상품은 가장 먼저 갱신된다.
- **바뀐 경우에만 반영**
  - 외부 상세를 다시 읽는다. 이때 캐시는 쓰지 않고, 미리보기 조건(형식·이미지)으로 거르지도 않는다.
  - 이름과 자동 설명("형식 / 레이블 / 연도")을 새로 만들어 기존 값과 비교한다.
  - 바뀐 값만 백엔드B의 `ProductService.updateProduct`로 바꾼다. 수빈님 코드는 바꾸지 않았다.
  - 관리자가 고친 이름, 직접 쓴 설명은 덮어쓰지 않는다. 판단 기준은 `synced_*`와 같은지다.
  - 외부 값이 비어 있으면 지우지 않는다.
  - 이름이 바뀌어도 자동 커버 이미지는 그대로 두고 로그만 남긴다.
  - 자동 가져온 상품은 `external_auto_import.origin_country`도 갱신한다.
- **외부에서 없어진 상품**
  - 실제 HTTP 404가 2번 연속이면 GONE으로 바꾸고 `updateProduct`로 `discontinued=true`를 넣는다.
  - 미리보기 조건에 안 맞게 된 것(이미지 없음 등)은 없어진 것으로 보지 않는다.
  - 404 다음에 성공하면 연속 횟수를 0으로 되돌린다.
  - GONE 상품은 더 이상 갱신하지 않는다.
  - **공동구매는 건드리지 않는다.** OPEN 공동구매가 있으면 실행마다 경고 로그를 남기고 `GET /api/admin/external-products/gone`의 `openGroupBuyCount`에 보인다. 처리 방법은 백엔드B가 정한다.
- **오류 처리**
  - 429나 토큰 오류면 그 실행은 멈춘다.
  - 5xx·타임아웃이면 그 상품만 건너뛴다. `fail_count`를 1 올리고 갱신 시각은 그대로 둬서 다음 실행에 다시 시도한다.
