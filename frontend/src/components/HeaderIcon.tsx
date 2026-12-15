import { Link } from "react-router-dom";
import { User, ShoppingCart } from "lucide-react";
import useIsLoggedIn from "../hooks/useIsLoggedIn";
import MemberBadge from "./MemberBadge";

// PC 헤더 오른쪽 링크
//   로그인 → /login-new (새 로그인 화면. /login 주소는 그대로 두고 새 주소로 연결)
//     로그인한 상태면 글씨 대신 회원 이름(MemberBadge)을 보여줌
//   마이페이지 → /mypage
//   장바구니 → /cart-new (새 장바구니 화면. /cart 주소는 그대로 둠)
export default function Header() {
  const loggedIn = useIsLoggedIn();
  return (
    <div className="flex flex-row items-center gap-7 text-[15px] text-ink whitespace-nowrap">
      {loggedIn ? (
        <MemberBadge />
      ) : (
        <Link to="/login-new" className="hover:text-primary">로그인</Link>
      )}
      <Link to="/mypage" className="flex flex-row items-center gap-1.5 hover:text-primary">
        <User size={19} />
        마이페이지
      </Link>
      <Link to="/cart-new" className="flex flex-row items-center gap-1.5 hover:text-primary">
        <ShoppingCart size={19} />
        장바구니
      </Link>
    </div>
  );
}
