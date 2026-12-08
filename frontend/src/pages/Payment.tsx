import { useEffect, useRef, useState, type FormEvent } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { ANONYMOUS, loadTossPayments } from "@tosspayments/tosspayments-sdk";
import PageHeader from "../components/PageHeader";
import { clearPendingPayment, markPurchased, savePendingPayment, won } from "./paymentStorage";
import "./Payment.css";

// .env.local 에 VITE_TOSS_CLIENT_KEY=test_ck_... 를 넣으면 토스페이먼츠 결제창을 띄우고,
// 비워두면 임시 결제창(모달)으로 동작함
const TOSS_CLIENT_KEY = (import.meta.env.VITE_TOSS_CLIENT_KEY as string | undefined) ?? "";
const ORDER_NAME = "주문 상품";
// 임시 결제창에서 결제 완료 후 이동할 페이지
const AFTER_MOCK_PAYMENT_PATH = "/signup";

// 결제수단 (method: 토스페이먼츠 결제수단 CARD, TRANSFER, VIRTUAL_ACCOUNT, MOBILE_PHONE 등)
const payMethods = [
  { label: "카드1", method: "CARD" },
  { label: "카드2", method: "CARD" },
] as const;

type PayMethod = (typeof payMethods)[number];

// 주문번호: 영문/숫자/-/_ 6~64자, 주문마다 고유해야 함
const createOrderId = () => `ORDER-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;

export default function Payment() {
  const navigate = useNavigate();
  const [params] = useSearchParams();

  // 주문 페이지에서 넘어온 금액 (?total=800000&coupon=0), 없으면 기본값
  const orderTotal = Number(params.get("total")) || 800000;
  const couponAmount = Number(params.get("coupon")) || 0;
  const finalTotal = Math.max(orderTotal - couponAmount, 0);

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
    if (finalTotal <= 0) {
      alert("결제할 금액이 없습니다.");
      return;
    }

    if (!TOSS_CLIENT_KEY) {
      setMockOpen(true);
      return;
    }

    const orderId = createOrderId();
    // 성공 페이지에서 금액 위변조 여부를 확인하기 위해 저장
    savePendingPayment({ orderId, amount: finalTotal, coupon: couponAmount, methodLabel: selected.label });

    setLoading(true);
    try {
      const tossPayments = await loadTossPayments(TOSS_CLIENT_KEY);
      // 비회원 결제용 고객 키 (로그인 기능이 생기면 회원 고유 ID로 교체)
      const payment = tossPayments.payment({ customerKey: ANONYMOUS });
      await payment.requestPayment({
        method: selected.method,
        amount: { currency: "KRW", value: finalTotal },
        orderId,
        orderName: ORDER_NAME,
        successUrl: `${window.location.origin}/payment/success`,
        failUrl: `${window.location.origin}/payment/fail`,
      });
      // 성공/실패 시 위 주소로 이동하므로 여기까지 오지 않음
    } catch (err) {
      const error = err as { code?: string; message?: string };
      // 사용자가 결제창을 닫은 경우는 안내하지 않음
      if (error?.code !== "USER_CANCEL") {
        alert(`결제창을 열지 못했습니다.\n${error?.message ?? String(err)}`);
      }
      clearPendingPayment();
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
          <form noValidate onSubmit={onSubmit}>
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
