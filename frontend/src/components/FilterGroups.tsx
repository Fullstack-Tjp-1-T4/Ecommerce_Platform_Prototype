import type { FilterGroup } from "./filterOptions";
import type { FilterDraft } from "./useFilterGroups";

// 그룹별 칩 (같은 param 안에서는 하나만 선택, 다시 누르면 해제)
export function FilterGroupList({
    groups,
    draft,
    onToggle,
}: {
    groups: FilterGroup[];
    draft: FilterDraft;
    onToggle: (param: string, value: string) => void;
}) {
    return (
        <div className="filter-panel-groups">
            {groups.map(({ title, options, pending }) => (
                <div key={title} className="filter-panel-group">
                    <p className="filter-panel-title">
                        {title}
                        {pending && <span className="filter-panel-pending">준비 중</span>}
                    </p>
                    <div className="filter-panel-options">
                        {options.map((o) => {
                            const active = draft[o.param] === o.value;
                            return (
                                <button
                                    key={`${o.param}-${o.value}`}
                                    type="button"
                                    disabled={pending}
                                    aria-pressed={active}
                                    onClick={() => onToggle(o.param, o.value)}
                                    className={`filter-chip ${active ? "active" : ""}`}
                                >
                                    {o.label}
                                </button>
                            );
                        })}
                    </div>
                </div>
            ))}
        </div>
    );
}
