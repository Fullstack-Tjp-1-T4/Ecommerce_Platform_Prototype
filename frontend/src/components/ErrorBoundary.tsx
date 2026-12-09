import { Component, type ErrorInfo, type ReactNode } from "react";

// 화면을 그리다가 예상 못 한 오류가 나면(예: 백엔드 값이 비어 있어 계산 실패)
// 화면 전체가 하얗게 사라지는 대신 안내를 보여줌
// ※ API 실패는 여기로 오지 않음 (각 화면에서 따로 처리)
type Props = { children: ReactNode; resetKey?: string };
type State = { error: Error | null };

export default class ErrorBoundary extends Component<Props, State> {
    state: State = { error: null };

    static getDerivedStateFromError(error: Error): State {
        return { error };
    }

    componentDidCatch(error: Error, info: ErrorInfo) {
        console.error("화면 오류:", error, info.componentStack);
    }

    // 다른 주소로 이동하면 오류 화면을 풀고 다시 그림
    componentDidUpdate(prev: Props) {
        if (this.state.error && prev.resetKey !== this.props.resetKey) this.setState({ error: null });
    }

    render() {
        if (!this.state.error) return this.props.children;
        return (
            <div role="alert" className="flex flex-col items-center gap-4 py-24 px-4 text-center">
                <p className="text-lg font-bold text-ink">화면을 보여주는 중에 문제가 생겼어요</p>
                <p className="text-sm text-muted">잠시 후 다시 시도해 주세요.</p>
                <div className="flex gap-2">
                    <button
                        type="button"
                        className="h-10 px-5 rounded-lg border border-line text-sm cursor-pointer"
                        onClick={() => window.location.reload()}
                    >
                        새로고침
                    </button>
                    <a href="/" className="h-10 px-5 rounded-lg bg-primary text-white text-sm font-bold flex items-center">
                        홈으로
                    </a>
                </div>
            </div>
        );
    }
}
