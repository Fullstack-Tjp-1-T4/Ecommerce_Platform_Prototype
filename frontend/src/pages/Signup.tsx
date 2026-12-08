import { useState } from "react";
import { Link } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import "./Signup.css";

// 로그인 / 회원가입 화면 (로그인 기능은 아직 없음)
export default function Signup() {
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

            <Link to="/cart" className="guest-link">
              로그인 없이 게스트로 둘러보기 &rarr;
            </Link>

            <div className="buttons">
              <button type="button" className="btn">아이디 찾기</button>
              <button type="button" className="btn">비밀번호 찾기</button>
              <button type="button" className="btn">회원가입</button>
            </div>
          </form>
        </main>
      </div>
    </>
  );
}
