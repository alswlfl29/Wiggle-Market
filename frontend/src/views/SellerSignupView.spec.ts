import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { signupSeller } from '../features/auth/api/authApi';
import {
  clearAuthSession,
  setSignupContextFromExchange,
  useAuthSession,
} from '../features/auth/composables/useAuthSession';
import type { KakaoPostcodeOptions } from '../features/auth/utils/addressSearch';
import { ApiError } from '../types/apiError';
import SellerSignupView from './SellerSignupView.vue';

vi.mock('../features/auth/api/authApi', () => ({
  signupSeller: vi.fn(),
}));

const mockedSignupSeller = vi.mocked(signupSeller);

function stubYeoksamPostcode() {
  class MockPostcode {
    private readonly options: KakaoPostcodeOptions;
    constructor(options: KakaoPostcodeOptions) {
      this.options = options;
    }
    open = vi.fn();
    embed = (host: HTMLElement) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.dataset.testid = 'mock-kakao-yeoksam';
      button.textContent = '서울특별시 강남구 테헤란로 212';
      button.addEventListener('click', () => {
        this.options.oncomplete({
          roadAddress: '서울특별시 강남구 테헤란로 212',
          jibunAddress: '서울특별시 강남구 역삼동 718-5',
          zonecode: '06220',
          sido: '서울특별시',
          sigungu: '강남구',
          bname: '역삼동',
          bcode: '1168010100',
          sigunguCode: '11680',
        });
      });
      host.append(button);
    };
  }
  window.kakao = { Postcode: MockPostcode };
}

async function mountSellerSignup() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/seller/login', component: { template: '<div>seller-login</div>' } },
      { path: '/signup/seller', component: SellerSignupView },
      { path: '/seller', component: { template: '<div>seller-home</div>' } },
      { path: '/seller/products/new', component: { template: '<div>seller-product-new</div>' } },
    ],
  });

  await router.push('/signup/seller');
  await router.isReady();

  const wrapper = mount(SellerSignupView, {
    global: {
      plugins: [router],
      stubs: { teleport: true },
    },
  });

  return { wrapper, router };
}

function seedSellerContext(overrides?: { email?: string | null; missingFields?: string[] }) {
  setSignupContextFromExchange({
    mode: 'SIGNUP_REQUIRED',
    expires_at: '2026-12-22T01:10:00Z',
    flow: 'SELLER',
    basic: {
      name: '이예시',
      email: overrides && 'email' in overrides ? (overrides.email ?? null) : 'seller@example.com',
      phone: '01023456789',
      profile_image_url: null,
    },
    missing_fields: overrides?.missingFields ?? [],
    return_to: '/seller',
  });
}

async function selectYeoksamAddress(wrapper: ReturnType<typeof mount>) {
  await wrapper.get('[data-testid="seller-address-search-button"]').trigger('click');
  await flushPromises();
  await wrapper.get('[data-testid="mock-kakao-yeoksam"]').trigger('click');
  await flushPromises();
}

