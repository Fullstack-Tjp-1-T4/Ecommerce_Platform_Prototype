import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { AdminPageLayout } from "../components/ProductForm";
import DiscogsAttribution from "../components/DiscogsAttribution";
import { getErrorMessage, isAbortError, resolveImageUrl } from "../api/client";
import { fetchCategories, type Category, type ItemCondition, type Page } from "../api/products";
import {
    alreadyImportedProductId,
    discogsReleaseUrl,
    EXTERNAL_FORMAT_LABEL,
    EXTERNAL_FORMATS,
    EXTERNAL_IMPORT_DESCRIPTION_MAX,
    EXTERNAL_KEYWORD_MAX,
    EXTERNAL_PAGE_MAX,
    fetchAutoImportedProducts,
    fetchExternalProductDetail,
    fetchGoneExternalProducts,
    importExternalProduct,
    searchExternalProducts,
    type AutoImportedProduct,
    type ExternalFormat,
    type ExternalProductDetail,
    type ExternalProductImportResponse,
    type ExternalProductSearchResult,
    type GoneExternalProduct,
} from "../api/external";

// 관리자 외부 상품(기본 Discogs) 화면 (/admin/external-products, ?tab=search|auto|gone)
//   검색·가져오기: 검색(미리보기, 가격 없음) → 상세(미리보기, 참고 가격 USD) → 가져오기(우리 상품으로 등록)
//                 → 다음 단계: 사진 올리기(/admin/products/{id}) → 공동구매 등록(원산지 = 가져오기 응답 originCountry)
//   자동 가져온 상품: 스케줄러가 가져온 상품 (공동구매는 자동으로 안 열림 → 등록 대상 고르기)
//   판매 중단 상품: 외부에서 없어져 판매 중단된 상품 (OPEN 공동구매가 있으면 관리자가 처리)
// ※ 이미지·가격은 Discogs Restricted Data: 이 관리자 화면에서 참고만 하고 저장·고객 노출하지 않음
// ※ Discogs 데이터 옆에는 출처 "Data provided by Discogs." 링크를 같이 둠

type Tab = "search" | "auto" | "gone";
const TABS: { key: Tab; label: string }[] = [
    { key: "search", label: "검색 · 가져오기" },
    { key: "auto", label: "자동 가져온 상품" },
    { key: "gone", label: "판매 중단 상품" },
];

const inputClass =
    "w-full h-11 px-4 text-sm text-ink bg-surface border border-line rounded-lg outline-none focus:border-primary";
const smallBtn =
    "inline-flex items-center h-8 px-3 rounded-lg border text-xs font-bold cursor-pointer disabled:opacity-50 disabled:cursor-default";
const errorText = "text-sm text-[#b42318] bg-[#fef3f2] border border-[#fecdca] rounded-lg px-3 py-2";

// "2026-12-14T09:00:00" → "2026.12.14 09:00"
const formatDateTime = (v: string | null | undefined) => (v ? `${v.slice(0, 10).replace(/-/g, ".")} ${v.slice(11, 16)}` : "");

// 공동구매 등록 화면 주소 (원산지를 알면 같이 넘겨 미리 채움)
const groupBuyCreateUrl = (productId: number, originCountry?: string | null) =>
    `/admin/group-buys?productId=${productId}${originCountry ? `&originCountry=${encodeURIComponent(originCountry)}` : ""}`;

