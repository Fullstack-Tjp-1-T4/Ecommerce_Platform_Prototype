import { apiGet, apiPost, ApiError, ERROR_CODE, USE_MOCK } from "./client";
import { toPage, type ItemCondition, type Page } from "./products";

// ---------------- 외부 상품 API (기본 Discogs, 관리자 전용) ----------------
// 백엔드 AdminExternalProductController (/api/admin/external-products), docs/external-product-guide.md
//   미리보기(검색·상세)는 저장하지 않고, 가져오기만 우리 상품으로 등록함
//
// ※ 저장·노출 규칙 (Discogs API 이용 약관)
//   이미지·가격은 Discogs Restricted Data → 상품으로 저장하거나 고객 화면에 노출하지 않음 (관리자 미리보기 화면에서 참고만)
//   저장 대상은 CC0 필드(이름·형식·국가·연도·레이블)와 externalId·sourceUrl만
//   Discogs 데이터를 보여 줄 때는 바로 옆에 출처 표시: <a href={sourceUrl}>Data provided by Discogs.</a> (rel="nofollow" 금지)
//
// 공통 에러: 403 AUTH_004 관리자만 / 429 EXTERNAL_002 요청 한도(분당 60회, 서버 전체 공유) /
//           502 EXTERNAL_003 외부 API 오류·시간 초과 / 503 EXTERNAL_004 설정 오류(토큰 없음 등)

export const EXTERNAL_PRODUCTS_PATH = "/api/admin/external-products";

// 출처 표시 문구 (그대로 써야 함)
export const DISCOGS_ATTRIBUTION = "Data provided by Discogs.";
// 비제휴 고지 (푸터 등 공개 화면에 눈에 띄게)
export const DISCOGS_DISCLAIMER =
    "This application uses Discogs’ API but is not affiliated with, sponsored or endorsed by Discogs. ‘Discogs’ is a trademark of Zink Media, LLC.";

// 검색 형식 (백엔드 format 파라미터 값 그대로, 기본 Vinyl)
export const EXTERNAL_FORMATS = ["Vinyl", "CD", "Cassette"] as const;
export type ExternalFormat = (typeof EXTERNAL_FORMATS)[number];
export const EXTERNAL_FORMAT_LABEL: Record<ExternalFormat, string> = { Vinyl: "LP (Vinyl)", CD: "CD", Cassette: "카세트" };

export const EXTERNAL_KEYWORD_MAX = 100; // 검색어 1~100자
export const EXTERNAL_PAGE_MAX = 199;    // 페이지 0~199

// 검색 목록에는 sourceUrl이 없어서, 출처 링크는 release 페이지 주소로 만듦 (상세의 sourceUrl과 같은 페이지)
export const discogsReleaseUrl = (externalId: string) => `https://www.discogs.com/release/${encodeURIComponent(externalId)}`;

// ---------------- 타입 (백엔드 DTO 필드 그대로) ----------------

// ExternalProductSummary: 검색 목록 한 항목 (가격 없음)
export type ExternalProductSummary = {
    externalId: string;          // Discogs release ID
    name: string;                // "아티스트 - 앨범"
    imageUrl: string;            // Restricted Data: 관리자 참고용 (저장·고객 노출 금지)
    country: string;             // 발매 국가 원문 (예: "US")
    originCountry: string;       // 한글 국가명 (매핑에 없으면 원문)
    format: string;              // 예: "Vinyl, LP, Limited Edition"
    imported: boolean;           // 이미 우리 상품으로 가져왔는지
    productId: number | null;    // 가져온 상품 ID (안 가져왔으면 null)
};

// ExternalProductSearchResult: 검색 결과 한 페이지
export type ExternalProductSearchResult = {
    source: string;                       // "discogs"
    content: ExternalProductSummary[];    // 디지털·이미지 없음 등은 빠져서 size보다 적을 수 있음
    page: number;                         // 0부터
    size: number;                         // 외부 API에 요청한 페이지 크기
    totalPages: number;                   // 외부 API 기준 전체 페이지 수 (거르기 전)
    hasNext: boolean;
    excludedCount: number;                // 이 페이지에서 걸러진 항목 수
};

