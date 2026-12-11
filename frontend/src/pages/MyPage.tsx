import { useEffect, useState } from "react";
import "./Home.css";
import "./Mypage.css";
import { ChevronRight, X } from "lucide-react";
import PcHeader from "../components/PcHeader";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import { fetchMyInfo } from "../api/members";
import { useMyOrders, type OrderStatus } from "../components/mypage/useMyOrders";
import MyReviewList from "../components/mypage/MyReviewList";
import ReviewWrite from "../components/mypage/ReviewWrite";
import AccountSettings from "../components/mypage/AccountSettings";
import AddressSettings from "../components/mypage/AddressSettings";

// 마이페이지 기본 구성: 페이지 틀(PC 왼쪽 메뉴 / 모바일 목록), 프로필 카드, 절감액·건수 요약, 안내 문구
// 메뉴별 내용은 components/mypage/ 컴포넌트로 나눠 작성
//   작성한 리뷰 MyReviewList · 리뷰 작성 ReviewWrite · 계정 설정 AccountSettings · 배송지 관리 AddressSettings
//   참여 내역 · 로그아웃: 다른 팀원 담당 컴포넌트 자리 (아래 participation / 로그아웃 자리에 넣음)
//     참여 내역 컴포넌트는 [리뷰 작성]을 누르면 openReview(주문 상품 id)를 불러 주면 리뷰 작성 화면이 열림
//   참여 내역·리뷰가 같이 쓰는 상태는 useMyOrders

const user = {
  nickname: "사용자 닉네임",
  email: "user@example.com",
  address: "제주특별자치도",
};

const menus = ["참여 내역", "계정 설정", "배송지 관리", "로그아웃"];

// 모바일 "계정" 목록: 보여줄 이름 → 메뉴
const mobileAccountMenus = [
  { label: "내 정보 수정", menu: "계정 설정" },
  { label: "배송지 관리", menu: "배송지 관리" },
  { label: "로그아웃", menu: "로그아웃" },
];

type Notice = { kind: "success" | "info"; text: string };

// 참여 내역 탭 (상태는 useMyOrders의 status: 참여중 / 구매확정)
const tabs: ("전체" | OrderStatus)[] = ["전체", "참여중", "구매확정"];