export default function ExternalProducts() {
    const [searchParams, setSearchParams] = useSearchParams();
    const tabParam = searchParams.get("tab");
    const tab: Tab = tabParam === "auto" || tabParam === "gone" ? tabParam : "search";

    return (
        <AdminPageLayout title="외부 상품 가져오기">
            <p className="mb-4 text-xs text-muted">
                외부 상품 API(Discogs)에서 실물 음반을 찾아 우리 상품으로 등록해요. 이미지·가격은 참고만 하고 저장하지 않아요. 상품 사진은 등록 뒤 직접 올려 주세요.
            </p>
            <div role="tablist" aria-label="외부 상품 메뉴" className="flex gap-2 mb-6 border-b border-line">
                {TABS.map((t) => (
                    <button
                        key={t.key}
                        type="button"
                        role="tab"
                        aria-selected={tab === t.key}
                        onClick={() => setSearchParams(t.key === "search" ? {} : { tab: t.key }, { replace: true })}
                        className={`h-10 px-3 -mb-px text-sm cursor-pointer border-b-2 ${
                            tab === t.key ? "border-primary text-primary font-bold" : "border-transparent text-muted"
                        }`}
                    >
                        {t.label}
                    </button>
                ))}
            </div>
            {tab === "search" && <SearchTab />}
            {tab === "auto" && <AutoImportsTab />}
            {tab === "gone" && <GoneTab />}
        </AdminPageLayout>
    );
}

