import { useState } from "react";
import { useNavigate } from "react-router-dom";
import PageHeader from "../components/PageHeader";
// 회원가입 화면과 같은 카드 디자인이라 스타일을 함께 씀 (.signup-page 범위)
import "./Signup.css";

// 로그인 화면 (실제 로그인 기능은 아직 없음)
export default function Login() {
  const navigate = useNavigate();
  const [userId, setUserId] = useState("");
  const [password, setPassword] = useState("");

  return (
    <>
      <PageHeader />
      <div className="signup-page">
        <main className="main">
          <form className="login-box" onSubmit={(e) => e.preventDefault()}>
            <input
              type="text"
              className="input"
              placeholder="아이디 입력"
              value={userId}
              onChange={(e) => setUserId(e.target.value)}
            />
            <input
              type="password"
              className="input"
              placeholder="비밀번호 입력"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />

            <div className="buttons">
              <button type="button" className="btn">아이디 찾기</button>
              <button type="button" className="btn">비밀번호 찾기</button>
              <button type="button" className="btn" onClick={() => navigate("/signup")}>
                회원가입
              </button>
            </div>
          </form>
        </main>
      </div>
    </>
  );
}
