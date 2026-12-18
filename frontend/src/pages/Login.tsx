import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { login, safeRedirectPath, type LoginLocationState } from '../api/auth';
import { getErrorMessage } from '../api/client';
import { SocialLoginError, startSocialLogin, type SocialProvider } from '../api/socialAuth';
import PcHeader from '../components/PcHeader';
import { MobileHeader } from '../components/MobileLayout';
import useIsMobile from '../hooks/useIsMobile';
import './shop.css';
import './Login.css';

const SAVED_ID_KEY = 'savedId';

export default function Login() {
  const savedId = localStorage.getItem(SAVED_ID_KEY) ?? '';
  const [userId, setUserId] = useState(savedId);
  const [userPw, setUserPw] = useState('');
  // 아이디 저장: 다음에 이메일 칸을 미리 채움 (기본 체크)
  const [keepLogin, setKeepLogin] = useState(true);
  // 로그인 상태 유지: 브라우저를 닫아도 7일 동안 로그인 유지 (기본 해제 → 30분 동안 아무것도 안 하면 로그아웃)
  const [rememberMe, setRememberMe] = useState(false);
  // 이메일·비밀번호 칸은 처음엔 숨기고, [로그인]을 누르면 펼침
  const [showEmailForm, setShowEmailForm] = useState(false);
  const [error, setError] = useState('');
  const isMobile = useIsMobile(); // 메인과 같은 헤더 (PC/모바일)
  const [submitting, setSubmitting] = useState(false);
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();

  // 돌아갈 곳: location.state.from → ?redirect= → 홈 (우리 사이트 안 주소만)
  const redirectTarget = () => {
    const from = (location.state as LoginLocationState | null)?.from;
    return safeRedirectPath(from ? from.pathname + (from.search ?? '') : null) ?? safeRedirectPath(searchParams.get('redirect'));
  };
  const goBack = () => {
    const from = (location.state as LoginLocationState | null)?.from;
    const fromPath = from ? safeRedirectPath(from.pathname + (from.search ?? '')) : null;
    if (from && fromPath) {
      navigate(fromPath, { replace: true, state: from.state });
      return;
    }
    navigate(safeRedirectPath(searchParams.get('redirect')) ?? '/', { replace: true });
  };

  const handleSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    setError('');

    if (!showEmailForm) {
      setShowEmailForm(true);
      return;
    }

    const id = userId.trim();
    if (!id) {
      setError('이메일을 입력해 주세요.');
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

    if (submitting) return;
    setSubmitting(true);
    try {
      await login(id, userPw, rememberMe);
      goBack();
    } catch (err) {
      setError(getErrorMessage(err));
      setSubmitting(false);
    }
  };

  // 카카오·구글 로그인 화면으로 이동 → 끝나면 /oauth/{provider}/callback (SocialCallback)으로 돌아옴
  const handleSocialLogin = (provider: SocialProvider) => {
    setError('');
    try {
      startSocialLogin(provider, redirectTarget(), rememberMe);
    } catch (e) {
      setError(e instanceof SocialLoginError ? e.message : '로그인 화면을 열 수 없어요. 다시 시도해 주세요.');
    }
  };

  return (
    <div className="login-page shop">
      {isMobile ? <MobileHeader logo /> : <PcHeader showCategory={false} />}
      <main className="login-wrap">
        <h1 className="login-title">로그인</h1>

        <form className="login-box" onSubmit={handleSubmit} noValidate>
          <div className="fields">
            <button type="button" className="social-btn kakao" onClick={() => handleSocialLogin('kakao')}>
              카카오로 로그인
            </button>
            <button type="button" className="social-btn google" onClick={() => handleSocialLogin('google')}>
              구글로 로그인
            </button>
            {showEmailForm && (
              <>
                <input
                  type="text"
                  autoFocus
                  aria-label="이메일"
                  placeholder="이메일 입력"
                  autoComplete="username"
                  value={userId}
                  onChange={(e) => setUserId(e.target.value)}
                />
                <input
                  type="password"
                  aria-label="비밀번호"
                  placeholder="비밀번호 입력"
                  autoComplete="current-password"
                  value={userPw}
                  onChange={(e) => setUserPw(e.target.value)}
                />
              </>
            )}
          </div>

          <div className="login-options">
            <label className="keep-login">
              <input
                type="checkbox"
                checked={keepLogin}
                onChange={(e) => setKeepLogin(e.target.checked)}
              />
              <span className="circle" aria-hidden="true" />
              <span className="label-text">아이디 저장</span>
            </label>
            <label className="keep-login">
              <input
                type="checkbox"
                checked={rememberMe}
                onChange={(e) => setRememberMe(e.target.checked)}
              />
              <span className="circle" aria-hidden="true" />
              <span className="label-text">로그인 상태 유지</span>
            </label>
          </div>

          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}

          <div className="buttons">
            <button type="submit" className="btn btn-main" disabled={submitting}>
              {submitting ? '로그인 중...' : '로그인'}
            </button>
          </div>

          <nav className="links" aria-label="계정 찾기와 회원가입">
            <Link to="/find-id">이메일로 찾기</Link>
            <Link to="/signup">회원가입</Link>
          </nav>
        </form>
      </main>
    </div>
  );
}
