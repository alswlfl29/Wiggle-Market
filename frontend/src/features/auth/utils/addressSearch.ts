import type { AddressSearchResultItem } from '../types';

export const KAKAO_POSTCODE_SCRIPT_URL =
  'https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js';

export interface KakaoPostcodeData {
  address?: string;
  roadAddress?: string;
  autoRoadAddress?: string;
  jibunAddress?: string;
  autoJibunAddress?: string;
  userSelectedType?: 'R' | 'J' | string;
  zonecode?: string;
  sido?: string;
  sigungu?: string;
  bname?: string;
  bname1?: string;
  bcode?: string;
  sigunguCode?: string;
  buildingName?: string;
  apartment?: 'Y' | 'N' | string;
}

export interface KakaoPostcodeOptions {
  oncomplete: (data: KakaoPostcodeData) => void;
  onclose?: (state: string) => void;
  onresize?: (size: { width: number; height: number }) => void;
  width?: string | number;
  height?: string | number;
}

export interface KakaoPostcodeInstance {
  open: (options?: { q?: string; popupTitle?: string; autoClose?: boolean }) => void;
  embed: (element: HTMLElement, options?: { q?: string; autoClose?: boolean }) => void;
}

export type KakaoPostcodeConstructor = new (options: KakaoPostcodeOptions) => KakaoPostcodeInstance;

export interface KakaoPostcodeNamespace {
  Postcode: KakaoPostcodeConstructor;
}

declare global {
  interface Window {
    kakao?: KakaoPostcodeNamespace;
    daum?: KakaoPostcodeNamespace;
  }
}

let pendingScriptLoad: Promise<KakaoPostcodeConstructor> | null = null;

export function getKakaoPostcodeConstructor(): KakaoPostcodeConstructor | null {
  if (typeof window === 'undefined') {
    return null;
  }
  if (typeof window.kakao?.Postcode === 'function') {
    return window.kakao.Postcode;
  }
  if (typeof window.daum?.Postcode === 'function') {
    return window.daum.Postcode;
  }
  return null;
}

export function isKakaoPostcodeAvailable(): boolean {
  return getKakaoPostcodeConstructor() !== null;
}

export function loadKakaoPostcodeScript(timeoutMs = 15000): Promise<KakaoPostcodeConstructor> {
  const existing = getKakaoPostcodeConstructor();
  if (existing) {
    return Promise.resolve(existing);
  }

  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return Promise.reject(new Error('KAKAO_POSTCODE_UNAVAILABLE'));
  }

  if (pendingScriptLoad) {
    return pendingScriptLoad;
  }

  pendingScriptLoad = new Promise<KakaoPostcodeConstructor>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = KAKAO_POSTCODE_SCRIPT_URL;
    script.async = true;

    const cleanup = () => {
      pendingScriptLoad = null;
    };

    const timer = window.setTimeout(() => {
      script.remove();
      cleanup();
      reject(new Error('KAKAO_POSTCODE_TIMEOUT'));
    }, timeoutMs);

    script.onload = () => {
      window.clearTimeout(timer);
      const constructor = getKakaoPostcodeConstructor();
      cleanup();
      if (constructor) {
        resolve(constructor);
      } else {
        script.remove();
        reject(new Error('KAKAO_POSTCODE_UNAVAILABLE'));
      }
    };

    script.onerror = () => {
      window.clearTimeout(timer);
      script.remove();
      cleanup();
      reject(new Error('KAKAO_POSTCODE_LOAD_FAILED'));
    };

    document.head.append(script);
  });

  return pendingScriptLoad;
}

export function mapKakaoPostcodeToAddressItem(data: KakaoPostcodeData): AddressSearchResultItem {
  const roadAddress = (data.roadAddress || data.autoRoadAddress || '').trim();
  const jibunAddress = (data.jibunAddress || data.autoJibunAddress || '').trim();
  const fallbackAddress = (data.address || '').trim();
  const bcode = (data.bcode || '').trim();
  const sigunguCode = (data.sigunguCode || '').trim();

  return {
    id: `kakao-${bcode || sigunguCode || Date.now()}`,
    roadAddress: roadAddress || fallbackAddress || jibunAddress,
    jibunAddress,
    zonecode: (data.zonecode || '').trim(),
    sido: (data.sido || '').trim(),
    sigungu: (data.sigungu || '').trim(),
    bname: (data.bname || '').trim(),
    bcode,
    sigunguCode,
  };
}