// ---------------- 검색 · 가져오기 ----------------
function SearchTab() {
    const [keyword, setKeyword] = useState("");
    const [format, setFormat] = useState<ExternalFormat>("Vinyl");
    // 실제로 검색한 조건 (페이지를 넘길 때 그대로 씀)
    const [query, setQuery] = useState<{ keyword: string; format: ExternalFormat; page: number } | null>(null);
    const [result, setResult] = useState<ExternalProductSearchResult | null>(null);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [inputError, setInputError] = useState("");
    const [openId, setOpenId] = useState<string | null>(null);

    // 가져오기 화면에서 쓸 카테고리 (한 번만 불러옴)
    const [categories, setCategories] = useState<Category[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then(setCategories)
            .catch(() => {
                // 못 불러오면 가져오기 칸에서 안내
            });
        return () => controller.abort();
    }, []);

    useEffect(() => {
        if (!query) return;
        const controller = new AbortController();
        searchExternalProducts(query.keyword, query.format, query.page, controller.signal)
            .then((r) => {
                setResult(r);
                setOpenId(null);
            })
            .catch((e: unknown) => {
                if (isAbortError(e)) return;
                setResult(null);
                setError(getErrorMessage(e));
            })
            .finally(() => {
                if (!controller.signal.aborted) setLoading(false);
            });
        return () => controller.abort();
    }, [query]);

    const submit = (e: FormEvent) => {
        e.preventDefault();
        const k = keyword.trim();
        if (!k) return setInputError("검색어를 입력해 주세요.");
        if (k.length > EXTERNAL_KEYWORD_MAX) return setInputError(`검색어는 ${EXTERNAL_KEYWORD_MAX}자 이하로 입력해 주세요.`);
        setInputError("");
        runSearch({ keyword: k, format, page: 0 });
    };

    // 검색 시작: 로딩 표시를 켜고 조건을 바꾸면 위 effect가 불러옴
    const runSearch = (q: { keyword: string; format: ExternalFormat; page: number }) => {
        setLoading(true);
        setError("");
        setQuery(q);
    };
    const goPage = (page: number) => query && runSearch({ ...query, page });

    // 가져오기 성공·409 → 목록의 그 항목도 "가져옴"으로 바꿈
    const markImported = (externalId: string, productId: number) =>
        setResult((r) =>
            r ? { ...r, content: r.content.map((s) => (s.externalId === externalId ? { ...s, imported: true, productId } : s)) } : r
        );

    return (
        <div className="flex flex-col gap-4">
            <form onSubmit={submit} noValidate className="flex flex-col gap-2">
                <div className="flex gap-2">
                    <label htmlFor="ext-format" className="sr-only">
                        형식
                    </label>
                    <select
                        id="ext-format"
                        className={`${inputClass} w-36 shrink-0`}
                        value={format}
                        onChange={(e) => setFormat(e.target.value as ExternalFormat)}
                    >
                        {EXTERNAL_FORMATS.map((f) => (
                            <option key={f} value={f}>
                                {EXTERNAL_FORMAT_LABEL[f]}
                            </option>
                        ))}
                    </select>
                    <label htmlFor="ext-keyword" className="sr-only">
                        검색어
                    </label>
                    <input
                        id="ext-keyword"
                        type="search"
                        maxLength={EXTERNAL_KEYWORD_MAX}
                        className={inputClass}
                        value={keyword}
                        onChange={(e) => setKeyword(e.target.value)}
                        placeholder="아티스트·앨범 이름 (예: radiohead)"
                    />
                    <button
                        type="submit"
                        disabled={loading}
                        className="h-11 px-5 shrink-0 rounded-lg bg-primary text-white text-sm font-bold cursor-pointer disabled:opacity-50"
                    >
                        검색
                    </button>
                </div>
                {inputError && <p className="text-xs text-[#b42318]">{inputError}</p>}
                <p className="text-xs text-muted">
                    실물 음반(LP·CD·카세트)만 보여요. 목록에는 가격이 없고, 상세에서 참고 가격(USD)을 볼 수 있어요. 외부 API는 서버 전체가 분당 60회까지 써요.
                </p>
            </form>

            {error && (
                <p role="alert" className={errorText}>
                    {error}
                </p>
            )}
            {loading && <p className="text-sm text-muted">검색하는 중...</p>}

            {result && !loading && (
                <>
                    {result.excludedCount > 0 && (
                        <p className="text-xs text-muted">디지털·지원하지 않는 형식·이미지 없음 {result.excludedCount}건은 빠졌어요.</p>
                    )}
                    {result.content.length === 0 ? (
                        <p className="text-sm text-muted py-6 text-center">이 페이지에 가져올 수 있는 상품이 없어요.</p>
                    ) : (
                        <ul className="flex flex-col gap-3">
                            {result.content.map((s) => (
                                <li key={s.externalId} className="border border-line rounded-lg p-3">
                                    <div className="flex gap-3">
                                        <AdminRefImage src={s.imageUrl} alt={s.name} />
                                        <div className="min-w-0 flex-1">
                                            <p className="text-sm font-bold text-ink break-words">{s.name}</p>
                                            <p className="mt-0.5 text-xs text-muted break-words">
                                                {s.format}
                                                {s.originCountry && ` · ${s.originCountry}`}
                                                {s.country && s.country !== s.originCountry && ` (${s.country})`}
                                            </p>
                                            <DiscogsAttribution url={discogsReleaseUrl(s.externalId)} className="mt-1 inline-block" />
                                        </div>
                                        <div className="flex flex-col items-end gap-1.5 shrink-0">
                                            {s.imported && s.productId != null && (
                                                <Link to={`/products/${s.productId}`} className={`${smallBtn} border-[#abefc6] bg-[#ecfdf3] text-[#067647]`}>
                                                    가져옴 · 상품 보기
                                                </Link>
                                            )}
                                            <button
                                                type="button"
                                                aria-expanded={openId === s.externalId}
                                                onClick={() => setOpenId((id) => (id === s.externalId ? null : s.externalId))}
                                                className={`${smallBtn} border-primary text-primary bg-white`}
                                            >
                                                {openId === s.externalId ? "닫기" : s.imported ? "상세 보기" : "상세 · 가져오기"}
                                            </button>
                                        </div>
                                    </div>
                                    {openId === s.externalId && (
                                        <ExternalDetailPanel
                                            externalId={s.externalId}
                                            categories={categories}
                                            onImported={(productId) => markImported(s.externalId, productId)}
                                        />
                                    )}
                                </li>
                            ))}
                        </ul>
                    )}
                    <Pager
                        page={result.page}
                        totalPages={Math.min(result.totalPages, EXTERNAL_PAGE_MAX + 1)}
                        hasNext={result.hasNext && result.page < EXTERNAL_PAGE_MAX}
                        onChange={goPage}
                    />
                </>
            )}
        </div>
    );
}

