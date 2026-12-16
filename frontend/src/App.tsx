import { Routes, Route, Navigate, useLocation } from "react-router-dom";
import Home from "./pages/Home";
import ProductList from "./pages/ProductList";
import ProductDetail from "./pages/ProductDetail";
import MyPage from "./pages/MyPage";
import ProductCreate from "./pages/ProductCreate";
import ProductEdit from "./pages/ProductEdit";
import GroupBuyCreate from "./pages/GroupBuyCreate";
import ExternalProducts from "./pages/ExternalProducts";
import ComingSoon from "./pages/ComingSoon";
import Signup from "./pages/Signup";
import Cart from "./pages/Cart";
import Order from "./pages/Order";
import OrderHistory from "./pages/OrderHistory";
import Payment from "./pages/Payment";
import PaymentSuccess from "./pages/PaymentSuccess";
import PaymentFail from "./pages/PaymentFail";
import Login from "./pages/Login";
import FindId from "./pages/FindId";
import FindPassword from "./pages/FindPassword";
import CartPage from "./pages/CartPage";
import CheckoutPage from "./pages/CheckoutPage";
import OrderSummaryPage from "./pages/OrderSummaryPage";
import PurchaseCompletePage from "./pages/PurchaseCompletePage";
import GroupBuyDetail from "./pages/GroupBuyDetail";
import SocialCallback from "./pages/SocialCallback";
import ErrorBoundary from "./components/ErrorBoundary";
import SiteFooter from "./components/SiteFooter";
import useIsMobile from "./hooks/useIsMobile";

function App() {
  const location = useLocation();
  const isMobile = useIsMobile();
  return (
    <>
      {/* 화면 오류가 나도 전체가 하얗게 사라지지 않게 감쌈 (주소가 바뀌면 다시 그림) */}
      <ErrorBoundary resetKey={location.pathname}>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/products" element={<ProductList />} />
          <Route path="/products/:productId" element={<ProductDetail />} />
          <Route path="/group-buys/:groupBuyId" element={<GroupBuyDetail />} />
          <Route path="/mypage" element={<MyPage />} />
          <Route path="/review" element={<MyPage />} />
          <Route path="/admin/products" element={<ProductCreate />} />
          <Route path="/admin/products/:productId" element={<ProductEdit />} />
          <Route path="/admin/group-buys" element={<GroupBuyCreate />} />
          <Route path="/admin/external-products" element={<ExternalProducts />} />
          <Route path="/signup" element={<Signup />} />
          <Route path="/cart" element={<Cart />} />
          <Route path="/order" element={<Order />} />
          <Route path="/orders" element={<OrderHistory />} />
          <Route path="/payment" element={<Payment />} />
          {/* 토스페이먼츠 successUrl / failUrl */}
          <Route path="/payment/success" element={<PaymentSuccess />} />
          <Route path="/payment/fail" element={<PaymentFail />} />
          {/* 새 화면 (로그인·아이디/비밀번호 찾기, 장바구니 → 주문 → 주문 요약 → 구매 완료) */}
          <Route path="/login" element={<Login />} />
          {/* 예전 새 로그인 주소 → /login (?redirect=와 돌아갈 화면 정보는 그대로) */}
          <Route path="/login-new" element={<Navigate to={{ pathname: "/login", search: location.search }} state={location.state} replace />} />
          {/* 카카오·구글 로그인 뒤 돌아오는 주소 */}
          <Route path="/oauth/:provider/callback" element={<SocialCallback />} />
          <Route path="/find-id" element={<FindId />} />
          <Route path="/find-password" element={<FindPassword />} />
          <Route path="/cart-new" element={<CartPage />} />
          <Route path="/checkout" element={<CheckoutPage />} />
          <Route path="/order-summary" element={<OrderSummaryPage />} />
          <Route path="/purchase-complete" element={<PurchaseCompletePage />} />
          {/* 푸터의 약관·정책 링크 (화면은 아직 없음) */}
          <Route path="/policy/:policy" element={<ComingSoon title="약관·정책" message="약관 화면은 준비 중이에요." />} />
          {/* 백엔드 API는 있지만 화면은 아직 없음 */}
          <Route path="*" element={<ComingSoon title="페이지를 찾을 수 없어요" message="주소를 다시 확인해 주세요." />} />
        </Routes>
      </ErrorBoundary>
      {/* PC 화면 맨 아래 공통 푸터 (모바일은 하단 탭바가 있어서 숨김) */}
      {!isMobile && <SiteFooter />}
    </>
  );
}

export default App;