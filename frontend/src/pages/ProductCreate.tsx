import { Link, useNavigate } from "react-router-dom";
import ProductForm, { AdminPageLayout } from "../components/ProductForm";
import { createProduct, IMAGE_UPLOAD_FAILED_NOTICE, PRODUCT_CREATE_ERRORS } from "../api/products";

// 관리자 상품 등록 화면 (/admin/products)
// 상품 등록(201, data = productId) → 사진 업로드 → 등록된 상품 상세로 이동
// 사진 업로드만 실패하면: 상품은 이미 등록됐으므로 그 상품의 수정 화면으로 보내고 안내를 띄움 (거기서 사진을 다시 올림)
// 단종 여부는 등록 시 항상 false (등록 후 수정 API의 discontinued로 변경)
// 가격·원산지·배송비·인원·1인당 최대 구매 수량 같은 공동구매 값은 공동구매 등록 화면(/admin/group-buys)에서 입력
export default function ProductCreate() {
    const navigate = useNavigate();
    return (
        <AdminPageLayout title="상품 등록">
            {/* 음반은 외부 상품(Discogs)에서 찾아 우리 상품으로 가져올 수 있음 (자동 가져오기와 별개로 관리자가 골라서) */}
            <Link
                to="/admin/external-products"
                className="flex items-center justify-between gap-3 mb-6 px-4 py-3 rounded-lg bg-[#fffaeb] border border-[#fedf89] text-sm text-[#7a2e0e] hover:bg-[#fef0c7]"
            >
                <span>💿 음반이라면 외부 상품(Discogs)에서 찾아 가져올 수 있어요.</span>
                <span className="shrink-0 font-bold text-[#b54708] underline underline-offset-2">외부 상품 가져오기 →</span>
            </Link>
            <ProductForm
                showDiscontinuedHint
                maxPhotos={5}
                photoLabel="(선택, 최대 5장 · 첫 번째 사진이 대표 사진)"
                submitLabel="상품 등록"
                cancelTo="/products"
                errorOverrides={PRODUCT_CREATE_ERRORS}
                onSubmit={async (v) => {
                    const { productId, imageUploadFailed } = await createProduct({
                        categoryId: v.categoryId,
                        name: v.name,
                        description: v.description || undefined,
                        itemCondition: v.itemCondition,
                        thumbnailUrl: v.imageUrls[0],
                        imageUrls: v.imageUrls.length > 0 ? v.imageUrls : undefined,
                    });
                    if (imageUploadFailed) {
                        navigate(`/admin/products/${productId}`, { replace: true, state: { notice: IMAGE_UPLOAD_FAILED_NOTICE } });
                        return;
                    }
                    navigate(`/products/${productId}`, { replace: true });
                }}
            />
        </AdminPageLayout>
    );
}
