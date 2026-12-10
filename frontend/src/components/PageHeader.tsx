import PcHeader from "./PcHeader";

// 장바구니·주문·결제 등에서 쓰는 공통 헤더 → 모든 화면이 같은 헤더(PcHeader)를 쓰도록 그대로 넘김
export default function PageHeader() {
  return <PcHeader />;
}