// 상세(미리보기) + 가져오기
function ExternalDetailPanel({
    externalId,
    categories,
    onImported,
}: {
    externalId: string;
    categories: Category[];
    onImported: (productId: number) => void;
}) {
    const [detail, setDetail] = useState<ExternalProductDetail | null>(null);
    const [error, setError] = useState("");

    useEffect(() => {
        const controller = new AbortController();
        fetchExternalProductDetail(externalId, controller.signal)
            .then(setDetail)
            .catch((e: unknown) => {
                if (!isAbortError(e)) setError(getErrorMessage(e));
            });
        return () => controller.abort();
    }, [externalId]);

    if (error) return <p role="alert" className={`mt-3 ${errorText}`}>{error}</p>;
    if (!detail) return <p className="mt-3 text-sm text-muted">상세를 불러오는 중...</p>;

    const formats = detail.formats.length
        ? detail.formats
              .map((f) => [`${f.name}${f.quantity > 1 ? ` x${f.quantity}` : ""}`, ...f.descriptions, f.text].filter(Boolean).join(", "))
              .join(" + ")
        : detail.format;

    return (
        <div className="mt-3 pt-3 border-t border-line flex flex-col gap-4">
            {/* CC0 정보 (가져오면 상품명·설명으로 저장되는 값) + 출처 */}
            <div>
                <dl className="grid grid-cols-[88px_1fr] gap-x-3 gap-y-1.5 text-sm">
                    <Info label="상품명">{detail.name}</Info>
                    <Info label="형식">{formats}</Info>
                    <Info label="발매 국가">
                        {detail.originCountry || "-"}
                        {detail.country && detail.country !== detail.originCountry && ` (${detail.country})`}
                    </Info>
                    <Info label="발매 연도">{detail.releaseYear ?? "-"}</Info>
                    <Info label="레이블">{detail.labels.length ? detail.labels.join(", ") : "-"}</Info>
                    <Info label="예상 무게">
                        {detail.estimatedWeightGrams != null ? `${detail.estimatedWeightGrams.toLocaleString()}g (배송비 참고, 저장 안 함)` : "-"}
                    </Info>
                </dl>
                <DiscogsAttribution url={detail.sourceUrl} className="mt-2 inline-block" />
            </div>

            {/* Restricted Data: 관리자 참고용 (저장·고객 노출 안 함) */}
            <div className="rounded-lg bg-[#fffaeb] border border-[#fedf89] p-3">
                <p className="text-xs font-bold text-[#b54708]">관리자 참고용 · 저장하거나 고객 화면에 보여 주지 않아요</p>
                <p className="mt-1.5 text-sm text-ink">
                    참고 가격{" "}
                    <strong>{detail.referencePriceUsd != null ? `US$${detail.referencePriceUsd.toFixed(2)}` : "매물 없음"}</strong>
                    <span className="text-xs text-muted"> (Discogs 마켓 최저가 · 매물 {detail.numForSale ?? 0}개)</span>
                </p>
                <p className="mt-0.5 text-xs text-muted">원화 판매가가 아니에요. 판매가는 공동구매를 열 때 원화로 직접 정해요.</p>
                {detail.imageUrls.length > 0 && (
                    <div className="mt-2 flex gap-2 overflow-x-auto">
                        {detail.imageUrls.slice(0, 6).map((url, i) => (
                            <AdminRefImage key={url} src={url} alt={`${detail.name} 참고 이미지 ${i + 1}`} />
                        ))}
                    </div>
                )}
            </div>

            {detail.imported && detail.productId != null ? (
                <NextSteps productId={detail.productId} originCountry={detail.originCountry} title="이미 우리 상품으로 가져온 외부 상품이에요." />
            ) : (
                <ImportForm detail={detail} categories={categories} onImported={onImported} />
            )}
        </div>
    );
}

