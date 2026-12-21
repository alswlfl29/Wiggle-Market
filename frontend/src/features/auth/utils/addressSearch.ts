import type { AddressSearchResultItem } from '../types';

export interface KakaoPostcodeData {
  roadAddress?: string;
  jibunAddress?: string;
  autoJibunAddress?: string;
  zonecode?: string;
  sido?: string;
  sigungu?: string;
  bname?: string;
  bcode?: string;
  sigunguCode?: string;
}

declare global {
  interface Window {
    daum?: {
      Postcode: new (options: {
        oncomplete: (data: KakaoPostcodeData) => void;
        onclose?: (state: string) => void;
        width?: string | number;
        height?: string | number;
      }) => {
        open: () => void;
        embed: (element: HTMLElement) => void;
      };
    };
  }
}

const BUILTIN_ADDRESS_DIRECTORY: readonly AddressSearchResultItem[] = [
  {
    id: 'addr-1168010100-1',
    roadAddress: '서울특별시 강남구 테헤란로 212',
    jibunAddress: '서울특별시 강남구 역삼동 718-5',
    zonecode: '06220',
    sido: '서울특별시',
    sigungu: '강남구',
    bname: '역삼동',
    bcode: '1168010100',
    sigunguCode: '11680',
  },
  {
    id: 'addr-1168010100-2',
    roadAddress: '서울특별시 강남구 테헤란로 212길',
    jibunAddress: '서울특별시 강남구 역삼동',
    zonecode: '06221',
    sido: '서울특별시',
    sigungu: '강남구',
    bname: '역삼동',
    bcode: '1168010100',
    sigunguCode: '11680',
  },
  {
    id: 'addr-1168010500-1',
    roadAddress: '서울특별시 강남구 영동대로 513',
    jibunAddress: '서울특별시 강남구 삼성동 159',
    zonecode: '06164',
    sido: '서울특별시',
    sigungu: '강남구',
    bname: '삼성동',
    bcode: '1168010500',
    sigunguCode: '11680',
  },
  {
    id: 'addr-1165010800-1',
    roadAddress: '서울특별시 서초구 서초대로 396',
    jibunAddress: '서울특별시 서초구 서초동 1318-2',
    zonecode: '06619',
    sido: '서울특별시',
    sigungu: '서초구',
    bname: '서초동',
    bcode: '1165010800',
    sigunguCode: '11650',
  },
  {
    id: 'addr-1171010100-1',
    roadAddress: '서울특별시 송파구 올림픽로 300',
    jibunAddress: '서울특별시 송파구 신천동 29',
    zonecode: '05551',
    sido: '서울특별시',
    sigungu: '송파구',
    bname: '신천동',
    bcode: '1171010100',
    sigunguCode: '11710',
  },
  {
    id: 'addr-1144012000-1',
    roadAddress: '서울특별시 마포구 양화로 160',
    jibunAddress: '서울특별시 마포구 동교동 165-4',
    zonecode: '04050',
    sido: '서울특별시',
    sigungu: '마포구',
    bname: '동교동',
    bcode: '1144012000',
    sigunguCode: '11440',
  },
  {
    id: 'addr-4113510900-1',
    roadAddress: '경기도 성남시 분당구 판교역로 166',
    jibunAddress: '경기도 성남시 분당구 백현동 532',
    zonecode: '13529',
    sido: '경기도',
    sigungu: '성남시 분당구',
    bname: '백현동',
    bcode: '4113510900',
    sigunguCode: '41135',
  },
  {
    id: 'addr-36110-1',
    roadAddress: '세종특별자치시 한누리대로 2130',
    jibunAddress: '세종특별자치시 보람동 626-5',
    zonecode: '30151',
    sido: '세종특별자치시',
    sigungu: '세종특별자치시',
    bname: '',
    bcode: '',
    sigunguCode: '36110',
  },
];

export type AddressSearchProvider = (query: string) => Promise<AddressSearchResultItem[]>;

export function defaultAddressSearchProvider(query: string): Promise<AddressSearchResultItem[]> {
  const normalized = query.trim().toLowerCase();
  if (!normalized) {
    return Promise.resolve([]);
  }

  const tokens = normalized.split(/\s+/).filter(Boolean);
  const matches = BUILTIN_ADDRESS_DIRECTORY.filter((item) => {
    const haystack = [
      item.roadAddress,
      item.jibunAddress,
      item.zonecode,
      item.sido,
      item.sigungu,
      item.bname,
    ]
      .join(' ')
      .toLowerCase();
    return tokens.every((token) => haystack.includes(token));
  });

  return Promise.resolve(matches);
}

export function isKakaoPostcodeAvailable(): boolean {
  return typeof window !== 'undefined' && Boolean(window.daum?.Postcode);
}

export function mapKakaoPostcodeToAddressItem(data: KakaoPostcodeData): AddressSearchResultItem {
  const roadAddress = (data.roadAddress || '').trim();
  const jibunAddress = (data.jibunAddress || data.autoJibunAddress || '').trim();
  const bcode = (data.bcode || '').trim();
  const sigunguCode = (data.sigunguCode || '').trim();
  return {
    id: `kakao-${bcode || sigunguCode || Date.now()}`,
    roadAddress: roadAddress || jibunAddress,
    jibunAddress,
    zonecode: (data.zonecode || '').trim(),
    sido: (data.sido || '').trim(),
    sigungu: (data.sigungu || '').trim(),
    bname: (data.bname || '').trim(),
    bcode,
    sigunguCode,
  };
}
