import './Signup.css';
import { Link } from 'react-router-dom';

type Provider = '카카오' | '구글';

export default function Signup() {
  const handleSocialSignup = (provider: Provider) => {
    // TODO: 실제 소셜 로그인(OAuth) 연동
    alert(`${provider}로 회원가입을 진행합니다.`);
  };

  return (
    <div className="signup-page">
      <main className="login-wrap">
        <h1 className="logo">
          <Link to="/">로고</Link>
        </h1>

        <section className="login-box find-box">
          <h2 className="find-title">회원가입 하기</h2>
          <p className="find-desc">방법을 골라주세요</p>

          <div className="social-buttons">
            <button
              type="button"
              className="social-btn kakao"
              onClick={() => handleSocialSignup('카카오')}
            >
              카카오로 시작하기
            </button>
            <button
              type="button"
              className="social-btn google"
              onClick={() => handleSocialSignup('구글')}
            >
              구글로 시작하기
            </button>
          </div>

          <p className="signup-bottom">방법을 선택해주세요</p>
        </section>
      </main>
    </div>
  );
}