function ImportForm({
    detail,
    categories,
    onImported,
}: {
    detail: ExternalProductDetail;
    categories: Category[];
    onImported: (productId: number) => void;
}) {
    // 카테고리: "음반"이 있으면 미리 고름 (자동 가져오기도 "음반" 카테고리를 씀)
    const [categoryId, setCategoryId] = useState(() => String(categories.find((c) => c.name === "음반")?.categoryId ?? ""));
    const [itemCondition, setItemCondition] = useState<ItemCondition>("NEW");
    const [description, setDescription] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [error, setError] = useState("");
    const [done, setDone] = useState<ExternalProductImportResponse | null>(null);
    const [existingId, setExistingId] = useState<number | null>(null);

    // 카테고리를 늦게 불러온 경우에도 "음반"을 미리 고름
    const [seenCategories, setSeenCategories] = useState(categories);
    if (seenCategories !== categories) {
        setSeenCategories(categories);
        if (!categoryId) setCategoryId(String(categories.find((c) => c.name === "음반")?.categoryId ?? ""));
    }

    if (done) {
        return (
            <NextSteps
                productId={done.productId}
                originCountry={done.originCountry}
                title={`"${done.name}" 상품으로 등록했어요. (상품 #${done.productId})`}
                success
            />
        );
    }
    if (existingId != null) {
        return <NextSteps productId={existingId} originCountry={detail.originCountry} title="이미 가져온 외부 상품이에요. 기존 상품을 쓰세요." />;
    }

    const autoDescription = [detail.format, detail.labels.join(", "), detail.releaseYear].filter(Boolean).join(" / ");

    const submit = async () => {
        if (submitting) return;
        if (!categoryId) return setError("카테고리를 선택해 주세요.");
        setSubmitting(true);
        setError("");
        try {
            const res = await importExternalProduct(detail.externalId, {
                categoryId: Number(categoryId),
                itemCondition,
                description: description.trim() || undefined,
            });
            setDone(res);
            onImported(res.productId);
        } catch (e) {
            const id = alreadyImportedProductId(e);
            if (id != null) {
                setExistingId(id);
                onImported(id);
                return;
            }
            setError(getErrorMessage(e));
        } finally {
            setSubmitting(false);
        }
    };

    return (
        <div className="flex flex-col gap-3">
            <p className="text-sm font-bold">우리 상품으로 가져오기</p>
            <p className="text-xs text-muted -mt-2">
                상품명은 "{detail.name}"으로 저장돼요. 이미지·가격은 저장하지 않으니 등록 뒤 사진을 직접 올려 주세요.
            </p>
            <div className="grid grid-cols-2 gap-3">
                <div>
                    <label htmlFor={`ext-cat-${detail.externalId}`} className="block text-xs text-muted mb-1">
                        카테고리 <span className="text-primary">*</span>
                    </label>
                    <select
                        id={`ext-cat-${detail.externalId}`}
                        className={inputClass}
                        value={categoryId}
                        onChange={(e) => setCategoryId(e.target.value)}
                    >
                        <option value="">카테고리 선택</option>
                        {categories.map((c) => (
                            <option key={c.categoryId} value={c.categoryId}>
                                {c.name}
                            </option>
                        ))}
                    </select>
                </div>
                <fieldset>
                    <legend className="block text-xs text-muted mb-1">상품 상태</legend>
                    <div className="flex gap-2 h-11 items-center">
                        {(["NEW", "USED"] as const).map((c) => (
                            <label key={c} className="flex items-center gap-1.5 text-sm cursor-pointer">
                                <input
                                    type="radio"
                                    name={`ext-cond-${detail.externalId}`}
                                    checked={itemCondition === c}
                                    onChange={() => setItemCondition(c)}
                                />
                                {c === "NEW" ? "신상" : "중고"}
                            </label>
                        ))}
                    </div>
                </fieldset>
            </div>
            <div>
                <label htmlFor={`ext-desc-${detail.externalId}`} className="block text-xs text-muted mb-1">
                    상품 설명 (선택)
                </label>
                <textarea
                    id={`ext-desc-${detail.externalId}`}
                    rows={3}
                    maxLength={EXTERNAL_IMPORT_DESCRIPTION_MAX}
                    className="w-full px-4 py-3 text-sm text-ink bg-surface border border-line rounded-lg outline-none focus:border-primary resize-y"
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                    placeholder={`비우면 자동으로 작성: ${autoDescription || "형식 / 레이블 / 연도"}`}
                />
            </div>
            {error && (
                <p role="alert" className={errorText}>
                    {error}
                </p>
            )}
            <button
                type="button"
                onClick={submit}
                disabled={submitting}
                className="self-end h-10 px-5 rounded-lg bg-primary text-white text-sm font-bold cursor-pointer disabled:opacity-50"
            >
                {submitting ? "가져오는 중..." : "우리 상품으로 가져오기"}
            </button>
        </div>
    );
}

