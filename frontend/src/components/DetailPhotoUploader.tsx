import { useEffect, useRef, useState, type ChangeEvent } from "react";
import { X } from "lucide-react";
import { ApiError, ERROR_CODE, getErrorMessage, resolveImageUrl } from "../api/client";
import {
    checkProductImage,
    deleteProductImage,
    PRODUCT_IMAGE_MAX_COUNT,
    PRODUCT_UPDATE_ERRORS,
    reorderProductImages,
    thumbnailAfterReorder,
    uploadProductImages,
    type ProductImage,
} from "../api/products";

// 추가: POST /api/admin/products/{productId}/images (한 번에 1~10장, jpg·png·webp, 장당 5MB)
//   기존 사진 뒤에 순서대로 붙고, 대표 사진이 없으면 첫 장이 대표 사진이 됨 / 하나라도 잘못되면 아무것도 저장 안 됨
//   삭제: DELETE /api/admin/products/{productId}/images/{imageId} → 응답 = 남은 사진 목록 (sortOrder 순)
//   대표 사진을 지우면 남은 사진 중 첫 장이 대표 사진, 남은 게 없으면 대표 사진 없음 / "수정 저장"과 따로 바로 지움
//   404 PRODUCT_004(이미 지워졌거나 다른 상품의 사진)면 안내만 함
// 순서 변경: PUT /api/admin/products/{productId}/images/order, body { imageIds } (사진 전체를 원하는 순서대로)
//   ← → / "대표로"(맨 앞으로)로 화면에서만 순서를 바꾸고 [순서 저장]을 눌러야 한 번에 저장 ([되돌리기]로 취소)
//   저장하면 첫 장이 대표 사진 (대표 사진이 외부 주소면 그대로) → 저장 전에도 "대표" 표시를 미리 보여 줌
//   순서를 바꾸는 중에는 추가·삭제를 막고, 추가·삭제 중에는 순서 버튼을 막음
//   409 PRODUCT_006(그 사이 사진 추가) / 404 PRODUCT_004(그 사이 사진 삭제) → 바꾼 순서를 버리고 새로 고침 안내
type Pending = { file: File; preview: string };

type Props = {
    productId: number;
    images: ProductImage[];          // 지금 올라가 있는 상세 사진 (sortOrder 순)
    thumbnailUrl: string | null;     // 대표 사진 (상세 사진 중 같은 주소에 "대표" 표시)
    onUploaded: (added: ProductImage[]) => void;
    onDeleted: (deleted: ProductImage, remaining: ProductImage[]) => void;
    onReordered: (images: ProductImage[]) => void; // 순서 저장 성공 → 새 순서의 사진 목록
};

const sameOrder = (a: number[], b: number[]) => a.length === b.length && a.every((id, i) => id === b[i]);

