import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  KAKAO_POSTCODE_SCRIPT_URL,
  openKakaoPostcodePopup,
  type KakaoPostcodeData,
  type KakaoPostcodeOptions,
} from './addressSearch';

function stubPopupPostcode(sample: KakaoPostcodeData, namespace: 'kakao' | 'daum' = 'kakao') {
  let lastOptions: KakaoPostcodeOptions | null = null;
  const openSpy = vi.fn(() => {
    lastOptions?.oncomplete(sample);
  });

  class MockPostcode {
    constructor(options: KakaoPostcodeOptions) {
      lastOptions = options;
    }
    open = openSpy;
    embed = vi.fn();
  }

  if (namespace === 'kakao') {
    window.kakao = { Postcode: MockPostcode };
  } else {
    window.daum = { Postcode: MockPostcode };
  }

  return { openSpy };
}

describe('openKakaoPostcodePopup', () => {
  afterEach(() => {
    delete window.kakao;
    delete window.daum;
    document
      .querySelectorAll(`script[src="${KAKAO_POSTCODE_SCRIPT_URL}"]`)
      .forEach((node) => node.remove());
    vi.restoreAllMocks();
  });

  it('opens window.kakao.Postcode immediately and returns mapped region and road address', async () => {
    const { openSpy } = stubPopupPostcode({
      roadAddress: '서울특별시 강남구 테헤란로 212',
      jibunAddress: '서울특별시 강남구 역삼동 718-5',
      zonecode: '06220',
      sido: '서울특별시',
      sigungu: '강남구',
      bname: '역삼동',
      bcode: '1168010100',
      sigunguCode: '11680',
    });

    const onSelect = vi.fn();
    const onError = vi.fn();

    await openKakaoPostcodePopup({
      popupTitle: '활동지역 검색',
      onSelect,
      onError,
    });

    expect(openSpy).toHaveBeenCalledWith({ popupTitle: '활동지역 검색' });
    expect(onError).not.toHaveBeenCalled();
    expect(onSelect).toHaveBeenCalledWith({
      regionCode: '1168010100',
      regionLevel: 'DONG',
      displayName: '서울특별시 강남구 역삼동',
      sido: '서울특별시',
      sigungu: '강남구',
      dong: '역삼동',
      postalCode: '06220',
      roadAddress: '서울특별시 강남구 테헤란로 212',
    });
  });

  it('supports legacy window.daum.Postcode fallback', async () => {
    stubPopupPostcode(
      {
        roadAddress: '세종특별자치시 한누리대로 2130',
        zonecode: '30151',
        sido: '세종특별자치시',
        sigungu: '세종특별자치시',
        bname: '',
        bcode: '',
        sigunguCode: '36110',
      },
      'daum',
    );

    const onSelect = vi.fn();
    await openKakaoPostcodePopup({ onSelect });

    expect(onSelect).toHaveBeenCalledWith({
      regionCode: '36110',
      regionLevel: 'SIGUNGU',
      displayName: '세종특별자치시 세종특별자치시',
      sido: '세종특별자치시',
      sigungu: '세종특별자치시',
      postalCode: '30151',
      roadAddress: '세종특별자치시 한누리대로 2130',
    });
  });

  it('reports error when postal code is required but missing', async () => {
    stubPopupPostcode({
      roadAddress: '서울특별시 강남구 테헤란로 212',
      zonecode: '',
      sido: '서울특별시',
      sigungu: '강남구',
      bname: '역삼동',
      bcode: '1168010100',
      sigunguCode: '11680',
    });

    const onSelect = vi.fn();
    const onError = vi.fn();
    await openKakaoPostcodePopup({ requirePostalCode: true, onSelect, onError });

    expect(onSelect).not.toHaveBeenCalled();
    expect(onError).toHaveBeenCalledWith(
      '도로명 주소와 우편번호가 있는 검색 결과를 선택해 주세요.',
    );
  });

  it('loads Kakao Postcode script dynamically and recovers after a load failure', async () => {
    const onSelect = vi.fn();
    const onError = vi.fn();

    const firstAttempt = openKakaoPostcodePopup({ onSelect, onError });
    const firstScript = document.querySelector<HTMLScriptElement>(
      `script[src="${KAKAO_POSTCODE_SCRIPT_URL}"]`,
    );
    expect(firstScript).not.toBeNull();
    firstScript?.onerror?.(new Event('error'));
    await firstAttempt;

    expect(onError).toHaveBeenCalledWith(
      '카카오 주소 검색을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요.',
    );

    const secondAttempt = openKakaoPostcodePopup({ onSelect, onError });
    const retryScript = document.querySelector<HTMLScriptElement>(
      `script[src="${KAKAO_POSTCODE_SCRIPT_URL}"]`,
    );
    expect(retryScript).not.toBeNull();

    stubPopupPostcode({
      roadAddress: '경기도 성남시 분당구 판교역로 166',
      zonecode: '13529',
      sido: '경기도',
      sigungu: '성남시 분당구',
      bname: '백현동',
      bcode: '4113510900',
      sigunguCode: '41135',
    });
    retryScript?.onload?.(new Event('load'));
    await secondAttempt;

    expect(onSelect).toHaveBeenCalledWith(
      expect.objectContaining({
        regionCode: '4113510900',
        displayName: '경기도 성남시 분당구 백현동',
      }),
    );
  });
});
