import { useEffect, useState, type ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import "./GroupBuyDetail.css";
import "./shop.css";
import { ChevronRight, Image as ImageIcon, Minus, Plus, ShoppingCart } from "lucide-react";
import PcHeader from "../components/PcHeader";
import ComingSoon from "./ComingSoon";
import { MobileHeader } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import {
  fetchGroupBuyDetail,
  fetchGroupBuyRounds,
  groupBuyDday,
  groupBuyJoinState,
  maxPerMemberText,
  maxSelectableQuantity,
  recruitText,
  shippingBadgeText,
  type GroupBuyDetail as GroupBuyDetailData,
  type GroupBuyRound,
  type JoinState,
  type Page,
} from "../api/products";
import { getErrorMessage, isAbortError, isLoginRequiredError } from "../api/client";
import { loginPath } from "../api/auth";
import { addToCart, CART_ERRORS } from "../api/cart";
import { putInCart } from "./cartStorage";
import SafeImage from "../components/SafeImage";
import ShippingTierTable from "../components/ShippingTierTable";

// 공동구매 상세 = "이 상품의 N차 공동구매" 한 회차
//   GET /api/group-buys/{groupBuyId} (비회원 가능): 회차 정보·배송 단계 / 404 GROUP_BUY_001
//   GET /api/group-buys?productId= (비회원 가능): 같은 상품의 회차 목록 → 회차 번호와 다른 회차 링크
// 배송 뱃지는 목표 달성(SUCCESS)한 공동구매만, 누구나 볼 수 있음 (구매 확정 버튼은 주문 내역에서)
export default function GroupBuyDetail() {
  const { groupBuyId } = useParams();
  const id = Number(groupBuyId);
  if (!Number.isInteger(id) || id <= 0) {
    return <ComingSoon title="잘못된 공동구매 주소예요" message="상품 목록에서 다시 찾아 주세요." />;
  }
  return <GroupBuyDetailView key={id} groupBuyId={id} />;
}

// ---------------- 데이터 ----------------
type Load<T> = { status: "loading" } | { status: "error"; error: unknown } | { status: "ok"; data: T };

// key가 바뀌면 다시 불러옴 (key가 null이면 부르지 않음)
function useLoad<T>(key: string | null, load: (signal: AbortSignal) => Promise<T>): Load<T> {
  const [state, setState] = useState<Load<T> & { key?: string }>({ status: "loading" });

  useEffect(() => {
    if (key === null) return;
    const controller = new AbortController();
    load(controller.signal)
      .then((data) => setState({ key, status: "ok", data }))
      .catch((error: unknown) => {
        if (!isAbortError(error)) setState({ key, status: "error", error });
      });
    return () => controller.abort();
    // load는 key로 정해짐
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);

  return state.key === key ? state : { status: "loading" };
}

// ---------------- 화면 계산 ----------------
// "2026-12-01T00:00:00" → "12.01"
const monthDay = (iso: string | null) => (iso ? iso.slice(5, 10).replace("-", ".") : "");

// 진행 단계: 모집 → (성공 | 실패) → 배송중 → 배송완료
// READY·SHIPPING은 둘 다 "배송중"
type StepState = "done" | "current" | "todo" | "failed";
type Step = { label: string; date: string; state: StepState };

function roundSteps(g: GroupBuyDetailData, joinState: JoinState): Step[] {
  const recruiting: Step = {
    label: joinState === "NOT_STARTED" ? "오픈 예정" : "모집 중",
    date: monthDay(g.startAt),
    state: g.status === "OPEN" ? (joinState === "NOT_STARTED" ? "todo" : "current") : "done",
  };
  if (g.status === "FAILED") {
    return [recruiting, { label: "모집 실패", date: monthDay(g.endAt), state: "failed" }];
  }
  const level = g.status === "OPEN" ? 0 : { NONE: 1, READY: 2, SHIPPING: 2, DELIVERED: 3 }[g.shippingStatus] ?? 1;
  const at = (index: number): StepState => (level > index ? "done" : level === index ? "current" : "todo");
  return [
    recruiting,
    { label: "모집 성공", date: g.status === "SUCCESS" ? monthDay(g.endAt) : "", state: at(1) },
    { label: "배송중", date: "", state: at(2) },
    { label: "배송완료", date: monthDay(g.deliveredAt), state: level === 3 ? "done" : "todo" },
  ];
}

// 참여할 수 없을 때 버튼 문구
const joinDisabledText: Record<Exclude<JoinState, "JOINABLE">, string> = {
  NOT_STARTED: "오픈 예정이에요",
  ENDED: "모집이 끝난 공동구매예요",
  CLOSED: "모집이 끝난 공동구매예요",
  SOLD_OUT: "남은 수량이 없어요",
};

const roundStatusText: Record<string, string> = { OPEN: "모집 중", SUCCESS: "모집 성공", FAILED: "모집 실패" };

// ---------------- 화면 ----------------
function GroupBuyDetailView({ groupBuyId }: { groupBuyId: number }) {
  const isMobile = useIsMobile();
  const navigate = useNavigate();
  const [retry, setRetry] = useState(0);
  const [qty, setQty] = useState(1);
  const [adding, setAdding] = useState(false); // 장바구니에 담는 중
  const [cartNotice, setCartNotice] = useState<{ ok: boolean; text: string } | null>(null);
  const detail = useLoad(`${groupBuyId}|${retry}`, (signal) => fetchGroupBuyDetail(groupBuyId, signal));
  const productId = detail.status === "ok" ? detail.data.productId : null;
  const rounds = useLoad<Page<GroupBuyRound>>(productId === null ? null : `${productId}|${retry}`, (signal) =>
    fetchGroupBuyRounds(productId!, signal)
  );

  // PC: 왼쪽 회차 정보 + 오른쪽 주문 상자(스크롤을 따라옴) / 모바일: 하단 고정 주문 버튼
  const shell = (title: string, body: ReactNode, footer?: ReactNode, aside?: ReactNode) =>
    isMobile ? (
      <div className="gb-page is-mobile shop">
        <MobileHeader title={title} onBack={() => navigate(-1)} icons={false} />
        <main className="gb-main">{body}</main>
        {footer && <div className="gb-footer">{footer}</div>}
      </div>
    ) : (
      <div className="shop">
        <PcHeader />
        <div className="gb-page">
          <main className={`gb-main ${footer ? "with-aside" : ""}`}>
            <div className="gb-content">{body}</div>
            {footer && (
              <aside className="gb-aside" aria-label="주문">
                {aside}
                <div className="gb-footer">{footer}</div>
              </aside>
            )}
          </main>
        </div>
      </div>
    );

  // ---------------- 불러오는 중 / 에러 ----------------
  if (detail.status === "loading") {
    return shell("공동구매", <p className="gb-muted">공동구매 정보를 불러오는 중이에요...</p>);
  }
  if (detail.status === "error") {
    return shell(
      "공동구매",
      <div className="gb-error">
        <p className="font-bold">공동구매 정보를 불러오지 못했어요</p>
        <p className="gb-muted">{getErrorMessage(detail.error)}</p>
        <div className="flex gap-2">
          <button type="button" className="gb-btn-outline" onClick={() => navigate("/products")}>상품 목록으로</button>
          <button type="button" className="gb-btn" onClick={() => setRetry((n) => n + 1)}>다시 시도</button>
        </div>
      </div>
    );
  }

  const g = detail.data;
  const joinState = groupBuyJoinState(g);
  const canJoin = joinState === "JOINABLE";
  const shipping = shippingBadgeText(g);
  const steps = roundSteps(g, joinState);
  const percent = Math.min(Math.max(Math.round(g.achievementRate), 0), 100);
  const dDay = groupBuyDday(g.endAt);
  const maxQty = maxSelectableQuantity(g);
  const perMember = maxPerMemberText(g);

  // 회차 번호: 최신순 목록에서 totalElements - index (목록에 없으면 번호 없이 "공동구매")
  const roundList = rounds.status === "ok" ? rounds.data.content : [];
  const roundTotal = rounds.status === "ok" ? rounds.data.totalElements : 0;
  const roundIndex = roundList.findIndex((r) => r.groupBuyId === g.groupBuyId);
  const roundNo = (index: number) => roundTotal - index;
  const title = roundIndex >= 0 ? `${roundNo(roundIndex)}차 공동구매` : "공동구매";

  const recruit = joinState === "NOT_STARTED" ? "오픈 예정" : recruitText(g);
  const dDayText = g.status === "OPEN" && joinState !== "ENDED" && dDay >= 0 ? (dDay === 0 ? "D-Day" : `D-${dDay}`) : null;

  const body = (
    <>
      {/* 상품 한 줄: 자세한 상품 정보는 상품 상세에서 */}
      <Link to={`/products/${g.productId}`} className="gb-product">
        <SafeImage
          src={g.thumbnailUrl}
          className="gb-thumb"
          fallback={<span className="gb-thumb gb-thumb-empty"><ImageIcon size={18} /></span>}
        />
        <span className="gb-product-text">
          <span className="gb-product-name">{g.productName}</span>
          {g.originCountry && <span className="gb-muted">원산지 {g.originCountry}</span>}
        </span>
        <span className="gb-product-link">상품 상세 보기 <ChevronRight size={14} /></span>
      </Link>

      {/* 회차 제목 + 상태 */}
      <section className="gb-hero">
        <div className="gb-hero-top">
          <h1 className="gb-title">{title}</h1>
          <div className="gb-badges">
            <span className={`gb-badge recruit-${g.status.toLowerCase()}`}>{recruit}</span>
            {dDayText && <span className="gb-badge dday">{dDayText}</span>}
            {shipping && <span className="gb-badge shipping">{shipping}</span>}
          </div>
        </div>
        <p className="gb-muted">
          모집 기간 {monthDay(g.startAt)} ~ {monthDay(g.endAt)} · 등록 {monthDay(g.createdAt)}
        </p>

        {/* 진행 단계 */}
        <ol className="gb-steps" aria-label="진행 단계">
          {steps.map((s) => (
            <li key={s.label} className={`gb-step ${s.state}`}>
              <span className="gb-step-dot" />
              <span className="gb-step-label">{s.label}</span>
              <span className="gb-step-date">{s.date}</span>
            </li>
          ))}
        </ol>
      </section>

      {/* 이번 회차 숫자 */}
      <section className="gb-cards">
        <div className="gb-card">
          <p className="gb-card-title">이번 회차</p>
          <p className="gb-big">
            {g.participantCount}<span className="gb-big-unit"> / 목표 {g.targetCount}명</span>
          </p>
          <div className="gb-bar"><div className="gb-bar-fill" style={{ width: `${percent}%` }} /></div>
          <p className="gb-muted">달성률 {Math.round(g.achievementRate)}%</p>
          <dl className="gb-rows">
            <div><dt>한정 수량</dt><dd>{g.maxCount}개</dd></div>
            <div><dt>판매 수량</dt><dd>{g.currentCount}개</dd></div>
            <div><dt>남은 수량</dt><dd>{g.remainingQuantity}개</dd></div>
            {g.maxPerMember != null && <div><dt>1인 최대</dt><dd>{g.maxPerMember}개</dd></div>}
            <div className="strong"><dt>공동구매가</dt><dd>₩{g.itemPrice.toLocaleString()}</dd></div>
          </dl>
        </div>

        <div className="gb-card">
          <p className="gb-card-title">배송비</p>
          <p className="gb-big green">
            ₩{g.savedShippingFee.toLocaleString()}<span className="gb-big-unit"> 절감 ({Math.round(g.savingRate)}%)</span>
          </p>
          <dl className="gb-rows">
            <div><dt>해외 배송비 총액</dt><dd>₩{g.totalShippingFee.toLocaleString()}</dd></div>
            <div><dt>개별 배송비</dt><dd>₩{g.soloShippingFee.toLocaleString()}</dd></div>
            {g.remoteAreaShippable === false && (
              <div><dt>제주·도서산간</dt><dd className="gb-remote-no">배송 불가</dd></div>
            )}
            <div className="strong">
              <dt>{g.finalShippingFee != null ? "확정 배송비" : "1인당 배송비"}</dt>
              <dd>₩{g.perPersonShippingFee.toLocaleString()}</dd>
            </div>
          </dl>
          {/* 인원 구간별 배송비 표: 현재 구간 강조 · N명 더 모이면 · 확정 배송비 */}
          {g.shippingFeeTiers && g.shippingFeeTiers.length > 0 && (
            <div className="gb-tier">
              <ShippingTierTable g={g} compact={isMobile} />
            </div>
          )}
        </div>
      </section>

      {/* 같은 상품의 다른 회차 */}
      <section className="gb-rounds">
        <h2 className="gb-section-title">이 상품의 공동구매 회차</h2>
        {rounds.status === "loading" && <p className="gb-muted">회차를 불러오는 중이에요...</p>}
        {rounds.status === "error" && <p className="gb-muted">회차 목록을 불러오지 못했어요.</p>}
        {rounds.status === "ok" && (
          <ul className="gb-round-list">
            {roundList.map((r, i) => {
              const current = r.groupBuyId === g.groupBuyId;
              const row = (
                <>
                  <span className="gb-round-no">{roundNo(i)}차</span>
                  <span className="gb-round-period">{monthDay(r.startAt)} ~ {monthDay(r.endAt)}</span>
                  <span className={`gb-badge recruit-${r.status.toLowerCase()}`}>{roundStatusText[r.status] ?? r.status}</span>
                  <span className="gb-round-count">{r.participantCount}/{r.targetCount}명</span>
                  {current ? <span className="gb-round-current">지금 보는 회차</span> : <ChevronRight size={16} className="gb-round-arrow" />}
                </>
              );
              return (
                <li key={r.groupBuyId}>
                  {current ? (
                    <div className="gb-round current">{row}</div>
                  ) : (
                    <Link to={`/group-buys/${r.groupBuyId}`} className="gb-round">{row}</Link>
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </section>
    </>
  );

  // 장바구니에 담기 (서버 저장). 로그인 안 했으면 로그인 화면으로 → 로그인 뒤 이 화면으로 돌아옴
  const handleAddToCart = async () => {
    if (adding) return;
    setAdding(true);
    setCartNotice(null);
    try {
      await addToCart(g, qty);
      setCartNotice({ ok: true, text: "장바구니에 담았어요." });
    } catch (err) {
      if (isLoginRequiredError(err)) {
        navigate(loginPath(`/group-buys/${g.groupBuyId}`));
        return;
      }
      setCartNotice({ ok: false, text: getErrorMessage(err, CART_ERRORS) });
    } finally {
      setAdding(false);
    }
  };

  // 하단: 모집 중이면 수량(1 ~ 남은 수량·1인 최대 중 작은 값) + 장바구니 담기 + 주문하기, 아니면 꺼진 버튼
  const footer = (
    <>
      {canJoin && (
        <div className="gb-qty" aria-label="수량">
          <button type="button" onClick={() => setQty((n) => Math.max(n - 1, 1))} disabled={qty <= 1} aria-label="수량 줄이기">
            <Minus size={16} aria-hidden="true" />
          </button>
          <span className="gb-qty-value">{qty}</span>
          <button type="button" onClick={() => setQty((n) => Math.min(n + 1, maxQty))} disabled={qty >= maxQty} aria-label="수량 늘리기">
            <Plus size={16} aria-hidden="true" />
          </button>
          {perMember && <span className="gb-qty-limit">{perMember}</span>}
        </div>
      )}
      {canJoin && (
        <button type="button" className="gb-cart" disabled={adding} onClick={handleAddToCart} aria-label="장바구니 담기">
          <ShoppingCart size={18} aria-hidden="true" />
          {!isMobile && <span>장바구니 담기</span>}
        </button>
      )}
      <button
        type="button"
        className="gb-order"
        disabled={!canJoin}
        onClick={() => {
          // 장바구니를 거치지 않고 이 상품만 바로 주문
          putInCart(g, qty);
          navigate(`/checkout?groupBuyId=${g.groupBuyId}`);
        }}
      >
        {canJoin ? `주문하기 · ₩${(g.itemPrice * qty + g.perPersonShippingFee).toLocaleString()}` : joinDisabledText[joinState]}
      </button>
      {cartNotice && (
        <p className={`gb-cart-notice ${cartNotice.ok ? "" : "error"}`} role={cartNotice.ok ? "status" : "alert"}>
          {cartNotice.text} {cartNotice.ok && <Link to="/cart-new">장바구니 보기</Link>}
        </p>
      )}
    </>
  );

  // PC 오른쪽 주문 상자 위쪽: 회차 이름 · 공동구매가 · 1인 배송비
  const aside = (
    <div className="gb-aside-head">
      <p className="gb-aside-round">{title}</p>
      <p className="gb-aside-name">{g.productName}</p>
      <p className="gb-aside-label">공동구매가</p>
      <p className="gb-aside-price">₩{g.itemPrice.toLocaleString()}</p>
      <p className="gb-aside-ship">
        1인 배송비 ₩{g.perPersonShippingFee.toLocaleString()}
        <span> · 개별보다 {Math.round(g.savingRate)}% 절감</span>
      </p>
    </div>
  );

  return shell(title, body, footer, aside);
}
