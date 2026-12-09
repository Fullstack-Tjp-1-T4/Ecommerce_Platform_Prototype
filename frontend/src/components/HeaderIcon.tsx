import { Link } from "react-router-dom";
import { User, ShoppingCart } from "lucide-react";

// PC 헤더 오른쪽 링크
//   로그인 → /login (백엔드 POST /api/auth/login, 화면은 준비 중)
//   마이페이지 → /mypage
//   장바구니 → /cart (백엔드 /api/cart-items, 화면은 준비 중)
export default function Header() {
  return (
    <div className="flex flex-row items-center justify-end gap-6 px-12 py-4 text-sm text-ink">
      <Link to="/login" className="login">로그인</Link>
      <Link to="/mypage" className="flex flex-row items-center gap-1.5">
        <User size={17} />
        마이페이지
      </Link>
      <Link to="/cart" className="flex flex-row items-center gap-1.5">
        <ShoppingCart size={17} />
        장바구니
      </Link>
    </div>
  );
}
