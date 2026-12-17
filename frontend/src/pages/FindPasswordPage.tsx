import { useState, type FormEvent } from 'react';
import './FindPasswordPage.css';

export default function FindPasswordPage() {
  const [findId, setFindId] = useState('');
  const [error, setError] = useState('');

  const handleSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    setError('');

    const id = findId.trim();
    if (!id) {
      setError('아이디를 입력해 주세요.');
      return;
    }

    // TODO: 실제 비밀번호 찾기 API 연동 후 다음 단계로 이동
    alert(`${id} 계정의 비밀번호 찾기를 진행합니다.`);
  };

  return (
    <main className="login-wrap">
      <h1 className="logo">
        <a href="/">로고</a>
      </h1>

      <form className="login-box find-box" onSubmit={handleSubmit} noValidate>
        <h2 className="find-title">비밀번호 찾기</h2>
        <p className="find-desc">아이디를 입력해 주세요</p>

        <div className="fields">
          <input
            type="text"
            placeholder="아이디"
            autoComplete="username"
            value={findId}
            onChange={(e) => setFindId(e.target.value)}
          />
        </div>

        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}

        <div className="find-actions">
          <button type="submit" className="btn btn-next">
            다음
          </button>
        </div>
      </form>
    </main>
  );
}