export default function MyPage() {
  const isMobile = useIsMobile();
  const [menu, setMenu] = useState(menus[0]);
  const [tab, setTab] = useState<(typeof tabs)[number]>("전체");
  const [notice, setNotice] = useState<Notice | null>(null);
  // "작성한 리뷰" 건수를 누르면 참여 내역 대신 내가 쓴 리뷰 목록을 보여줌
  const [showMyReviews, setShowMyReviews] = useState(false);
  // 리뷰를 작성 중인 주문 상품 id (null이면 마이페이지 화면)
  const [writingId, setWritingId] = useState<number | null>(null);

  const { orders, markReviewed, unmarkReviewed, changeReview } = useMyOrders();
  const reviewedOrders = orders.filter((o) => o.reviewed);
  const writingOrder = orders.find((o) => o.id === writingId);

  // 프로필 카드: 내 정보(GET /api/members/me)의 닉네임·이메일. 못 불러오면(로그인 안 함 등) 예시 값 그대로
  const [profile, setProfile] = useState(user);
  useEffect(() => {
    const controller = new AbortController();
    fetchMyInfo(controller.signal)
      .then((me) => setProfile((p) => ({ ...p, nickname: me.nickname, email: me.email })))
      .catch(() => {
        // 계정 설정 화면에서 오류를 안내하므로 여기서는 무시
      });
    return () => controller.abort();
  }, []);

  // ---------------- 요약 ----------------
  const totalSaving = orders.reduce((sum, o) => sum + o.saving, 0);
  const confirmedCount = orders.filter((o) => o.status === "구매확정").length;
  const reviewCount = reviewedOrders.length;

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

  const savingBanner = (
    <div className="saving-banner">
      <p className="saving-label">누적 배송비 절감액</p>
      <p className="saving-value">₩{totalSaving.toLocaleString()}</p>
    </div>
  );

  // ---------------- 메뉴별 컴포넌트 ----------------
  const openReview = (orderId: number) => {
    setNotice(null);
    setWritingId(orderId);
  };

  const reviewWrite = writingOrder && (
    <ReviewWrite
      order={writingOrder}
      onCancel={() => setWritingId(null)}
      onDone={(orderId, review, doneNotice) => {
        markReviewed(orderId, review);
        setWritingId(null);
        setNotice(doneNotice);
      }}
    />
  );

  const myReviewList = (
    <MyReviewList orders={reviewedOrders} onChanged={changeReview} onDeleted={unmarkReviewed} onNotice={setNotice} />
  );

  // 참여한 공동구매 내역: 제목·탭(전체/참여중/구매확정)은 기본 구성, 목록은 다른 팀원 담당 컴포넌트 자리
  //   목록 컴포넌트에 visibleOrders(탭으로 거른 주문)와 onWriteReview={openReview}를 넘기면 됨
  //   예: <ParticipationList orders={visibleOrders} onWriteReview={openReview} />
  const visibleOrders = tab === "전체" ? orders : orders.filter((o) => o.status === tab);
  void openReview; // 목록 컴포넌트가 들어오면 onWriteReview로 넘김
  const participationList = (
    <p className="order-empty">
      {visibleOrders.length > 0 ? "참여한 공동구매 목록은 준비 중이에요." : "해당하는 내역이 없어요."}
    </p>
  );

  const tabButtons = tabs.map((t) => (
    <button
      key={t}
      type="button"
      className={isMobile ? `m-chip ${tab === t ? "active" : ""}` : `order-tab ${tab === t ? "active" : ""}`}
      onClick={() => setTab(t)}
    >
      {t}
    </button>
  ));

  const participation = isMobile ? (
    <>
      <div className="m-chips">{tabButtons}</div>
      <h2 className="m-mypage-title">참여한 공동구매 내역</h2>
      {participationList}
    </>
  ) : (
    <>
      <h2 className="mypage-title">참여한 공동구매 내역</h2>
      <div className="order-tabs">{tabButtons}</div>
      {participationList}
    </>
  );

  // 참여 내역 외의 메뉴 (PC·모바일 공통)
  const otherMenu =
    menu === "계정 설정" ? (
      <AccountSettings onProfileChange={(me) => setProfile((p) => ({ ...p, nickname: me.nickname, email: me.email }))} />
    ) : menu === "배송지 관리" ? (
      <AddressSettings />
    ) : menu === "로그아웃" ? (
      // 로그아웃: 다른 팀원 담당 컴포넌트 자리
      <p className="mypage-empty">로그아웃 화면은 준비 중이에요.</p>
    ) : null;

  // ---------------- 모바일 (M5) ----------------
  if (isMobile) {
    // 리뷰 작성 화면 (M6): 자체 헤더가 있어서 그대로 보여줌
    if (reviewWrite) return reviewWrite;

    if (showMyReviews) {
      return (
        <div className="m-page">
          <MobileHeader title="작성한 리뷰" onBack={() => setShowMyReviews(false)} />
          <main className="m-mypage">
            {noticeBox}
            {myReviewList}
          </main>
          <MobileTabBar active="my" />
        </div>
      );
    }

    if (menu !== "참여 내역") {
      return (
        <div className="m-page">
          <MobileHeader title={menu} onBack={() => setMenu("참여 내역")} />
          <main className="m-mypage">{otherMenu}</main>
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
              <p className="m-profile-name">{profile.nickname}</p>
              <p className="m-profile-email">{profile.email}</p>
            </div>
          </div>

          {noticeBox}
          {savingBanner}

          <button type="button" className="m-review-link" onClick={() => setShowMyReviews(true)}>
            <span>작성한 리뷰</span>
            <span className="m-review-link-count">
              {reviewCount}건
              <ChevronRight size={16} />
            </span>
          </button>

          {participation}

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

      {reviewWrite ? (
        reviewWrite
      ) : (
        <main className="mypage">
          <aside className="mypage-side">
            <div className="profile-card">
              <div className="profile-head">
                <span className="profile-avatar" />
                <div>
                  <p className="profile-name">{profile.nickname}</p>
                  <p className="profile-email">{profile.email}</p>
                </div>
              </div>
              <p className="profile-label">기본 배송지</p>
              <p className="profile-address">{profile.address}</p>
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
                {savingBanner}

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
                  participation
                )}
              </>
            ) : (
              otherMenu
            )}
          </section>
        </main>
      )}
    </>
  );
}
