import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter, RouterView } from 'vue-router';
import SellerProfileView from './SellerProfileView.vue';
import type { SellerSelfProfile } from '../features/seller/types';
import { ApiError } from '../types/apiError';

const fetchProfileMock = vi.fn();
const updateProfileMock = vi.fn();
const fetchMyProfileMock = vi.fn();

vi.mock('../features/seller/api/sellerProfileApi', () => ({
  fetchMySellerProfile: (...args: unknown[]) => fetchProfileMock(...args),
  updateMySellerProfile: (...args: unknown[]) => updateProfileMock(...args),
}));

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: (...args: unknown[]) => fetchMyProfileMock(...args),
  logoutAuth: vi.fn(() => Promise.resolve()),
}));

vi.mock('../features/auth/utils/addressSearch', () => ({
  loadKakaoPostcodeScript: vi.fn(() => Promise.resolve()),
}));

const RegionSearchSheetStub = {
  name: 'RegionSearchSheet',
  props: ['open', 'sheetTitle', 'requirePostalCode'],
  emits: ['update:open', 'selectAddress'],
  template: `
    <div v-if="open" data-testid="mock-address-sheet">
      <button
        type="button"
        data-testid="mock-select-address"
        @click="$emit('selectAddress', {
          postalCode: '13494',
          roadAddress: '경기도 성남시 분당구 판교역로 235',
          regionCode: '4113510900',
          regionLevel: 'DONG',
          displayName: '경기도 성남시 분당구 삼평동'
        }); $emit('update:open', false)"
      >
        주소 선택
      </button>
      <button
        type="button"
        data-testid="mock-cancel-address"
        @click="$emit('update:open', false)"
      >
        닫기
      </button>
    </div>
  `,
};

const sampleProfile: SellerSelfProfile = {
  id: '20',
  display_name: '꼬물 장난감 상점',
  introduction: '안전한 육아용품을 판매합니다.',
  customer_phone: '01012345678',
  store_url: 'https://store.example.com',
  legal_name: '김꼬물',
  birth_date_masked: '1990-**-**',
  postal_code: '06134',
  road_address: '서울특별시 강남구 테헤란로 100',
  detail_address: '101동 202호',
  created_at: '2026-12-19T00:00:00Z',
  updated_at: '2026-12-20T03:30:00Z',
};

async function mountScreen() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/seller/profile', component: SellerProfileView },
      { path: '/seller', component: { template: '<div>판매글 관리</div>' } },
      { path: '/seller/orders', component: { template: '<div>주문 관리</div>' } },
      { path: '/seller/questions', component: { template: '<div>Q&A 관리</div>' } },
      { path: '/seller/login', component: { template: '<div>업체 로그인</div>' } },
      { path: '/', component: { template: '<div>홈</div>' } },
    ],
  });

  await router.push('/seller/profile');
  await router.isReady();

  const wrapper = mount(RouterView, {
    global: {
      plugins: [router],
      stubs: {
        RegionSearchSheet: RegionSearchSheetStub,
        Teleport: true,
      },
    },
  });
  await flushPromises();
  return { wrapper, router };
}

beforeEach(() => {
  vi.clearAllMocks();
  fetchProfileMock.mockResolvedValue({ ...sampleProfile });
  updateProfileMock.mockImplementation(async (payload) => ({
    ...sampleProfile,
    ...payload,
    birth_date_masked:
      payload.birth_date === undefined
        ? sampleProfile.birth_date_masked
        : payload.birth_date === null
          ? null
          : `${payload.birth_date.slice(0, 4)}-**-**`,
    updated_at: '2026-12-22T06:00:00Z',
  }));
});

