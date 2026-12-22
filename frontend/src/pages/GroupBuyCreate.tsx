import { useEffect, useState, type ReactNode } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { AdminPageLayout } from "../components/ProductForm";
import useIsMobile from "../hooks/useIsMobile";
import { ApiError, ERROR_CODE, getErrorMessage, isAbortError } from "../api/client";
import {
    createGroupBuy,
    fetchGroupBuySuggestion,
    fetchProductOptions,
    GROUP_BUY_CREATE_ERRORS,
    GROUP_BUY_SUGGESTION_TIERS,
    maxAllowedPerMember,
    MEDIA_FORMAT_LABEL,
    type GroupBuyCreateRequest,
    type GroupBuySuggestion,
    type GroupBuySuggestionTier,
    type ProductSummary,
} from "../api/products";

// 관리자 공동구매 등록 화면 (/admin/group-buys, ?productId=로 상품을, ?originCountry=로 원산지를 미리 채울 수 있음)
// POST /api/admin/group-buys → 201, data = groupBuyId → 그 공동구매 상세(/group-buys/{id})로 이동
// 화면에서 먼저 확인하는 것 (최종 확인은 백엔드):
//   목표 인원 ≤ 한정 수량(GROUP_BUY_003) · 1 ≤ 1인당 최대 ≤ floor(한정 수량 ÷ 목표 인원)(GROUP_BUY_006)
//   구간 배송비 10명 미만 ≥ 10~19명 ≥ 20명 이상(GROUP_BUY_008) · 종료 > 시작, 종료 > 지금(GROUP_BUY_002)
// 같은 상품에 모집 중인 공동구매가 있으면 409 GROUP_BUY_005 (위쪽 안내)
// 추천값: 상품과 구간(목표 인원 10·20·30명)을 고르고 [추천값으로 채우기]
//   → GET /api/admin/group-buys/suggestion 결과로 원산지 외 모든 칸을 채움 (저장 안 함, 고쳐서 등록 가능)

type FieldKey =
    | "productId" | "originCountry" | "itemPrice" | "totalShippingFee" | "soloShippingFee"
    | "shippingFeeTier1" | "shippingFeeTier2" | "shippingFeeTier3"
    | "targetCount" | "maxCount" | "maxPerMember" | "startAt" | "endAt" | "tiers";
type Form = Record<Exclude<FieldKey, "tiers">, string>;
type FieldErrors = Partial<Record<FieldKey, string>>;

const EMPTY: Form = {
    productId: "", originCountry: "", itemPrice: "", totalShippingFee: "", soloShippingFee: "",
    shippingFeeTier1: "", shippingFeeTier2: "", shippingFeeTier3: "",
    targetCount: "", maxCount: "", maxPerMember: "", startAt: "", endAt: "",
};

const inputClass =
    "admin-input w-full h-12 px-4 text-[15px] text-ink bg-white border border-line rounded-lg outline-none focus:border-ink";

const isInt = (v: string) => /^\d+$/.test(v.trim());
// datetime-local 값 "2026-12-10T09:00" → 백엔드 LocalDateTime "2026-12-10T09:00:00"
const toLocalDateTime = (v: string) => (v.length === 16 ? `${v}:00` : v);
// 백엔드 LocalDateTime "2026-12-15T10:00:00(.123)" → datetime-local 값 "2026-12-15T10:00"
const toInputDateTime = (v: string) => v.slice(0, 16);

// 추천값 → 입력칸 (원산지는 추천값에 없어서 그대로 둠)
function suggestionToForm(s: GroupBuySuggestion): Omit<Form, "productId" | "originCountry"> {
    return {
        itemPrice: String(s.itemPrice),
        totalShippingFee: String(s.totalShippingFee),
        soloShippingFee: String(s.soloShippingFee),
        shippingFeeTier1: String(s.shippingFeeTier1),
        shippingFeeTier2: String(s.shippingFeeTier2),
        shippingFeeTier3: String(s.shippingFeeTier3),
        targetCount: String(s.targetCount),
        maxCount: String(s.maxCount),
        maxPerMember: String(s.maxPerMember),
        startAt: toInputDateTime(s.startAt),
        endAt: toInputDateTime(s.endAt),
    };
}

