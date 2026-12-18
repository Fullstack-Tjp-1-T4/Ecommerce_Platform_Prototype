import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { clearPendingPayment, readPendingPayment } from "./paymentStorage";
import "./shop.css";
import "./Payment.css";

export default function PaymentFail() {
  const [params] = useSearchParams();

  // 토스페이먼츠가 실패 시 붙여주는 값: ?code=...&message=...&orderId=...
  const message = params.get("message") || "결제가 정상적으로 처리되지 않았습니다.";
  const code = params.get("code");

  // 다시 결제하기 (docs/frontend-payment-guide.md 5장·6장, 처음 한 번만 계산)
  //   백엔드 주문이 있으면 아직 결제 대기(PENDING)라 저장값을 남겨 두고 같은 주문으로 다시 결제
  //     (주문 요약 /order-summary 로 돌아감. 상품 정보가 없으면 주문서 /checkout 부터)
  //   백엔드 주문이 없으면 주문서(/checkout)로 돌아가 새로 주문
  const [pending] = useState(readPendingPayment);
  const keepOrder = pending?.orderId != null;
  const retryPath = keepOrder && pending?.items?.length ? "/order-summary" : "/checkout";

  useEffect(() => {
    if (!keepOrder) clearPendingPayment();
  }, [keepOrder]);

  return (
    <>
      <PageHeader />
      <div className="payment-page shop">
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