// ReleaseFormat: Discogs formats[] 한 항목
export type ReleaseFormat = {
    name: string;              // "Vinyl"
    quantity: number;          // 장수
    descriptions: string[];    // ["LP", "Album", "Limited Edition"]
    text: string | null;       // 자유 입력 설명 (색 등)
};

// ExternalProductDetail: 단건 상세 (10분 캐시)
export type ExternalProductDetail = {
    source: string;
    externalId: string;
    name: string;
    imageUrl: string;                     // Restricted Data: 관리자 참고용
    imageUrls: string[];                  // Restricted Data: 관리자 참고용, 대표 이미지가 맨 앞
    country: string;
    originCountry: string;
    format: string;                       // 예: 'Vinyl, 12"'
    referencePriceUsd: number | null;     // 참고 가격 USD (Discogs 마켓 최저가, 매물 없으면 null). 원화 판매가 아님. Restricted Data
    numForSale: number | null;            // 마켓 매물 수. Restricted Data
    estimatedWeightGrams: number | null;  // 예상 무게(g), 배송비 참고용 (저장 안 함)
    releaseYear: number | null;           // 발매 연도
    labels: string[];                     // 레이블 이름
    sourceUrl: string;                    // Discogs 상품 페이지 (출처 링크, 저장 대상)
    imported: boolean;
    productId: number | null;
    formats: ReleaseFormat[];             // 형식 목록 (공동구매 가격 계산용)
};

// ExternalProductImportRequest: 가져오기 요청 (상품명·형식 등은 서버가 외부 상세를 다시 읽음)
export type ExternalProductImportRequest = {
    categoryId: number;              // 필수 (예: 음반)
    itemCondition?: ItemCondition;   // 기본 NEW
    description?: string;            // 선택, 5000자 이하. 비우면 "형식 / 레이블 / 연도"로 자동 작성
};
export const EXTERNAL_IMPORT_DESCRIPTION_MAX = 5000;

// ExternalProductImportResponse: 가져오기 결과 → 다음 단계: 사진 업로드 → 공동구매 등록(originCountry 사용)
export type ExternalProductImportResponse = {
    productId: number;
    name: string;
    originCountry: string | null;   // 공동구매 등록 원산지로 쓸 한글 국가명 (모르면 null)
    externalSource: string;
    externalId: string;
};

// AutoImportedProductResponse: 스케줄러가 자동으로 가져온 상품 (공동구매는 자동으로 안 열림)
export type AutoImportedProduct = {
    productId: number;
    name: string;
    thumbnailUrl: string | null;    // 서버가 직접 그린 커버 이미지 (Discogs 이미지 아님)
    externalSource: string;
    externalId: string;
    externalUrl: string;            // 출처 표시 링크
    originCountry: string | null;   // 공동구매 originCountry용 (없으면 null)
    importedAt: string;
};

// GoneExternalProductResponse: 외부에서 없어져(실제 404 2번 연속) 판매 중단한 상품
export type GoneExternalProduct = {
    productId: number;
    name: string;
    externalSource: string;
    externalId: string;
    discontinued: boolean;       // 판매 중단 여부 (관리자가 다시 바꿀 수 있음)
    goneAt: string;              // 외부에서 없어졌다고 판단한 시각
    openGroupBuyCount: number;   // 이 상품의 OPEN 공동구매 수 (0보다 크면 관리자가 처리해야 함)
};

// ---------------- API ----------------