describe('SellerProfileView', () => {
  it('renders public store vs private seller sections, masked birth_date, and active selling status without restriction labels', async () => {
    const { wrapper } = await mountScreen();

    expect(fetchProfileMock).toHaveBeenCalledTimes(1);
    expect(wrapper.get('[data-testid="seller-status-card"]').text()).toContain('판매 활동 가능');
    expect(wrapper.text()).not.toContain('가입 대기');
    expect(wrapper.text()).not.toContain('판매 금지');
    expect(wrapper.text()).not.toContain('확인 완료 지정');

    expect(wrapper.get('[data-testid="seller-public-section"]').text()).toContain(
      '공개 스토어 정보',
    );
    expect(wrapper.get('[data-testid="seller-private-section"]').text()).toContain(
      '판매자 등록 정보',
    );
    expect(wrapper.get('[data-testid="seller-birth-date-masked"]').text()).toBe('1990-**-**');

    // 마스킹 값은 편집 입력창에 기본값으로 채워지지 않는다.
    expect(wrapper.find('[data-testid="seller-birth-date-input"]').exists()).toBe(false);

    wrapper.unmount();
  });

  it('keeps existing info without calling PATCH when submitted with no changes', async () => {
    const { wrapper } = await mountScreen();

    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).not.toHaveBeenCalled();
    expect(wrapper.get('[data-testid="seller-profile-banner"]').text()).toContain('유지했어요');

    wrapper.unmount();
  });

  it('submits only explicitly changed fields and omits unchanged and masked fields', async () => {
    const { wrapper } = await mountScreen();

    await wrapper
      .get('[data-testid="seller-display-name-field"] input')
      .setValue('꼬물 키즈 스토어');
    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).toHaveBeenCalledTimes(1);
    expect(updateProfileMock).toHaveBeenCalledWith({
      display_name: '꼬물 키즈 스토어',
    });

    wrapper.unmount();
  });

  it('blocks masked birth_date input and sends explicit birth_date only when edited or cleared', async () => {
    const { wrapper } = await mountScreen();

    // 생년월일 변경 모드 진입 -> 마스킹 문자열 입력 차단
    await wrapper.get('[data-testid="seller-birth-date-edit-button"]').trigger('click');
    await wrapper.get('[data-testid="seller-birth-date-input"] input').setValue('1990-**-**');
    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).not.toHaveBeenCalled();
    expect(wrapper.get('[data-testid="seller-birth-date-input"]').text()).toContain('마스킹');

    // 유효한 원문 날짜 입력 후 저장
    await wrapper.get('[data-testid="seller-birth-date-input"] input').setValue('1992-03-15');
    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).toHaveBeenCalledWith({
      birth_date: '1992-03-15',
    });
    expect(wrapper.get('[data-testid="seller-birth-date-masked"]').text()).toBe('1992-**-**');

    // 생년월일 삭제 선택 후 저장
    await wrapper.get('[data-testid="seller-birth-date-clear-button"]').trigger('click');
    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).toHaveBeenLastCalledWith({
      birth_date: null,
    });
    expect(wrapper.get('[data-testid="seller-birth-date-masked"]').text()).toBe('미등록');

    wrapper.unmount();
  });

  it('preserves existing address when search is cancelled and sends full address+region when selected', async () => {
    const { wrapper } = await mountScreen();

    // 주소 검색을 열었다가 취소(닫기)하면 주소 필드가 변경되지 않는다.
    await wrapper.get('[data-testid="seller-address-search-button"]').trigger('click');
    await wrapper.get('[data-testid="mock-cancel-address"]').trigger('click');
    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).not.toHaveBeenCalled();
    expect(wrapper.find('[data-testid="seller-address-changed-badge"]').exists()).toBe(false);

    // 주소 선택 후 저장 시 postal_code, road_address, region_code, region_level 함께 전송
    await wrapper.get('[data-testid="seller-address-search-button"]').trigger('click');
    await wrapper.get('[data-testid="mock-select-address"]').trigger('click');
    expect(wrapper.find('[data-testid="seller-address-changed-badge"]').exists()).toBe(true);

    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(updateProfileMock).toHaveBeenCalledWith({
      postal_code: '13494',
      road_address: '경기도 성남시 분당구 판교역로 235',
      region_code: '4113510900',
      region_level: 'DONG',
    });

    wrapper.unmount();
  });

  it('preserves user inputs and shows field errors when PATCH fails', async () => {
    updateProfileMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 422,
        code: 'REGION_MAPPING_FAILED',
        message: '선택한 주소의 지역을 확인할 수 없어요.',
      }),
    );

    const { wrapper } = await mountScreen();

    await wrapper
      .get('[data-testid="seller-display-name-field"] input')
      .setValue('실패시 유지할 이름');
    await wrapper.get('[data-testid="seller-address-search-button"]').trigger('click');
    await wrapper.get('[data-testid="mock-select-address"]').trigger('click');
    await wrapper.get('[data-testid="seller-profile-form"]').trigger('submit');
    await flushPromises();

    expect(wrapper.get('[data-testid="seller-profile-banner"]').text()).toContain(
      '선택한 주소의 지역을 확인할 수 없어요.',
    );
    expect(
      (wrapper.get('[data-testid="seller-display-name-field"] input').element as HTMLInputElement)
        .value,
    ).toBe('실패시 유지할 이름');
    expect(wrapper.find('[data-testid="seller-address-changed-badge"]').exists()).toBe(true);

    wrapper.unmount();
  });

  it('shows forbidden state and navigates to seller login on 401', async () => {
    fetchProfileMock.mockRejectedValueOnce(
      new ApiError({ kind: 'api', status: 401, code: 'UNAUTHENTICATED', message: 'unauth' }),
    );

    const { wrapper, router } = await mountScreen();

    expect(wrapper.get('[data-testid="seller-profile-error"]').text()).toContain(
      '업체 로그인이 필요해요',
    );
    await wrapper.get('[data-testid="seller-profile-error"] button').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.path).toBe('/seller/login');
    expect(router.currentRoute.value.query.redirect).toBe('/seller/profile');

    wrapper.unmount();
  });
});
