import { useState } from "react";
import "./Home.css";
import "./Mypage.css";
import { Image as ImageIcon, ChevronRight, Star, X } from "lucide-react";
import PcHeader from "../components/PcHeader";
import Review, { type ReviewData } from "../components/review";
import { createReview, formatDate, REVIEW_ERRORS } from "../api/reviews";
import { ApiError, getErrorMessage } from "../api/client";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";


const user = {
  nickname: "사용자 닉네임",
  email: "user@example.com",
  address: "제주특별자치도",
};

const menus = ["참여 내역", "계정 설정", "배송지 관리", "알림 설정", "로그아웃"];

// 백엔드 주문 상태 (OrderStatus enum)
// PENDING 결제 대기 → PAID 결제 완료 → CONFIRMED 구매 확정 / CANCELED 취소·환불 / FAILED 승인 실패
type OrderApiStatus = "PENDING" | "PAID" | "CONFIRMED" | "CANCELED" | "FAILED";

type OrderStatus = "참여중" | "구매확정";

// 참여 내역 (주문 API가 연결되면 응답으로 교체)
// 배송 단계는 공동구매 상세(GET /api/group-buys/{id}) 화면에서 보여줄 예정 → 여기서는 구매 확정 여부만 씀
// 리뷰는 구매 확정(CONFIRMED) 주문만 쓸 수 있음 (아니면 백엔드 400 REVIEW_003)
type Order = {
  id: number;             // 주문 상품 id (리뷰 작성 시 orderItemId로 보냄)
  productId: number;      // 상품 id (리뷰 작성 시 같이 보냄)
  name: string;
  orderStatus: OrderApiStatus;
  confirmedAt: string | null;            // 구매 확정 시각 (확정 전이면 null)
  joinedAt: string;                      // 참여 일시
  saving: number;
  reviewed: boolean;
  // 이 화면에서 작성한 리뷰 (내 리뷰 목록 API가 생기면 응답으로 교체)
  // 409 REVIEW_002(이미 작성함)로 작성 완료가 된 주문은 내용을 모르므로 없음
  myReview?: { rating: number; content: string; writtenAt: string };
  shippingSolo: number;   // 개별 구매 예상 배송비
  shippingGroup: number;  // 공동구매 실제 배송비
  image: string;
};