// GET /api/admin/external-products?keyword=&page=&format= (실물 음반만, 가격 없음)
// 400 COMMON_001 검색어 없음·100자 초과 / 페이지 범위(0~199) / 형식이 Vinyl·CD·Cassette가 아님
export async function searchExternalProducts(
    keyword: string,
    format: ExternalFormat = "Vinyl",
    page = 0,
    signal?: AbortSignal
): Promise<ExternalProductSearchResult> {
    if (USE_MOCK) return mockSearch(keyword, format, page);
    return apiGet<ExternalProductSearchResult>(EXTERNAL_PRODUCTS_PATH, { keyword, page, format }, signal, { auth: true });
}

// GET /api/admin/external-products/{externalId} (참고 가격 USD·매물 수 포함, 10분 캐시)
// 400 COMMON_001 externalId가 숫자가 아님 / 404 EXTERNAL_001 없음·미리보기 대상 아님
export async function fetchExternalProductDetail(externalId: string, signal?: AbortSignal): Promise<ExternalProductDetail> {
    if (USE_MOCK) return mockDetail(externalId);
    return apiGet<ExternalProductDetail>(`${EXTERNAL_PRODUCTS_PATH}/${encodeURIComponent(externalId)}`, {}, signal, { auth: true });
}

// POST /api/admin/external-products/{externalId}/import → 201
// 400 COMMON_001 카테고리 없음·설명 5000자 초과 / 404 CATEGORY_001·EXTERNAL_001 / 409 EXTERNAL_005 (data.productId = 기존 상품)
export async function importExternalProduct(
    externalId: string,
    body: ExternalProductImportRequest,
    signal?: AbortSignal
): Promise<ExternalProductImportResponse> {
    if (USE_MOCK) return mockImport(externalId, body);
    return apiPost<ExternalProductImportResponse>(`${EXTERNAL_PRODUCTS_PATH}/${encodeURIComponent(externalId)}/import`, body, signal);
}

// 409 EXTERNAL_005의 기존 상품 ID (없으면 null)
export function alreadyImportedProductId(e: unknown): number | null {
    if (!(e instanceof ApiError) || e.code !== ERROR_CODE.EXTERNAL_ALREADY_IMPORTED) return null;
    const id = (e.data as { productId?: unknown } | undefined)?.productId;
    return typeof id === "number" ? id : null;
}

// GET /api/admin/external-products/auto-imports?page=&size= (최근 것부터, 외부 API 호출 없음)
export async function fetchAutoImportedProducts(page = 0, size = 20, signal?: AbortSignal): Promise<Page<AutoImportedProduct>> {
    if (USE_MOCK) return mockPage(mockAutoImports, page, size);
    return toPage(await apiGet<Page<AutoImportedProduct>>(`${EXTERNAL_PRODUCTS_PATH}/auto-imports`, { page, size }, signal, { auth: true }));
}

// GET /api/admin/external-products/gone?page=&size= (최근 것부터, 외부 API 호출 없음)
export async function fetchGoneExternalProducts(page = 0, size = 20, signal?: AbortSignal): Promise<Page<GoneExternalProduct>> {
    if (USE_MOCK) return mockPage(mockGone, page, size);
    return toPage(await apiGet<Page<GoneExternalProduct>>(`${EXTERNAL_PRODUCTS_PATH}/gone`, { page, size }, signal, { auth: true }));
}

// ---------------- 예시 데이터 (백엔드 연결 전, USE_MOCK) ----------------
// 이미지는 빈 값(관리자 화면에서 자리표시로 보임)
const mockItems: ExternalProductDetail[] = [
    {
        source: "discogs", externalId: "104277", name: "Cage - Radiohead", imageUrl: "", imageUrls: [],
        country: "US", originCountry: "미국", format: 'Vinyl, 12"', referencePriceUsd: 20.78, numForSale: 17,
        estimatedWeightGrams: 230, releaseYear: 1997, labels: ["Fondle 'Em Records"],
        sourceUrl: "https://www.discogs.com/release/104277-Cage-Radiohead", imported: false, productId: null,
        formats: [{ name: "Vinyl", quantity: 1, descriptions: ['12"'], text: null }],
    },
    {
        source: "discogs", externalId: "1234567", name: "Example Artist - Anniversary Edition", imageUrl: "", imageUrls: [],
        country: "Japan", originCountry: "일본", format: "Vinyl, LP, Limited Edition", referencePriceUsd: null, numForSale: 0,
        estimatedWeightGrams: 460, releaseYear: 2020, labels: ["Example Records"],
        sourceUrl: "https://www.discogs.com/release/1234567", imported: false, productId: null,
        formats: [{ name: "Vinyl", quantity: 2, descriptions: ["LP", "Limited Edition"], text: "Red Marbled" }],
    },
];

