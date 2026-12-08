import { useState } from "react";
import "./Home.css";
import "./Mypage.css";
import HeaderIcon from "../components/HeaderIcon";
import { Search, Image as ImageIcon, ChevronRight } from "lucide-react";
import Category from "../components/Category";
import Review from "../components/review";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";


const user = {
  nickname: "사용자 닉네임",
  email: "user@example.com",
  address: "제주특별자치도",
};

const menus = ["참여 내역", "계정 설정", "배송지 관리", "알림 설정", "로그아웃"];

type OrderStatus = "모집중" | "배송중" | "배송완료";

const initialOrders: {
  id: number;
  name: string;
  status: OrderStatus;
  saving: number;
  date: string;
  reviewed: boolean;
  shippingSolo: number;   // 개별 구매 예상 배송비
  shippingGroup: number;  // 공동구매 실제 배송비
  image: string;
}[] = [
  { id: 1, name: "해외 한정 키링", status: "모집중", saving: 28500, date: "2026.11.18", reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 2, name: "행사 한정 피규어", status: "배송중", saving: 28500, date: "2026.11.18", reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 3, name: "해외 한정 키링", status: "배송완료", saving: 28500, date: "2026.11.18", reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 4, name: "행사 한정 피규어", status: "배송완료", saving: 28500, date: "2026.11.18", reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
];

const tabs: ("전체" | OrderStatus)[] = ["전체", "모집중", "배송중", "배송완료"];


const statusClass: Record<OrderStatus, string> = {
  모집중: "green",
  배송중: "blue",
  배송완료: "green",
};

const placeholderColors = ["#fdf1c7", "#ebe8ff"];

// 모바일 "계정" 목록: 보여줄 이름 → 메뉴
const mobileAccountMenus = [
  { label: "내 정보 수정", menu: "계정 설정" },
  { label: "배송지 관리", menu: "배송지 관리" },
  { label: "알림 설정", menu: "알림 설정" },
  { label: "로그아웃", menu: "로그아웃" },
];

export default function MyPage() {
  const isMobile = useIsMobile();
  const [title, setTitle] = useState("");
  const [menu, setMenu] = useState(menus[0]);
  const [tab, setTab] = useState<(typeof tabs)[number]>("전체");
  const [orders, setOrders] = useState(initialOrders);

  const totalSaving = orders.reduce((sum, o) => sum + o.saving, 0);
  const deliveredCount = orders.filter((o) => o.status === "배송완료").length;
  const reviewCount = orders.filter((o) => o.reviewed).length;

  const visibleOrders = tab === "전체" ? orders : orders.filter((o) => o.status === tab);

  // 리뷰를 작성 중인 주문 id (null이면 마이페이지 화면)
  const [reviewId, setReviewId] = useState<number | null>(null);
  const reviewOrder = orders.find((o) => o.id === reviewId);

  // 리뷰 등록 → 작성 완료로 표시하고 마이페이지로 돌아감 (서버 저장은 아직 없음)
  const submitReview = () => {
    setOrders((prev) => prev.map((o) => (o.id === reviewId ? { ...o, reviewed: true } : o)));
    setReviewId(null);
  };

  // ---------------- 모바일 (M5) ----------------
  if (isMobile) {
    // 리뷰 작성 화면 (M6): 자체 헤더가 있어서 그대로 보여줌
    if (reviewOrder) {
      return <Review target={reviewOrder} onCancel={() => setReviewId(null)} onSubmit={submitReview} />;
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

          <div className="saving-banner">
            <p className="saving-label">누적 배송비 절감액</p>
            <p className="saving-value">₩{totalSaving.toLocaleString()}</p>
          </div>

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
                {o.status === "배송완료" && (
                  <button
                    type="button"
                    className={`order-review-btn ${o.reviewed ? "done" : ""}`}
                    disabled={o.reviewed}
                    onClick={() => setReviewId(o.id)}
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
      <header className="App-header">
        <div className="header-left">
          <p className="logo">로고</p>
          <div className="search-box">
            <Search size={10} className="search-icon" />
            <input className="search-input"
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="품번, 키워드로 검색" />
          </div>
        </div>

        <nav className="header-right">
          <HeaderIcon />
        </nav>
      </header>
      <div>
        <Category />
      </div>

      {reviewOrder ? (
        <Review
          target={reviewOrder}
          onCancel={() => setReviewId(null)}
          onSubmit={submitReview}
        />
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
                  <p className="stat-label">배송 완료</p>
                  <p className="stat-value">{deliveredCount}건</p>
                </div>
                <div className="stat-card">
                  <p className="stat-label">작성한 리뷰</p>
                  <p className="stat-value green">{reviewCount}건</p>
                </div>
              </div>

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

                    {o.status === "배송완료" && (
                      <button
                        type="button"
                        className={`order-review-btn ${o.reviewed ? "done" : ""}`}
                        disabled={o.reviewed}
                        onClick={() => setReviewId(o.id)}
                      >
                        {o.reviewed ? "작성 완료" : "리뷰 작성"}
                      </button>
                    )}
                  </li>
                ))}
                {visibleOrders.length === 0 && <li className="order-empty">해당하는 내역이 없어요.</li>}
              </ul>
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
