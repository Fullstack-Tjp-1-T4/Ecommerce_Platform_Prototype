import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { clearPendingPayment, readPendingPayment } from "./paymentStorage";
import "./Payment.css";

export default function PaymentFail() {
  const [params] = useSearchParams();

  // 토스페이먼츠가 실패 시 붙여주는 값: ?code=...&message=...&orderId=...
  const message = params.get("message") || "결제가 정상적으로 처리되지 않았습니다.";
  const code = params.get("code");

  // 같은 금액으로 결제 페이지에 돌아가기 (처음 한 번만 계산)
  const [retryPath] = useState(() => {
    const pending = readPendingPayment();
    return pending ? `/payment?total=${pending.amount + pending.coupon}&coupon=${pending.coupon}` : "/payment";
  });

  useEffect(() => {
    clearPendingPayment();
  }, []);

  return (
    <>
      <PageHeader />
      <div className="payment-page">
        <main className="main">
          <section className="result">
            <h2 className="summary-title">결제에 실패했습니다</h2>
            <div className="result-box">
              <p className="result-message">{message}</p>
              {code && <p className="result-code">오류 코드: {code}</p>}
            </div>
            <Link to={retryPath} className="buy-btn result-btn">다시 결제하기</Link>
          </section>
        </main>
      </div>
    </>
  );
}
