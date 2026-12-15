import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { ANONYMOUS, loadTossPayments } from "@tosspayments/tosspayments-sdk";
import PageHeader from "../components/PageHeader";
import { USE_MOCK } from "../api/client";
import type { OrderCreateResponse } from "../api/orders";
import { markPurchased, readPendingPayment, savePendingPayment, won } from "./paymentStorage";
import "./Payment.css";

// 토스 결제창(API 개별 연동) 클라이언트 키: .env.local 에 VITE_TOSS_CLIENT_KEY=test_ck_... (test_gck_는 결제위젯용이라 승인 때 실패)
// 백엔드 주소(VITE_API_BASE_URL)가 없으면 백엔드 결제가 안 되므로 임시 결제창(모달)으로 동작함
const TOSS_CLIENT_KEY = ((import.meta.env.VITE_TOSS_CLIENT_KEY as string | undefined) ?? "").trim();
const HAS_PAYMENT_WINDOW_KEY = TOSS_CLIENT_KEY.startsWith("test_ck_") || TOSS_CLIENT_KEY.startsWith("live_ck_");
// 임시 결제창에서 결제 완료 후 이동할 페이지
const AFTER_MOCK_PAYMENT_PATH = "/signup";

// 결제할 주문: 주문서(/order)가 만든 주문 (docs/frontend-payment-guide.md 3장)
type PayOrder = Pick<OrderCreateResponse, "orderId" | "orderNumber" | "orderName" | "totalPrice">;

// 결제수단 (method: 토스페이먼츠 결제수단 CARD, TRANSFER, VIRTUAL_ACCOUNT, MOBILE_PHONE 등)
const payMethods = [
  { label: "카드1", method: "CARD" },
  { label: "카드2", method: "CARD" },
] as const;

type PayMethod = (typeof payMethods)[number];

