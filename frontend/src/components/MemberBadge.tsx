import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { getAccessToken } from "../api/client";
import { fetchMyInfo } from "../api/members";

// PC 헤더: 로그인한 회원의 이름 (하늘색 알약 모양, 누르면 마이페이지)
// 시안 Union.png와 같은 색. 이름 길이에 맞게 늘어나고, 길면 …으로 줄임

// 화면을 옮길 때마다 다시 불러오지 않게 기억해 둠 (토큰이 바뀌면 = 다른 회원이면 다시 불러옴)
let cached: { token: string | null; name: string } | null = null;

export default function MemberBadge() {
  const token = getAccessToken();
  const [loaded, setLoaded] = useState(cached);
  const name = loaded?.token === token ? loaded.name : "";

  useEffect(() => {
    if (cached?.token === token) return;
    const controller = new AbortController();
    fetchMyInfo(controller.signal)
      .then((me) => {
        if (controller.signal.aborted) return;
        cached = { token, name: me.name };
        setLoaded(cached);
      })
      .catch(() => {
        // 이름을 못 불러오면 이름 대신 "내 정보" (다음 화면에서 다시 시도)
        if (!controller.signal.aborted) setLoaded({ token, name: "내 정보" });
      });
    return () => controller.abort();
  }, [token]);

  return (
    <Link
      to="/mypage"
      aria-label={name ? `${name}, 마이페이지로 이동` : "마이페이지로 이동"}
      title={name || undefined}
      className="flex h-[26px] min-w-[52px] max-w-[140px] items-center justify-center rounded-full border border-[#9fbbdf] bg-[#e3f2fd] px-3 text-[13px] hover:text-primary"
    >
      <span className="truncate">{name}</span>
    </Link>
  );
}
