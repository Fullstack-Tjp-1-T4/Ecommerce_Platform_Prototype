import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Image as ImageIcon } from "lucide-react";
import PageHeader from "../components/PageHeader";
import { loginPath } from "../api/auth";
import { USE_MOCK, getErrorMessage, isLoginRequiredError, resolveImageUrl } from "../api/client";
import { fetchMyOrderDetail, fetchMyOrderSummaries } from "../api/myOrders";
import type { OrderStatus } from "../api/orders";
import { formatDate } from "../api/reviews";
import "./OrderHistory.css";

// 카드 1장 = 주문 1건
type HistoryItem = {
  id: number;
  name: string;
  price: number; // 주문 총액
  quantity: number;
  status: string;
  image: string;
  maskedCustomsCode: string | null; // 서버가 가려서 준 값을 그대로 표시
};

// 주문 내역에 보이는 주문 (결제 대기·승인 실패는 뺌)
const STATUS_LABEL: Partial<Record<OrderStatus, string>> = {
  PAID: "구매 완료",
  CONFIRMED: "구매 확정",
  CANCELED: "주문 (취소됨)", // 취소 시각은 서버가 주지 않아 주문일을 보여줌
};

// 예시 데이터 (백엔드 주소가 없을 때만)
const mockItems: HistoryItem[] = [
  { id: 1, name: "닌텐도 switch 본체 셀렉트 원 세트", price: 800000, quantity: 1, status: "20xx. xx.xx 구매 완료", image: "", maskedCustomsCode: "P********9012" },
  { id: 2, name: "닌텐도 switch 본체 셀렉트 원 세트", price: 800000, quantity: 1, status: "20xx. xx.xx 구매 완료", image: "", maskedCustomsCode: null },
];

// 주문 목록 → 주문마다 상세 (수량·통관부호 마스킹 값이 상세에만 있음)
async function loadHistory(signal: AbortSignal): Promise<HistoryItem[]> {
  const summaries = (await fetchMyOrderSummaries(signal)).filter((s) => STATUS_LABEL[s.status]);
  const details = await Promise.all(summaries.map((s) => fetchMyOrderDetail(s.orderId, signal)));
  return summaries.map((s, i) => ({
    id: s.orderId,
    name: s.orderName,
    price: s.totalPrice,
    quantity: details[i].items.reduce((sum, item) => sum + item.quantity, 0),
    status: `${formatDate(s.status === "CONFIRMED" ? s.confirmedAt : s.orderedAt)} ${STATUS_LABEL[s.status]}`,
    image: resolveImageUrl(s.thumbnailUrl),
    maskedCustomsCode: details[i].maskedCustomsCode,
  }));
}

export default function OrderHistory() {
  const [items, setItems] = useState<HistoryItem[]>(USE_MOCK ? mockItems : []);
  const [loading, setLoading] = useState(!USE_MOCK);
  const [error, setError] = useState("");
  const [needLogin, setNeedLogin] = useState(false);

  useEffect(() => {
    if (USE_MOCK) return;
    const controller = new AbortController();
    loadHistory(controller.signal)
      .then((loaded) => {
        if (controller.signal.aborted) return;
        setItems(loaded);
        setLoading(false);
      })
      .catch((err: unknown) => {
        if (controller.signal.aborted) return;
        setError(getErrorMessage(err));
        setNeedLogin(isLoginRequiredError(err));
        setLoading(false);
      });
    return () => controller.abort();
  }, []);

  return (
    <>
      <PageHeader />
      <div className="order-history-page">
        <main className="main">
          <h1 className="blind">주문 내역</h1>
          {loading ? (
            <p className="history-message" role="status">주문 내역을 불러오고 있어요...</p>
          ) : error ? (
            <div className="history-message" role="alert">
              <p>{error}</p>
              {needLogin && <Link to={loginPath("/orders")}>로그인하기</Link>}
            </div>
          ) : items.length === 0 ? (
            <p className="history-message">아직 주문 내역이 없어요.</p>
          ) : (
            <ul className="history-list">
              {items.map((item) => (
                <li key={item.id} className="history-item">
                  {item.image ? (
                    <img src={item.image} alt={item.name} className="item-img" />
                  ) : (
                    <div className="item-img empty">
                      <ImageIcon size={28} />
                    </div>
                  )}
                  <div className="item-info">
                    <p className="item-name">{item.name}</p>
                    <p className="item-price">
                      {item.quantity}개 {item.price.toLocaleString("ko-KR")}원
                    </p>
                    {item.maskedCustomsCode && (
                      <p className="item-customs">개인통관고유부호 {item.maskedCustomsCode}</p>
                    )}
                  </div>
                  <p className="item-status">{item.status}</p>
                </li>
              ))}
            </ul>
          )}

          <Link to="/signup" className="buy-btn">돌아가기</Link>
        </main>
      </div>
    </>
  );
}
