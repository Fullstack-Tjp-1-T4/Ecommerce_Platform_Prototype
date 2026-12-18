import { Navigate } from 'react-router-dom';

// 예전 주문 내역(/orders) → 마이페이지(/mypage, 첫 화면이 참여 내역)
// App.tsx의 주소는 그대로 두고, 이 주소로 들어오면 새 화면으로 바로 보냄
export default function OrderHistory() {
  return <Navigate to="/mypage" replace />;
}
