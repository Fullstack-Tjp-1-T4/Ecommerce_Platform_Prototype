import { useState } from "react";
import { Image as ImageIcon, HandTruck, Truck, House, TruckElectric, Check } from "lucide-react";
import "./mypage-shipping.css";
import { formatDate } from "../../api/reviews";
import type { MyOrderView } from "./useMyOrders";

// 마이페이지 > 배송 조회
//   1) 조회할 물품 선택: 결제가 끝난 주문(PAID·CONFIRMED) 목록, 없으면 "구매한 상품이 없어요"
//   2) [조회] → 배송 단계 + 운송장 정보, [다른 물건 조회하기] → 1)로 돌아감
// ※ 배송 조회 API가 아직 없어서 배송 정보는 예시 데이터(mockShipping) → API가 생기면 이 자리를 응답으로 교체

const shippingSteps = [
  { label: "상품 인수", Icon: HandTruck },
  { label: "상품 이동중", Icon: Truck },
  { label: "배달지 도착", Icon: House },
  { label: "배달 출발", Icon: TruckElectric },
  { label: "배달완료", Icon: Check },
];

// 주문 상품 id → 배송 정보. step: 지금 단계 (0~4, shippingSteps 순서)
type Shipping = { trackingNo: string; sender: string; receiver: string; quantity: number; step: number };
const mockShipping: Record<number, Shipping> = {
  1: { trackingNo: "1234-5678-9012", sender: "공동구매 판매자", receiver: "사용자 닉네임", quantity: 1, step: 1 },
  2: { trackingNo: "2345-6789-0123", sender: "공동구매 판매자", receiver: "사용자 닉네임", quantity: 2, step: 3 },
  3: { trackingNo: "3456-7890-1234", sender: "공동구매 판매자", receiver: "사용자 닉네임", quantity: 1, step: 4 },
  4: { trackingNo: "4567-8901-2345", sender: "공동구매 판매자", receiver: "사용자 닉네임", quantity: 1, step: 4 },
};

const placeholderColors = ["#fdf1c7", "#BBD8EB"];

export default function ShippingLookup({ orders }: { orders: MyOrderView[] }) {
  const purchased = orders.filter((o) => o.orderStatus === "PAID" || o.orderStatus === "CONFIRMED");
  const [lookupId, setLookupId] = useState<number | null>(null);
  const lookupOrder = purchased.find((o) => o.id === lookupId);

  // 2) 배송 조회
  if (lookupOrder) {
    const shipping = mockShipping[lookupOrder.id];
    // 개인통관고유부호: 서버가 가려서 준 값을 그대로 표시 (미입력·보관 기간이 지나 삭제된 주문은 값이 없음)
    const customsCodeRow = (
      <tr>
        <th scope="row">개인통관고유부호</th>
        <td colSpan={3}>{lookupOrder.maskedCustomsCode || "등록된 부호 없음"}</td>
      </tr>
    );
    return (
      <div className="ship-detail">
        <ol className="ship-steps">
          {shippingSteps.map(({ label, Icon }, i) => {
            const done = shipping ? i <= shipping.step : false;
            const current = shipping?.step === i;
            return (
              <li
                key={label}
                className={`ship-step ${done ? "done" : ""} ${current ? "current" : ""}`}
                aria-current={current ? "step" : undefined}
              >
                <span className="ship-step-circle">
                  <Icon size={30} strokeWidth={1.6} />
                </span>
                <span className="ship-step-label">{label}</span>
              </li>
            );
          })}
        </ol>

        {shipping ? (
          <table className="ship-table">
            <tbody>
              <tr>
                <th scope="row">운송장 번호</th>
                <td>{shipping.trackingNo}</td>
                <th scope="row">보내는 분</th>
                <td>{shipping.sender}</td>
              </tr>
              <tr>
                <th scope="row">상품명</th>
                <td>{lookupOrder.name}</td>
                <th scope="row">받는분</th>
                <td>{shipping.receiver}</td>
              </tr>
              <tr>
                <th scope="row">개수</th>
                <td colSpan={3}>{shipping.quantity}개</td>
              </tr>
              {customsCodeRow}
            </tbody>
          </table>
        ) : (
          <>
            <p className="ship-lookup-empty">배송 정보가 아직 없어요</p>
            <table className="ship-table no-shipping">
              <tbody>{customsCodeRow}</tbody>
            </table>
          </>
        )}

        <button type="button" className="ship-again-btn" onClick={() => setLookupId(null)}>
          다른 물건 조회하기
        </button>
      </div>
    );
  }

  // 1) 조회할 물품 선택
  return (
    <div className="ship-lookup">
      <h2 className="ship-lookup-title">조회할 물품을 선택해주세요</h2>
      <div className="ship-lookup-box">
        <div className="ship-lookup-bar" />
        {purchased.length > 0 ? (
          <ul className="ship-lookup-list">
            {purchased.map((o, i) => (
              <li key={o.id} className="ship-lookup-item">
                {o.image ? (
                  <img src={o.image} alt={o.name} className="ship-lookup-photo" />
                ) : (
                  <div
                    className="ship-lookup-photo empty"
                    style={{ backgroundColor: placeholderColors[i % placeholderColors.length] }}
                  >
                    <ImageIcon size={20} />
                  </div>
                )}
                <div className="ship-lookup-info">
                  <div className="ship-lookup-top">
                    <p className="ship-lookup-name">{o.name}</p>
                    <button type="button" className="ship-lookup-btn" onClick={() => setLookupId(o.id)}>
                      조회
                    </button>
                  </div>
                  <p className="ship-lookup-date">{formatDate(o.joinedAt)} 구매 완료</p>
                </div>
              </li>
            ))}
          </ul>
        ) : (
          <p className="ship-lookup-empty">구매한 상품이 없어요</p>
        )}
      </div>
    </div>
  );
}
