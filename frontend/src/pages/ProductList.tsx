import { useCallback, useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { SlidersHorizontal, X } from "lucide-react";
import { fixedFilterGroups } from "../components/filterOptions";
import PcHeader from "../components/PcHeader";
import MobileFilterDrawer from "../components/MobileFilterDrawer";
import Image from "../components/Image";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import "./ProductList.css";
import "./shop.css";
import { ApiError, ERROR_CODE, getErrorMessage, isAbortError } from "../api/client";
import {
    fetchCategories,
    fetchProducts,
    type Category as CategoryItem,
    type ItemCondition,
    type Page,
    type ProductSummary,
    type SortBy,
    toCardProps,
} from "../api/products";

// PC 필터는 헤더의 "전체" 패널(Category)에서 고름 → 여기서는 고른 조건을 칩으로 보여주고 하나씩 뺄 수 있게 함
// 모바일 상태 칩: 하나만 선택 ("전체" = 상태 조건 없음)
// 그 밖의 조건(카테고리·모집·원산지)은 오른쪽 [필터] 버튼 → 아래에서 올라오는 패널(MobileFilterDrawer)
const mobileStatusChips: { label: string; itemCondition: string | null; discontinued: string | null }[] = [
    { label: "전체", itemCondition: null, discontinued: null },
    { label: "신상", itemCondition: "NEW", discontinued: null },
    { label: "중고", itemCondition: "USED", discontinued: null },
    { label: "단종", itemCondition: null, discontinued: "true" },
];

const sortOptions: { value: SortBy; label: string }[] = [
    { value: "LATEST", label: "최신순" },
    { value: "ACHIEVEMENT_RATE", label: "모집률순" },
    { value: "DEADLINE", label: "마감 임박순" },
    { value: "REMAINING", label: "남은 수량순" },
    { value: "RATING", label: "평점순" },
];
const DEFAULT_SORT: SortBy = "LATEST"; // 백엔드 기본값과 같음

export default function ProductList() {
    const isMobile = useIsMobile();
    const navigate = useNavigate();
    const location = useLocation();
    // 검색·필터·정렬·페이지는 모두 주소에 저장 → 링크 공유/새로고침해도 유지
    // 예: /products?keyword=피규어&categoryId=2&itemCondition=USED&discontinued=true&sortBy=LATEST&page=2
    const [searchParams, setSearchParams] = useSearchParams();
    const keyword = searchParams.get("keyword") ?? "";
    const sortBy = (searchParams.get("sortBy") as SortBy | null) ?? DEFAULT_SORT;
    const page = Math.max(Number(searchParams.get("page")) || 1, 1); // 주소는 1부터, 백엔드는 0부터

    const [title, setTitle] = useState(keyword);

    // 모바일 필터 패널 ([필터] 버튼으로 엶)
    const [filterOpen, setFilterOpen] = useState(false);
    const closeFilter = useCallback(() => setFilterOpen(false), []);
    // 주소의 검색어가 바뀌면(전체 목록 이동 등) 입력창도 맞춤
    const [prevKeyword, setPrevKeyword] = useState(keyword);
    if (keyword !== prevKeyword) {
        setPrevKeyword(keyword);
        setTitle(keyword);
    }

    // CATEGORY_001로 전체 목록에 왔을 때 보여줄 안내
    const notice = (location.state as { notice?: string } | null)?.notice;

    // 카테고리 목록 (GET /api/categories)
    const [categories, setCategories] = useState<CategoryItem[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then(setCategories)
            .catch(() => {}); // 실패하면 카테고리 필터만 안 보임
        return () => controller.abort();
    }, []);

    // 상품 목록 (GET /api/products)
    const [retry, setRetry] = useState(0);
    const queryString = searchParams.toString();
    const requestKey = `${queryString}|${retry}`;
    // 어떤 요청의 결과인지 key로 구분 → key가 다르면 아직 불러오는 중
    const [result, setResult] = useState<{ key: string; page: Page<ProductSummary> | null; error: unknown }>({
        key: "",
        page: null,
        error: null,
    });
    const loading = result.key !== requestKey;

    useEffect(() => {
        const params = new URLSearchParams(queryString);
        const controller = new AbortController();

        // ※ 값이 없거나 비어 있으면 undefined → 서버로 안 보냄 → 해당 조건은 "전체"
        //   (undefined/빈 값 파라미터를 빼는 처리는 api/client.ts apiGet에서 한 번 더 함)
        const get = (key: string) => params.get(key)?.trim() || undefined;
        const itemCondition = get("itemCondition");
        fetchProducts(
            {
                keyword: get("keyword"),
                categoryId: get("categoryId"),
                // 신상·중고: NEW/USED 일 때만 보냄, 그 외(빈 값 포함)는 전체
                itemCondition: itemCondition === "NEW" || itemCondition === "USED" ? (itemCondition as ItemCondition) : undefined,
                // 단종: "true"일 때만 discontinued=true, 그 외(빈 값 포함)는 전체
                discontinued: get("discontinued") === "true" ? true : undefined,
                groupBuyStatus: get("groupBuyStatus") === "OPEN" ? "OPEN" : undefined,
                // 원산지: 값이 있을 때만 country=일본 처럼 보냄, 비어 있으면 전체
                originCountry: get("country"),
                // 배송지: REMOTE(제주·도서산간)일 때만 보냄, 국내 일반(DOMESTIC)은 전체라 안 보냄
                shippingRegion: get("shippingRegion") === "REMOTE" ? "REMOTE" : undefined,
                sortBy: (params.get("sortBy") as SortBy | null) ?? DEFAULT_SORT,
                page: Math.max(Number(params.get("page")) || 1, 1) - 1,
            },
            controller.signal
        )
            .then((data) => setResult({ key: requestKey, page: data, error: null }))
            .catch((error: unknown) => {
                if (isAbortError(error)) return;
                // 404 + CATEGORY_001: 안내를 띄우고 전체 목록으로 보냄
                if (
                    error instanceof ApiError &&
                    error.status === 404 &&
                    error.code === ERROR_CODE.CATEGORY_NOT_FOUND
                ) {
                    navigate("/products", { replace: true, state: { notice: getErrorMessage(error) } });
                    return;
                }
                setResult({ key: requestKey, page: null, error });
            });
        return () => controller.abort();
    }, [queryString, requestKey, navigate]);

    // 주소 파라미터 변경 (조건이 바뀌면 1페이지로)
    const updateParams = (changes: Record<string, string | null>, resetPage = true) => {
        const next = new URLSearchParams(searchParams);
        for (const [key, value] of Object.entries(changes)) {
            if (value === null || value === "") next.delete(key);
            else next.set(key, value);
        }
        if (resetPage) next.delete("page");
        setSearchParams(next);
    };

    const handleSearch = () => updateParams({ keyword: title.trim() });

    const closeNotice = () => navigate(location.pathname + location.search, { replace: true, state: null });

    const country = searchParams.get("country");
    // 지금 적용된 필터 (주소 기준) → 이름 칩으로 보여주고 X를 누르면 그 조건만 뺌
    const activeFilters = [
        ...categories.map((c) => ({ label: c.name, param: "categoryId", value: String(c.categoryId) })),
        ...fixedFilterGroups.filter((g) => !g.pending).flatMap((g) => g.options),
        // 원산지는 값 자체가 이름 (예: country=일본 → "일본")
        ...(country ? [{ label: country, param: "country", value: country }] : []),
    ].filter((o) => searchParams.get(o.param) === o.value);

    const products = result.page?.content ?? [];
    const totalPages = result.page?.totalPages ?? 0;

    // ---------- PC·모바일 공통 부분 ----------
    const searchForm = (
        <form
            onSubmit={(e) => {
                e.preventDefault();
                handleSearch();
            }}
        >
            <div className="product-search">
                <input type="text"
                className="product-search-input"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder={isMobile ? "검색어 입력" : "품번, 키워드로 검색"}
                />
                <button
                type="submit"
                className="product-search-btn">검색</button>
            </div>
        </form>
    );

    const noticeBox = notice && (
        // CATEGORY_001 → 전체 목록으로 이동한 뒤 보여주는 안내
        <div className="product-alert" role="alert">
            <span>{notice}</span>
            <button type="button" aria-label="안내 닫기" onClick={closeNotice}>
                <X size={14} />
            </button>
        </div>
    );

    const errorBox = (
        // 그 밖의 에러 (400 잘못된 필터 값, 서버 에러, 네트워크 끊김 등)
        <div className="product-notice">
            <p className="product-notice-title">상품 목록을 불러오지 못했어요</p>
            <p className="product-notice-desc">{getErrorMessage(result.error)}</p>
            <button type="button" className="product-notice-btn" onClick={() => setRetry((n) => n + 1)}>
                다시 시도
            </button>
        </div>
    );

    const toolbar = (
        <div className="product-toolbar">
            <h2 className="product-count">
                {!isMobile && <strong>{keyword ? `'${keyword}' 검색 결과` : "상품 목록"}</strong>}
                <span>총 {loading ? "-" : (result.page?.totalElements ?? 0).toLocaleString()}개</span>
            </h2>
            {/* PC: 정렬을 글자 버튼으로 한 줄에 / 모바일: 선택 상자 */}
            {!isMobile && (
                <div className="product-sort-tabs" role="group" aria-label="정렬">
                    {sortOptions.map(({ value, label }) => (
                        <button
                            key={value}
                            type="button"
                            aria-pressed={sortBy === value}
                            className={sortBy === value ? "active" : ""}
                            onClick={() => updateParams({ sortBy: value })}
                        >
                            {label}
                        </button>
                    ))}
                </div>
            )}
            {isMobile && <select
                className="product-sort"
                value={sortBy}
                onChange={(e) => updateParams({ sortBy: e.target.value })}
            >
                {sortOptions.map(({ value, label }) => (
                    <option key={value} value={value}>정렬 · {label}</option>
                ))}
            </select>}
        </div>
    );

    const productGrid = (
        <>
            <ul className="product-grid">
                {products.map((p) => (
                    <li key={p.productId} className="product-card">
                        <Link to={`/products/${p.productId}`} className="product-card-link">
                            {isMobile ? (
                                // 모바일 카드: 카테고리 뱃지·남은 수량 없이
                                <Image {...toCardProps(p)} category={undefined} showRemaining={false} />
                            ) : (
                                <Image {...toCardProps(p)} />
                            )}
                        </Link>
                    </li>
                ))}
            </ul>
            {/* 결과가 없으면 백엔드가 빈 목록을 줌 */}
            {products.length === 0 && (
                <p className="product-empty">
                    {keyword ? "검색어와 맞는 상품이 없어요. 다른 이름이나 품번으로 찾아보세요." : "조건에 맞는 상품이 없어요. 필터를 하나씩 빼 보세요."}
                </p>
            )}
        </>
    );

    const pagination = totalPages > 1 && (
        <nav className="product-pagination">
            <button
                type="button"
                aria-label="이전 페이지"
                disabled={page <= 1}
                onClick={() => updateParams({ page: String(page - 1) }, false)}
            >
                {isMobile ? "‹" : "이전"}
            </button>
            {Array.from({ length: totalPages }, (_, i) => i + 1).map((n) => (
                <button
                    key={n}
                    type="button"
                    className={n === page ? "active" : ""}
                    onClick={() => updateParams({ page: n === 1 ? null : String(n) }, false)}
                >
                    {n}
                </button>
            ))}
            <button
                type="button"
                aria-label="다음 페이지"
                disabled={page >= totalPages}
                onClick={() => updateParams({ page: String(page + 1) }, false)}
            >
                {isMobile ? "›" : "다음"}
            </button>
        </nav>
    );

    const listArea =
        result.error && !loading ? (
            errorBox
        ) : (
            <>
                {toolbar}
                {loading ? (
                    <p className="product-empty">상품을 불러오는 중이에요...</p>
                ) : (
                    <>
                        {productGrid}
                        {pagination}
                    </>
                )}
            </>
        );

    // ---------- 모바일 (M2) ----------
    if (isMobile) {
        return (
            <div className="m-page shop">
                <MobileHeader title="상품 목록" />
                <main className="m-list">
                    {searchForm}

                    <div className="m-list-filter-row">
                    <div className="m-chips">
                        {mobileStatusChips.map((c) => {
                            const active =
                                searchParams.get("itemCondition") === c.itemCondition &&
                                searchParams.get("discontinued") === c.discontinued;
                            return (
                                <button
                                    key={c.label}
                                    type="button"
                                    className={`m-chip ${active ? "active" : ""}`}
                                    onClick={() =>
                                        updateParams({ itemCondition: c.itemCondition, discontinued: c.discontinued })
                                    }
                                >
                                    {c.label}
                                </button>
                            );
                        })}
                    </div>
                    {/* 필터 패널 열기 (숫자 = 지금 적용된 조건 수) */}
                    <button
                        type="button"
                        className={`m-filter-btn ${activeFilters.length > 0 ? "on" : ""}`}
                        aria-haspopup="dialog"
                        aria-expanded={filterOpen}
                        onClick={() => setFilterOpen(true)}
                    >
                        <SlidersHorizontal size={14} />
                        필터
                        {activeFilters.length > 0 && <span className="m-filter-count">{activeFilters.length}</span>}
                    </button>
                    </div>

                    {/* 적용 중인 조건: X를 누르면 그 조건만 뺌 (PC와 같은 칩) */}
                    {activeFilters.length > 0 && (
                        <div className="active-filters m-active-filters">
                            {activeFilters.map((f) => (
                                <button
                                    key={`${f.param}-${f.value}`}
                                    type="button"
                                    className="active-filter"
                                    aria-label={`${f.label} 조건 빼기`}
                                    onClick={() => updateParams({ [f.param]: null })}
                                >
                                    {f.label}
                                    <X size={12} />
                                </button>
                            ))}
                        </div>
                    )}

                    {noticeBox}
                    {listArea}
                </main>
                <MobileFilterDrawer open={filterOpen} onClose={closeFilter} />
                <MobileTabBar active="products" />
            </div>
        );
    }

    // ---------- PC ----------
    return (
        <div className="shop">
            {/* PC는 헤더 검색창이 상품 목록 검색어(keyword)를 같이 씀 */}
            <PcHeader keyword={title} onKeywordChange={setTitle} onSearch={(k) => updateParams({ keyword: k })} />
            <main className="site-container product-page">
                {noticeBox}
                {activeFilters.length > 0 && (
                    <div className="active-filters">
                        {activeFilters.map((f) => (
                            <button
                                key={`${f.param}-${f.value}`}
                                type="button"
                                className="active-filter"
                                aria-label={`${f.label} 조건 빼기`}
                                onClick={() => updateParams({ [f.param]: null })}
                            >
                                {f.label}
                                <X size={14} />
                            </button>
                        ))}
                    </div>
                )}
                {listArea}
            </main>
        </div>
    );
}
