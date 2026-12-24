import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import "./Signup.css";
import { getErrorMessage } from "../api/client";
import { completeSocialLogin, isSocialProvider, providerLabel, SocialLoginError, takeSocialRedirect } from "../api/socialAuth";

// 카카오·구글 로그인 뒤 돌아오는 화면 (/oauth/:provider/callback)
// 성공하면 로그인 전에 가려던 화면(없으면 홈)으로, 실패하면 이유와 [다시 시도하기]를 보여줌
export default function SocialCallback() {
  const { provider } = useParams();
  const { search } = useLocation();
  const navigate = useNavigate();
  const [error, setError] = useState("");
  const valid = isSocialProvider(provider);

  useEffect(() => {
    if (!isSocialProvider(provider)) return;
    let cancelled = false;
    completeSocialLogin(provider, search)
      .then(() => {
        // 로그인 전에 가려던 화면으로 (없으면 홈)
        if (!cancelled) navigate(takeSocialRedirect(provider) ?? "/", { replace: true });
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(e instanceof SocialLoginError ? e.message : getErrorMessage(e));
      });
    return () => {
      cancelled = true;
    };
  }, [provider, search, navigate]);

  const message = valid ? error : "지원하지 않는 로그인 방법이에요.";

  return (
    <div className="signup-page">
      <main className="login-wrap">
        <h1 className="logo">
          <Link to="/">해외직구</Link>
        </h1>
        <section className="login-box find-box">
          <h2 className="find-title">{valid ? `${providerLabel[provider]}로 시작하기` : "회원가입 하기"}</h2>
          {message ? (
            <>
              <p className="social-error" role="alert">{message}</p>
              <Link to="/signup" className="social-retry">다시 시도하기</Link>
            </>
          ) : (
            <p className="find-desc" role="status">로그인하고 있어요...</p>
          )}
        </section>
      </main>
    </div>
  );
}