const initialOrders: Order[] = [
  { id: 1, productId: 1, name: "해외 한정 키링", orderStatus: "PAID", confirmedAt: null, joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 2, productId: 2, name: "행사 한정 피규어", orderStatus: "PAID", confirmedAt: null, joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 3, productId: 1, name: "해외 한정 키링", orderStatus: "CONFIRMED", confirmedAt: "2026-12-02T15:20:00", joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 4, productId: 2, name: "행사 한정 피규어", orderStatus: "CONFIRMED", confirmedAt: "2026-12-05T11:00:00", joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
];

// CONFIRMED → 구매확정, 그 외 → 참여중
// date: 구매확정이면 확정일, 아니면 참여일
function toOrderView(o: Order) {
  const status: OrderStatus = o.orderStatus === "CONFIRMED" ? "구매확정" : "참여중";
  const date = formatDate(status === "구매확정" ? o.confirmedAt : o.joinedAt);
  return { ...o, status, date };
}

const tabs: ("전체" | OrderStatus)[] = ["전체", "참여중", "구매확정"];


const statusClass: Record<OrderStatus, string> = {
  참여중: "blue",
  구매확정: "green",
};

const placeholderColors = ["#fdf1c7", "#BBD8EB"];

// 모바일 "계정" 목록: 보여줄 이름 → 메뉴
const mobileAccountMenus = [
  { label: "내 정보 수정", menu: "계정 설정" },
  { label: "배송지 관리", menu: "배송지 관리" },
  { label: "알림 설정", menu: "알림 설정" },
  { label: "로그아웃", menu: "로그아웃" },
];

export default function MyPage() {
  const isMobile = useIsMobile();
  const [menu, setMenu] = useState(menus[0]);
  const [tab, setTab] = useState<(typeof tabs)[number]>("전체");
  const [rawOrders, setOrders] = useState(initialOrders);
  const orders = rawOrders.map(toOrderView);

  const totalSaving = orders.reduce((sum, o) => sum + o.saving, 0);
  const confirmedCount = orders.filter((o) => o.status === "구매확정").length;
  const reviewCount = orders.filter((o) => o.reviewed).length;

  const visibleOrders = tab === "전체" ? orders : orders.filter((o) => o.status === tab);

  // 리뷰를 작성 중인 주문 id (null이면 마이페이지 화면)
  const [reviewId, setReviewId] = useState<number | null>(null);
  const reviewOrder = orders.find((o) => o.id === reviewId);
  const [reviewSubmitting, setReviewSubmitting] = useState(false);
  const [reviewError, setReviewError] = useState("");
  // 리뷰 화면을 닫고 마이페이지에 띄우는 안내 (등록 성공 / 이미 작성함)
  const [notice, setNotice] = useState<{ kind: "success" | "info"; text: string } | null>(null);

  // "작성한 리뷰" 건수를 누르면 주문 내역 대신 내가 쓴 리뷰 목록을 보여줌
  const [showMyReviews, setShowMyReviews] = useState(false);
  const reviewedOrders = orders.filter((o) => o.reviewed);

  const markReviewed = (id: number, myReview?: Order["myReview"]) =>
    setOrders((prev) => prev.map((o) => (o.id === id ? { ...o, reviewed: true, myReview } : o)));

  const openReview = (id: number) => {
    setReviewError("");
    setNotice(null);
    setReviewId(id);
  };
  const closeReview = () => {
    setReviewError("");
    setReviewId(null);
  };

  // 리뷰 등록 (POST /api/reviews) — 응답별 화면 처리
  //   201        → 작성 완료로 바꾸고 마이페이지로 돌아가 "등록됐어요" 안내
  //   409 REVIEW_002 → 이미 쓴 주문: 작성 완료로 맞추고 마이페이지로 돌아가 안내
  //   400 COMMON_001 → 작성 화면에 그대로 두고 입력값 오류 표시 (고쳐서 다시 등록 가능)
  //   400 REVIEW_003 / 401 / 403 AUTH_004 / 404 PRODUCT_001 → 작성 화면에 안내 표시
  const submitReview = async (review: ReviewData) => {
    if (!reviewOrder || reviewSubmitting) return;
    const { id, productId } = reviewOrder;
    setReviewSubmitting(true);
    setReviewError("");
    try {
      await createReview({ orderItemId: id, productId, rating: review.rating, content: review.content });
      markReviewed(id, { rating: review.rating, content: review.content, writtenAt: new Date().toISOString() });
      setReviewId(null);
      setNotice({ kind: "success", text: "리뷰가 등록됐어요." });
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        markReviewed(id);
        setReviewId(null);
        setNotice({ kind: "info", text: getErrorMessage(error, REVIEW_ERRORS) });
        return;
      }
      setReviewError(getErrorMessage(error, REVIEW_ERRORS));
    } finally {
      setReviewSubmitting(false);
    }
  };

  const noticeBox = notice && (
    <div
      role="status"
      className={`flex items-center justify-between gap-2 mb-4 px-4 py-3 rounded-lg text-sm border ${
        notice.kind === "success"
          ? "bg-[#ecfdf3] border-[#abefc6] text-[#067647]"
          : "bg-[#f7f5ff] border-[#DCE6F0] text-[#4b4567]"
      }`}
    >
      <span>{notice.text}</span>
      <button type="button" aria-label="안내 닫기" className="cursor-pointer" onClick={() => setNotice(null)}>
        <X size={14} />
      </button>
    </div>
  );

  // 작성한 리뷰 목록 (PC·모바일 공통)
  const myReviewList = (
    <ul className="my-review-list">
      {reviewedOrders.map((o) => (
        <li key={o.id} className="my-review-card">
          <div className="my-review-top">
            <p className="order-name">{o.name}</p>
            {o.myReview && <span className="my-review-date">{formatDate(o.myReview.writtenAt)}</span>}
          </div>
          {o.myReview ? (
            <>
              <div className="my-review-stars" aria-label={`별점 ${o.myReview.rating}점`}>
                {[1, 2, 3, 4, 5].map((n) => {
                  const on = n <= o.myReview!.rating;
                  return <Star key={n} size={14} fill={on ? "#f5b301" : "none"} color={on ? "#f5b301" : "#c9c6d6"} />;
                })}
              </div>
              <p className="my-review-content">{o.myReview.content}</p>
            </>
          ) : (
            <p className="my-review-content muted">이전에 작성한 리뷰예요. 내용은 상품 상세에서 볼 수 있어요.</p>
          )}
        </li>
      ))}
      {reviewedOrders.length === 0 && <li className="order-empty">아직 작성한 리뷰가 없어요.</li>}
    </ul>
  );

  const reviewScreen = reviewOrder && (
    <Review
      target={reviewOrder}
      onCancel={closeReview}
      onSubmit={submitReview}
      submitting={reviewSubmitting}
      errorMessage={reviewError}
    />
  );

  // ---------------- 모바일 (M5) ----------------
  if (isMobile) {
    // 리뷰 작성 화면 (M6): 자체 헤더가 있어서 그대로 보여줌
    if (reviewScreen) return reviewScreen;

    // 작성한 리뷰 목록 화면
    if (showMyReviews) {
      return (
        <div className="m-page">
          <MobileHeader title="작성한 리뷰" onBack={() => setShowMyReviews(false)} />
          <main className="m-mypage">{myReviewList}</main>
          <MobileTabBar active="my" />
        </div>
      );
    }

    // 참여 내역 외의 메뉴: 아직 준비 중
    if (menu !== "참여 내역") {
      return (
        <div className="m-page">
          <MobileHeader title={menu} onBack={() => setMenu("참여 내역")} />
          <p className="mypage-empty m-mypage-empty">{menu} 화면은 준비 중이에요.</p>
          <MobileTabBar active="my" />
        </div>
      );
    }

    return (
      <div className="m-page">
        <MobileHeader title="마이페이지" />
        <main className="m-mypage">
          <div className="m-profile">
            <span className="m-profile-avatar" />
            <div className="m-profile-text">
              <p className="m-profile-name">{user.nickname}</p>
              <p className="m-profile-email">{user.email}</p>
            </div>
            <button type="button" className="m-profile-btn" onClick={() => setMenu("계정 설정")}>
              계정 설정
            </button>
          </div>

          {noticeBox}
          <div className="saving-banner">
            <p className="saving-label">누적 배송비 절감액</p>
            <p className="saving-value">₩{totalSaving.toLocaleString()}</p>
          </div>

          <button type="button" className="m-review-link" onClick={() => setShowMyReviews(true)}>
            <span>작성한 리뷰</span>
            <span className="m-review-link-count">
              {reviewCount}건
              <ChevronRight size={16} />
            </span>
          </button>

          <div className="m-chips">
            {tabs.map((t) => (
              <button
                key={t}
                type="button"
                className={`m-chip ${tab === t ? "active" : ""}`}
                onClick={() => setTab(t)}
              >
                {t}
              </button>
            ))}
          </div>

          <h2 className="m-mypage-title">참여한 공동구매 내역</h2>
          <ul className="order-list">
            {visibleOrders.map((o, i) => (
              <li key={o.id} className="order-card">
                {o.image ? (
                  <img src={o.image} alt={o.name} className="order-photo" />
                ) : (
                  <div
                    className="order-photo empty"
                    style={{ backgroundColor: placeholderColors[i % placeholderColors.length] }}
                  >
                    <ImageIcon size={24} />
                  </div>
                )}
                <div className="order-info">
                  <span className={`order-badge ${statusClass[o.status]}`}>{o.status}</span>
                  <p className="order-name">{o.name}</p>
                  <p className="order-saving">절감 ₩{o.saving.toLocaleString()}</p>
                </div>
                {o.status === "구매확정" && (
                  <button
                    type="button"
                    className={`order-review-btn ${o.reviewed ? "done" : ""}`}
                    disabled={o.reviewed}
                    onClick={() => openReview(o.id)}
                  >
                    {o.reviewed ? "작성 완료" : "리뷰 작성"}
                  </button>
                )}
              </li>
            ))}
            {visibleOrders.length === 0 && <li className="order-empty">해당하는 내역이 없어요.</li>}
          </ul>

          <h2 className="m-mypage-title">계정</h2>
          <ul className="m-account">
            {mobileAccountMenus.map((m) => (
              <li key={m.label}>
                <button type="button" onClick={() => setMenu(m.menu)}>
                  {m.label}
                  <ChevronRight size={16} />
                </button>
              </li>
            ))}
          </ul>
        </main>
        <MobileTabBar active="my" />
      </div>
    );
  }

  // ---------------- PC ----------------
  return (
    <>
      <PcHeader />

      {reviewScreen ? (
        reviewScreen
      ) : (
      <main className="mypage">
        <aside className="mypage-side">
          <div className="profile-card">
            <div className="profile-head">
              <span className="profile-avatar" />
              <div>
                <p className="profile-name">{user.nickname}</p>
                <p className="profile-email">{user.email}</p>
              </div>
            </div>
            <p className="profile-label">기본 배송지</p>
            <p className="profile-address">{user.address}</p>
            <button type="button" className="profile-btn" onClick={() => setMenu("계정 설정")}>
              계정 설정
            </button>
          </div>

          <nav className="mypage-menu">
            {menus.map((m) => (
              <button
                key={m}
                type="button"
                className={`mypage-menu-item ${menu === m ? "active" : ""}`}
                onClick={() => setMenu(m)}
              >
                {m}
              </button>
            ))}
          </nav>
        </aside>

        <section className="mypage-main">
          {menu === "참여 내역" ? (
            <>
              {noticeBox}
              <div className="saving-banner">
                <p className="saving-label">누적 배송비 절감액</p>
                <p className="saving-value">₩{totalSaving.toLocaleString()}</p>
              </div>

              <div className="stat-row">
                <div className="stat-card">
                  <p className="stat-label">참여한 공동구매</p>
                  <p className="stat-value">{orders.length}건</p>
                </div>
                <div className="stat-card">
                  <p className="stat-label">구매 확정</p>
                  <p className="stat-value">{confirmedCount}건</p>
                </div>
                <button
                  type="button"
                  className={`stat-card stat-card-btn ${showMyReviews ? "active" : ""}`}
                  aria-pressed={showMyReviews}
                  onClick={() => setShowMyReviews((v) => !v)}
                >
                  <span className="stat-label block">작성한 리뷰</span>
                  <span className="stat-value green block">{reviewCount}건</span>
                </button>
              </div>

              {showMyReviews ? (
                <>
                  <div className="my-review-head">
                    <h2 className="mypage-title">작성한 리뷰</h2>
                    <button type="button" className="my-review-back" onClick={() => setShowMyReviews(false)}>
                      참여 내역 보기
                    </button>
                  </div>
                  {myReviewList}
                </>
              ) : (
              <>
              <h2 className="mypage-title">참여한 공동구매 내역</h2>

              <div className="order-tabs">
                {tabs.map((t) => (
                  <button
                    key={t}
                    type="button"
                    className={`order-tab ${tab === t ? "active" : ""}`}
                    onClick={() => setTab(t)}
                  >
                    {t}
                  </button>
                ))}
              </div>

              <ul className="order-list">
                {visibleOrders.map((o, i) => (
                  <li key={o.id} className="order-card">
                    {o.image ? (
                      <img src={o.image} alt={o.name} className="order-photo" />
                    ) : (
                      <div
                        className="order-photo empty"
                        style={{ backgroundColor: placeholderColors[i % placeholderColors.length] }}
                      >
                        <ImageIcon size={20} />
                      </div>
                    )}

                    <div className="order-info">
                      <span className={`order-badge ${statusClass[o.status]}`}>{o.status}</span>
                      <p className="order-name">{o.name}</p>
                      <p className="order-meta">
                        <span className="order-saving">절감 ₩{o.saving.toLocaleString()}</span> · {o.date}
                      </p>
                    </div>

                    {o.status === "구매확정" && (
                      <button
                        type="button"
                        className={`order-review-btn ${o.reviewed ? "done" : ""}`}
                        disabled={o.reviewed}
                        onClick={() => openReview(o.id)}
                      >
                        {o.reviewed ? "작성 완료" : "리뷰 작성"}
                      </button>
                    )}
                  </li>
                ))}
                {visibleOrders.length === 0 && <li className="order-empty">해당하는 내역이 없어요.</li>}
              </ul>
              </>
              )}
            </>
          ) : (
            <p className="mypage-empty">{menu} 화면은 준비 중이에요.</p>
          )}
        </section>
      </main>
      )}
    </>
  );
}
