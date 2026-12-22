import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSession } from '../features/auth/composables/useAuthSession';
import type { MemberProfile } from '../features/auth/types';
import { ApiError } from '../types/apiError';
import MyPageView from './MyPageView.vue';

const fetchMyProfileMock = vi.fn();
const logoutAuthMock = vi.fn();

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: (...args: unknown[]) => fetchMyProfileMock(...args),
  logoutAuth: (...args: unknown[]) => logoutAuthMock(...args),
}));

const MEMBER_PROFILE: MemberProfile = {
  id: '101',
  role: 'MEMBER',
  name: '김꼬물',
  email: 'member@example.com',
  phone: '01012345678',
  nickname: '꼬물맘',
  profile_image_url: null,
  region: '서울특별시 강남구 역삼동',
};

const SELLER_PROFILE: MemberProfile = {
  id: '201',
  role: 'SELLER',
  name: '박판매',
  email: 'seller@example.com',
  phone: '0212345678',
  nickname: '꼬물상점',
  profile_image_url: null,
  region: null,
};

const ADMIN_PROFILE: MemberProfile = {
  id: '301',
  role: 'ADMIN',
  name: '이관리',
  email: 'admin@example.com',
  phone: '0298765432',
  nickname: '운영관리자',
  profile_image_url: null,
  region: null,
};

async function mountMyPage(initialUrl = '/my') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/my', name: 'my', component: MyPageView },
      { path: '/login', name: 'login', component: { template: '<div />' } },
      { path: '/seller/login', name: 'seller-login', component: { template: '<div />' } },
      { path: '/:pathMatch(.*)*', component: { template: '<div />' } },
    ],
  });

  await router.push(initialUrl);
  await router.isReady();

  const wrapper = mount(MyPageView, {
    global: {
      plugins: [router],
      stubs: {
        teleport: true,
      },
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('MyPageView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearAuthSession();
  });

  it('renders 6 member menus, nickname, role badge, and region while hiding seller/admin menus for MEMBER', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);

    const { wrapper } = await mountMyPage();

    expect(wrapper.get('[data-testid="mypage-nickname"]').text()).toBe('꼬물맘');
    expect(wrapper.get('[data-testid="mypage-role-badge"]').text()).toBe('일반 회원');
    expect(wrapper.get('[data-testid="mypage-subtitle"]').text()).toBe('서울특별시 강남구 역삼동');

    const menuItems = wrapper.findAll('a[data-testid^="mypage-menu-"]');
    expect(menuItems).toHaveLength(6);
    expect(wrapper.get('[data-testid="mypage-menu-member-profile"]').text()).toContain('내 프로필');
    expect(wrapper.get('[data-testid="mypage-menu-member-orders"]').text()).toContain(
      '내 주문 내역',
    );
    expect(wrapper.get('[data-testid="mypage-menu-member-posts"]').text()).toContain('내 게시글');
    expect(wrapper.get('[data-testid="mypage-menu-member-trades"]').text()).toContain('나의 거래');
    expect(wrapper.get('[data-testid="mypage-menu-member-messages"]').text()).toContain('쪽지');
    expect(wrapper.get('[data-testid="mypage-menu-member-reports"]').text()).toContain('내 신고');

    expect(wrapper.find('[data-testid="mypage-menu-seller-products"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="mypage-menu-admin-reports"]').exists()).toBe(false);
  });

  it('renders 5 seller menus and role badge while hiding member menus for SELLER', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(SELLER_PROFILE);

    const { wrapper } = await mountMyPage();

    expect(wrapper.get('[data-testid="mypage-role-badge"]').text()).toBe('판매업체');

    const menuItems = wrapper.findAll('a[data-testid^="mypage-menu-"]');
    expect(menuItems).toHaveLength(5);
    expect(wrapper.get('[data-testid="mypage-menu-seller-products"]').text()).toContain(
      '상품 관리',
    );
    expect(wrapper.get('[data-testid="mypage-menu-seller-orders"]').text()).toContain('주문 관리');
    expect(wrapper.get('[data-testid="mypage-menu-seller-questions"]').text()).toContain(
      'Q&A 관리',
    );
    expect(wrapper.get('[data-testid="mypage-menu-seller-profile"]').text()).toContain('업체 정보');
    expect(wrapper.get('[data-testid="mypage-menu-seller-product-create"]').text()).toContain(
      '상품 등록',
    );

    expect(wrapper.find('[data-testid="mypage-menu-member-posts"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="mypage-menu-member-trades"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="mypage-menu-member-orders"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="mypage-menu-member-reports"]').exists()).toBe(false);
  });

  it('renders 2 admin menus, role badge, and read-only subtitle while hiding member/seller menus for ADMIN', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(ADMIN_PROFILE);

    const { wrapper } = await mountMyPage();

    expect(wrapper.get('[data-testid="mypage-role-badge"]').text()).toBe('관리자');
    expect(wrapper.get('[data-testid="mypage-subtitle"]').text()).toBe('관리자 조회 전용 계정');

    const menuItems = wrapper.findAll('a[data-testid^="mypage-menu-"]');
    expect(menuItems).toHaveLength(2);
    expect(wrapper.get('[data-testid="mypage-menu-admin-reports"]').text()).toContain('신고 관리');
    expect(wrapper.get('[data-testid="mypage-menu-admin-sellers"]').text()).toContain('업체 관리');

    expect(wrapper.find('[data-testid="mypage-menu-member-posts"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="mypage-menu-seller-products"]').exists()).toBe(false);
  });

  it('stays on /my and renders unauthenticated notice without menus on 401 UNAUTHENTICATED', async () => {
    fetchMyProfileMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 401,
        code: 'UNAUTHENTICATED',
        message: '로그인이 필요합니다.',
      }),
    );

    const { wrapper, router } = await mountMyPage();

    expect(router.currentRoute.value.path).toBe('/my');
    expect(wrapper.find('[data-testid="mypage-unauthenticated"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="mypage-menu-list"]').exists()).toBe(false);
  });

  it('shows error state on 503 SERVICE_UNAVAILABLE and recovers when clicking retry', async () => {
    fetchMyProfileMock
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 503,
          code: 'SERVICE_UNAVAILABLE',
          message: '일시적으로 내 정보를 불러올 수 없습니다.',
        }),
      )
      .mockResolvedValueOnce(MEMBER_PROFILE);

    const { wrapper } = await mountMyPage();

    expect(wrapper.find('[data-testid="mypage-error"]').exists()).toBe(true);

    await wrapper.get('[data-testid="mypage-error"] button').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="mypage-error"]').exists()).toBe(false);
    expect(wrapper.get('[data-testid="mypage-nickname"]').text()).toBe('꼬물맘');
  });

  it('calls logoutAuth and navigates to /login?redirect=%2Fmy after confirming logout dialog', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    logoutAuthMock.mockResolvedValueOnce(undefined);

    const { wrapper, router } = await mountMyPage();

    await wrapper.get('[data-testid="mypage-logout-button"]').trigger('click');
    await flushPromises();

    const confirmButton = wrapper
      .findAll('.wm-dialog__actions button')
      .find((btn) => btn.text() === '로그아웃');
    expect(confirmButton).toBeDefined();

    await confirmButton!.trigger('click');
    await flushPromises();

    expect(logoutAuthMock).toHaveBeenCalledTimes(1);
    expect(router.currentRoute.value.path).toBe('/login');
    expect(router.currentRoute.value.query.redirect).toBe('/my');
  });
});
