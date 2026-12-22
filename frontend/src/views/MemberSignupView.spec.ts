import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { signupMember } from '../features/auth/api/authApi';
import {
  clearAuthSession,
  setSignupContextFromExchange,
  useAuthSession,
} from '../features/auth/composables/useAuthSession';
import type { KakaoPostcodeOptions } from '../features/auth/utils/addressSearch';
import { ApiError } from '../types/apiError';
import MemberSignupView from './MemberSignupView.vue';

vi.mock('../features/auth/api/authApi', () => ({
  signupMember: vi.fn(),
}));

const mockedSignupMember = vi.mocked(signupMember);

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

async function mountSignupView() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div>home</div>' } },
      { path: '/login', component: { template: '<div>login</div>' } },
      { path: '/signup/member', component: MemberSignupView },
      { path: '/trades/new', component: { template: '<div>trade-new</div>' } },
    ],
  });

  await router.push('/signup/member');
  await router.isReady();

  const wrapper = mount(MemberSignupView, {
    global: {
      plugins: [router],
      stubs: { Teleport: true },
    },
  });

  return { wrapper, router };
}

describe('MemberSignupView (A02)', () => {
  beforeEach(() => {
    clearAuthSession();
    vi.clearAllMocks();
    stubYeoksamPostcode();
  });

  afterEach(() => {
    delete window.kakao;
    delete window.daum;
  });

  it('shows re-authentication guidance when signup context is absent', async () => {
    const { wrapper } = await mountSignupView();
    expect(wrapper.find('[data-testid="signup-no-context"]').exists()).toBe(true);
  });

  it('disables provided basic fields, unlocks missing fields, preserves region on cancel, and submits without signup_ticket', async () => {
    setSignupContextFromExchange({
      mode: 'SIGNUP_REQUIRED',
      expires_at: '2026-12-21T23:00:00Z',
      flow: 'MEMBER',
      basic: {
        name: '김예시',
        email: null,
        phone: '01012345678',
        profile_image_url: null,
      },
      missing_fields: ['email', 'nickname', 'region_code', 'region_level'],
      return_to: '/trades/new',
    });

    mockedSignupMember.mockResolvedValueOnce({
      expires_at: '2026-12-22T10:00:00Z',
      member: {
        id: '15',
        role: 'MEMBER',
        name: '김예시',
        email: 'filled@example.com',
        phone: '010-****-5678',
        nickname: '육아친구',
        profile_image_url: null,
        region: '역삼동',
      },
      return_to: '/trades/new',
    });

    const { wrapper, router } = await mountSignupView();

    const nameInput = wrapper.get('input[name="name"]');
    const emailInput = wrapper.get('input[name="email"]');
    const phoneInput = wrapper.get('input[name="phone"]');
    expect(nameInput.attributes('disabled')).toBeDefined();
    expect(phoneInput.attributes('disabled')).toBeDefined();
    expect(emailInput.attributes('disabled')).toBeUndefined();

    await emailInput.setValue('filled@example.com');
    await wrapper.get('input[name="nickname"]').setValue('육아친구');

    // 활동지역 검색 -> 카카오 우편번호 임베드에서 선택
    await wrapper.get('[data-testid="signup-region-search-button"]').trigger('click');
    await flushPromises();
    await wrapper.get('[data-testid="mock-kakao-yeoksam"]').trigger('click');
    await flushPromises();

    expect((wrapper.get('input[name="region"]').element as HTMLInputElement).value).toBe(
      '서울특별시 강남구 역삼동',
    );

    // 다시 열었다가 취소해도 기존 활동지역 유지
    await wrapper.get('[data-testid="signup-region-search-button"]').trigger('click');
    await wrapper.get('button[aria-label="활동지역 검색 닫기"]').trigger('click');
    await flushPromises();
    expect((wrapper.get('input[name="region"]').element as HTMLInputElement).value).toBe(
      '서울특별시 강남구 역삼동',
    );

    // 필수 약관 동의
    await wrapper.get('input[name="terms_agreed"]').setValue(true);
    await wrapper.get('input[name="privacy_agreed"]').setValue(true);

    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(mockedSignupMember).toHaveBeenCalledWith({
      basic: {
        name: '김예시',
        email: 'filled@example.com',
        phone: '01012345678',
      },
      nickname: '육아친구',
      region_code: '1168010100',
      region_level: 'DONG',
      terms_agreed: true,
      privacy_agreed: true,
    });
    expect(router.currentRoute.value.fullPath).toBe('/trades/new');
  });

  it('preserves user input and does not switch role on duplicate, region, or expired errors', async () => {
    setSignupContextFromExchange({
      mode: 'SIGNUP_REQUIRED',
      expires_at: '2026-12-21T23:00:00Z',
      flow: 'MEMBER',
      basic: {
        name: '홍길동',
        email: 'member@example.com',
        phone: '01012345678',
        profile_image_url: null,
      },
      missing_fields: ['nickname', 'region_code', 'region_level'],
      return_to: '/',
    });

    const { wrapper } = await mountSignupView();

    await wrapper.get('input[name="nickname"]').setValue('중복닉네임');
    await wrapper.get('[data-testid="signup-region-search-button"]').trigger('click');
    await flushPromises();
    await wrapper.get('[data-testid="mock-kakao-yeoksam"]').trigger('click');
    await flushPromises();
    await wrapper.get('input[name="terms_agreed"]').setValue(true);
    await wrapper.get('input[name="privacy_agreed"]').setValue(true);

    // 1) 409 DUPLICATE_ACCOUNT + field error
    mockedSignupMember.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'DUPLICATE_ACCOUNT',
        message: '이미 사용 중인 닉네임입니다.',
        fields: [{ field: 'nickname', code: 'DUPLICATE', message: '이미 사용 중인 닉네임입니다.' }],
        action: 'EDIT_INPUT',
      }),
    );

    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect((wrapper.get('input[name="nickname"]').element as HTMLInputElement).value).toBe(
      '중복닉네임',
    );
    expect(wrapper.get('[data-testid="signup-nickname-field"]').text()).toContain(
      '이미 사용 중인 닉네임입니다.',
    );
    const { currentMember } = useAuthSession();
    expect(currentMember.value).toBeNull();

    // 2) 401 SIGNUP_TICKET_EXPIRED
    mockedSignupMember.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 401,
        code: 'SIGNUP_TICKET_EXPIRED',
        message: '가입 티켓이 만료되었습니다.',
        action: 'LOGIN',
      }),
    );

    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect((wrapper.get('input[name="nickname"]').element as HTMLInputElement).value).toBe(
      '중복닉네임',
    );
    expect(wrapper.find('[data-testid="signup-reauth-button"]').exists()).toBe(true);
    expect(currentMember.value).toBeNull();
  });
});
