import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { LogOut } from "lucide-react";
import "./mypage-logout.css";
import { logout } from "../../api/auth";

// 마이페이지 > 로그아웃
// 버튼을 누르면 토큰을 지우고 홈으로 이동 (뒤로가기로 마이페이지에 돌아오지 않게 replace)
export default function Logout() {
  const navigate = useNavigate();
  const [loggingOut, setLoggingOut] = useState(false);

  const handleLogout = async () => {
    if (loggingOut) return;
    setLoggingOut(true);
    await logout();
    navigate("/", { replace: true });
  };

  return (
    <div className="logout-screen">
      <div className="logout-card">
        <span className="logout-icon" aria-hidden="true">
          <LogOut size={24} />
        </span>
        <p className="logout-title">이 기기에서 로그아웃 합니다</p>
        <p className="logout-desc">다시 이용하려면 로그인해 주세요.</p>
        <button type="button" className="logout-btn" disabled={loggingOut} onClick={handleLogout}>
          {loggingOut ? "로그아웃 중..." : "로그아웃"}
        </button>
      </div>
    </div>
  );
}
