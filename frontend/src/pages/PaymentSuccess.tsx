import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { clearPendingPayment, markPurchased, readPendingPayment, won, type PendingPayment } from "./paymentStorage";
import "./Payment.css";

type Result = { ok: true; orderId: string; amount: number; pending: PendingPayment } | { ok: false };

export default function PaymentSuccess() {
  const [params] = useSearchParams();

  // 토스페이먼츠가 성공 시 붙여주는 값: ?paymentType=...&orderId=...&paymentKey=...&amount=...
  // 결제 요청 때 저장한 주문번호/금액과 같은지 확인 (금액 위변조 방지)
  // (처음 한 번만 계산: 아래 effect에서 저장값을 지운 뒤 다시 계산하면 실패로 보이기 때문)
  const [result] = useState<Result>(() => {
    const orderId = params.get("orderId");
    const amount = Number(params.get("amount"));
    const paymentKey = params.get("paymentKey");
    const pending = readPendingPayment();
    const valid = !!paymentKey && !!pending && pending.orderId === orderId && pending.amount === amount;
    return valid ? { ok: true, orderId: orderId!, amount, pending: pending! } : { ok: false };
  });

  useEffect(() => {
    if (!result.ok) return;
    // TODO: 실제 서비스에서는 여기서 서버로 paymentKey, orderId, amount를 보내
    //       서버가 시크릿 키로 결제 승인 API(/v1/payments/confirm)를 호출해야 결제가 완료됨
    clearPendingPayment();
    markPurchased();
  }, [result]);

  return (
    <>
      <PageHeader />
      <div className="payment-page">
        <main className="main">
          <section className="result">
            <h2 className="summary-title">
              {result.ok ? "결제가 완료되었습니다" : "결제를 확인할 수 없습니다"}
            </h2>
            <div className="result-box">
              <p className="result-message">
                {result.ok ? "주문해 주셔서 감사합니다." : "결제 정보가 올바르지 않습니다. 다시 시도해 주세요."}
              </p>
              {result.ok && (
                <dl className="summary-box result-info">
                  <div className="summary-row"><dt>주문번호</dt><dd>{result.orderId}</dd></div>
                  <div className="summary-row"><dt>결제수단</dt><dd>{result.pending.methodLabel}</dd></div>
                  <div className="summary-row"><dt>쿠폰 사용 금액</dt><dd>{won(result.pending.coupon)}원</dd></div>
                  <div className="summary-row total-row"><dt>최종 결제 금액</dt><dd>{won(result.amount)}원</dd></div>
                </dl>
              )}
            </div>
            <Link to="/orders" className="buy-btn result-btn">주문 내역 보기</Link>
          </section>
        </main>
      </div>
    </>
  );
}
