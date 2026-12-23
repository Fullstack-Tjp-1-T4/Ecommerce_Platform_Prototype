import { useState } from "react";
import "./FindIdBox.css";

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

// 아이디 찾기 카드 (로그인 화면 안에서 /login?find=id 일 때 보여줌)
// App.tsx 라우트를 늘리지 않으려고 Login 페이지가 이 컴포넌트를 바꿔 끼우는 방식으로 씀
// 백엔드에 아이디 찾기 API가 아직 없어서 검색은 이메일 형식 확인까지만 함
export default function FindIdBox() {
  const [email, setEmail] = useState("");
  const [message, setMessage] = useState("");

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const value = email.trim();
    if (!value) {
      setMessage("이메일을 입력해주세요.");
      return;
    }
    if (!EMAIL_PATTERN.test(value)) {
      setMessage("이메일 형식이 올바르지 않아요.");
      return;
    }
    // TODO: 백엔드 아이디 찾기 API가 생기면 여기서 호출
    setMessage("아이디 찾기 기능은 준비 중이에요.");
  };

  return (
    <form className="login-box find-id-box" onSubmit={handleSubmit} noValidate>
      <h2 className="find-id-title">아이디 찾기</h2>
      <p className="find-id-desc">가입할때 사용하신 이메일을 입력해주세요.</p>
      <input
        type="email"
        className="input"
        placeholder="이메일 입력"
        value={email}
        onChange={(e) => {
          setEmail(e.target.value);
          setMessage("");
        }}
      />
      {message && <p className="find-id-message" role="status">{message}</p>}
      <div className="buttons find-id-buttons">
        <button type="submit" className="btn">검색</button>
      </div>
    </form>
  );
}
