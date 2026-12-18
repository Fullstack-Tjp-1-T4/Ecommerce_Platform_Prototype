import { Navigate } from 'react-router-dom';

// 비밀번호 찾기(/find-password)는 쓰지 않음 → 이메일로 찾기(/find-id, FindId)
// App.tsx의 주소는 그대로 두고, 이 주소로 들어오면 새 화면으로 바로 보냄
export default function FindPassword() {
  return <Navigate to="/find-id" replace />;
}