export default function DetailPhotoUploader({ productId, images, thumbnailUrl, onUploaded, onDeleted, onReordered }: Props) {
    const [pending, setPending] = useState<Pending[]>([]);
    const [uploading, setUploading] = useState(false);
    const [deletingId, setDeletingId] = useState<number | null>(null);
    const [savingOrder, setSavingOrder] = useState(false);
    const [error, setError] = useState("");
    const [done, setDone] = useState("");
    const inputRef = useRef<HTMLInputElement>(null);

    // 화면에서 바꾼 순서 (imageId 목록). null이거나 지금 사진과 맞지 않으면 원래 순서
    const [draftOrder, setDraftOrder] = useState<number[] | null>(null);
    const savedIds = images.map((img) => img.imageId);
    const draftValid =
        draftOrder !== null && draftOrder.length === savedIds.length && draftOrder.every((id) => savedIds.includes(id));
    const orderIds = draftValid ? draftOrder : savedIds;
    const ordered = orderIds.map((id) => images.find((img) => img.imageId === id)!);
    const reordering = draftValid && !sameOrder(orderIds, savedIds); // 저장 안 한 순서 변경이 있음
    const shownThumb = reordering ? thumbnailAfterReorder(thumbnailUrl, images, ordered) : thumbnailUrl;
    const busy = uploading || deletingId !== null || savingOrder;

    const move = (from: number, to: number) => {
        if (to < 0 || to >= orderIds.length) return;
        const next = [...orderIds];
        const [id] = next.splice(from, 1);
        next.splice(to, 0, id);
        setDraftOrder(next);
        setError("");
        setDone("");
    };

    const resetOrder = () => {
        setDraftOrder(null);
        setError("");
    };

    const saveOrder = async () => {
        if (!reordering || busy) return;
        setSavingOrder(true);
        setError("");
        setDone("");
        try {
            const result = await reorderProductImages(productId, orderIds, images);
            setDraftOrder(null);
            onReordered(result);
            setDone("사진 순서를 저장했어요.");
        } catch (e) {
            // 그 사이 다른 관리자가 사진을 추가(PRODUCT_006)·삭제(PRODUCT_004)했으면 바꾼 순서는 쓸 수 없음
            if (e instanceof ApiError && (e.code === ERROR_CODE.PRODUCT_IMAGE_ORDER_MISMATCH || e.code === ERROR_CODE.PRODUCT_IMAGE_NOT_FOUND)) {
                setDraftOrder(null);
            }
            setError(getErrorMessage(e, PRODUCT_UPDATE_ERRORS));
        } finally {
            setSavingOrder(false);
        }
    };

    // 화면을 떠날 때 미리보기 주소 정리
    const pendingRef = useRef<Pending[]>([]);
    useEffect(() => () => pendingRef.current.forEach((p) => URL.revokeObjectURL(p.preview)), []);
    const updatePending = (next: Pending[]) => {
        pendingRef.current = next;
        setPending(next);
    };

    const pick = (e: ChangeEvent<HTMLInputElement>) => {
        const files = Array.from(e.target.files ?? []);
        e.target.value = ""; // 같은 파일을 다시 고를 수 있게
        setError("");
        setDone("");
        const room = PRODUCT_IMAGE_MAX_COUNT - pending.length;
        const ok: Pending[] = [];
        const problems: string[] = [];
        for (const file of files) {
            const reason = checkProductImage(file);
            if (reason) problems.push(`${file.name}: ${reason}`);
            else if (ok.length < room) ok.push({ file, preview: URL.createObjectURL(file) });
        }
        if (files.length - problems.length > room) problems.push(`한 번에 ${PRODUCT_IMAGE_MAX_COUNT}장까지 올릴 수 있어요.`);
        if (problems.length) setError(problems.join(" / "));
        updatePending([...pending, ...ok]);
    };

    const removePending = (index: number) => {
        URL.revokeObjectURL(pending[index].preview);
        updatePending(pending.filter((_, i) => i !== index));
    };

    const upload = async () => {
        if (busy || reordering || pending.length === 0) return;
        if (!window.confirm(`사진 ${pending.length}장을 올릴까요?`)) return;
        setUploading(true);
        setError("");
        try {
            const added = await uploadProductImages(productId, pending.map((p) => p.file));
            pending.forEach((p) => URL.revokeObjectURL(p.preview));
            updatePending([]);
            onUploaded(added);
            setDone(`사진 ${added.length}장을 올렸어요.`);
        } catch (e) {
            // 하나라도 잘못되면 백엔드가 아무것도 저장하지 않으므로 고른 사진은 그대로 둠
            setError(getErrorMessage(e, PRODUCT_UPDATE_ERRORS));
        } finally {
            setUploading(false);
        }
    };

    const remove = async (img: ProductImage, index: number) => {
        if (busy || reordering) return;
        const isThumb = thumbnailUrl === img.imageUrl;
        const message = isThumb
            ? `대표 사진인 상세 사진 ${index + 1}을 지울까요?\n${images.length > 1 ? "남은 사진 중 첫 장이 대표 사진이 돼요." : "대표 사진이 없어져요."}`
            : `상세 사진 ${index + 1}을 지울까요?`;
        if (!window.confirm(`${message}\n지운 사진은 되돌릴 수 없어요.`)) return;
        setDeletingId(img.imageId);
        setError("");
        setDone("");
        try {
            const remaining = await deleteProductImage(productId, img.imageId, images);
            onDeleted(img, remaining);
            setDone("사진을 지웠어요.");
        } catch (e) {
            setError(getErrorMessage(e, PRODUCT_UPDATE_ERRORS));
        } finally {
            setDeletingId(null);
        }
    };

    return (
        <div>
            <p className="admin-label !mb-1">
                상세 사진 <span className="text-xs font-normal text-muted">(지금 {images.length}장)</span>
            </p>
            <p className="mb-2 text-xs text-muted">
                한 번에 {PRODUCT_IMAGE_MAX_COUNT}장까지(jpg·png·webp, 장당 5MB) 기존 사진 뒤에 추가돼요. 대표 사진이 없으면 첫 장이 대표 사진이 돼요.
                사진의 X를 누르면 바로 지워져요. ← → 로 순서를 바꾸고 [순서 저장]을 누르면 첫 장이 대표 사진이 돼요.
            </p>

            {images.length > 0 && (
                <ul className="flex flex-wrap gap-2 mb-3" aria-label="올라간 상세 사진">
                    {ordered.map((img, i) => (
                        <li key={img.imageId} className="flex flex-col items-center gap-1">
                            <div className="relative">
                                <img
                                    src={resolveImageUrl(img.imageUrl)}
                                    alt={`상세 사진 ${i + 1}`}
                                    className={`w-24 h-24 rounded-lg object-cover border border-line bg-surface ${deletingId === img.imageId ? "opacity-40" : ""}`}
                                />
                                {shownThumb && img.imageUrl === shownThumb && (
                                    <span className="absolute left-1 top-1 px-1.5 py-0.5 rounded bg-primary text-white text-[10px] font-bold">대표</span>
                                )}
                                <button
                                    type="button"
                                    aria-label={`상세 사진 ${i + 1} 지우기`}
                                    title={reordering ? "순서를 저장하거나 되돌린 뒤 지울 수 있어요" : undefined}
                                    disabled={busy || reordering}
                                    onClick={() => remove(img, i)}
                                    className="absolute -right-1.5 -top-1.5 w-5 h-5 rounded-full bg-ink text-white flex items-center justify-center cursor-pointer disabled:opacity-50 disabled:cursor-default"
                                >
                                    <X size={12} />
                                </button>
                            </div>
                            {images.length > 1 && (
                                <div className="flex gap-1">
                                    <button
                                        type="button"
                                        aria-label={`상세 사진 ${i + 1} 앞으로`}
                                        disabled={busy || i === 0}
                                        onClick={() => move(i, i - 1)}
                                        className="w-7 h-6 rounded border border-line bg-white text-xs cursor-pointer disabled:opacity-40 disabled:cursor-default"
                                    >
                                        ←
                                    </button>
                                    <button
                                        type="button"
                                        aria-label={`상세 사진 ${i + 1} 뒤로`}
                                        disabled={busy || i === ordered.length - 1}
                                        onClick={() => move(i, i + 1)}
                                        className="w-7 h-6 rounded border border-line bg-white text-xs cursor-pointer disabled:opacity-40 disabled:cursor-default"
                                    >
                                        →
                                    </button>
                                    <button
                                        type="button"
                                        aria-label={`상세 사진 ${i + 1} 맨 앞(대표)으로`}
                                        disabled={busy || i === 0}
                                        onClick={() => move(i, 0)}
                                        className="h-6 px-1.5 rounded border border-line bg-white text-[11px] cursor-pointer disabled:opacity-40 disabled:cursor-default"
                                    >
                                        대표로
                                    </button>
                                </div>
                            )}
                        </li>
                    ))}
                </ul>
            )}

            {reordering && (
                <div className="flex flex-wrap items-center gap-2 mb-3">
                    <button
                        type="button"
                        disabled={busy}
                        onClick={saveOrder}
                        className="h-9 px-4 rounded-lg text-sm font-bold bg-primary text-white cursor-pointer disabled:opacity-50 disabled:cursor-default"
                    >
                        {savingOrder ? "저장 중..." : "순서 저장"}
                    </button>
                    <button
                        type="button"
                        disabled={busy}
                        onClick={resetOrder}
                        className="h-9 px-4 rounded-lg text-sm font-bold border border-line bg-white text-ink cursor-pointer disabled:opacity-50 disabled:cursor-default"
                    >
                        되돌리기
                    </button>
                    <span className="text-xs text-muted">
                        {shownThumb === ordered[0]?.imageUrl
                            ? "저장하면 첫 장이 대표 사진이 돼요."
                            : "대표 사진이 직접 넣은 주소라 순서를 바꿔도 그대로예요."}{" "}
                        저장 전에는 사진을 추가·삭제할 수 없어요.
                    </span>
                </div>
            )}

            {pending.length > 0 && (
                <>
                    <p className="mb-1.5 text-xs text-ink">올릴 사진 {pending.length}장</p>
                    <ul className="flex flex-wrap gap-2 mb-3" aria-label="올릴 사진">
                        {pending.map((p, i) => (
                            <li key={p.preview} className="relative">
                                <img src={p.preview} alt={p.file.name} className="w-24 h-24 rounded-lg object-cover border-2 border-dashed border-ink" />
                                <button
                                    type="button"
                                    aria-label={`${p.file.name} 빼기`}
                                    disabled={uploading}
                                    onClick={() => removePending(i)}
                                    className="absolute -right-1.5 -top-1.5 w-5 h-5 rounded-full bg-ink text-white flex items-center justify-center cursor-pointer disabled:opacity-50"
                                >
                                    <X size={12} />
                                </button>
                            </li>
                        ))}
                    </ul>
                </>
            )}

            <div className="flex flex-wrap gap-2">
                <input
                    ref={inputRef}
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    multiple
                    className="hidden"
                    onChange={pick}
                />
                <button
                    type="button"
                    disabled={busy || reordering || pending.length >= PRODUCT_IMAGE_MAX_COUNT}
                    onClick={() => inputRef.current?.click()}
                    className="h-9 px-4 rounded-lg text-sm font-bold border border-line bg-white text-ink cursor-pointer disabled:opacity-50 disabled:cursor-default"
                >
                    사진 고르기
                </button>
                {pending.length > 0 && (
                    <button
                        type="button"
                        disabled={busy || reordering}
                        onClick={upload}
                        className="h-9 px-4 rounded-lg text-sm font-bold bg-primary text-white cursor-pointer disabled:opacity-50 disabled:cursor-default"
                    >
                        {uploading ? "올리는 중..." : `${pending.length}장 올리기`}
                    </button>
                )}
            </div>
            {error && (
                <p role="alert" className="mt-1.5 text-xs text-[#b42318]">
                    {error}
                </p>
            )}
            {done && !error && (
                <p role="status" className="mt-1.5 text-xs text-saving">
                    {done}
                </p>
            )}
        </div>
    );
}
