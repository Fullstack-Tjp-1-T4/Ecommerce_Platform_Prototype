import { useEffect, useRef, useState } from 'react';
import { X } from 'lucide-react';
import './AddressSearchDialog.css';

// 주소 검색 창 (다음 우편번호 서비스: 무료, 키 필요 없음)
//   https://postcode.map.daum.net/guide
const SCRIPT_URL = 'https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js';

export type SelectedAddress = { zipCode: string; address: string };

// 검색 결과 중 쓰는 값만
type PostcodeResult = {
  zonecode: string; // 우편번호 5자리
  userSelectedType: 'R' | 'J'; // R: 도로명, J: 지번
  roadAddress: string;
  jibunAddress: string;
  buildingName: string;
};

type PostcodeApi = {
  Postcode: new (options: {
    oncomplete: (data: PostcodeResult) => void;
    width: string;
    height: string;
  }) => { embed: (element: HTMLElement) => void };
};

const postcodeApi = () => (window as Window & { kakao?: Partial<PostcodeApi> }).kakao;

// 처음 열 때 한 번만 불러옴 (실패하면 다음에 열 때 다시 시도)
let loading: Promise<void> | null = null;
function loadPostcode(): Promise<void> {
  if (postcodeApi()?.Postcode) return Promise.resolve();
  loading ??= new Promise<void>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = SCRIPT_URL;
    script.async = true;
    script.onload = () => resolve();
    script.onerror = () => {
      script.remove();
      loading = null;
      reject(new Error('주소 검색을 불러오지 못함'));
    };
    document.head.appendChild(script);
  });
  return loading;
}

type Props = {
  onSelect: (selected: SelectedAddress) => void;
  onClose: () => void;
  onLoadError: () => void; // 검색을 못 불러옴 → 직접 입력하게 함
};

export default function AddressSearchDialog({ onSelect, onClose, onLoadError }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const boxRef = useRef<HTMLDivElement>(null);
  const [ready, setReady] = useState(false);

  // 검색 창은 한 번만 만들고, 콜백은 항상 최신 것을 씀
  const callbacks = useRef({ onSelect, onLoadError });
  useEffect(() => {
    callbacks.current = { onSelect, onLoadError };
  });

  useEffect(() => {
    const dialog = dialogRef.current;
    const box = boxRef.current;
    if (!dialog || !box) return;
    let cancelled = false;
    dialog.showModal();

    loadPostcode()
      .then(() => {
        if (cancelled) return;
        const Postcode = postcodeApi()?.Postcode;
        if (!Postcode) throw new Error('주소 검색을 쓸 수 없음');
        new Postcode({
          width: '100%',
          height: '100%',
          oncomplete: (data) => {
            const road = data.userSelectedType === 'R';
            const base = road ? data.roadAddress : data.jibunAddress;
            const building = road && data.buildingName ? ` (${data.buildingName})` : '';
            callbacks.current.onSelect({ zipCode: data.zonecode, address: base + building });
          },
        }).embed(box);
        setReady(true);
      })
      .catch(() => {
        if (!cancelled) callbacks.current.onLoadError();
      });

    return () => {
      cancelled = true;
      box.replaceChildren();
      dialog.close();
    };
  }, []);

  return (
    <dialog
      ref={dialogRef}
      className="address-dialog"
      aria-label="주소 검색"
      onCancel={(e) => {
        e.preventDefault(); // Esc: 화면 상태로 닫음
        onClose();
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose(); // 바깥 어두운 곳
      }}
    >
      <div className="address-dialog-panel">
        <div className="address-dialog-head">
          <h2>주소 검색</h2>
          <button type="button" aria-label="닫기" onClick={onClose}>
            <X size={20} />
          </button>
        </div>
        {!ready && <p className="address-dialog-loading">주소 검색을 불러오는 중이에요...</p>}
        <div ref={boxRef} className="address-dialog-body" />
      </div>
    </dialog>
  );
}