// 가져온 뒤 다음 단계: 사진 올리기 → 공동구매 등록 (원산지 미리 채움)
function NextSteps({
    productId,
    originCountry,
    title,
    success = false,
}: {
    productId: number;
    originCountry: string | null;
    title: string;
    success?: boolean;
}) {
    return (
        <div
            role="status"
            className={`rounded-lg border p-3 ${success ? "bg-[#ecfdf3] border-[#abefc6]" : "bg-[#f7f5ff] border-[#DCE6F0]"}`}
        >
            <p className="text-sm font-bold text-ink">{title}</p>
            <ol className="mt-2 flex flex-col gap-1.5 text-sm">
                <li>
                    1.{" "}
                    <Link to={`/admin/products/${productId}`} className="text-primary underline">
                        상품 사진 올리기
                    </Link>
                    <span className="text-xs text-muted"> (직접 찍은 사진)</span>
                </li>
                <li>
                    2.{" "}
                    <Link to={groupBuyCreateUrl(productId, originCountry)} className="text-primary underline">
                        공동구매 등록
                    </Link>
                    {originCountry && <span className="text-xs text-muted"> (원산지 "{originCountry}" 미리 채움)</span>}
                </li>
                <li>
                    <Link to={`/products/${productId}`} className="text-xs text-muted underline">
                        상품 페이지 보기
                    </Link>
                </li>
            </ol>
        </div>
    );
}

// ---------------- 자동 가져온 상품 ----------------
function AutoImportsTab() {
    return (
        <PagedList<AutoImportedProduct>
            load={fetchAutoImportedProducts}
            description="스케줄러가 자동으로 가져온 상품이에요(최근 것부터). 공동구매는 자동으로 열리지 않으니 여기서 골라 등록해요. 커버 이미지는 서버가 직접 그린 그림이에요."
            empty="자동으로 가져온 상품이 없어요. (서버 EXTERNAL_AUTO_IMPORT_ENABLED 설정 확인)"
            itemKey={(p) => p.productId}
            renderItem={(p) => (
                <div className="flex gap-3">
                    <AdminRefImage src={p.thumbnailUrl ? resolveImageUrl(p.thumbnailUrl) : ""} alt={p.name} />
                    <div className="min-w-0 flex-1">
                        <Link to={`/products/${p.productId}`} className="text-sm font-bold text-ink break-words hover:underline">
                            {p.name}
                        </Link>
                        <p className="mt-0.5 text-xs text-muted">
                            {p.originCountry ?? "원산지 없음"} · {formatDateTime(p.importedAt)} 가져옴
                        </p>
                        <DiscogsAttribution url={p.externalUrl} className="mt-1 inline-block" />
                    </div>
                    <Link to={groupBuyCreateUrl(p.productId, p.originCountry)} className={`${smallBtn} self-start shrink-0 border-primary text-primary bg-white`}>
                        공동구매 등록
                    </Link>
                </div>
            )}
        />
    );
}

// ---------------- 판매 중단 상품 ----------------
function GoneTab() {
    return (
        <PagedList<GoneExternalProduct>
            load={fetchGoneExternalProducts}
            description="외부(Discogs)에서 없어져 판매 중단된 상품이에요(최근 것부터). 공동구매는 자동으로 바뀌지 않으니, 모집 중인 공동구매가 있으면 직접 처리해 주세요."
            empty="외부에서 없어진 상품이 없어요."
            itemKey={(p) => p.productId}
            renderItem={(p) => (
                <div className="flex gap-3">
                    <div className="min-w-0 flex-1">
                        <Link to={`/products/${p.productId}`} className="text-sm font-bold text-ink break-words hover:underline">
                            {p.name}
                        </Link>
                        <p className="mt-0.5 text-xs text-muted">
                            {formatDateTime(p.goneAt)} 외부에서 없어짐 · {p.discontinued ? "판매 중단" : "판매 중 (다시 바꿈)"}
                        </p>
                        {p.openGroupBuyCount > 0 && (
                            <p className="mt-1 text-xs font-bold text-[#b42318]">모집 중인 공동구매 {p.openGroupBuyCount}건 처리 필요</p>
                        )}
                        <DiscogsAttribution url={discogsReleaseUrl(p.externalId)} className="mt-1 inline-block" />
                    </div>
                    <Link to={`/admin/products/${p.productId}`} className={`${smallBtn} self-start shrink-0 border-line text-ink bg-white`}>
                        상품 관리
                    </Link>
                </div>
            )}
        />
    );
}

