import { apiGet, ApiError, ERROR_CODE, USE_MOCK } from "./client";

// ---------------- 타입 ----------------
// ※ 응답 필드 이름은 Swagger(GET /api/products, GET /api/categories)를 보고 맞춰야 함
export type ItemCondition = "NEW" | "USED";
export type SortBy = "LATEST" | "ACHIEVEMENT_RATE" | "DEADLINE" | "RATING";

export type Category = {
    id: number;
    name: string;
};

// 카드용 공동구매 정보 (공동구매가 없는 상품은 null)
export type GroupBuy = {
    id: number;
    status: string;              // OPEN 등
    price: number;               // 공동구매가
    shippingSaving: number;      // 배송비 절감액
    currentParticipants: number; // 현재 인원
    targetParticipants: number;  // 목표 인원
    deadline: string;            // 마감일 (예: "2026-12-13")
};

export type ProductSummary = {
    id: number;
    name: string;
    categoryName: string;
    itemCondition: ItemCondition;
    discontinued: boolean;
    price: number;               // 판매가
    imageUrl: string | null;
    groupBuy: GroupBuy | null;
};

// Spring Page 형식
export type Page<T> = {
    content: T[];
    totalElements: number;
    totalPages: number;
    number: number; // 현재 페이지 (0부터)
    size: number;
};

export type ProductQuery = {
    keyword?: string;
    categoryId?: string;
    itemCondition?: ItemCondition;   // 신상 NEW / 중고 USED
    discontinued?: boolean;          // 단종 true / 판매 중 false
    groupBuyStatus?: "OPEN";         // 모집 중만
    sortBy?: SortBy;
    page?: number;                   // 0부터
};

export const PAGE_SIZE = 12; // 백엔드 기본값

// ---------------- API ----------------
// GET /api/products → 없는 categoryId면 404 CATEGORY_001
export async function fetchProducts(query: ProductQuery, signal?: AbortSignal): Promise<Page<ProductSummary>> {
    if (USE_MOCK) return mockFetchProducts(query);
    const data = await apiGet<Page<ProductSummary> | ProductSummary[]>("/api/products", query, signal);
    // 배열로만 내려오는 경우도 처리
    return Array.isArray(data)
        ? { content: data, totalElements: data.length, totalPages: 1, number: 0, size: data.length }
        : data;
}

// GET /api/categories
export async function fetchCategories(signal?: AbortSignal): Promise<Category[]> {
    if (USE_MOCK) return mockCategories;
    return apiGet<Category[]>("/api/categories", {}, signal);
}

// ---------------- 예시 데이터 (백엔드 연결 전) ----------------
const mockCategories: Category[] = [
    { id: 1, name: "캐릭터 굿즈" },
    { id: 2, name: "피규어" },
    { id: 3, name: "봉제인형" },
];

// image는 사진 추가 전까지 null
const mockProducts: (ProductSummary & { categoryId: number; rating: number })[] = [
    {
        id: 1, name: "단종 굿즈 세트", categoryId: 1, categoryName: "캐릭터 굿즈", itemCondition: "NEW", discontinued: true,
        price: 99000, imageUrl: null, rating: 4.7,
        groupBuy: { id: 11, status: "OPEN", price: 89000, shippingSaving: 28000, currentParticipants: 18, targetParticipants: 30, deadline: "2026-12-13" },
    },
    {
        id: 2, name: "행사 한정 피규어", categoryId: 2, categoryName: "피규어", itemCondition: "NEW", discontinued: false,
        price: 140000, imageUrl: null, rating: 4.3,
        groupBuy: { id: 12, status: "OPEN", price: 125000, shippingSaving: 32000, currentParticipants: 9, targetParticipants: 30, deadline: "2026-12-20" },
    },
    {
        id: 3, name: "한정판 봉제 인형", categoryId: 3, categoryName: "봉제인형", itemCondition: "NEW", discontinued: false,
        price: 52000, imageUrl: null, rating: 4.9,
        groupBuy: { id: 13, status: "CLOSED", price: 45000, shippingSaving: 18000, currentParticipants: 30, targetParticipants: 30, deadline: "2026-12-05" },
    },
    {
        id: 4, name: "중고 한정 피규어", categoryId: 2, categoryName: "피규어", itemCondition: "USED", discontinued: true,
        price: 68000, imageUrl: null, rating: 4.1,
        groupBuy: null,
    },
];

const rate = (p: ProductSummary) => (p.groupBuy ? p.groupBuy.currentParticipants / p.groupBuy.targetParticipants : -1);
const mockSorts: Record<SortBy, (a: (typeof mockProducts)[number], b: (typeof mockProducts)[number]) => number> = {
    LATEST: (a, b) => b.id - a.id,
    ACHIEVEMENT_RATE: (a, b) => rate(b) - rate(a),
    DEADLINE: (a, b) => (a.groupBuy?.deadline ?? "9999").localeCompare(b.groupBuy?.deadline ?? "9999"),
    RATING: (a, b) => b.rating - a.rating,
};

async function mockFetchProducts(q: ProductQuery): Promise<Page<ProductSummary>> {
    await new Promise((r) => setTimeout(r, 300));
    // 없는 categoryId → 백엔드와 같은 404 + CATEGORY_001
    if (q.categoryId && !mockCategories.some((c) => String(c.id) === q.categoryId)) {
        throw new ApiError(404, ERROR_CODE.CATEGORY_NOT_FOUND, "카테고리를 찾을 수 없습니다.");
    }
    const keyword = (q.keyword ?? "").toLowerCase();
    const list = mockProducts
        .filter((p) =>
            (!keyword || p.name.toLowerCase().includes(keyword)) &&
            (!q.categoryId || String(p.categoryId) === q.categoryId) &&
            (!q.itemCondition || p.itemCondition === q.itemCondition) &&
            (q.discontinued === undefined || p.discontinued === q.discontinued) &&
            (!q.groupBuyStatus || p.groupBuy?.status === q.groupBuyStatus)
        )
        .sort(mockSorts[q.sortBy ?? "LATEST"]);

    const page = q.page ?? 0;
    return {
        content: list.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE),
        totalElements: list.length,
        totalPages: Math.ceil(list.length / PAGE_SIZE),
        number: page,
        size: PAGE_SIZE,
    };
}
