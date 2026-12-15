import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { SocialLoginError, startSocialLogin, type SocialProvider } from '../api/socialAuth';
import './Login.css';

const SAVED_ID_KEY = 'savedId';

export default function Login() {
  const savedId = localStorage.getItem(SAVED_ID_KEY) ?? '';
  const [userId, setUserId] = useState(savedId);
  const [userPw, setUserPw] = useState('');
  const [keepLogin, setKeepLogin] = useState(savedId !== '');
  const [error, setError] = useState('');

  const handleSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    setError('');

    const id = userId.trim();
    if (!id) {
      setError('아이디를 입력해 주세요.');
      return;
    }
    if (!userPw) {
      setError('비밀번호를 입력해 주세요.');
      return;
    }

    if (keepLogin) {
      localStorage.setItem(SAVED_ID_KEY, id);
    } else {
      localStorage.removeItem(SAVED_ID_KEY);
    }

    // TODO: 실제 로그인 API 연동
    alert(`${id}님, 로그인 요청을 보냈습니다.`);
  };

  // 카카오·구글 로그인 화면으로 이동 → 끝나면 /oauth/{provider}/callback (SocialCallback)으로 돌아옴
  const handleSocialLogin = (provider: SocialProvider) => {
    setError('');
    try {
      startSocialLogin(provider);
    } catch (e) {
      setError(e instanceof SocialLoginError ? e.message : '로그인 화면을 열 수 없어요. 다시 시도해 주세요.');
    }
  };

  return (
    <div className="login-page">
      <main className="login-wrap">
        <h1 className="logo">
          <Link to="/">로고</Link>
        </h1>

        <form className="login-box" onSubmit={handleSubmit} noValidate>
          <div className="fields">
            <input
              type="text"
              placeholder="아이디 입력"
              autoComplete="username"
              value={userId}
              onChange={(e) => setUserId(e.target.value)}
            />
            <input
              type="password"
              placeholder="비밀번호 입력"
              autoComplete="current-password"
              value={userPw}
              onChange={(e) => setUserPw(e.target.value)}
            />
            <button type="button" className="social-btn kakao" onClick={() => handleSocialLogin('kakao')}>
              카카오로 로그인
            </button>
            <button type="button" className="social-btn google" onClick={() => handleSocialLogin('google')}>
              구글로 로그인
            </button>
          </div>

          <label className="keep-login">
            <input
              type="checkbox"
              checked={keepLogin}
              onChange={(e) => setKeepLogin(e.target.checked)}
            />
            <span className="circle" aria-hidden="true" />
            <span className="label-text">로그인 상태 유지</span>
          </label>

          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}

          <div className="buttons">
            <button type="submit" className="btn btn-main">
              로그인
            </button>
          </div>
        </form>

        <nav className="links">
          <Link to="/find-id">아이디 찾기</Link>
          <Link to="/find-password">비밀번호 찾기</Link>
          <Link to="/signup">회원가입</Link>
        </nav>
      </main>
    </div>
  );
}
