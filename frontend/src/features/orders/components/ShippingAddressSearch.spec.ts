import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { KakaoPostcodeData, KakaoPostcodeOptions } from '../../auth/utils/addressSearch';
import ShippingAddressSearch from './ShippingAddressSearch.vue';

let lastOptions: KakaoPostcodeOptions | null = null;
const embedMock = vi.fn();

const loadScriptMock = vi.hoisted(() => vi.fn());
vi.mock('../../auth/utils/addressSearch', () => ({
  loadKakaoPostcodeScript: loadScriptMock,
}));

class FakePostcode {
  constructor(options: KakaoPostcodeOptions) {
    lastOptions = options;
  }
  embed = embedMock;
  open = vi.fn();
}

describe('ShippingAddressSearch', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    lastOptions = null;
    loadScriptMock.mockResolvedValue(FakePostcode);
  });

  afterEach(() => {
    document.body.innerHTML = '';
  });

  it('mounts kakao postcode in a top-level responsive layer and emits selected road address', async () => {
    const wrapper = mount(ShippingAddressSearch, {
      props: { open: true },
      attachTo: document.body,
    });
    await flushPromises();

    const layer = document.body.querySelector('[data-testid="shipping-search-sheet"]');
    expect(layer).not.toBeNull();
    expect(layer?.getAttribute('role')).toBe('dialog');
    expect(layer?.getAttribute('aria-modal')).toBe('true');
    expect(document.body.querySelector('[data-testid="shipping-search-popup"]')).toBeNull();
    expect(embedMock).toHaveBeenCalledTimes(1);
    expect(embedMock.mock.calls[0]?.[1]).toEqual({ autoClose: false });

    const invalidData: KakaoPostcodeData = { roadAddress: '', zonecode: '123' };
    lastOptions?.oncomplete(invalidData);
    await flushPromises();
    expect(document.body.textContent).toContain('도로명 주소가 있는 검색 결과를 선택해 주세요.');
    expect(wrapper.emitted('select')).toBeUndefined();

    const validData: KakaoPostcodeData = {
      roadAddress: '서울 강남구 테헤란로 212',
      zonecode: '06220',
    };
    lastOptions?.oncomplete(validData);
    await flushPromises();

    expect(wrapper.emitted('select')?.[0]).toEqual([
      { road_address: '서울 강남구 테헤란로 212', postal_code: '06220' },
    ]);
    expect(wrapper.emitted('update:open')?.at(-1)).toEqual([false]);
    wrapper.unmount();
  });

  it('closes when pressing Escape or clicking the close button', async () => {
    const escapeWrapper = mount(ShippingAddressSearch, {
      props: { open: true },
      attachTo: document.body,
    });
    await flushPromises();

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await flushPromises();
    expect(escapeWrapper.emitted('update:open')?.[0]).toEqual([false]);
    escapeWrapper.unmount();

    const buttonWrapper = mount(ShippingAddressSearch, {
      props: { open: true },
      attachTo: document.body,
    });
    await flushPromises();

    const closeButton = document.body.querySelector<HTMLButtonElement>(
      'button[aria-label="도로명 주소 검색 닫기"]',
    );
    expect(closeButton).not.toBeNull();
    closeButton?.click();
    await flushPromises();
    expect(buttonWrapper.emitted('update:open')?.[0]).toEqual([false]);
    buttonWrapper.unmount();
  });
});