let mockNextProductId = 500;
const mockAutoImports: AutoImportedProduct[] = [
    {
        productId: 21, name: "Sample Band - Colored Vinyl", thumbnailUrl: null, externalSource: "discogs", externalId: "777001",
        externalUrl: "https://www.discogs.com/release/777001", originCountry: "일본", importedAt: "2026-12-14T09:00:00",
    },
];
const mockGone: GoneExternalProduct[] = [
    { productId: 22, name: "Removed Artist - Lost Album", externalSource: "discogs", externalId: "777002", discontinued: true, goneAt: "2026-12-14T15:00:00", openGroupBuyCount: 1 },
];

function mockDelay(ms = 250) {
    return new Promise((r) => setTimeout(r, ms));
}

function toSummary(d: ExternalProductDetail): ExternalProductSummary {
    const { externalId, name, imageUrl, country, originCountry, format, imported, productId } = d;
    return { externalId, name, imageUrl, country, originCountry, format, imported, productId };
}

async function mockSearch(keyword: string, format: ExternalFormat, page: number): Promise<ExternalProductSearchResult> {
    await mockDelay();
    const k = keyword.trim();
    if (!k || k.length > EXTERNAL_KEYWORD_MAX) throw new ApiError(400, ERROR_CODE.INVALID_INPUT, "keyword: 검색어는 1~100자로 입력해 주세요.");
    const list = page === 0 ? mockItems.filter((m) => m.format.startsWith(format)) : [];
    return { source: "discogs", content: list.map(toSummary), page, size: 20, totalPages: 1, hasNext: false, excludedCount: page === 0 ? 1 : 0 };
}

async function mockDetail(externalId: string): Promise<ExternalProductDetail> {
    await mockDelay();
    if (!/^\d+$/.test(externalId)) throw new ApiError(400, ERROR_CODE.INVALID_INPUT, "externalId: 숫자여야 합니다.");
    const d = mockItems.find((m) => m.externalId === externalId);
    if (!d) throw new ApiError(404, ERROR_CODE.EXTERNAL_NOT_FOUND, "외부 상품을 찾을 수 없거나 미리보기 대상이 아닙니다.");
    return { ...d };
}

async function mockImport(externalId: string, body: ExternalProductImportRequest): Promise<ExternalProductImportResponse> {
    await mockDelay(400);
    const d = mockItems.find((m) => m.externalId === externalId);
    if (!d) throw new ApiError(404, ERROR_CODE.EXTERNAL_NOT_FOUND, "외부 상품을 찾을 수 없거나 미리보기 대상이 아닙니다.");
    if (!body.categoryId) throw new ApiError(400, ERROR_CODE.INVALID_INPUT, "categoryId: 카테고리를 선택해 주세요.");
    if (d.imported) throw new ApiError(409, ERROR_CODE.EXTERNAL_ALREADY_IMPORTED, "이미 가져온 외부 상품입니다.", { productId: d.productId });
    d.imported = true;
    d.productId = ++mockNextProductId;
    return { productId: d.productId, name: d.name, originCountry: d.originCountry, externalSource: "discogs", externalId };
}

async function mockPage<T>(list: T[], page: number, size: number): Promise<Page<T>> {
    await mockDelay();
    const content = list.slice(page * size, (page + 1) * size);
    const totalPages = Math.ceil(list.length / size);
    return { content, totalElements: list.length, totalPages, page, size, hasNext: page + 1 < totalPages };
}
