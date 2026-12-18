import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import "./Home.css";
import "./Mypage.css";
import "./shop.css";
import { ChevronRight, X } from "lucide-react";
import PcHeader from "../components/PcHeader";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import { fetchMyInfo } from "../api/members";
import { getErrorMessage } from "../api/client";
import { useMyOrders, type OrderStatus } from "../components/mypage/useMyOrders";
import ParticipationList from "../components/mypage/ParticipationList";
import MyReviewList from "../components/mypage/MyReviewList";
import ReviewWrite from "../components/mypage/ReviewWrite";
import AccountSettings from "../components/mypage/AccountSettings";
import ShippingLookup from "../components/mypage/ShippingLookup";
import Logout from "../components/mypage/Logout";
import AdminMenu from "../components/mypage/AdminMenu";
import { DISCOGS_DISCLAIMER } from "../api/external";

// 마이페이지 기본 구성: 페이지 틀(PC 왼쪽 메뉴 / 모바일 목록), 프로필 카드, 절감액·건수 요약, 안내 문구
// 메뉴별 내용은 components/mypage/ 컴포넌트로 나눠 작성
//   작성한 리뷰 MyReviewList · 리뷰 작성 ReviewWrite · 계정 설정 AccountSettings · 배송지 관리 ShippingLookup(배송 조회) · 로그아웃 Logout
//   ※ 배송지 주소 관리용 AddressSettings는 파일만 남겨 둠 (아직 메뉴에 연결 안 함)
//   참여 내역 ParticipationList
//     [리뷰 작성]을 누르면 openReview(주문 상품 id)를 불러 주면 리뷰 작성 화면이 열림
//   참여 내역·리뷰가 같이 쓰는 상태는 useMyOrders
//   관리자 메뉴 AdminMenu: 내 정보 role이 ADMIN일 때만 (PC 왼쪽 메뉴 아래 / 모바일 "계정" 위)

