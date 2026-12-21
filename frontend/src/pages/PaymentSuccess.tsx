import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { getErrorMessage } from "../api/client";
import { confirmPayment, type PaymentConfirmResponse } from "../api/orders";
import { clearPendingPayment, markPurchased, readPendingPayment, won, type PendingPayment } from "./paymentStorage";
import { removeFromCart } from "./cartStorage";
import "./shop.css";
import "./Payment.css";

// 결제 승인 화면 (토스 successUrl). docs/frontend-payment-guide.md 4장·6장
// 토스 결제창이 성공하면 ?paymentKey=...&orderId=...&amount=... 를 붙여 이리로 보냄
// → ③ POST /api/payments/confirm 을 불러야 결제가 끝남 (돌아온 것만으로는 승인 전)
type ConfirmState = "loading" | "ok" | "fail";

// 승인 실패 코드별 안내 (없는 코드는 백엔드 message를 그대로 보여줌. PAYMENT_003은 message에 토스 사유가 옴)
const CONFIRM_ERRORS: Record<string, string> = {
  PAYMENT_001: "결제 정보가 올바르지 않아요.",
  GROUP_BUY_004: "결제하는 사이 모집이 끝났어요.",
  ORDER_002: "결제하는 사이 남은 수량이 부족해졌어요.",
  PAYMENT_002: "이미 다른 결제로 처리된 주문이에요.",
};

// 주문 요약(/order-summary)에서 결제했을 때 구매 완료 화면(/purchase-complete)에 넘기는 값
export type PurchaseCompleteState = {
  orderNumber: string;
  amount: number;
  methodLabel: string;
  approvedAt: string;
  items: NonNullable<PendingPayment["items"]>;
};

export default function PaymentSuccess() {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const paymentKey = params.get("paymentKey");
  const orderId = params.get("orderId"); // 토스 orderId = 백엔드 주문 번호(orderNumber)
  const amount = Number(params.get("amount"));
  const validParams = !!paymentKey && !!orderId && !!amount;

  // 결제 요청 때 저장한 값 (승인 성공 뒤 지우므로 처음 한 번만 읽음)
  const [pending] = useState(readPendingPayment);
  const [state, setState] = useState<ConfirmState>(validParams ? "loading" : "fail");
  const [result, setResult] = useState<PaymentConfirmResponse | null>(null);
  const [errorMessage, setErrorMessage] = useState(validParams ? "" : "결제 정보가 올바르지 않아요.");
  const sent = useRef(false);

  useEffect(() => {
    // StrictMode에서 effect가 두 번 돌아도 요청은 한 번만 (두 번 가도 백엔드가 같은 결과를 줘서 안전하긴 함)
    if (!validParams || sent.current) return;
    sent.current = true;

    confirmPayment({ paymentKey: paymentKey!, orderId: orderId!, amount })
      .then((res) => {
        // 승인 성공 뒤에만 지움
        clearPendingPayment();
        markPurchased();
        // 주문 요약에서 결제했으면 승인 결과를 들고 구매 완료 화면으로 (뒤로 가기로 다시 승인 화면에 오지 않게 replace)
        if (pending?.items?.length) {
          removeFromCart(pending.items.map((item) => item.id));
          const state: PurchaseCompleteState = {
            orderNumber: res.orderNumber,
            amount: res.amount,
            methodLabel: pending.methodLabel || res.method,
            approvedAt: res.approvedAt,
            items: pending.items,
          };
          navigate("/purchase-complete", { replace: true, state });
          return;
        }
        setResult(res);
        setState("ok");
      })
      .catch((e) => {
        // 승인이 실패하면 주문이 FAILED라 다시 결제하려면 주문부터 새로 만들어야 함
        clearPendingPayment();
        setErrorMessage(getErrorMessage(e, CONFIRM_ERRORS));
        setState("fail");
      });
  }, [validParams, paymentKey, orderId, amount, pending, navigate]);

  // 다시 주문할 곳: 주문 요약에서 결제했으면 새 장바구니, 아니면 기존 주문서
  const retryPath = pending?.items?.length ? "/cart-new" : "/order";

  return (
    <>
      <PageHeader />
      <div className="payment-page shop">
        <main className="main">
          <section className="result">
            <h2 className="summary-title">
              {state === "loading" && "결제 확인 중…"}
              {state === "ok" && "결제가 완료되었습니다"}
              {state === "fail" && "결제를 완료하지 못했습니다"}
            </h2>
            <div className="result-box">
              <p className="result-message">
                {state === "loading" && "결제를 승인하고 있어요. 잠시만 기다려 주세요."}
                {state === "ok" && "주문해 주셔서 감사합니다."}
                {state === "fail" && errorMessage}
              </p>
              {state === "ok" && result && (
                <dl className="summary-box result-info">
                  <div className="summary-row"><dt>주문번호</dt><dd>{result.orderNumber}</dd></div>
                  <div className="summary-row"><dt>결제수단</dt><dd>{pending?.methodLabel ?? result.method}</dd></div>
                  <div className="summary-row total-row"><dt>최종 결제 금액</dt><dd>{won(result.amount)}원</dd></div>
                </dl>
              )}
            </div>
            {state === "ok" && (
              <Link to="/mypage" className="buy-btn result-btn">주문 내역 보기</Link>
            )}
            {state === "fail" && (
              <Link to={retryPath} className="buy-btn result-btn">다시 주문하기</Link>
            )}
          </section>
        </main>
      </div>
    </>
  );
}