// 페이지 목록 공통 (자동 가져온 상품·판매 중단 상품)
function PagedList<T>({
    load,
    description,
    empty,
    itemKey,
    renderItem,
}: {
    load: (page: number, size: number, signal?: AbortSignal) => Promise<Page<T>>;
    description: string;
    empty: string;
    itemKey: (item: T) => number;
    renderItem: (item: T) => ReactNode;
}) {
    const [page, setPage] = useState(0);
    const [data, setData] = useState<Page<T> | null>(null);
    const [error, setError] = useState("");

    useEffect(() => {
        const controller = new AbortController();
        load(page, 20, controller.signal)
            .then(setData)
            .catch((e: unknown) => {
                if (!isAbortError(e)) setError(getErrorMessage(e));
            });
        return () => controller.abort();
    }, [load, page]);

    return (
        <div className="flex flex-col gap-3">
            <p className="text-xs text-muted">{description}</p>
            {error && (
                <p role="alert" className={errorText}>
                    {error}
                </p>
            )}
            {!data && !error && <p className="text-sm text-muted">불러오는 중...</p>}
            {data && data.content.length === 0 && <p className="text-sm text-muted py-6 text-center">{empty}</p>}
            {data && data.content.length > 0 && (
                <ul className="flex flex-col gap-3">
                    {data.content.map((item) => (
                        <li key={itemKey(item)} className="border border-line rounded-lg p-3">
                            {renderItem(item)}
                        </li>
                    ))}
                </ul>
            )}
            {data && (
                <Pager
                    page={data.page}
                    totalPages={data.totalPages}
                    hasNext={data.hasNext}
                    onChange={(p) => {
                        setError("");
                        setPage(p);
                    }}
                />
            )}
        </div>
    );
}

function Pager({ page, totalPages, hasNext, onChange }: { page: number; totalPages: number; hasNext: boolean; onChange: (page: number) => void }) {
    if (page === 0 && !hasNext) return null;
    return (
        <div className="flex items-center justify-center gap-3 text-sm">
            <button type="button" disabled={page === 0} onClick={() => onChange(page - 1)} className={`${smallBtn} border-line bg-white`}>
                이전
            </button>
            <span className="text-muted">
                {page + 1}
                {totalPages > 0 && ` / ${totalPages}`}
            </span>
            <button type="button" disabled={!hasNext} onClick={() => onChange(page + 1)} className={`${smallBtn} border-line bg-white`}>
                다음
            </button>
        </div>
    );
}

function Info({ label, children }: { label: string; children: ReactNode }) {
    return (
        <>
            <dt className="text-muted">{label}</dt>
            <dd className="text-ink break-words">{children}</dd>
        </>
    );
}

// 관리자 화면 전용 작은 이미지 (Discogs 이미지는 참고만, 고객 화면에 쓰지 않음). 주소가 없거나 못 불러오면 빈 칸
function AdminRefImage({ src, alt }: { src: string; alt: string }) {
    const [failed, setFailed] = useState(false);
    if (!src || failed) return <div className="w-16 h-16 shrink-0 rounded-md bg-sky" aria-hidden="true" />;
    return (
        <img
            src={src}
            alt={alt}
            loading="lazy"
            referrerPolicy="no-referrer"
            onError={() => setFailed(true)}
            className="w-16 h-16 shrink-0 rounded-md object-cover bg-sky"
        />
    );
}
