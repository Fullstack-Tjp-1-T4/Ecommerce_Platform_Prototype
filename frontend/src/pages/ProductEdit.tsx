import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { Star } from "lucide-react";
import ProductForm, { AdminPageLayout } from "../components/ProductForm";
import DetailPhotoUploader from "../components/DetailPhotoUploader";
import { getErrorMessage, isAbortError, resolveImageUrl } from "../api/client";
import {
    fetchProductDetail,
    PRODUCT_UPDATE_ERRORS,
    thumbnailAfterDelete,
    thumbnailAfterReorder,
    updateProduct,
    type ProductDetail,
    type ProductUpdateRequest,
} from "../api/products";

// 관리자 상품 수정 화면 (/admin/products/:productId)
// 기존 값을 채워두고, 바뀐 값만 보냄 (빠진 값은 백엔드에서 그대로 유지)
// 수정 API는 대표 사진(thumbnailUrl)만 받으므로 아래 사진 칸은 대표 사진 1장만 다룸. 지우면 ""를 보내 값을 지움
// 상세 사진: DetailPhotoUploader로 여러 장 추가(POST /images)·한 장씩 삭제(DELETE /images/{imageId})·순서 변경(PUT /images/order). 모두 "수정 저장"과 따로 바로 저장
// 판매 상태: discontinued true = 단종 처리, false = 판매 재개 / 평점·리뷰 수는 보여주기만 함
export default function ProductEdit() {
    const { productId: param } = useParams();
    const productId = Number(param);
    const validId = Number.isInteger(productId) && productId > 0;
    const navigate = useNavigate();
    const location = useLocation();

    // formThumb: 입력 양식을 처음 채울 때의 대표 사진 ("수정 저장" 때 대표 사진이 바뀌었는지 이 값과 비교)
    //   상세 사진을 올려 대표 사진이 새로 생겨도 이 값은 그대로 → 양식을 다시 그리지 않아 입력 중인 내용이 유지되고,
    //   빈 대표 사진 칸을 "지움"으로 잘못 보내지도 않음
    const [state, setState] = useState<{ product: ProductDetail | null; error: unknown; formThumb?: string }>({ product: null, error: null });
    const [retry, setRetry] = useState(0);
    useEffect(() => {
        if (!validId) return;
        const controller = new AbortController();
        fetchProductDetail(productId, controller.signal)
            .then((product) => setState({ product, error: null, formThumb: product.thumbnailUrl ?? "" }))
            .catch((error: unknown) => {
                if (!isAbortError(error)) setState({ product: null, error });
            });
        return () => controller.abort();
    }, [productId, validId, retry]);

    const { product, error } = state;
    // 등록 직후 사진 업로드가 실패해서 넘어온 경우 안내를 처음부터 띄움 (ProductCreate가 state.notice로 넘김)
    const [notice, setNotice] = useState((location.state as { notice?: string } | null)?.notice ?? "");

    // 단종 처리(discontinued: true) / 판매 재개(discontinued: false): 이 값 하나만 바로 보냄
    // 응답 data(수정된 상품 상세)로 화면 값을 바꿈. 위의 입력칸에 쓰던 내용은 그대로 둠
    const [statusSaving, setStatusSaving] = useState(false);
    const [statusError, setStatusError] = useState("");
    const toggleDiscontinued = async () => {
        if (!product || statusSaving) return;
        const next = !product.discontinued;
        const ok = window.confirm(
            next
                ? "이 상품을 단종 처리할까요?"
                : "이 상품의 판매를 다시 시작할까요?"
        );
        if (!ok) return;
        setStatusSaving(true);
        setStatusError("");
        setNotice(""); // 이전 "바뀐 내용이 없어요." 안내는 지움
        try {
            const updated = await updateProduct(product.productId, { discontinued: next });
            setState((s) => ({ ...s, product: updated, error: null }));
        } catch (e) {
            setStatusError(getErrorMessage(e, PRODUCT_UPDATE_ERRORS));
        } finally {
            setStatusSaving(false);
        }
    };

    let body;
    if (!validId) {
        body = <p className="text-sm text-muted">잘못된 상품 주소예요.</p>;
    } else if (error) {
        body = (
            <div className="flex flex-col items-start gap-3">
                <p className="text-sm text-[#b42318]">{getErrorMessage(error, PRODUCT_UPDATE_ERRORS)}</p>
                <div className="flex gap-2">
                    <button
                        type="button"
                        className="h-10 px-4 rounded-lg border border-line text-sm cursor-pointer hover:border-ink"
                        onClick={() => {
                            setState({ product: null, error: null });
                            setRetry((n) => n + 1);
                        }}
                    >
                        다시 시도
                    </button>
                    <Link to="/products" className="h-10 px-4 rounded-lg border border-line text-sm flex items-center">
                        상품 목록으로
                    </Link>
                </div>
            </div>
        );
    } else if (!product) {
        body = <p className="text-sm text-muted">상품 정보를 불러오는 중이에요...</p>;
    } else {
        const initialThumb = state.formThumb ?? product.thumbnailUrl ?? "";
        body = (
            <>
                {notice && (
                    <p role="status" className="mb-4 text-sm text-muted bg-surface border border-line rounded-lg px-3 py-2">
                        {notice}
                    </p>
                )}
                <ProductForm
                    // 상품이 바뀌면 입력칸을 새로 채움 (단종 처리·판매 재개·상세 사진 올리기 후에는 입력 중인 내용 유지)
                    key={product.productId}
                    initial={{
                        categoryId: product.categoryId,
                        name: product.name,
                        description: product.description ?? "",
                        itemCondition: product.itemCondition,
                        imageUrls: initialThumb ? [initialThumb] : [],
                        imagePreviews: initialThumb ? [resolveImageUrl(initialThumb)] : [],
                    }}
                    extraInfo={
                        <>
                            {/* 판매 상태: 단종이면 "판매 재개", 판매 중이면 "단종 처리" 버튼 → 누르면 바로 저장 */}
                            <div>
                                <p className="admin-label">판매 상태</p>
                                <div className="flex items-center gap-3">
                                    <span
                                        className={`px-2 py-1 rounded text-xs font-bold leading-none ${
                                            product.discontinued ? "bg-[#fdf1c7] text-[#92400e]" : "bg-[#eaf6ef] text-saving"
                                        }`}
                                    >
                                        {product.discontinued ? "단종" : "판매 중"}
                                    </span>
                                    <button
                                        type="button"
                                        disabled={statusSaving}
                                        onClick={toggleDiscontinued}
                                        className={`h-10 px-4 rounded-lg text-sm font-semibold border cursor-pointer transition-colors disabled:opacity-50 disabled:cursor-default ${
                                            product.discontinued
                                                ? "border-primary bg-primary text-white"
                                                : "border-line bg-white text-ink hover:border-ink"
                                        }`}
                                    >
                                        {statusSaving ? "처리 중..." : product.discontinued ? "판매 재개" : "단종 처리"}
                                    </button>
                                </div>
                                {statusError && <p className="mt-1.5 text-xs text-[#b42318]">{statusError}</p>}
                            </div>

                            {/* 상세 사진: 지금 올라간 사진 + 여러 장 추가 (올리면 바로 저장) */}
                            <DetailPhotoUploader
                                productId={product.productId}
                                images={product.images}
                                thumbnailUrl={product.thumbnailUrl}
                                onUploaded={(added) =>
                                    setState((s) =>
                                        s.product
                                            ? {
                                                  ...s,
                                                  error: null,
                                                  product: {
                                                      ...s.product,
                                                      images: [...s.product.images, ...added],
                                                      // 백엔드와 같이: 대표 사진이 없었으면 첫 장이 대표 사진
                                                      thumbnailUrl: s.product.thumbnailUrl || added[0]?.imageUrl || null,
                                                  },
                                              }
                                            : s
                                    )
                                }
                                onDeleted={(deleted, remaining) =>
                                    setState((s) =>
                                        s.product
                                            ? {
                                                  ...s,
                                                  error: null,
                                                  product: {
                                                      ...s.product,
                                                      images: remaining,
                                                      // 백엔드와 같이: 대표 사진을 지웠으면 남은 첫 장, 없으면 null
                                                      thumbnailUrl: thumbnailAfterDelete(s.product.thumbnailUrl, deleted, remaining),
                                                  },
                                              }
                                            : s
                                    )
                                }
                                onReordered={(images) =>
                                    setState((s) =>
                                        s.product
                                            ? {
                                                  ...s,
                                                  error: null,
                                                  product: {
                                                      ...s.product,
                                                      images,
                                                      // 백엔드와 같이: 대표 사진이 비었거나 상세 사진 중 하나였으면 새 첫 장, 외부 주소면 그대로
                                                      thumbnailUrl: thumbnailAfterReorder(s.product.thumbnailUrl, s.product.images, images),
                                                  },
                                              }
                                            : s
                                    )
                                }
                            />

                            {/* 공동구매: 이 상품으로 새 회차 등록 (모집 중인 공동구매가 있으면 등록 화면에서 안내) */}
                            <div>
                                <p className="admin-label">공동구매</p>
                                <Link
                                    to={`/admin/group-buys?productId=${product.productId}`}
                                    className="inline-flex items-center h-10 px-4 rounded-lg text-sm font-semibold border border-line text-ink bg-white hover:border-ink transition-colors"
                                >
                                    이 상품으로 공동구매 등록
                                </Link>
                            </div>

                            {/* 평점·리뷰 수는 수정할 수 없으므로 보여주기만 함 (요청에도 넣지 않음) */}
                            <div>
                                <p className="admin-label">
                                    평점 · 리뷰 <span className="text-xs font-normal text-muted">(수정 불가)</span>
                                </p>
                                <p className="flex items-center gap-1 text-sm text-muted tabular-nums">
                                    <Star size={14} strokeWidth={0} fill="currentColor" className="text-[#e5a00d]" aria-hidden="true" />
                                    {product.avgRating.toFixed(1)} · 리뷰 {product.reviewCount.toLocaleString()}개
                                </p>
                            </div>
                        </>
                    }
                    maxPhotos={1}
                    photoLabel="(대표 사진 1장 · 삭제하면 대표 사진이 지워져요)"
                    submitLabel="수정 저장"
                    cancelTo={`/products/${product.productId}`}
                    errorOverrides={PRODUCT_UPDATE_ERRORS}
                    onSubmit={async (v) => {
                        // 바뀐 값만 모음
                        const changes: ProductUpdateRequest = {};
                        if (v.categoryId !== product.categoryId) changes.categoryId = v.categoryId;
                        if (v.name !== product.name) changes.name = v.name;
                        if (v.itemCondition !== product.itemCondition) changes.itemCondition = v.itemCondition;
                        if (v.description !== (product.description ?? "")) changes.description = v.description; // "" = 지움
                        const thumb = v.imageUrls[0] ?? "";
                        if (thumb !== initialThumb) changes.thumbnailUrl = thumb; // "" = 지움

                        if (Object.keys(changes).length === 0) {
                            setNotice("바뀐 내용이 없어요.");
                            return;
                        }
                        setNotice("");
                        // 200, data = 수정된 상품 상세 → 상세 화면으로 이동
                        await updateProduct(product.productId, changes);
                        navigate(`/products/${product.productId}`, { replace: true });
                    }}
                />
            </>
        );
    }

    return <AdminPageLayout title="상품 수정">{body}</AdminPageLayout>;
}
