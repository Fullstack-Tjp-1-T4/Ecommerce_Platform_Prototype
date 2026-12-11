import { useEffect, useRef, useState, type ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { X } from "lucide-react";
import PcHeader from "./PcHeader";
import { MobileHeader } from "./MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import { ApiError, ERROR_CODE, getErrorMessage, isAbortError, resolveImageUrl } from "../api/client";
import SafeImage from "./SafeImage";
import {
    checkProductImage,
    clearCategoriesCache,
    fetchCategories,
    PRODUCT_IMAGE_MAX_COUNT,
    setPendingProductImages,
    uploadProductImages,
    type Category,
    type ItemCondition,
} from "../api/products";

// 관리자 상품 등록·수정 화면이 같이 쓰는 입력 양식
// 사진 업로드: POST /api/admin/products/{productId}/images (files 1~10장) → 상품 id가 있어야 올릴 수 있음
// - 수정 화면(/admin/products/:productId): 저장 버튼을 누르면 새 사진을 먼저 올리고, 받은 주소를 imageUrls로 넘김
// - 등록 화면(/admin/products): 아직 id가 없으므로 새 사진을 createProduct에 넘겨 두고, 등록 후 그쪽에서 올림
//   (이때 imageUrls에는 새 사진이 들어가지 않음 → 백엔드가 첫 사진을 썸네일로 정함)

const NAME_MAX = 100; // 백엔드 Product.name 길이

export type ProductFormValues = {
    categoryId: number;
    name: string;           // 앞뒤 공백 제거됨
    description: string;    // 앞뒤 공백 제거됨, 비어 있으면 ""
    itemCondition: ItemCondition;
    imageUrls: string[];    // 업로드된 이미지 주소 ("/uploads/..." 백엔드 값 그대로), 첫 번째 = 대표 사진
    // 1인당 최대 구매 수량 (showMaxPerMember일 때만 값이 있음)
    // 공동구매 등록 POST /api/admin/group-buys의 maxPerMember로 보낼 값 (1 이상, 한정 수량 ÷ 목표 인원(내림) 이하)
    maxPerMember?: number;
};

// preview: 화면에 보여줄 주소 / url: 업로드된(또는 원래 있던) 주소 / file: 아직 안 올린 새 사진
type Photo = { preview: string; url?: string; file?: File };
type FieldKey = "categoryId" | "name" | "description" | "itemCondition" | "images" | "maxPerMember";
type FieldErrors = Partial<Record<FieldKey, string>>;

// COMMON_001 message "categoryId: 카테고리를 선택해 주세요. / name: 상품명을 입력해 주세요." (백엔드는 " / "로 이어 붙임)
// → { name: "상품명을 입력해 주세요.", categoryId: "카테고리를 선택해 주세요." }
function parseFieldErrors(message: string): FieldErrors {
    const result: FieldErrors = {};
    for (const part of message.split(" / ")) {
        const m = part.match(/^([\w.[\]]+): (.+)$/);
        if (!m) continue;
        const field = m[1].replace(/\[\d+\]$/, "");
        if (field === "imageUrls" || field === "thumbnailUrl") result.images = m[2];
        else if (["categoryId", "name", "description", "itemCondition", "maxPerMember"].includes(field)) result[field as FieldKey] = m[2];
    }
    return result;
}

const inputClass =
    "w-full h-11 px-4 text-sm text-ink bg-surface border border-line rounded-lg outline-none focus:border-primary";

// ---------------- 화면 틀 (PC 헤더 / 모바일 헤더) ----------------
export function AdminPageLayout({ title, children }: { title: string; children: ReactNode }) {
    const isMobile = useIsMobile();
    const navigate = useNavigate();
    if (isMobile) {
        return (
            <div className="m-page">
                <MobileHeader title={title} onBack={() => navigate(-1)} icons={false} />
                <div className="px-4 py-5 pb-28">{children}</div>
            </div>
        );
    }
    return (
        <>
            <PcHeader showCategory={false} />
            <div className="w-[640px] mx-auto py-10">
                <h1 className="text-xl font-bold text-ink mb-6">{title}</h1>
                {children}
            </div>
        </>
    );
}

// ---------------- 입력 양식 ----------------
type ProductFormProps = {
    initial?: {
        categoryId?: number;
        name?: string;
        description?: string;
        itemCondition?: ItemCondition;
        imageUrls?: string[];      // 원래 있던 사진 주소 (백엔드 값 그대로)
        imagePreviews?: string[];  // 화면용 주소 (resolveImageUrl 적용)
    };
    // 등록 화면: "단종 여부는 등록 후 수정에서 바꿀 수 있어요" 안내를 보여줌
    // (단종 처리·판매 재개는 수정 화면의 버튼으로 바로 처리하므로 이 양식에는 없음)
    showDiscontinuedHint?: boolean;
    showMaxPerMember?: boolean;    // 1인당 최대 구매 수량 입력칸 (등록 화면)
    extraInfo?: ReactNode;         // 상품 상태 아래에 넣을 내용 (예: 판매 상태 버튼, 평점·리뷰 수)
    maxPhotos: number;
    photoLabel: string;
    submitLabel: string;
    cancelTo: string;
    errorOverrides: Record<string, string>; // 403·404 등 화면마다 다른 문구
    onSubmit: (values: ProductFormValues) => Promise<void>; // 실패하면 ApiError를 던짐
};

export default function ProductForm({
    initial = {},
    showDiscontinuedHint = false,
    showMaxPerMember = false,
    extraInfo,
    maxPhotos,
    photoLabel,
    submitLabel,
    cancelTo,
    errorOverrides,
    onSubmit,
}: ProductFormProps) {
    const isMobile = useIsMobile();
    // 수정 화면이면 주소의 상품 id (등록 화면은 없음)
    const { productId: productIdParam } = useParams();
    const editProductId = Number(productIdParam);
    const isEdit = Number.isInteger(editProductId) && editProductId > 0;

    const [categories, setCategories] = useState<Category[]>([]);
    const [categoryError, setCategoryError] = useState(false);
    const [categoryReload, setCategoryReload] = useState(0);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then((list) => {
                setCategories(list);
                setCategoryError(false);
            })
            .catch((e: unknown) => {
                if (!isAbortError(e)) setCategoryError(true);
            });
        return () => controller.abort();
    }, [categoryReload]);

    const [categoryId, setCategoryId] = useState(initial.categoryId ? String(initial.categoryId) : "");
    const [name, setName] = useState(initial.name ?? "");
    const [description, setDescription] = useState(initial.description ?? "");
    const [itemCondition, setItemCondition] = useState<ItemCondition>(initial.itemCondition ?? "NEW");
    const [maxPerMember, setMaxPerMember] = useState("");
    const [photos, setPhotos] = useState<Photo[]>(() =>
        // "/uploads/..." 상대 주소는 화면에서 API_BASE_URL을 붙여야 보임
        (initial.imageUrls ?? []).map((url, i) => ({ url, preview: initial.imagePreviews?.[i] ?? resolveImageUrl(url) }))
    );

    const [submitting, setSubmitting] = useState(false);
    const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
    const [formError, setFormError] = useState("");

    // 새로 고른 사진의 미리보기 주소(blob:)는 화면을 떠날 때 정리
    const photosRef = useRef(photos);
    useEffect(() => {
        photosRef.current = photos;
    }, [photos]);
    useEffect(
        () => () => photosRef.current.forEach((p) => p.file && URL.revokeObjectURL(p.preview)),
        []
    );

    const addPhotos = (files: FileList | null) => {
        if (!files) return;
        // 백엔드가 받지 않는 형식·크기는 미리 빼고 이유를 보여줌 (jpg·png·webp, 장당 5MB, 최대 10장)
        const list = Array.from(files);
        const rejected = list.map(checkProductImage).find((reason) => reason !== null) ?? null;
        const limit = Math.min(maxPhotos, PRODUCT_IMAGE_MAX_COUNT);
        const added = list
            .filter((f) => checkProductImage(f) === null)
            .slice(0, limit - photos.length)
            .map((file) => ({ file, preview: URL.createObjectURL(file) }));
        setFieldErrors((prev) => ({ ...prev, images: rejected ?? undefined }));
        setPhotos((prev) => [...prev, ...added]);
    };

    const removePhoto = (index: number) => {
        const p = photos[index];
        if (p.file) URL.revokeObjectURL(p.preview);
        setPhotos((prev) => prev.filter((_, i) => i !== index));
    };

    // 화면에서 먼저 확인 (최종 확인은 백엔드가 400 COMMON_001로 함)
    const validate = (): FieldErrors => {
        const errors: FieldErrors = {};
        if (!categoryId) errors.categoryId = "카테고리를 선택해 주세요.";
        if (!name.trim()) errors.name = "상품명을 입력해 주세요.";
        else if (name.trim().length > NAME_MAX) errors.name = `상품명은 ${NAME_MAX}자 이하로 입력해 주세요.`;
        // 백엔드와 같은 문구 (@NotNull·@Min(1)) / 상한(한정 수량 ÷ 목표 인원)은 백엔드가 400 GROUP_BUY_006으로 확인
        if (showMaxPerMember) {
            if (!maxPerMember.trim()) errors.maxPerMember = "1인당 최대 구매 수량을 입력해 주세요.";
            else if (!/^\d+$/.test(maxPerMember.trim()) || Number(maxPerMember) < 1) errors.maxPerMember = "1인당 최대 구매 수량은 1개 이상이어야 합니다.";
        }
        return errors;
    };

    const handleSubmit = async () => {
        if (submitting) return;
        const errors = validate();
        setFieldErrors(errors);
        setFormError("");
        if (Object.keys(errors).length > 0) return;

        setSubmitting(true);
        try {
            // 아직 안 올린 사진 (저장이 실패해 다시 눌러도 이미 올린 사진은 또 올리지 않음)
            let current = [...photos];
            const newFiles = current.filter((p) => p.file && !p.url).map((p) => p.file as File);
            if (newFiles.length > 0) {
                if (isEdit) {
                    // 응답 [{imageId, imageUrl, sortOrder}]는 보낸 순서대로 → 새 사진 자리에 차례로 채움
                    const images = [...(await uploadProductImages(editProductId, newFiles))].sort((a, b) => a.sortOrder - b.sortOrder);
                    let k = 0;
                    current = current.map((p) => (p.file && !p.url ? { ...p, url: images[k++]?.imageUrl } : p));
                    setPhotos(current);
                } else {
                    setPendingProductImages(newFiles); // 등록 후 createProduct가 올림
                }
            }
            await onSubmit({
                categoryId: Number(categoryId),
                name: name.trim(),
                description: description.trim(),
                itemCondition,
                imageUrls: current.filter((p) => p.url).map((p) => p.url as string),
                maxPerMember: showMaxPerMember ? Number(maxPerMember) : undefined,
            });
        } catch (e) {
            if (
                e instanceof ApiError &&
                (e.code === ERROR_CODE.UNSUPPORTED_IMAGE_TYPE || e.code === ERROR_CODE.IMAGE_SIZE_EXCEEDED)
            ) {
                // 400 PRODUCT_002·003: 사진 칸 아래에 표시
                setFieldErrors({ images: getErrorMessage(e) });
            } else if (e instanceof ApiError && e.code === ERROR_CODE.INVALID_INPUT) {
                // 400: 해당 칸 아래에 이유 표시, 칸을 못 찾으면 위쪽 안내로
                const parsed = parseFieldErrors(e.message);
                setFieldErrors(parsed);
                if (Object.keys(parsed).length === 0) setFormError(getErrorMessage(e));
            } else if (e instanceof ApiError && e.code === ERROR_CODE.GROUP_BUY_INVALID_MAX_PER_MEMBER) {
                // 400 GROUP_BUY_006: 1인당 최대 수량 칸 아래에 표시 (백엔드 message 끝의 "(최대 N개)"를 같이 보여줌)
                const limit = e.message.match(/\(최대 \d+개\)/)?.[0];
                setFieldErrors({ maxPerMember: getErrorMessage(e) + (limit ? ` ${limit}` : "") });
            } else if (e instanceof ApiError && e.code === ERROR_CODE.CATEGORY_NOT_FOUND) {
                // 404 CATEGORY_001: 그새 삭제된 카테고리 → 목록을 다시 받고 선택을 비움
                setFieldErrors({ categoryId: getErrorMessage(e, errorOverrides) });
                setCategoryId("");
                clearCategoriesCache(); // 저장된 목록 말고 서버에서 새로 받음
                setCategoryReload((n) => n + 1);
            } else {
                // 403 AUTH_004(관리자만), 404 PRODUCT_001, 401 로그인 필요, 서버·네트워크 오류
                setFormError(getErrorMessage(e, errorOverrides));
            }
        } finally {
            setPendingProductImages([]); // 등록 요청까지 가지 못했을 때 남은 사진 정리
            setSubmitting(false);
        }
    };

    const fieldError = (key: FieldKey) =>
        fieldErrors[key] && <p className="mt-1.5 text-xs text-[#b42318]">{fieldErrors[key]}</p>;

    return (
        <form
            className="flex flex-col gap-6"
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

            <div>
                <label htmlFor="pf-category" className="block text-sm font-bold mb-2">
                    카테고리 <span className="text-primary">*</span>
                </label>
                <select
                    id="pf-category"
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
                {categoryError && (
                    <p className="mt-1.5 text-xs text-muted">
                        카테고리를 불러오지 못했어요.{" "}
                        <button type="button" className="underline cursor-pointer" onClick={() => setCategoryReload((n) => n + 1)}>
                            다시 불러오기
                        </button>
                    </p>
                )}
                {fieldError("categoryId")}
            </div>

            <div>
                <label htmlFor="pf-name" className="block text-sm font-bold mb-2">
                    상품명 <span className="text-primary">*</span>
                </label>
                <input
                    id="pf-name"
                    type="text"
                    className={inputClass}
                    value={name}
                    maxLength={NAME_MAX}
                    onChange={(e) => setName(e.target.value)}
                    placeholder="예: 한정판 봉제 인형"
                />
                <p className="mt-1 text-right text-xs text-muted">
                    {name.length} / {NAME_MAX}
                </p>
                {fieldError("name")}
            </div>

            <div>
                <p className="text-sm font-bold mb-2">
                    상품 상태 <span className="text-primary">*</span>
                </p>
                <div className="flex gap-2">
                    {(
                        [
                            { value: "NEW", label: "신상" },
                            { value: "USED", label: "중고" },
                        ] as const
                    ).map((o) => (
                        <button
                            key={o.value}
                            type="button"
                            aria-pressed={itemCondition === o.value}
                            onClick={() => setItemCondition(o.value)}
                            className={`h-10 px-6 rounded-full text-sm border cursor-pointer ${
                                itemCondition === o.value
                                    ? "border-primary bg-primary text-white font-bold"
                                    : "border-line text-ink bg-white"
                            }`}
                        >
                            {o.label}
                        </button>
                    ))}
                </div>
                {showDiscontinuedHint && (
                    <p className="mt-1.5 text-xs text-muted">단종 여부는 등록 후 상품 수정에서 바꿀 수 있어요.</p>
                )}
                {fieldError("itemCondition")}
            </div>

            {showMaxPerMember && (
                <div>
                    <label htmlFor="pf-max-per-member" className="block text-sm font-bold mb-2">
                        1인당 최대 구매 수량 <span className="text-primary">*</span>
                    </label>
                    <div className="flex items-center gap-2">
                        <input
                            id="pf-max-per-member"
                            type="number"
                            inputMode="numeric"
                            min={1}
                            step={1}
                            className={inputClass}
                            value={maxPerMember}
                            onChange={(e) => setMaxPerMember(e.target.value)}
                            placeholder="예: 3"
                        />
                        <span className="text-sm text-ink shrink-0">개</span>
                    </div>
                    <p className="mt-1.5 text-xs text-muted">1개 이상, 한정 수량 ÷ 목표 인원(내림) 이하로 정해 주세요.</p>
                    {fieldError("maxPerMember")}
                </div>
            )}

            {extraInfo}

            <div>
                <p className="text-sm font-bold mb-2">
                    사진 <span className="text-xs font-normal text-muted">{photoLabel}</span>
                </p>
                <div className="flex flex-wrap gap-2">
                    {photos.map((p, i) => (
                        <div key={p.preview} className="relative w-20 h-20">
                            <SafeImage
                                src={p.preview}
                                className="w-full h-full object-cover rounded-lg border border-line"
                                fallback={<div className="w-full h-full rounded-lg border border-line bg-[#eef5fb] flex items-center justify-center text-[11px] text-muted">불러오기 실패</div>}
                            />
                            {i === 0 && (
                                <span className="absolute bottom-1 left-1 px-1.5 py-0.5 rounded bg-primary text-white text-[10px]">
                                    대표
                                </span>
                            )}
                            <button
                                type="button"
                                aria-label="사진 삭제"
                                disabled={submitting}
                                className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-ink text-white flex items-center justify-center cursor-pointer"
                                onClick={() => removePhoto(i)}
                            >
                                <X size={12} />
                            </button>
                        </div>
                    ))}
                    {photos.length < maxPhotos && (
                        <label className="w-20 h-20 rounded-lg border border-dashed border-[#9DBEDC] flex items-center justify-center text-xl text-muted cursor-pointer hover:border-primary">
                            +
                            <input
                                type="file"
                                accept="image/jpeg,image/png,image/webp"
                                multiple={maxPhotos > 1}
                                className="hidden"
                                onChange={(e) => {
                                    addPhotos(e.target.files);
                                    e.target.value = "";
                                }}
                            />
                        </label>
                    )}
                </div>
                {fieldError("images")}
            </div>

            <div>
                <label htmlFor="pf-desc" className="block text-sm font-bold mb-2">
                    상품 설명 <span className="text-xs font-normal text-muted">(선택)</span>
                </label>
                <textarea
                    id="pf-desc"
                    rows={6}
                    className="w-full p-4 text-sm text-ink bg-surface border border-line rounded-lg outline-none focus:border-primary resize-y"
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                    placeholder="상품 설명을 입력해 주세요"
                />
                {fieldError("description")}
            </div>

            <div
                className={
                    isMobile
                        ? "fixed bottom-0 inset-x-0 flex gap-2 p-4 bg-white border-t border-line"
                        : "flex justify-end gap-2"
                }
            >
                <Link
                    to={cancelTo}
                    className={`h-12 px-6 rounded-lg border border-line text-sm flex items-center justify-center ${isMobile ? "flex-1" : ""}`}
                >
                    취소
                </Link>
                <button
                    type="submit"
                    disabled={submitting}
                    className={`h-12 px-8 rounded-lg bg-primary text-white text-sm font-bold cursor-pointer disabled:opacity-50 disabled:cursor-default ${
                        isMobile ? "flex-[2]" : ""
                    }`}
                >
                    {submitting ? "저장 중..." : submitLabel}
                </button>
            </div>
        </form>
    );
}
