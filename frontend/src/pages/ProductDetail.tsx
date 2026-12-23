import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import "./ProductDetail.css";
import "./shop.css";
import { Heart, Image as ImageIcon, Settings, Star } from "lucide-react";
import PcHeader from "../components/PcHeader";
import ComingSoon from "./ComingSoon";
import { MobileHeader } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import ReviewList from "../components/ReviewList";
import SafeImage from "../components/SafeImage";
import ShippingTierTable from "../components/ShippingTierTable";
import DiscogsAttribution from "../components/DiscogsAttribution";
import { DISCOGS_DISCLAIMER } from "../api/external";
import {
  conditionText,
  ddayText,
  fetchProductDetail,
  GOAL_REACHED_TEXT,
  isGoalReachedOpen,
  recruitText,
  shippingCompareText,
  type ProductDetail as ProductDetailData,
  type RatingBucket,
} from "../api/products";
import { getErrorMessage, isAbortError, isAdminSession, resolveImageUrl } from "../api/client";

const placeholderColors = ["var(--shop-surface, #f3f3f1)"];

// 사진이 없거나 불러오지 못하면(외부 주소 깨짐 등) 빈 이미지 자리
function Photo({ src, index, className }: { src: string; index: number; className: string }) {
  return (
    <SafeImage
      src={src}
      className={`${className} photo-img`}
      fallback={
        <div
          className={`${className} photo-empty`}
          style={{ backgroundColor: placeholderColors[index % placeholderColors.length] }}
        >
          <ImageIcon size={className === "detail-main-photo" || className === "m-detail-photo" ? 26 : 18} />
        </div>
      }
    />
  );
}

// 별 5개 (점수만큼 칠함, 4.6이면 4개 + 0.6개)
function Stars({ value, size = 18 }: { value: number; size?: number }) {
  return (
    <span className="m-stars" style={{ fontSize: size }} aria-label={`5점 만점에 ${value}점`}>
      <span className="m-stars-base">★★★★★</span>
      <span className="m-stars-fill" style={{ width: `${(value / 5) * 100}%` }}>★★★★★</span>
    </span>
  );
}

// 평점 분포: 5점부터 1점까지 5칸, 백엔드가 준 percent를 바 너비로 그대로 사용
function RatingBars({ buckets }: { buckets: RatingBucket[] }) {
  if (!buckets?.length) return null;
  return (
    <ul className="mt-2 flex flex-col gap-1">
      {buckets.map((b) => (
        <li key={b.rating} className="flex items-center gap-2 text-xs text-muted tabular-nums">
          <span className="w-6 shrink-0">{b.rating}점</span>
          <div className="summary-bar flex-1 !mt-0">
            <div className="summary-bar-fill" style={{ width: `${Math.min(Math.max(b.percent, 0), 100)}%` }} />
          </div>
          <span className="w-12 shrink-0 text-right">{b.count}명</span>
        </li>
      ))}
    </ul>
  );
}

// 주소의 상품 id로 화면을 그림 (숫자가 아니면 "잘못된 주소" 안내)
// 상품이 바뀌면 key로 화면 상태(사진 선택 등)를 처음부터 다시 시작
export default function ProductDetail() {
  const { productId } = useParams();
  const id = Number(productId);
  if (!Number.isInteger(id) || id <= 0) {
    return <ComingSoon title="잘못된 상품 주소예요" message="상품 목록에서 다시 찾아 주세요." />;
  }
  return <ProductDetailView key={id} productId={id} />;
}

// 상품 상세 데이터: GET /api/products/{id}
//   공동구매(groupBuy, 카드와 같은 형식, 없으면 null)와 평점 분포(ratingDistribution)도 같이 옴
// 200이면 정상, 그 외는 에러 화면
type DetailState =
  | { status: "loading" }
  | { status: "error"; error: unknown }
  | { status: "ok"; product: ProductDetailData };

