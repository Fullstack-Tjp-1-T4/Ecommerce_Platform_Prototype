import { useState } from 'react';
import './Signup.css';
import { Link } from 'react-router-dom';
import { SocialLoginError, startSocialLogin, type SocialProvider } from '../api/socialAuth';

export default function Signup() {
  const [error, setError] = useState('');

  // 카카오·구글 로그인 화면으로 이동 → 끝나면 /oauth/{provider}/callback (SocialCallback)으로 돌아옴
  const handleSocialSignup = (provider: SocialProvider) => {
    setError('');
    try {
      startSocialLogin(provider);
    } catch (e) {
      setError(e instanceof SocialLoginError ? e.message : '로그인 화면을 열 수 없어요. 다시 시도해 주세요.');
    }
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
              onClick={() => handleSocialSignup('kakao')}
            >
              카카오로 시작하기
            </button>
            <button
              type="button"
              className="social-btn google"
              onClick={() => handleSocialSignup('google')}
            >
              구글로 시작하기
            </button>
          </div>

          {error && (
            <p className="social-error" role="alert">
              {error}
            </p>
          )}

          <p className="signup-bottom">방법을 선택해주세요</p>
        </section>
      </main>
    </div>
  );
}
