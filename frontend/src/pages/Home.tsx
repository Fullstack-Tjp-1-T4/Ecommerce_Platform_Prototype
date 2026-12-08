import { useState } from "react";
import "./Home.css";
import HeaderIcon from "../components/HeaderIcon";
import { Search } from "lucide-react";
import Category from "../components/Category";
import Step from "../components/Step";
import Image from "../components/Image";


function Home() {
  const [title, setTitle] = useState("");
  return (
    <>
      <header className="App-header">
        <div className="header-left">
          <p className="logo">로고</p>
          <div className="search-box">
            <Search size={10} className="search-icon" />
            <input className="search-input"
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="품번, 키워드로 검색" />
          </div>
        </div>

        <nav className="header-right">
          <HeaderIcon />
        </nav>
      </header>
      <div>
      <Category />
      </div>

    <div className="banner-row">
      <div className="main-box">
        <div>
          <h2 className="text-[26px] font-bold leading-snug">해외 한정판,</h2>
          <h2 className="text-[26px] font-bold leading-snug">배송비는 함께 나눠요</h2>
        </div>
        <button type="button" className="main-btn">공동구매 보기</button>
      </div>

      <div className="price-box">
      <p className="text-xs text-gray-500">참여자들이 아낀 배송비</p>
      <p className="text-[26px] font-bold text-green-700">￦1,480,000</p>
      <p className="text-xs text-gray-500">평균 절감율 72%</p>
      </div>
    </div>
     
     <div>
      <Step />
     </div>

    <div className="mt-7 ml-7">
     <p className="font-bold text-lg">모집 중인 공동구매</p>
      <Image />
     </div>
      </>
  );
}

export default Home;