const user = {
  nickname: "사용자 닉네임",
  email: "user@example.com",
  address: "제주특별자치도",
  role: "USER" as string, // 내 정보를 불러오면 USER / ADMIN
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

  // 마이페이지에 있는 상태에서 다시 /mypage로 이동하면(모바일 하단 탭 "마이", PC 헤더 링크) 처음 화면으로 되돌림
  //   같은 주소라 화면이 새로 만들어지지 않으므로, 이동할 때마다 바뀌는 location.key로 알아챔
  //   참여 내역·리뷰 작성 여부(useMyOrders)는 그대로 둠
  const location = useLocation();
  const [visitKey, setVisitKey] = useState(location.key);
  if (location.key !== visitKey) {
    setVisitKey(location.key);
    setMenu(menus[0]);
    setTab("전체");
    setNotice(null);
    setShowMyReviews(false);
    setWritingId(null);
  }

  const { orders, loading, error, reload, confirmOrder, markReviewed, unmarkReviewed, changeReview } = useMyOrders();
  const reviewedOrders = orders.filter((o) => o.reviewed);
  const writingOrder = orders.find((o) => o.id === writingId);

  // 구매 확정: 주문 단위 (같은 주문의 상품이 모두 확정) → 확정되면 [리뷰 작성]이 열림
  const [confirmingOrderId, setConfirmingOrderId] = useState<number | null>(null);
  const handleConfirm = async (orderId: number) => {
    if (confirmingOrderId !== null) return;
    if (!window.confirm("구매를 확정할까요? 확정하면 취소·환불을 요청할 수 없어요.")) return;
    setConfirmingOrderId(orderId);
    setNotice(null);
    try {
      await confirmOrder(orderId);
      setNotice({ kind: "success", text: "구매를 확정했어요. 이제 리뷰를 작성할 수 있어요." });
    } catch (e) {
      // 409 ORDER_006(배송 완료 전 · 이미 확정) 등: 서버 상태와 맞추려고 목록을 다시 불러옴
      setNotice({ kind: "info", text: getErrorMessage(e) });
      reload();
    } finally {
      setConfirmingOrderId(null);
    }
  };

  // 프로필 카드: 내 정보(GET /api/members/me)의 닉네임·이메일. 못 불러오면(로그인 안 함 등) 예시 값 그대로
  const [profile, setProfile] = useState(user);
  useEffect(() => {
    const controller = new AbortController();
    fetchMyInfo(controller.signal)
      .then((me) => setProfile((p) => ({ ...p, nickname: me.nickname, email: me.email, role: me.role })))
      .catch(() => {
        // 계정 설정 화면에서 오류를 안내하므로 여기서는 무시
      });
    return () => controller.abort();
  }, []);

  const isAdmin = profile.role === "ADMIN";

  // 요약 카드(참여한 공동구매·구매 확정): 리뷰 목록을 닫고 참여 내역을 해당 탭으로 보여줌
  const showParticipation = (t: (typeof tabs)[number]) => {
    setShowMyReviews(false);
    setTab(t);
  };

  // PC: 작성한 리뷰 목록이 열린 상태에서 리뷰 카드·요약 카드 밖의 빈 곳을 누르면 처음 마이페이지(참여 내역 · 전체)로 돌아감
  //   리뷰를 수정하는 중이면(입력 중인 내용이 사라지지 않게) 닫지 않음
  useEffect(() => {
    if (!showMyReviews || isMobile) return;
    const onClick = (e: MouseEvent) => {
      const target = e.target as Element | null;
      if (!target?.closest) return;
      // 리뷰 카드·요약 카드·버튼·입력칸 위는 제외 (카드 사이·옆 빈 곳은 돌아감)
      if (target.closest(".my-review-card, .stat-card, button, a, input, textarea, select, label")) return;
      if (document.querySelector(".my-review-edit")) return;
      // 처음 마이페이지 상태로: 참여 내역 · 전체 탭
      setShowMyReviews(false);
      setTab("전체");
    };
    document.addEventListener("click", onClick);
    return () => document.removeEventListener("click", onClick);
  }, [showMyReviews, isMobile]);

  // ---------------- 요약 ----------------
  const totalSaving = orders.reduce((sum, o) => sum + o.saving, 0);
  const confirmedCount = orders.filter((o) => o.status === "구매확정").length;
  const reviewCount = reviewedOrders.length;

  const noticeBox = notice && (
    <div
      role="status"
      className={`flex items-center justify-between gap-2 mb-4 px-4 py-3 rounded-lg text-sm border ${
        notice.kind === "success"
          ? "bg-[#effaf3] border-[#c6ead3] text-[#18663b]"
          : "bg-[#f4f4f2] border-[#e4e3df] text-[#3d3c39]"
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
    <MyReviewList orders={reviewedOrders} loading={loading} onChanged={changeReview} onDeleted={unmarkReviewed} onNotice={setNotice} />
  );

  // 참여한 공동구매 내역: 제목·탭(전체/참여중/구매확정)은 여기, 목록은 ParticipationList
  const visibleOrders = tab === "전체" ? orders : orders.filter((o) => o.status === tab);
  const participationList = (
    <ParticipationList
      orders={visibleOrders}
      filtered={tab !== "전체"}
      loading={loading}
      error={error}
      onRetry={reload}
      confirmingOrderId={confirmingOrderId}
      onConfirm={handleConfirm}
      onWriteReview={openReview}
      onTrackShipping={() => setMenu("배송지 관리")}
    />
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
      <ShippingLookup orders={orders} />
    ) : menu === "로그아웃" ? (
      <Logout />
    ) : null;

  // ---------------- 모바일 (M5) ----------------
  if (isMobile) {
    // 리뷰 작성 화면 (M6): 자체 헤더가 있어서 그대로 보여줌
    if (reviewWrite) return reviewWrite;

    if (showMyReviews) {
      return (
        <div className="m-page shop">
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
        <div className="m-page shop">
          <MobileHeader title={menu} onBack={() => setMenu("참여 내역")} />
          <main className="m-mypage">{otherMenu}</main>
          <MobileTabBar active="my" />
        </div>
      );
    }

    return (
      <div className="m-page shop">
        <MobileHeader title="마이페이지" />
        <main className="m-mypage">
          <div className="m-profile">
            <span className="m-profile-avatar" aria-hidden="true">{profile.nickname.slice(0, 1)}</span>
            <div className="m-profile-text">
              <p className="m-profile-name">{profile.nickname}</p>
              <p className="m-profile-email">{profile.email}</p>
            </div>
            {/* 로그인 화면(/login)으로 가는 버튼만 둠 (로그인 화면·API는 다른 팀원 담당) */}
            <Link to="/login" className="m-profile-login">
              로그인
            </Link>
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

          {isAdmin && <AdminMenu mobile />}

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

          {/* 모바일은 푸터가 없어서 비제휴 고지를 마이페이지 맨 아래에 둠 (PC는 SiteFooter) */}
          <p className="text-[11px] leading-relaxed text-muted">{DISCOGS_DISCLAIMER}</p>
        </main>
        <MobileTabBar active="my" />
      </div>
    );
  }

  // ---------------- PC ----------------
  return (
    <div className="shop">
      <PcHeader />

      {reviewWrite ? (
        reviewWrite
      ) : (
        <main className="mypage">
          <aside className="mypage-side">
            <div className="profile-card">
              <div className="profile-head">
                <span className="profile-avatar" aria-hidden="true">{profile.nickname.slice(0, 1)}</span>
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
            {isAdmin && <AdminMenu />}
          </aside>

          <section className="mypage-main">
            {menu === "참여 내역" ? (
              <>
                {noticeBox}
                {savingBanner}

                <div className="stat-row">
                  {/* 참여한 공동구매 → 참여 내역(전체) / 구매 확정 → 참여 내역(구매확정 탭) / 작성한 리뷰 → 리뷰 목록 */}
                  <button
                    type="button"
                    className={`stat-card stat-card-btn ${!showMyReviews && tab === "전체" ? "active" : ""}`}
                    aria-pressed={!showMyReviews && tab === "전체"}
                    onClick={() => showParticipation("전체")}
                  >
                    <span className="stat-label block">참여한 공동구매</span>
                    <span className="stat-value block">{orders.length}건</span>
                  </button>
                  <button
                    type="button"
                    className={`stat-card stat-card-btn ${!showMyReviews && tab === "구매확정" ? "active" : ""}`}
                    aria-pressed={!showMyReviews && tab === "구매확정"}
                    onClick={() => showParticipation("구매확정")}
                  >
                    <span className="stat-label block">구매 확정</span>
                    <span className="stat-value block">{confirmedCount}건</span>
                  </button>
                  <button
                    type="button"
                    className={`stat-card stat-card-btn review ${showMyReviews ? "active" : ""}`}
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
    </div>
  );
}
