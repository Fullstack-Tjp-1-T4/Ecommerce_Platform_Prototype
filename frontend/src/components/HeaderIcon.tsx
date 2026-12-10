import { Link } from "react-router-dom";
import { User, ShoppingCart } from "lucide-react";

// PC 헤더 오른쪽 링크
//   로그인 → /login (백엔드 POST /api/auth/login, 화면은 준비 중)
//   마이페이지 → /mypage
//   장바구니 → /cart
export default function Header() {
  return (
    <div className="flex flex-row items-center gap-7 text-[15px] text-ink whitespace-nowrap">
      <Link to="/login" className="hover:text-primary">로그인</Link>
      <Link to="/mypage" className="flex flex-row items-center gap-1.5 hover:text-primary">
        <User size={19} />
        마이페이지
      </Link>
      <Link to="/cart" className="flex flex-row items-center gap-1.5 hover:text-primary">
        <ShoppingCart size={19} />
        장바구니
      </Link>
    </div>
  );
}