// "LP 2장 · 한정 · 박스세트"
function suggestionBasis(s: GroupBuySuggestion) {
    return [
        `${MEDIA_FORMAT_LABEL[s.mediaFormat] ?? s.mediaFormat} ${s.mediaQuantity}장`,
        s.limited ? "한정" : "",
        s.boxSet ? "박스세트" : "",
    ]
        .filter(Boolean)
        .join(" · ");
}

// COMMON_001 message "itemPrice: 상품 가격을 입력해 주세요. / targetCount: …" → 칸별 이유
function parseFieldErrors(message: string): FieldErrors {
    const result: FieldErrors = {};
    for (const part of message.split(" / ")) {
        const m = part.match(/^(\w+): (.+)$/);
        if (m && m[1] in EMPTY) result[m[1] as FieldKey] = m[2];
    }
    return result;
}

export default function GroupBuyCreate() {
    const isMobile = useIsMobile();
    const navigate = useNavigate();
    const [searchParams] = useSearchParams();
    const [form, setForm] = useState<Form>({
        ...EMPTY,
        productId: searchParams.get("productId") ?? "",
        // 외부 상품 가져오기 화면에서 넘어오면 가져오기 응답의 originCountry로 미리 채움
        originCountry: searchParams.get("originCountry") ?? "",
    });
    // 제주·도서산간 배송 가능 (기본 가능). 상품 목록 배송지 필터에만 쓰고 배송비·결제와는 상관없음
    const [remoteAreaShippable, setRemoteAreaShippable] = useState(true);
    const [errors, setErrors] = useState<FieldErrors>({});
    const [formError, setFormError] = useState("");
    const [submitting, setSubmitting] = useState(false);

    const [products, setProducts] = useState<ProductSummary[]>([]);
    const [productsError, setProductsError] = useState(false);
    useEffect(() => {
        const controller = new AbortController();
        fetchProductOptions(controller.signal)
            .then(setProducts)
            .catch((e: unknown) => {
                if (!isAbortError(e)) setProductsError(true);
            });
        return () => controller.abort();
    }, []);

    const set = (key: keyof Form) => (value: string) => setForm((f) => ({ ...f, [key]: value }));
    const num = (key: keyof Form) => Number(form[key]);

    // 1인당 최대 구매 수량 상한 (목표 인원·한정 수량이 둘 다 맞게 들어왔을 때만)
    const perMemberLimit =
        isInt(form.targetCount) && isInt(form.maxCount) && num("targetCount") >= 2 && num("maxCount") >= num("targetCount")
            ? maxAllowedPerMember(num("maxCount"), num("targetCount"))
            : null;

    const selected = products.find((p) => String(p.productId) === form.productId);
    const hasOpen = selected?.groupBuy?.status === "OPEN";

    // ---------------- 추천값 ----------------
    const [tier, setTier] = useState<GroupBuySuggestionTier>(10);
    const [suggesting, setSuggesting] = useState(false);
    const [suggestion, setSuggestion] = useState<GroupBuySuggestion | null>(null);
    const [suggestionError, setSuggestionError] = useState("");

    const changeProduct = (productId: string) => {
        set("productId")(productId);
        // 다른 상품의 추천 근거가 남지 않게
        setSuggestion(null);
        setSuggestionError("");
    };

    const applySuggestion = async () => {
        if (!form.productId || suggesting) return;
        setSuggesting(true);
        setSuggestionError("");
        try {
            const s = await fetchGroupBuySuggestion(Number(form.productId), tier);
            // 응답이 오기 전에 상품을 바꿨으면 버림
            setForm((f) => (f.productId === String(s.productId) ? { ...f, ...suggestionToForm(s) } : f));
            setSuggestion(s);
            // 채운 칸의 이전 오류는 지움 (원산지·상품 오류는 그대로)
            setErrors((e) => ({ productId: e.productId, originCountry: e.originCountry }));
        } catch (err) {
            setSuggestion(null);
            setSuggestionError(getErrorMessage(err, GROUP_BUY_CREATE_ERRORS));
        } finally {
            setSuggesting(false);
        }
    };

    const validate = (): FieldErrors => {
        const e: FieldErrors = {};
        if (!form.productId) e.productId = "상품을 선택해 주세요.";
        if (!form.originCountry.trim()) e.originCountry = "원산지(구매 국가)를 입력해 주세요.";
        else if (form.originCountry.trim().length > 50) e.originCountry = "원산지는 50자 이하로 입력해 주세요.";
        if (!isInt(form.itemPrice) || num("itemPrice") < 1) e.itemPrice = "상품 가격은 0보다 커야 합니다.";
        if (!isInt(form.totalShippingFee)) e.totalShippingFee = "배송비 총액은 0 이상이어야 합니다.";
        if (!isInt(form.soloShippingFee)) e.soloShippingFee = "개별 배송비는 0 이상이어야 합니다.";
        (["shippingFeeTier1", "shippingFeeTier2", "shippingFeeTier3"] as const).forEach((k) => {
            if (!isInt(form[k])) e[k] = "구간 배송비는 0 이상이어야 합니다.";
        });
        if (!e.shippingFeeTier1 && !e.shippingFeeTier2 && !e.shippingFeeTier3) {
            if (!(num("shippingFeeTier1") >= num("shippingFeeTier2") && num("shippingFeeTier2") >= num("shippingFeeTier3"))) {
                e.tiers = "인원이 많은 구간일수록 같거나 낮게 정해 주세요. (10명 미만 ≥ 10~19명 ≥ 20명 이상)";
            }
        }
        if (!isInt(form.targetCount) || num("targetCount") < 2) e.targetCount = "목표 인원은 2명 이상이어야 합니다.";
        if (!isInt(form.maxCount) || num("maxCount") < 1) e.maxCount = "한정 수량은 0보다 커야 합니다.";
        else if (!e.targetCount && num("maxCount") < num("targetCount")) e.maxCount = "한정 수량은 목표 인원 이상이어야 해요.";
        if (!isInt(form.maxPerMember) || num("maxPerMember") < 1) e.maxPerMember = "1인당 최대 구매 수량은 1개 이상이어야 합니다.";
        else if (perMemberLimit != null && num("maxPerMember") > perMemberLimit) {
            e.maxPerMember = `한정 수량 ÷ 목표 인원(내림) 이하로 정해 주세요. (최대 ${perMemberLimit}개)`;
        }
        if (!form.startAt) e.startAt = "시작 일시를 입력해 주세요.";
        if (!form.endAt) e.endAt = "종료 일시를 입력해 주세요.";
        else if (form.startAt && new Date(form.endAt) <= new Date(form.startAt)) e.endAt = "종료 일시는 시작 일시보다 뒤여야 해요.";
        else if (new Date(form.endAt) <= new Date()) e.endAt = "종료 일시는 지금보다 뒤여야 해요.";
        return e;
    };

    const handleSubmit = async () => {
        if (submitting) return;
        const e = validate();
        setErrors(e);
        setFormError("");
        if (Object.keys(e).length > 0) return;

        const body: GroupBuyCreateRequest = {
            productId: num("productId"),
            originCountry: form.originCountry.trim(),
            itemPrice: num("itemPrice"),
            totalShippingFee: num("totalShippingFee"),
            soloShippingFee: num("soloShippingFee"),
            shippingFeeTier1: num("shippingFeeTier1"),
            shippingFeeTier2: num("shippingFeeTier2"),
            shippingFeeTier3: num("shippingFeeTier3"),
            targetCount: num("targetCount"),
            maxCount: num("maxCount"),
            maxPerMember: num("maxPerMember"),
            startAt: toLocalDateTime(form.startAt),
            endAt: toLocalDateTime(form.endAt),
            remoteAreaShippable,
        };
        setSubmitting(true);
        try {
            const groupBuyId = await createGroupBuy(body);
            navigate(`/group-buys/${groupBuyId}`, { replace: true });
        } catch (err) {
            if (!(err instanceof ApiError)) {
                setFormError(getErrorMessage(err, GROUP_BUY_CREATE_ERRORS));
                return;
            }
            const msg = getErrorMessage(err, GROUP_BUY_CREATE_ERRORS);
            switch (err.code) {
                case ERROR_CODE.INVALID_INPUT: {
                    const parsed = parseFieldErrors(err.message);
                    setErrors(parsed);
                    if (Object.keys(parsed).length === 0) setFormError(msg);
                    break;
                }
                case ERROR_CODE.GROUP_BUY_002:
                    setErrors({ endAt: msg });
                    break;
                case ERROR_CODE.GROUP_BUY_TARGET_OVER_LIMIT:
                    setErrors({ maxCount: msg });
                    break;
                case ERROR_CODE.GROUP_BUY_INVALID_MAX_PER_MEMBER: {
                    // 백엔드 message 끝의 "(최대 N개)"를 같이 보여줌
                    const limit = err.message.match(/\(최대 \d+개\)/)?.[0];
                    setErrors({ maxPerMember: limit ? `${msg} ${limit}` : msg });
                    break;
                }
                case ERROR_CODE.GROUP_BUY_INVALID_SHIPPING_FEE_TIERS:
                    setErrors({ tiers: msg });
                    break;
                case ERROR_CODE.PRODUCT_NOT_FOUND:
                    setErrors({ productId: msg });
                    break;
                default:
                    // 409 GROUP_BUY_005 이미 모집 중, 403 관리자만, 401 로그인 필요, 서버·네트워크 오류
                    setFormError(msg);
            }
        } finally {
            setSubmitting(false);
        }
    };

    const numberInput = (key: keyof Form, placeholder: string, unit: string) => (
        <div className="flex items-center gap-2">
            <input
                id={`gbc-${key}`}
                type="number"
                inputMode="numeric"
                min={0}
                step={1}
                className={inputClass}
                value={form[key]}
                onChange={(e) => set(key)(e.target.value)}
                placeholder={placeholder}
            />
            <span className="text-sm text-muted shrink-0 w-4">{unit}</span>
        </div>
    );

    return (
        <AdminPageLayout title="공동구매 등록">
            <form
                className="admin-form flex flex-col gap-7"
                onSubmit={(e) => {
                    e.preventDefault();
                    handleSubmit();
                }}
                noValidate
            >
                {formError && (
                    <p role="alert" className="text-sm text-[#b42318] bg-[#fef3f2] border border-[#fecdca] rounded-lg px-3 py-2">
                        {formError}
                    </p>
                )}

                <Field label="상품" htmlFor="gbc-productId" required error={errors.productId}>
                    <select id="gbc-productId" className={inputClass} value={form.productId} onChange={(e) => changeProduct(e.target.value)}>
                        <option value="">상품 선택</option>
                        {/* ?productId=로 왔는데 목록(최신 100개)에 없는 상품도 고른 상태로 보이게 */}
                        {form.productId && !selected && <option value={form.productId}>상품 #{form.productId}</option>}
                        {products.map((p) => (
                            <option key={p.productId} value={p.productId}>
                                {p.name}
                                {p.groupBuy?.status === "OPEN" ? " (모집 중)" : ""}
                            </option>
                        ))}
                    </select>
                    {productsError && <p className="mt-1.5 text-xs text-muted">상품 목록을 불러오지 못했어요.</p>}
                    {hasOpen && (
                        <p className="mt-1.5 text-xs text-[#b54708]">
                            이 상품은 이미 모집 중인 공동구매가 있어요. 끝난 뒤에 다음 회차를 등록할 수 있어요.
                        </p>
                    )}
                </Field>

                {/* 추천값: 구간(= 목표 인원)을 고르면 상품 형식·장수·한정·박스세트로 계산한 값으로 아래 칸을 채움 */}
                <section className="admin-callout rounded-xl border border-line bg-surface p-5" aria-labelledby="gbc-suggestion-title">
                    <p id="gbc-suggestion-title" className="text-sm font-bold">
                        추천값으로 채우기
                    </p>
                    <p className="mt-1 text-xs text-muted">
                        목표 인원 구간을 고르면 가격·배송비·인원·수량·기간을 계산해 채워요. 원산지는 직접 입력하고, 채운 값은 고쳐서 등록할 수 있어요.
                    </p>
                    <div className="mt-3 flex flex-wrap items-center gap-2">
                        <div role="radiogroup" aria-label="목표 인원 구간" className="flex gap-2">
                            {GROUP_BUY_SUGGESTION_TIERS.map((t) => (
                                <button
                                    key={t}
                                    type="button"
                                    role="radio"
                                    aria-checked={tier === t}
                                    onClick={() => setTier(t)}
                                    className={`h-10 px-4 rounded-lg border text-sm tabular-nums cursor-pointer transition-colors ${
                                        tier === t ? "border-primary bg-primary text-white font-bold" : "border-line bg-white text-ink hover:border-ink"
                                    }`}
                                >
                                    {t}명
                                </button>
                            ))}
                        </div>
                        <button
                            type="button"
                            onClick={applySuggestion}
                            disabled={!form.productId || suggesting}
                            className="h-10 px-4 rounded-lg border border-ink bg-white text-ink text-sm font-semibold cursor-pointer disabled:opacity-40 disabled:cursor-default"
                        >
                            {suggesting ? "불러오는 중..." : "추천값으로 채우기"}
                        </button>
                    </div>
                    {!form.productId && <p className="mt-2 text-xs text-muted">먼저 상품을 골라 주세요.</p>}
                    {suggestionError && (
                        <p role="alert" className="mt-2 text-xs text-[#b42318]">
                            {suggestionError}
                        </p>
                    )}
                    {suggestion && !suggestionError && (
                        <p role="status" className="mt-2 text-xs text-ink">
                            {suggestionBasis(suggestion)} 기준, 목표 {suggestion.tier}명으로 채웠어요.
                            {suggestion.mediaFormat === "OTHER" && " (형식 정보가 없는 상품은 그 외 형식 1장으로 계산돼요.)"}
                        </p>
                    )}
                </section>

                <Field label="원산지 (구매 국가)" htmlFor="gbc-originCountry" required error={errors.originCountry}>
                    <input
                        id="gbc-originCountry"
                        type="text"
                        maxLength={50}
                        className={inputClass}
                        value={form.originCountry}
                        onChange={(e) => set("originCountry")(e.target.value)}
                        placeholder="예: 일본"
                    />
                </Field>

                {/* 제주·도서산간 배송 가능 여부 (PC·모바일 같은 모양) */}
                <div>
                    <label htmlFor="gbc-remoteAreaShippable" className="flex items-center gap-2 cursor-pointer select-none">
                        <input
                            id="gbc-remoteAreaShippable"
                            type="checkbox"
                            className="w-5 h-5 accent-[var(--color-primary)] cursor-pointer"
                            checked={remoteAreaShippable}
                            onChange={(e) => setRemoteAreaShippable(e.target.checked)}
                        />
                        <span className="text-[15px] font-semibold text-ink">제주·도서산간 배송 가능</span>
                    </label>
                    <p className="mt-1.5 text-xs text-muted">
                        체크를 풀면 상품 목록에서 "제주·도서산간" 배송지 필터를 골랐을 때 이 상품이 안 보여요. 배송비·결제는 그대로예요.
                    </p>
                </div>

                <Field label="공동구매가 (1개)" htmlFor="gbc-itemPrice" required error={errors.itemPrice}>
                    {numberInput("itemPrice", "예: 89000", "원")}
                </Field>

                <div className={isMobile ? "flex flex-col gap-6" : "grid grid-cols-2 gap-4"}>
                    <Field label="해외 배송비 총액" htmlFor="gbc-totalShippingFee" required error={errors.totalShippingFee} hint="안내용 총액이에요.">
                        {numberInput("totalShippingFee", "예: 100000", "원")}
                    </Field>
                    <Field label="개별 배송비" htmlFor="gbc-soloShippingFee" required error={errors.soloShippingFee} hint="혼자 직구할 때 드는 배송비예요. 절감액 비교에만 써요.">
                        {numberInput("soloShippingFee", "예: 30000", "원")}
                    </Field>
                </div>

                {/* 인원 구간별 1인 배송비 3칸 */}
                <fieldset>
                    <legend className="admin-label !mb-1">
                        인원 구간별 1인 배송비 <span className="admin-required">*</span>
                    </legend>
                    <p className="mb-2 text-xs text-muted">
                        인원이 많은 구간일수록 1인 배송비를 같거나 낮게 정해 주세요. 결제는 그때 인원 구간 배송비로 하고, 마감 때 최종 구간으로 확정해 더 낸 차액은 환불돼요.
                    </p>
                    <div className={isMobile ? "flex flex-col gap-3" : "grid grid-cols-3 gap-3"}>
                        {(
                            [
                                { key: "shippingFeeTier1", label: "10명 미만", placeholder: "12000" },
                                { key: "shippingFeeTier2", label: "10~19명", placeholder: "12000" },
                                { key: "shippingFeeTier3", label: "20명 이상", placeholder: "9000" },
                            ] as const
                        ).map((t) => (
                            <div key={t.key}>
                                <label htmlFor={`gbc-${t.key}`} className="block text-xs text-muted mb-1">
                                    {t.label}
                                </label>
                                {numberInput(t.key, `예: ${t.placeholder}`, "원")}
                                {errors[t.key] && <p className="mt-1 text-xs text-[#b42318]">{errors[t.key]}</p>}
                            </div>
                        ))}
                    </div>
                    {errors.tiers && <p className="mt-1.5 text-xs text-[#b42318]">{errors.tiers}</p>}
                </fieldset>

                <div className={isMobile ? "flex flex-col gap-6" : "grid grid-cols-2 gap-4"}>
                    <Field label="목표 인원" htmlFor="gbc-targetCount" required error={errors.targetCount} hint="2명 이상">
                        {numberInput("targetCount", "예: 10", "명")}
                    </Field>
                    <Field label="한정 수량" htmlFor="gbc-maxCount" required error={errors.maxCount} hint="목표 인원 이상">
                        {numberInput("maxCount", "예: 30", "개")}
                    </Field>
                </div>

                <Field
                    label="1인당 최대 구매 수량"
                    htmlFor="gbc-maxPerMember"
                    required
                    error={errors.maxPerMember}
                    hint={
                        perMemberLimit != null
                            ? `1개 이상, 최대 ${perMemberLimit}개 (한정 수량 ÷ 목표 인원, 내림)`
                            : "1개 이상, 한정 수량 ÷ 목표 인원(내림) 이하"
                    }
                >
                    {numberInput("maxPerMember", perMemberLimit != null ? `예: ${perMemberLimit}` : "예: 3", "개")}
                </Field>

                <div className={isMobile ? "flex flex-col gap-6" : "grid grid-cols-2 gap-4"}>
                    <Field label="모집 시작" htmlFor="gbc-startAt" required error={errors.startAt}>
                        <input id="gbc-startAt" type="datetime-local" className={inputClass} value={form.startAt} onChange={(e) => set("startAt")(e.target.value)} />
                    </Field>
                    <Field label="모집 종료" htmlFor="gbc-endAt" required error={errors.endAt}>
                        <input id="gbc-endAt" type="datetime-local" className={inputClass} value={form.endAt} onChange={(e) => set("endAt")(e.target.value)} />
                    </Field>
                </div>

                <div className={isMobile ? "fixed bottom-0 inset-x-0 flex gap-2 p-4 bg-white border-t border-line" : "admin-actions flex justify-end gap-2"}>
                    <Link
                        to={form.productId ? `/products/${form.productId}` : "/products"}
                        className={`h-12 px-6 rounded-lg border border-line text-[15px] font-semibold flex items-center justify-center hover:border-ink transition-colors ${isMobile ? "flex-1" : ""}`}
                    >
                        취소
                    </Link>
                    <button
                        type="submit"
                        disabled={submitting}
                        className={`h-12 px-8 rounded-lg bg-primary text-white text-[15px] font-bold cursor-pointer hover:bg-primary-dark transition-colors disabled:opacity-50 disabled:cursor-default ${isMobile ? "flex-[2]" : ""}`}
                    >
                        {submitting ? "등록 중..." : "공동구매 등록"}
                    </button>
                </div>
            </form>
        </AdminPageLayout>
    );
}

function Field({
    label,
    htmlFor,
    required = false,
    error,
    hint,
    children,
}: {
    label: string;
    htmlFor: string;
    required?: boolean;
    error?: string;
    hint?: string;
    children: ReactNode;
}) {
    return (
        <div>
            <label htmlFor={htmlFor} className="admin-label">
                {label} {required && <span className="admin-required">*</span>}
            </label>
            {children}
            {hint && !error && <p className="mt-1.5 text-xs text-muted">{hint}</p>}
            {error && <p className="mt-1.5 text-xs text-[#b42318]">{error}</p>}
        </div>
    );
}