export default function Payment() {
  const navigate = useNavigate();
  const location = useLocation();
  const [params] = useSearchParams();

  // 결제할 주문: 주문서에서 넘어온 주문 생성 응답 → (결제 실패 화면에서 다시 결제하러 왔을 때) 저장해 둔 주문
  const [order] = useState<PayOrder | null>(() => {
    const fromOrder = location.state as PayOrder | null;
    if (fromOrder?.orderNumber) return fromOrder;
    const saved = readPendingPayment();
    if (saved?.orderId != null && !saved.items?.length) {
      return { orderId: saved.orderId, orderNumber: saved.orderNumber, orderName: saved.orderName ?? "주문 상품", totalPrice: saved.amount };
    }
    return null;
  });

  // 금액: 백엔드가 정한 totalPrice (백엔드에는 쿠폰이 없어 0원)
  // 백엔드 없이(USE_MOCK) 임시 결제창을 쓸 때만 주문서가 넘긴 ?total=&coupon= 을 씀
  const couponAmount = USE_MOCK ? Number(params.get("coupon")) || 0 : 0;
  const finalTotal = USE_MOCK
    ? Math.max((Number(params.get("total")) || 800000) - couponAmount, 0)
    : (order?.totalPrice ?? 0);

  const [selected, setSelected] = useState<PayMethod | null>(null);
  const [loading, setLoading] = useState(false);
  const [mockOpen, setMockOpen] = useState(false);
  const firstMethodRef = useRef<HTMLInputElement>(null);
  const confirmRef = useRef<HTMLButtonElement>(null);

  // 임시 결제창: 열리면 확인 버튼에 포커스, Esc로 닫기
  useEffect(() => {
    if (!mockOpen) return;
    confirmRef.current?.focus();
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setMockOpen(false); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [mockOpen]);

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!selected) {
      alert("결제수단을 선택해 주세요.");
      firstMethodRef.current?.focus();
      return;
    }
    if (USE_MOCK) {
      setMockOpen(true);
      return;
    }
    if (!order) {
      alert("주문 정보가 없어요. 주문서에서 다시 주문해 주세요.");
      return;
    }
    if (!HAS_PAYMENT_WINDOW_KEY) {
      alert("토스 클라이언트 키(VITE_TOSS_CLIENT_KEY)를 test_ck_로 시작하는 결제창용 키로 넣어 주세요.");
      return;
    }

    // 성공·실패 페이지에서 쓸 값 저장 (orderId: 취소 API용 숫자, orderNumber: 토스 orderId)
    savePendingPayment({
      orderId: order.orderId,
      orderNumber: order.orderNumber,
      orderName: order.orderName,
      amount: order.totalPrice,
      methodLabel: selected.label,
    });

    setLoading(true);
    try {
      const tossPayments = await loadTossPayments(TOSS_CLIENT_KEY);
      // 비회원 결제용 고객 키 (로그인 기능이 생기면 회원 고유 ID로 교체)
      const payment = tossPayments.payment({ customerKey: ANONYMOUS });
      await payment.requestPayment({
        method: selected.method,
        amount: { currency: "KRW", value: order.totalPrice }, // 백엔드 금액
        orderId: order.orderNumber,                           // 백엔드 주문 번호
        orderName: order.orderName,
        successUrl: `${window.location.origin}/payment/success`,
        failUrl: `${window.location.origin}/payment/fail`,
      });
      // 성공/실패 시 위 주소로 이동하므로 여기까지 오지 않음
    } catch (err) {
      const error = err as { code?: string; message?: string };
      // 사용자가 결제창을 닫은 경우는 안내하지 않음
      // 주문이 아직 결제 대기(PENDING)라 같은 주문으로 다시 결제할 수 있게 저장값은 지우지 않음 (가이드 5장)
      if (error?.code !== "USER_CANCEL") {
        alert(`결제창을 열지 못했습니다.\n${error?.message ?? String(err)}`);
      }
    } finally {
      setLoading(false);
    }
  };

  // 임시 결제창에서 결제하기
  const confirmMockPayment = () => {
    setMockOpen(false);
    markPurchased();
    alert(`결제가 완료되었습니다.\n결제 금액: ${won(finalTotal)}원`);
    navigate(AFTER_MOCK_PAYMENT_PATH);
  };

  return (
    <>
      <PageHeader />
      <div className="payment-page">
        <main className="main">
          {/* 주문서를 거치지 않고 들어온 경우 (백엔드 연결 시) */}
          {!USE_MOCK && !order && (
            <section className="result">
              <div className="result-box">
                <p className="result-message">주문 정보가 없어요. 주문서에서 먼저 주문해 주세요.</p>
              </div>
              <Link to="/order" className="buy-btn result-btn">주문서로 가기</Link>
            </section>
          )}
          <form noValidate onSubmit={onSubmit} hidden={!USE_MOCK && !order}>
            {/* 결제금액 */}
            <section className="summary">
              <h2 className="summary-title">결제금액</h2>
              <dl className="summary-box">
                <div className="summary-row coupon-row">
                  <dt>쿠폰 사용 금액</dt>
                  <dd>{won(couponAmount)}원</dd>
                </div>
                <div className="summary-row total-row">
                  <dt>총 금액</dt>
                  <dd>{won(finalTotal)}원</dd>
                </div>
              </dl>
            </section>

            {/* 일반결제 */}
            <section className="method">
              <h3 className="method-title">일반결제</h3>
              <fieldset className="method-box">
                <legend className="method-guide">결제수단을 선택해주세요</legend>
                {payMethods.map((m, i) => (
                  <label key={m.label} className="method-option">
                    <input
                      ref={i === 0 ? firstMethodRef : undefined}
                      type="radio"
                      name="payMethod"
                      value={m.label}
                      checked={selected?.label === m.label}
                      onChange={() => setSelected(m)}
                    />
                    <span className="radio" aria-hidden="true" />
                    <span className="method-name">{m.label}</span>
                  </label>
                ))}
              </fieldset>
            </section>

            <button type="submit" className="buy-btn" disabled={loading}>
              {loading ? "결제창 여는 중..." : "구매하기"}
            </button>
          </form>
        </main>

        {/* 임시 결제창 : VITE_TOSS_CLIENT_KEY가 없을 때만 사용 */}
        <div
          className="modal"
          hidden={!mockOpen}
          onClick={(e) => { if (e.target === e.currentTarget) setMockOpen(false); }}
        >
          <div className="modal-box" role="dialog" aria-modal="true" aria-labelledby="modalTitle">
            <h2 className="modal-title" id="modalTitle">결제하기</h2>
            <dl className="modal-info">
              <div><dt>결제수단</dt><dd>{selected?.label}</dd></div>
              <div><dt>쿠폰 사용 금액</dt><dd>{won(couponAmount)}원</dd></div>
              <div className="modal-total"><dt>최종 결제 금액</dt><dd>{won(finalTotal)}원</dd></div>
            </dl>
            <div className="modal-actions">
              <button type="button" className="modal-btn cancel" onClick={() => setMockOpen(false)}>취소</button>
              <button type="button" className="modal-btn confirm" ref={confirmRef} onClick={confirmMockPayment}>결제하기</button>
            </div>
          </div>
        </div>
      </div>
    </>
  );
}
