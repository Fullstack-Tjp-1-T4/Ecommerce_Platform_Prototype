import { useEffect, useRef, useState, type ChangeEvent } from "react";
import { X } from "lucide-react";
import { getErrorMessage, resolveImageUrl } from "../api/client";
import {
    checkProductImage,
    PRODUCT_IMAGE_MAX_COUNT,
    PRODUCT_UPDATE_ERRORS,
    uploadProductImages,
    type ProductImage,
} from "../api/products";

// 상품 수정 화면 > 상세 사진 (지금 올라간 사진 보기 + 여러 장 추가)
// POST /api/admin/products/{productId}/images (한 번에 1~10장, jpg·png·webp, 장당 5MB)
//   기존 사진 뒤에 순서대로 붙고, 대표 사진이 없으면 첫 장이 대표 사진이 됨 / 하나라도 잘못되면 아무것도 저장 안 됨
//   "수정 저장"과 따로 [N장 올리기]를 누르면 바로 저장
// ※ 백엔드에 사진 삭제·순서 변경 API가 없어서, 올린 상세 사진은 이 화면에서 지울 수 없음 (올리기 전에 안내)
type Pending = { file: File; preview: string };

type Props = {
    productId: number;
    images: ProductImage[];          // 지금 올라가 있는 상세 사진 (sortOrder 순)
    thumbnailUrl: string | null;     // 대표 사진 (상세 사진 중 같은 주소에 "대표" 표시)
    onUploaded: (added: ProductImage[]) => void;
};

export default function DetailPhotoUploader({ productId, images, thumbnailUrl, onUploaded }: Props) {
    const [pending, setPending] = useState<Pending[]>([]);
    const [uploading, setUploading] = useState(false);
    const [error, setError] = useState("");
    const [done, setDone] = useState("");
    const inputRef = useRef<HTMLInputElement>(null);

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
        if (uploading || pending.length === 0) return;
        if (!window.confirm(`사진 ${pending.length}장을 올릴까요?\n올린 상세 사진은 아직 이 화면에서 지울 수 없어요.`)) return;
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

    return (
        <div>
            <p className="text-sm font-bold mb-1">
                상세 사진 <span className="text-xs font-normal text-muted">(지금 {images.length}장)</span>
            </p>
            <p className="mb-2 text-xs text-muted">
                한 번에 {PRODUCT_IMAGE_MAX_COUNT}장까지(jpg·png·webp, 장당 5MB) 기존 사진 뒤에 추가돼요. 대표 사진이 없으면 첫 장이 대표 사진이 돼요.
                올린 사진은 아직 지울 수 없어요.
            </p>

            {images.length > 0 && (
                <ul className="flex flex-wrap gap-2 mb-3" aria-label="올라간 상세 사진">
                    {images.map((img, i) => (
                        <li key={img.imageId} className="relative">
                            <img
                                src={resolveImageUrl(img.imageUrl)}
                                alt={`상세 사진 ${i + 1}`}
                                className="w-20 h-20 rounded-lg object-cover border border-line bg-sky"
                            />
                            {thumbnailUrl && img.imageUrl === thumbnailUrl && (
                                <span className="absolute left-1 top-1 px-1.5 py-0.5 rounded bg-primary text-white text-[10px] font-bold">대표</span>
                            )}
                        </li>
                    ))}
                </ul>
            )}

            {pending.length > 0 && (
                <>
                    <p className="mb-1.5 text-xs text-ink">올릴 사진 {pending.length}장</p>
                    <ul className="flex flex-wrap gap-2 mb-3" aria-label="올릴 사진">
                        {pending.map((p, i) => (
                            <li key={p.preview} className="relative">
                                <img src={p.preview} alt={p.file.name} className="w-20 h-20 rounded-lg object-cover border-2 border-dashed border-primary" />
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
                    disabled={uploading || pending.length >= PRODUCT_IMAGE_MAX_COUNT}
                    onClick={() => inputRef.current?.click()}
                    className="h-9 px-4 rounded-lg text-sm font-bold border border-line bg-white text-ink cursor-pointer disabled:opacity-50 disabled:cursor-default"
                >
                    사진 고르기
                </button>
                {pending.length > 0 && (
                    <button
                        type="button"
                        disabled={uploading}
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
