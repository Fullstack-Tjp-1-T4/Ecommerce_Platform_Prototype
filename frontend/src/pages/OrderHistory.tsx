import { Link } from "react-router-dom";
import { Image as ImageIcon } from "lucide-react";
import PageHeader from "../components/PageHeader";
import "./OrderHistory.css";

// 주문 내역 예시 데이터 (서버 연동 전)
const historyItems = [
  { id: 1, name: "닌텐도 switch 본체 셀렉트 원 세트", price: 800000, quantity: 1, date: "20xx. xx.xx", image: "" },
  { id: 2, name: "닌텐도 switch 본체 셀렉트 원 세트", price: 800000, quantity: 1, date: "20xx. xx.xx", image: "" },
];

export default function OrderHistory() {
  return (
    <>
      <PageHeader />
      <div className="order-history-page">
        <main className="main">
          <h1 className="blind">주문 내역</h1>
          <ul className="history-list">
            {historyItems.map((item) => (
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
                    {item.quantity}개 {(item.price * item.quantity).toLocaleString("ko-KR")}원
                  </p>
                </div>
                <p className="item-status">{item.date} 구매 완료</p>
              </li>
            ))}
          </ul>

          <Link to="/signup" className="buy-btn">돌아가기</Link>
        </main>
      </div>
    </>
  );
}
