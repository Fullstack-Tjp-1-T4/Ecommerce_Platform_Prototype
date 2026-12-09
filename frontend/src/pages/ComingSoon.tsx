import { Link } from "react-router-dom";
import PcHeader from "../components/PcHeader";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";

// 아직 화면이 없는 주소(/login, /cart)와 없는 주소(*)에 보여주는 안내
type ComingSoonProps = {
    title: string;
    message: string;
};

export default function ComingSoon({ title, message }: ComingSoonProps) {
    const isMobile = useIsMobile();
    const body = (
        <div className="flex flex-col items-center gap-4 py-24 text-center">
            <p className="text-lg font-bold text-ink">{title}</p>
            <p className="text-sm text-muted">{message}</p>
            <Link to="/" className="h-10 px-5 rounded-lg bg-primary text-white text-sm font-bold flex items-center">
                홈으로
            </Link>
        </div>
    );

    if (isMobile) {
        return (
            <div className="m-page">
                <MobileHeader title={title} />
                {body}
                <MobileTabBar active="home" />
            </div>
        );
    }
    return (
        <>
            <PcHeader />
            {body}
        </>
    );
}
