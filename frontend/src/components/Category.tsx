import { useState } from "react";
import { ChevronDown } from "lucide-react";
import { useNavigate } from "react-router-dom";


     const categories = [
        { id:1, title: "전체" },
        { id:2, title: "캐릭터 굿즈" },
        { id:3, title: "피규어" },
        { id:4, title: "봉제인형" },
    ];
    const menuCategories = [
        { title: "카테고리", items:["캐릭터 굿즈", "피규어", "봉제인형"]},
        { title: "상태", items:["신상", "중고", "단종"]},
        { title: "배송지", items:["국내 일반", "제주·도서산간"]},
    ];
    export default function Category() {
        const [selected, setSelected] = useState<number | null>(null);
        const [open, setOpen] = useState(false);
        const navigate = useNavigate();

        const handleClick = (id: number) => {
            setSelected(id);
            setOpen(id === 1 ? !open : false);
            if (id !== 1) navigate("/products");
        };
    return ( 
        <div className="relative">
        <div className="flex flex-row items-center justify-start gap-4 px-10 py-2 text-sm text-ink border-b border-line">
            {categories.map(({id, title}) => (
              <button
                key={id}
                onClick={() => handleClick(id)}
                className={`flex items-center gap-3 py-2 rounded-full ${selected === id ?
                     "text-blue-600" : "text-gray-700"}`}>
                {title}
                {id === 1 && open &&<ChevronDown size={12} />}
                </button>
            ))}
        </div>

        {open && (
            <div className="absolute top-full left-0 z-50 bg-white flex flex-row items-start justify-start ml-5 gap-2 px-3 py-5 text-xs text-ink w-fit rounded-xl border border-line shadow-primary/20 shadow-md">
                {menuCategories.map(({title, items}) => (
                    <div key={title} className="flex flex-col gap-3 items-center text-xs text-muted text-ink">
                        <p className="font-bold">{title}</p>
                        {items.map((item) => (
                            <button 
                            key={item}
                            onClick={() => {
                                setOpen(false);
                                navigate("/products");
                            }}
                            className="justify-start gap-3 px-10 py-0.5 rounded-full">
                            {item}
                        </button>
                        ))}
                    </div>
                ))}
            </div>
        )}
        </div>
        )}