function useProductDetail(productId: number, retry: number): DetailState {
  const [state, setState] = useState<DetailState & { key?: string }>({ status: "loading" });
  const key = `${productId}|${retry}`;

  useEffect(() => {
    const controller = new AbortController();
    fetchProductDetail(productId, controller.signal)
      .then((product) => setState({ key, status: "ok", product }))
      .catch((error: unknown) => {
        if (!isAbortError(error)) setState({ key, status: "error", error });
      });
    return () => controller.abort();
  }, [productId, key]);

  // 자동 갱신: 화면이 열려 있는 동안 30초마다 상세 API를 다시 불러 참여 인원·남은 수량만 바꿈
  //   탭을 안 보고 있으면(document.hidden) 멈추고, 다시 보면 30초 넘게 지났을 때 바로 한 번 갱신 후 재개
  //   실패해도 화면은 그대로 두고 다음 주기에 다시 시도
  const loaded = state.key === key && state.status === "ok";
  useEffect(() => {
    if (!loaded) return;
    let timer: number | undefined;
    let controller: AbortController | null = null;
    let lastAt = Date.now();

    const refresh = () => {
      controller?.abort();
      controller = new AbortController();
      lastAt = Date.now();
      fetchProductDetail(productId, controller.signal)
        .then((fresh) => setState((prev) => mergeLiveCounts(prev, key, fresh)))
        .catch(() => {});
    };
    const start = () => {
      if (timer === undefined) timer = window.setInterval(refresh, LIVE_REFRESH_MS);
    };
    const stop = () => {
      window.clearInterval(timer);
      timer = undefined;
      controller?.abort();
    };
    const onVisibility = () => {
      if (document.hidden) return stop();
      if (Date.now() - lastAt >= LIVE_REFRESH_MS) refresh();
      start();
    };

    if (!document.hidden) start();
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      stop();
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [productId, key, loaded]);

  return state.key === key ? state : { status: "loading" };
}

const LIVE_REFRESH_MS = 30_000;

// 새로 받은 상세에서 참여 인원·남은 수량(과 인원에서 나오는 모집률)만 기존 화면 데이터에 덮어씀
// 같은 공동구매일 때만 반영, 값이 그대로면 이전 상태를 돌려줘 다시 그리지 않음
function mergeLiveCounts(
  prev: DetailState & { key?: string },
  key: string,
  fresh: ProductDetailData,
): DetailState & { key?: string } {
  if (prev.key !== key || prev.status !== "ok") return prev;
  const g = prev.product.groupBuy;
  const n = fresh.groupBuy;
  if (!g || !n || g.groupBuyId !== n.groupBuyId) return prev;
  if (
    g.participantCount === n.participantCount &&
    g.remainingQuantity === n.remainingQuantity &&
    g.achievementRate === n.achievementRate
  ) {
    return prev;
  }
  return {
    ...prev,
    product: {
      ...prev.product,
      groupBuy: {
        ...g,
        participantCount: n.participantCount,
        remainingQuantity: n.remainingQuantity,
        achievementRate: n.achievementRate,
      },
    },
  };
}

function ProductDetailView({ productId }: { productId: number }) {
  const isMobile = useIsMobile();
  const navigate = useNavigate();
  const [liked, setLiked] = useState(false);
  const [mainIndex, setMainIndex] = useState(0);
  const [retry, setRetry] = useState(0);
  const detail = useProductDetail(productId, retry);

  // ---------------- 불러오는 중 / 에러 ----------------
  if (detail.status !== "ok") {
    const message =
      detail.status === "loading" ? (
        <p className="detail-progress-text">상품 정보를 불러오는 중이에요...</p>
      ) : (
        <div className="flex flex-col items-center gap-3 py-16 text-center">
          <p className="font-bold">상품 정보를 불러오지 못했어요</p>
          <p className="text-sm text-muted">{getErrorMessage(detail.error)}</p>
          <div className="flex gap-2">
            <button type="button" className="shop-btn ghost" onClick={() => navigate("/products")}>
              상품 목록으로
            </button>
            <button type="button" className="shop-btn primary" onClick={() => setRetry((n) => n + 1)}>
              다시 시도
            </button>
          </div>
        </div>
      );
    return isMobile ? (
      <div className="m-detail shop">
        <MobileHeader onBack={() => navigate(-1)} />
        <main className="m-detail-body">{message}</main>
      </div>
    ) : (
      <div className="shop">
        <PcHeader />
        <main className="detail">{message}</main>
      </div>
    );
  }

  const { product } = detail;
  const g = product.groupBuy;

  // 사진: images(sortOrder 순) → 없으면 썸네일 → 없으면 빈 자리 1개
  const images = [...product.images].sort((a, b) => a.sortOrder - b.sortOrder).map((img) => resolveImageUrl(img.imageUrl));
  if (images.length === 0) images.push(resolveImageUrl(product.thumbnailUrl));

  const status = conditionText(product);
  // 외부 상품(Discogs)에서 가져온 상품: 상품명 바로 옆에 출처 표시 (직접 등록한 상품은 없음)
  const source = product.externalSource && product.externalUrl ? <DiscogsAttribution url={product.externalUrl} className="inline-block mb-2" /> : null;
  const recruit = g ? recruitText(g) : null;
  const canJoin = recruit === "모집 중";
  const percent = g ? Math.min(Math.round(g.achievementRate), 100) : 0;
  // 목표 인원을 채웠어도 마감 시각·수량 소진 전까지는 계속 모집 중 → 진행막대 아래에 안내
  const goalReached = g ? isGoalReachedOpen(g) : false;
  const rating = Number(product.avgRating) || 0;

  // 카테고리 · 상태 · 원산지는 한 줄 글자로, 모집 상태만 표시(색)로 구분
  const badges = (
    <div className="detail-badges">
      {recruit && <span className={`detail-badge ${canJoin ? "open" : "closed"}`}>{recruit}</span>}
      <span className="detail-meta">
        {[product.categoryName, status, g?.originCountry ? `원산지 ${g.originCountry}` : ""].filter(Boolean).join(" · ")}
      </span>
    </div>
  );

  // 공동구매가 없는 상품은 공동구매 정보(가격·모집현황·배송비 계산)를 숨김
  const progress = g && (
    <>
      <div className="detail-progress-bar">
        <div className="detail-progress-fill" style={{ width: `${percent}%` }} />
      </div>
      <p className="detail-progress-text">
        <strong>{percent}%</strong> · {g.participantCount}/{g.targetCount}명 모집
        {!isMobile && ` · 남은 수량 ${g.remainingQuantity}개`} · {ddayText(g)}
      </p>
      {goalReached && <p className="detail-progress-goal">{GOAL_REACHED_TEXT}</p>}
    </>
  );

  const calc = g && (
    <div className="detail-calc">
      {/* 1인당 최대 구매 수량: 맨 위에 따로 두고 점선 아래에 배송비 절감 계산 (응답에 maxPerMember가 없으면 숨김) */}
      {g.maxPerMember != null && g.maxPerMember > 0 && (
        <div className="detail-calc-row limit">
          <span>1인 최대 구매 수량</span>
          <span>{g.maxPerMember}개</span>
        </div>
      )}
      {/* 제주·도서산간 배송 불가인 공동구매만 안내 (PC·모바일 같은 calc 블록) */}
      {g.remoteAreaShippable === false && (
        <div className="detail-calc-row limit">
          <span>제주·도서산간</span>
          <span className="detail-remote-no">배송 불가</span>
        </div>
      )}
      <p className="detail-calc-title">배송비 절감 계산</p>
      <div className="detail-calc-row">
        <span>개별 배송비</span>
        <span>₩{g.soloShippingFee.toLocaleString()}</span>
      </div>
      <div className="detail-calc-row">
        {/* 마감 후 확정되면 확정 배송비, 모집 중이면 지금 참여할 때 내는 구간 배송비 */}
        <span>{g.finalShippingFee != null ? "확정 배송비" : "공동구매 실제 배송비"}</span>
        <span>₩{g.perPersonShippingFee.toLocaleString()}</span>
      </div>
      <div className="detail-calc-row total">
        <span>절감액</span>
        <span>₩{g.savedShippingFee.toLocaleString()} ({Math.round(g.savingRate)}%)</span>
      </div>
      <p className="detail-calc-note">{shippingCompareText(g)}</p>
      {/* 인원 구간별 배송비 표 (구간 정보가 없는 응답이면 그리지 않음) */}
      {g.shippingFeeTiers && g.shippingFeeTiers.length > 0 && (
        <div className="detail-calc-tier">
          <ShippingTierTable g={g} compact={isMobile} />
        </div>
      )}
    </div>
  );

  const ratingBars = <RatingBars buckets={product.ratingDistribution} />;

  // 관리자에게만: 상품명 오른쪽에 이 상품의 수정 화면(정보·대표 사진·판매 상태·공동구매 등록)으로 가는 버튼
  const adminLink = isAdminSession() && (
    <Link
      to={`/admin/products/${product.productId}`}
      className="inline-flex items-center gap-1 shrink-0 h-9 px-3.5 rounded-lg bg-primary text-white text-sm font-bold hover:opacity-90"
    >
      <Settings size={15} aria-hidden="true" />
      상품 관리
    </Link>
  );

  const actions = (
    <>
      <button
        type="button"
        className={`detail-like ${liked ? "active" : ""}`}
        aria-pressed={liked}
        onClick={() => setLiked((v) => !v)}
      >
        <Heart size={18} strokeWidth={1.75} fill={liked ? "currentColor" : "none"} aria-hidden="true" />
        찜
      </button>
      {/* 공동구매가 있으면 항상 공동구매 상세(/group-buys/{id})로 이동 (모집이 끝났어도 배송 단계를 볼 수 있게) */}
      <button
        type="button"
        className="detail-join"
        disabled={!g}
        onClick={() => g && navigate(`/group-buys/${g.groupBuyId}`)}
      >
        {canJoin ? "공동구매 참여하기" : g ? "공동구매 상세 보기" : "진행 중인 공동구매가 없어요"}
      </button>
    </>
  );

  const description = product.description && (
    <p className="detail-desc">{product.description}</p>
  );

  // ---------------- 모바일 (M3) ----------------
  if (isMobile) {
    return (
      <div className="m-detail shop">
        <MobileHeader onBack={() => navigate(-1)} />

        <Photo src={images[0]} index={0} className="m-detail-photo" />

        <main className="m-detail-body">
          {badges}
          <div className="flex items-start justify-between gap-3">
            <h1 className="m-detail-name min-w-0 break-words">{product.name}</h1>
            {adminLink}
          </div>
          {source}

          {g && (
            <div>
              <p className="m-detail-price-label">공동구매가</p>
              <p className="m-detail-price">₩{g.itemPrice.toLocaleString()}</p>
            </div>
          )}

          {/* 모집현황: 퍼센트 + 인원 + D-day (남은 수량 없음) */}
          {progress && <div>{progress}</div>}
          {calc}
          {description}

          {/* 배송 후기: 만족도는 항목 1개, 별 5개로 표시 */}
          <section>
            <h2 className="m-detail-title">배송 후기</h2>
            <div className="m-detail-summary">
              {g && (
                <div className="summary-card">
                  <p className="summary-label">1인당 배송비 절감액</p>
                  <p className="summary-value green">₩{g.savedShippingFee.toLocaleString()}</p>
                </div>
              )}
              <div className="summary-card">
                <p className="summary-label">공동구매 만족도</p>
                <p className="summary-value">{rating} / 5</p>
                <Stars value={rating} />
                {ratingBars}
              </div>
            </div>
          </section>

          <ReviewList productId={product.productId} titleClassName="m-detail-title" photoClassName="m-review-photo" />

          {/* 모바일은 푸터가 없어서 외부 상품(Discogs)이면 맨 아래에 비제휴 고지 */}
          {product.externalSource && <p className="text-[11px] leading-relaxed text-muted">{DISCOGS_DISCLAIMER}</p>}
        </main>

        {/* 하단 고정 버튼 */}
        <div className="m-detail-actions">{actions}</div>
      </div>
    );
  }

  // ---------------- PC ----------------
  return (
    <div className="shop">
      <PcHeader />

      <main className="detail">
        <section className="detail-top">
          <div className="detail-gallery">
            <Photo src={images[mainIndex] ?? ""} index={mainIndex} className="detail-main-photo" />
            <div className="detail-thumbs">
              {images.length > 1 &&
                images.map((src, i) => (
                  <button
                    key={i}
                    type="button"
                    className={`detail-thumb-btn ${i === mainIndex ? "active" : ""}`}
                    aria-label={`사진 ${i + 1} 보기`}
                    aria-pressed={i === mainIndex}
                    onClick={() => setMainIndex(i)}
                  >
                    <Photo src={src} index={i} className="detail-thumb" />
                  </button>
                ))}
            </div>
          </div>

          <div className="detail-info">
            {badges}
            <div className="detail-name-row">
              <h1 className="detail-name">{product.name}</h1>
              {adminLink}
            </div>
            {source}
            {g && (
              <div className="detail-price-block">
                <p className="detail-price-label">공동구매가</p>
                <p className="detail-price">₩{g.itemPrice.toLocaleString()}</p>
              </div>
            )}

            {progress && <div className="detail-progress">{progress}</div>}
            {calc}
            {description}

            <div className="detail-actions">{actions}</div>
          </div>
        </section>

        <section className="detail-section">
          <h2 className="detail-section-title">배송 후기</h2>
          <div className="detail-summary">
            {g && (
              <div className="summary-card">
                <p className="summary-label">1인당 배송비 절감액</p>
                <p className="summary-value green">₩{g.savedShippingFee.toLocaleString()}</p>
              </div>
            )}
            <div className="summary-card">
              <p className="summary-label">공동구매 만족도</p>
              <p className="summary-value">
                <Star size={18} strokeWidth={0} fill="currentColor" className="summary-star" aria-hidden="true" />
                {rating} <span className="summary-max">/ 5</span>
              </p>
              {ratingBars}
            </div>
          </div>
        </section>

        <ReviewList productId={product.productId} titleClassName="detail-section-title" photoClassName="review-photo" />
      </main>
    </div>
  );
}
