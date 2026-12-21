import { Navigate } from 'react-router-dom';

// 예전 결제 화면(/payment) → 장바구니(/cart-new). 결제는 장바구니 → 주문서 → 주문 요약 순서로 진행
// App.tsx의 주소는 그대로 두고, 이 주소로 들어오면 새 화면으로 바로 보냄
export default function Payment() {
  return <Navigate to="/cart-new" replace />;
}
