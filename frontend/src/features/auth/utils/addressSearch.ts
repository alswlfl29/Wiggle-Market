import type { AddressSearchResultItem, SelectedAddress } from '../types';
import { extractSelectedRegionFromAddress } from './returnTo';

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

export interface OpenKakaoPostcodeOptions {
  popupTitle?: string;
  requirePostalCode?: boolean;
  onSelect: (address: SelectedAddress) => void;
  onError?: (message: string) => void;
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

function launchKakaoPostcodePopup(
  Postcode: KakaoPostcodeConstructor,
  options: OpenKakaoPostcodeOptions,
): void {
  new Postcode({
    oncomplete(data: KakaoPostcodeData) {
      const mapped = mapKakaoPostcodeToAddressItem(data);
      const region = extractSelectedRegionFromAddress(mapped);
      if (!region) {
        options.onError?.(
          '선택한 주소에서 활동지역 정보를 확인할 수 없어요. 다른 주소를 선택해 주세요.',
        );
        return;
      }
      if (options.requirePostalCode && (!mapped.roadAddress || !/^\d{5}$/.test(mapped.zonecode))) {
        options.onError?.('도로명 주소와 우편번호가 있는 검색 결과를 선택해 주세요.');
        return;
      }
      options.onSelect({
        ...region,
        postalCode: mapped.zonecode,
        roadAddress: mapped.roadAddress,
      });
    },
  }).open(options.popupTitle ? { popupTitle: options.popupTitle } : undefined);
}

export async function openKakaoPostcodePopup(options: OpenKakaoPostcodeOptions): Promise<void> {
  const existing = getKakaoPostcodeConstructor();
  if (existing) {
    launchKakaoPostcodePopup(existing, options);
    return;
  }

  try {
    const Postcode = await loadKakaoPostcodeScript();
    launchKakaoPostcodePopup(Postcode, options);
  } catch {
    options.onError?.(
      '카카오 주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.',
    );
  }
}
