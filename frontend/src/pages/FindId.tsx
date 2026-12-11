import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import './FindId.css';

const isEmail = (v: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v);
const isPhone = (v: string) => /^01[0-9]-?\d{3,4}-?\d{4}$/.test(v);

export default function FindId() {
  const [contact, setContact] = useState('');
  const [error, setError] = useState('');

  const handleSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    setError('');

    const value = contact.trim();
    if (!value) {
      setError('전화번호나 이메일을 입력해 주세요.');
      return;
    }
    if (!isEmail(value) && !isPhone(value)) {
      setError('올바른 전화번호 또는 이메일 형식이 아닙니다.');
      return;
    }

    // TODO: 실제 아이디 찾기 API 연동 후 다음 단계로 이동
    alert(`${value}(으)로 아이디 찾기를 진행합니다.`);
  };

  return (
    <div className="find-id-page">
      <main className="login-wrap">
        <h1 className="logo">
          <Link to="/">로고</Link>
        </h1>

        <form className="login-box find-box" onSubmit={handleSubmit} noValidate>
          <h2 className="find-title">아이디 찾기</h2>
          <p className="find-desc">전화번호나 이메일을 입력해 주세요.</p>

          <div className="fields">
            <input
              type="text"
              className="small-placeholder"
              placeholder="전화번호 또는 본인 확인 이메일"
              autoComplete="email"
              value={contact}
              onChange={(e) => setContact(e.target.value)}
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
    </div>
  );
}