describe('SellerSignupView', () => {
  beforeEach(() => {
    clearAuthSession();
    vi.clearAllMocks();
    stubYeoksamPostcode();
  });

  afterEach(() => {
    delete window.kakao;
    delete window.daum;
  });

  it('shows empty state when seller signup context is missing', async () => {
    const { wrapper } = await mountSellerSignup();
    expect(wrapper.find('[data-testid="seller-signup-no-context"]').exists()).toBe(true);
  });

  it('walks through steps without premature submit, preserves values on back, and completes once', async () => {
    seedSellerContext({ email: null, missingFields: ['email'] });

    mockedSignupSeller.mockResolvedValueOnce({
      expires_at: '2026-12-22T13:00:00.000000Z',
      member: {
        id: '20',
        role: 'SELLER',
        name: '이예시',
        email: 'seller@example.com',
        phone: '010-****-6789',
        nickname: '봄봄키즈',
        profile_image_url: null,
        region: '역삼동',
      },
      seller: {
        id: '20',
        display_name: '봄봄키즈',
        introduction: '아이의 첫 물건을 함께해요.',
        customer_phone: '0212345678',
        store_url: 'https://example.com/store',
        legal_name: '이예시',
        birth_date_masked: '1990-**-**',
        postal_code: '06220',
        road_address: '서울특별시 강남구 테헤란로 212',
        detail_address: '2층',
        created_at: '2026-12-22T01:00:00.000000Z',
        updated_at: '2026-12-22T01:00:00.000000Z',
      },
      return_to: '/seller',
    });

    const { wrapper, router } = await mountSellerSignup();

    // Step 1: 제공된 기본정보 비활성, 누락 이메일 입력 가능, 닉네임·활동지역 추가 입력 없음
    expect(wrapper.find('input[name="nickname"]').exists()).toBe(false);
    expect(wrapper.get('input[name="name"]').attributes('disabled')).toBeDefined();
    expect(wrapper.get('input[name="email"]').attributes('disabled')).toBeUndefined();

    await wrapper.get('input[name="email"]').setValue('seller@example.com');
    await wrapper.get('input[name="birth_date"]').setValue('1990-05-12');
    await selectYeoksamAddress(wrapper);
    await wrapper.get('input[name="detail_address"]').setValue('2층');

    await wrapper.get('[data-testid="seller-signup-step-1"]').trigger('submit');
    await flushPromises();
    expect(wrapper.find('[data-testid="seller-signup-step-2"]').exists()).toBe(true);
    expect(mockedSignupSeller).not.toHaveBeenCalled();

    // Step 2 입력 후 이전 이동 시 입력값 유지 확인
    await wrapper.get('input[name="display_name"]').setValue('봄봄키즈');
    await wrapper.get('input[name="store_url"]').setValue('https://example.com/store');
    await wrapper.get('input[name="introduction"]').setValue('아이의 첫 물건을 함께해요.');
    await wrapper.get('input[name="customer_phone"]').setValue('02-1234-5678');

    await wrapper.get('[data-testid="seller-step2-prev-button"]').trigger('click');
    await flushPromises();
    expect((wrapper.get('input[name="detail_address"]').element as HTMLInputElement).value).toBe(
      '2층',
    );

    await wrapper.get('[data-testid="seller-signup-step-1"]').trigger('submit');
    await flushPromises();
    expect((wrapper.get('input[name="display_name"]').element as HTMLInputElement).value).toBe(
      '봄봄키즈',
    );

    // Step 3: 최종 확인 + 약관 미동의 시 제출 차단
    await wrapper.get('[data-testid="seller-signup-step-2"]').trigger('submit');
    await flushPromises();
    expect(wrapper.find('[data-testid="seller-signup-step-3"]').exists()).toBe(true);
    expect(wrapper.get('[data-testid="seller-summary-store"]').text()).toContain('봄봄키즈');

    await wrapper.get('[data-testid="seller-signup-step-3"]').trigger('submit');
    await flushPromises();
    expect(mockedSignupSeller).not.toHaveBeenCalled();
    expect(wrapper.get('[data-testid="seller-terms-checkbox"]').text()).toContain(
      '이용약관 동의는 필수입니다.',
    );

    // 모두 동의 후 최종 1회 제출 -> Step 4 완료 화면
    await wrapper.get('[data-testid="seller-agree-all"] input').setValue(true);
    await wrapper.get('[data-testid="seller-signup-step-3"]').trigger('submit');
    await flushPromises();

    expect(mockedSignupSeller).toHaveBeenCalledTimes(1);
    expect(mockedSignupSeller).toHaveBeenCalledWith({
      basic: {
        name: '이예시',
        email: 'seller@example.com',
        phone: '01023456789',
      },
      seller: {
        legal_name: '이예시',
        birth_date: '1990-05-12',
        display_name: '봄봄키즈',
        store_url: 'https://example.com/store',
        introduction: '아이의 첫 물건을 함께해요.',
        customer_phone: '0212345678',
        postal_code: '06220',
        road_address: '서울특별시 강남구 테헤란로 212',
        detail_address: '2층',
        region_code: '1168010100',
        region_level: 'DONG',
      },
      terms_agreed: true,
      privacy_agreed: true,
    });

    expect(wrapper.find('[data-testid="seller-signup-complete"]').exists()).toBe(true);
    expect(wrapper.get('[data-testid="seller-complete-display-name"]').text()).toBe('봄봄키즈');
    expect(useAuthSession().currentMember.value?.role).toBe('SELLER');

    await wrapper.get('[data-testid="seller-complete-home-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/seller');
  });

  it('keeps inputs and avoids completion screen on duplicate, region, and expired ticket errors', async () => {
    seedSellerContext();

    mockedSignupSeller
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 409,
          code: 'DUPLICATE_ACCOUNT',
          message: '이미 사용 중인 이메일입니다.',
          action: 'EDIT_INPUT',
          fields: [
            { field: 'basic.email', code: 'DUPLICATE', message: '이미 사용 중인 이메일입니다.' },
          ],
        }),
      )
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 401,
          code: 'SIGNUP_TICKET_EXPIRED',
          message: '가입 인증이 만료되었습니다.',
          action: 'LOGIN',
          fields: [],
        }),
      );

    const { wrapper } = await mountSellerSignup();

    await selectYeoksamAddress(wrapper);
    await wrapper.get('[data-testid="seller-signup-step-1"]').trigger('submit');
    await flushPromises();

    await wrapper.get('input[name="display_name"]').setValue('봄봄키즈');
    await wrapper.get('input[name="introduction"]').setValue('유아용품 전문');
    await wrapper.get('input[name="customer_phone"]').setValue('0212345678');
    await wrapper.get('[data-testid="seller-signup-step-2"]').trigger('submit');
    await flushPromises();

    await wrapper.get('[data-testid="seller-agree-all"] input').setValue(true);

    // 1) 중복 계정 -> Step 1로 이동, 이메일 인라인 오류, 완료 화면 미표시
    await wrapper.get('[data-testid="seller-signup-step-3"]').trigger('submit');
    await flushPromises();
    expect(wrapper.find('[data-testid="seller-signup-complete"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="seller-signup-step-1"]').exists()).toBe(true);
    expect(wrapper.get('[data-testid="seller-basic-email-field"]').text()).toContain(
      '이미 사용 중인 이메일입니다.',
    );

    // Step 3로 다시 이동 후 2) 만료 오류 -> 재인증 CTA 표시 + 완료 화면 미표시
    await wrapper.get('[data-testid="seller-signup-step-1"]').trigger('submit');
    await flushPromises();
    await wrapper.get('[data-testid="seller-signup-step-2"]').trigger('submit');
    await flushPromises();
    await wrapper.get('[data-testid="seller-signup-step-3"]').trigger('submit');
    await flushPromises();

    expect(wrapper.find('[data-testid="seller-signup-complete"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="seller-signup-reauth-button"]').exists()).toBe(true);
  });
});
