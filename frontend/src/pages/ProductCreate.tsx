import { useNavigate } from "react-router-dom";
import ProductForm, { AdminPageLayout } from "../components/ProductForm";
import { createProduct, PRODUCT_CREATE_ERRORS } from "../api/products";

// 관리자 상품 등록 화면 (/admin/products)
// 사진 업로드 → 받은 주소로 상품 등록(201, data = productId) → 등록된 상품 상세로 이동
// 단종 여부는 등록 시 항상 false (등록 후 수정 API의 discontinued로 변경)
export default function ProductCreate() {
    const navigate = useNavigate();
    return (
        <AdminPageLayout title="상품 등록">
            <ProductForm
                showDiscontinuedHint
                maxPhotos={5}
                photoLabel="(선택, 최대 5장 · 첫 번째 사진이 대표 사진)"
                submitLabel="상품 등록"
                cancelTo="/products"
                errorOverrides={PRODUCT_CREATE_ERRORS}
                onSubmit={async (v) => {
                    const productId = await createProduct({
                        categoryId: v.categoryId,
                        name: v.name,
                        description: v.description || undefined,
                        itemCondition: v.itemCondition,
                        thumbnailUrl: v.imageUrls[0],
                        imageUrls: v.imageUrls.length > 0 ? v.imageUrls : undefined,
                    });
                    navigate(`/products/${productId}`, { replace: true });
                }}
            />
        </AdminPageLayout>
    );
}
