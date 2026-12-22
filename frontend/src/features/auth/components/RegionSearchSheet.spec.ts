import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { KakaoPostcodeData, KakaoPostcodeOptions } from '../utils/addressSearch';
import { KAKAO_POSTCODE_SCRIPT_URL } from '../utils/addressSearch';
import RegionSearchSheet from './RegionSearchSheet.vue';

function stubKakaoPostcode(sample: KakaoPostcodeData, namespace: 'kakao' | 'daum' = 'kakao') {
  const embedSpy = vi.fn((host: HTMLElement) => {
    const button = document.createElement('button');
    button.type = 'button';
    button.dataset.testid = 'mock-kakao-select';
    button.textContent = sample.roadAddress || '주소 선택';
    button.addEventListener('click', () => {
      lastOptions?.oncomplete(sample);
    });
    host.append(button);
  });

  const openSpy = vi.fn(() => {
    lastOptions?.oncomplete(sample);
  });

  let lastOptions: KakaoPostcodeOptions | null = null;
  class MockPostcode {
    constructor(options: KakaoPostcodeOptions) {
      lastOptions = options;
    }
    open = openSpy;
    embed = embedSpy;
  }

  if (namespace === 'kakao') {
    window.kakao = { Postcode: MockPostcode };
  } else {
    window.daum = { Postcode: MockPostcode };
  }

  return { embedSpy, openSpy };
}

describe('RegionSearchSheet (Kakao Postcode)', () => {
  afterEach(() => {
    delete window.kakao;
    delete window.daum;
    document
      .querySelectorAll(`script[src="${KAKAO_POSTCODE_SCRIPT_URL}"]`)
      .forEach((node) => node.remove());
    vi.restoreAllMocks();
  });

  it('embeds window.kakao.Postcode on open and emits select and selectAddress on completion', async () => {
    const { embedSpy } = stubKakaoPostcode({
      roadAddress: '서울특별시 강남구 테헤란로 212',
      jibunAddress: '서울특별시 강남구 역삼동 718-5',
      zonecode: '06220',
      sido: '서울특별시',
      sigungu: '강남구',
      bname: '역삼동',
      bcode: '1168010100',
      sigunguCode: '11680',
    });

    const wrapper = mount(RegionSearchSheet, {
      props: { open: true },
      global: { stubs: { Teleport: true } },
    });

    await flushPromises();
    expect(embedSpy).toHaveBeenCalledTimes(1);

    await wrapper.get('[data-testid="mock-kakao-select"]').trigger('click');
    await flushPromises();

    expect(wrapper.emitted('select')?.[0]).toEqual([
      {
        regionCode: '1168010100',
        regionLevel: 'DONG',
        displayName: '서울특별시 강남구 역삼동',
        sido: '서울특별시',
        sigungu: '강남구',
        dong: '역삼동',
      },
    ]);
    expect(wrapper.emitted('selectAddress')?.[0]).toEqual([
      {
        regionCode: '1168010100',
        regionLevel: 'DONG',
        displayName: '서울특별시 강남구 역삼동',
        sido: '서울특별시',
        sigungu: '강남구',
        dong: '역삼동',
        postalCode: '06220',
        roadAddress: '서울특별시 강남구 테헤란로 212',
      },
    ]);
    expect(wrapper.emitted('update:open')?.[0]).toEqual([false]);
  });

  it('supports legacy window.daum.Postcode fallback', async () => {
    stubKakaoPostcode(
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

    const wrapper = mount(RegionSearchSheet, {
      props: { open: true },
      global: { stubs: { Teleport: true } },
    });

    await flushPromises();
    await wrapper.get('[data-testid="mock-kakao-select"]').trigger('click');

    expect(wrapper.emitted('select')?.[0]).toEqual([
      {
        regionCode: '36110',
        regionLevel: 'SIGUNGU',
        displayName: '세종특별자치시 세종특별자치시',
        sido: '세종특별자치시',
        sigungu: '세종특별자치시',
      },
    ]);
  });

  it('shows an error when selected address lacks region codes or required postal code', async () => {
    stubKakaoPostcode({
      roadAddress: '서울특별시 강남구 테헤란로 212',
      zonecode: '',
      sido: '서울특별시',
      sigungu: '강남구',
      bname: '역삼동',
      bcode: '1168010100',
      sigunguCode: '11680',
    });

    const wrapper = mount(RegionSearchSheet, {
      props: { open: true, requirePostalCode: true },
      global: { stubs: { Teleport: true } },
    });

    await flushPromises();
    await wrapper.get('[data-testid="mock-kakao-select"]').trigger('click');

    expect(wrapper.get('[data-testid="region-search-error"]').text()).toContain(
      '도로명 주소와 우편번호가 있는 검색 결과를 선택해 주세요.',
    );
    expect(wrapper.emitted('selectAddress')).toBeUndefined();
  });

  it('loads Kakao Postcode script dynamically and allows retry after script load failure', async () => {
    const wrapper = mount(RegionSearchSheet, {
      props: { open: true },
      global: { stubs: { Teleport: true } },
    });

    await flushPromises();
    const firstScript = document.querySelector<HTMLScriptElement>(
      `script[src="${KAKAO_POSTCODE_SCRIPT_URL}"]`,
    );
    expect(firstScript).not.toBeNull();

    firstScript?.onerror?.(new Event('error'));
    await flushPromises();

    expect(wrapper.find('[data-testid="region-search-error"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="region-search-retry"]').exists()).toBe(true);

    // Retry succeeds once Kakao script defines window.kakao.Postcode
    await wrapper.get('[data-testid="region-search-retry"]').trigger('click');
    await flushPromises();
    const retryScript = document.querySelector<HTMLScriptElement>(
      `script[src="${KAKAO_POSTCODE_SCRIPT_URL}"]`,
    );
    expect(retryScript).not.toBeNull();

    stubKakaoPostcode({
      roadAddress: '경기도 성남시 분당구 판교역로 166',
      zonecode: '13529',
      sido: '경기도',
      sigungu: '성남시 분당구',
      bname: '백현동',
      bcode: '4113510900',
      sigunguCode: '41135',
    });
    retryScript?.onload?.(new Event('load'));
    await flushPromises();

    expect(wrapper.find('[data-testid="region-search-error"]').exists()).toBe(false);
    await wrapper.get('[data-testid="mock-kakao-select"]').trigger('click');
    expect(wrapper.emitted('select')?.[0]).toEqual([
      {
        regionCode: '4113510900',
        regionLevel: 'DONG',
        displayName: '경기도 성남시 분당구 백현동',
        sido: '경기도',
        sigungu: '성남시 분당구',
        dong: '백현동',
      },
    ]);
  });

  it('opens Kakao Postcode popup when popup fallback button is clicked', async () => {
    const { openSpy } = stubKakaoPostcode({
      roadAddress: '서울특별시 서초구 서초대로 396',
      zonecode: '06619',
      sido: '서울특별시',
      sigungu: '서초구',
      bname: '서초동',
      bcode: '1165010800',
      sigunguCode: '11650',
    });

    const wrapper = mount(RegionSearchSheet, {
      props: { open: true },
      global: { stubs: { Teleport: true } },
    });

    await flushPromises();
    await wrapper.get('[data-testid="region-search-popup"]').trigger('click');
    await flushPromises();

    expect(openSpy).toHaveBeenCalledTimes(1);
    expect(wrapper.emitted('select')?.[0]).toEqual([
      {
        regionCode: '1165010800',
        regionLevel: 'DONG',
        displayName: '서울특별시 서초구 서초동',
        sido: '서울특별시',
        sigungu: '서초구',
        dong: '서초동',
      },
    ]);
    expect(wrapper.emitted('update:open')?.[0]).toEqual([false]);
  });
});
