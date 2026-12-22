import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSession } from '../features/auth/composables/useAuthSession';
import type { MemberProfile } from '../features/auth/types';
import type { MyTradeHistoryPage, MyTradePostPage } from '../features/mypage/types';
import { ApiError } from '../types/apiError';
import MyTradePostsView from './MyTradePostsView.vue';
import MyTradesView from './MyTradesView.vue';

const fetchMyProfileMock = vi.fn();
const fetchMyTradePostsMock = vi.fn();
const fetchMyTradesMock = vi.fn();

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: (...args: unknown[]) => fetchMyProfileMock(...args),
}));

vi.mock('../features/mypage/api/myTradeApi', () => ({
  fetchMyTradePosts: (...args: unknown[]) => fetchMyTradePostsMock(...args),
  fetchMyTrades: (...args: unknown[]) => fetchMyTradesMock(...args),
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

const SAMPLE_MY_POSTS_PAGE: MyTradePostPage = {
  items: [
    {
      id: '501',
      title: '스토케 트립트랩 하이체어',
      trade_type: 'USED',
      price: 180000,
      status: 'RESERVED',
      region: {
        id: '1168010100',
        code: '1168010100',
        name: '역삼동',
        level: 'DONG',
        path: [
          { id: '11', name: '서울특별시', level: 'SIDO' },
          { id: '11680', name: '강남구', level: 'SIGUNGU' },
          { id: '1168010100', name: '역삼동', level: 'DONG' },
        ],
      },
      category_id: '10',
      representative_image: null,
      created_at: '2026-12-20T01:00:00.000000Z',
      conversation_count: 3,
      new_message_count: 2,
    },
  ],
  page: 1,
  size: 20,
  has_next: false,
};

const SAMPLE_RE_RESERVATION_AND_DELETED_PAGE: MyTradeHistoryPage = {
  items: [
    {
      post: {
        id: '501',
        title: '스토케 트립트랩 하이체어',
        trade_type: 'USED',
        price: 180000,
        status: 'RESERVED',
        deleted: false,
        region: {
          id: '1168010100',
          code: '1168010100',
          name: '역삼동',
          level: 'DONG',
          path: [
            { id: '11', name: '서울특별시', level: 'SIDO' },
            { id: '11680', name: '강남구', level: 'SIGUNGU' },
            { id: '1168010100', name: '역삼동', level: 'DONG' },
          ],
        },
        category_id: '10',
        representative_image: {
          id: '701',
          purpose: 'TRADE_POST',
          mime_type: 'image/jpeg',
          byte_size: 1024,
          content_url: 'https://cdn.example.com/posts/501.jpg',
        },
        created_at: '2026-12-20T01:00:00.000000Z',
      },
      reservation: {
        id: '9001',
        post_id: '501',
        reserved_member: { id: '102', nickname: '첫번째이웃' },
        status: 'CANCELLED',
        created_at: '2026-12-20T02:00:00.000000Z',
        ended_at: '2026-12-20T03:00:00.000000Z',
      },
      perspective: 'AUTHOR',
    },
    {
      post: {
        id: '501',
        title: '스토케 트립트랩 하이체어',
        trade_type: 'USED',
        price: 180000,
        status: 'RESERVED',
        deleted: false,
        region: {
          id: '1168010100',
          code: '1168010100',
          name: '역삼동',
          level: 'DONG',
          path: [
            { id: '11', name: '서울특별시', level: 'SIDO' },
            { id: '11680', name: '강남구', level: 'SIGUNGU' },
            { id: '1168010100', name: '역삼동', level: 'DONG' },
          ],
        },
        category_id: '10',
        representative_image: {
          id: '701',
          purpose: 'TRADE_POST',
          mime_type: 'image/jpeg',
          byte_size: 1024,
          content_url: 'https://cdn.example.com/posts/501.jpg',
        },
        created_at: '2026-12-20T01:00:00.000000Z',
      },
      reservation: {
        id: '9002',
        post_id: '501',
        reserved_member: { id: '103', nickname: '두번째이웃' },
        status: 'RESERVED',
        created_at: '2026-12-21T04:00:00.000000Z',
        ended_at: null,
      },
      perspective: 'AUTHOR',
    },
    {
      post: {
        id: '502',
        title: '삭제된 아기 띠',
        trade_type: 'USED',
        price: 35000,
        status: 'COMPLETED',
        deleted: true,
        region: null,
        category_id: '11',
        representative_image: null,
        created_at: '2026-12-18T01:00:00.000000Z',
      },
      reservation: {
        id: '9003',
        post_id: '502',
        reserved_member: { id: '104', nickname: '완료이웃' },
        status: 'COMPLETED',
        created_at: '2026-12-18T05:00:00.000000Z',
        ended_at: '2026-12-19T06:00:00.000000Z',
      },
      perspective: 'AUTHOR',
    },
  ],
  page: 1,
  size: 20,
  has_next: false,
};

async function mountMyTradePosts(initialUrl = '/my/posts') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/my/posts', name: 'my-posts', component: MyTradePostsView },
      { path: '/:pathMatch(.*)*', component: { template: '<div />' } },
    ],
  });
  await router.push(initialUrl);
  await router.isReady();

  const wrapper = mount(MyTradePostsView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

async function mountMyTrades(initialUrl = '/my/trades') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/my/trades', name: 'my-trades', component: MyTradesView },
      { path: '/:pathMatch(.*)*', component: { template: '<div />' } },
    ],
  });
  await router.push(initialUrl);
  await router.isReady();

  const wrapper = mount(MyTradesView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('MyTradePostsView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearAuthSession();
  });

  it('renders TRADE-06 posts with status badge, RegionResponse name, chat counts, links, and passes status chip filter', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradePostsMock.mockResolvedValue(SAMPLE_MY_POSTS_PAGE);

    const { wrapper, router } = await mountMyTradePosts();

    const card = wrapper.get('[data-testid="my-post-card"]');
    expect(card.text()).toContain('예약 중');
    expect(card.text()).toContain('스토케 트립트랩 하이체어');
    expect(card.text()).toContain('180,000원');
    expect(card.text()).toContain('서울특별시 강남구 역삼동');
    expect(card.text()).toContain('대화 3건');
    expect(card.get('[data-testid="my-post-new-message-badge"]').text()).toBe('새 쪽지 2');
    expect(card.get('[data-testid="my-post-detail-link"]').attributes('href')).toBe('/trades/501');
    expect(card.get('[data-testid="my-post-message-link"]').attributes('href')).toBe(
      '/messages?perspective=AUTHOR&post_id=501',
    );

    await wrapper.get('[data-testid="my-posts-status-RESERVED"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.status).toBe('RESERVED');
    expect(fetchMyTradePostsMock).toHaveBeenLastCalledWith(
      { status: 'RESERVED', q: undefined, page: 1, size: 20 },
      expect.any(AbortSignal),
    );
  });

  it.each([
    ['SELLER', SELLER_PROFILE],
    ['ADMIN', ADMIN_PROFILE],
  ])('shows forbidden state and skips fetchMyTradePosts for %s', async (_role, profile) => {
    fetchMyProfileMock.mockResolvedValueOnce(profile);

    const { wrapper } = await mountMyTradePosts();

    expect(wrapper.find('[data-testid="my-posts-forbidden"]').exists()).toBe(true);
    expect(fetchMyTradePostsMock).not.toHaveBeenCalled();
  });

  it('distinguishes empty state and 503 error state and recovers on retry', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradePostsMock.mockResolvedValueOnce({
      items: [],
      page: 1,
      size: 20,
      has_next: false,
    });

    const emptyMount = await mountMyTradePosts();
    expect(emptyMount.wrapper.find('[data-testid="my-posts-empty"]').exists()).toBe(true);

    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradePostsMock
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 503,
          code: 'SERVICE_UNAVAILABLE',
          message: '일시적 오류입니다.',
        }),
      )
      .mockResolvedValueOnce(SAMPLE_MY_POSTS_PAGE);

    const errorMount = await mountMyTradePosts();
    expect(errorMount.wrapper.find('[data-testid="my-posts-error"]').exists()).toBe(true);

    await errorMount.wrapper.get('[data-testid="my-posts-error"] button').trigger('click');
    await flushPromises();

    expect(errorMount.wrapper.find('[data-testid="my-posts-error"]').exists()).toBe(false);
    expect(errorMount.wrapper.findAll('[data-testid="my-post-card"]')).toHaveLength(1);
  });
});

describe('MyTradesView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearAuthSession();
  });

  it('fetches AUTHOR by default, renders separate cards for cancel-then-re-reserve, and renders minimal context for deleted posts', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradesMock.mockResolvedValue(SAMPLE_RE_RESERVATION_AND_DELETED_PAGE);

    const { wrapper } = await mountMyTrades();

    expect(fetchMyTradesMock).toHaveBeenCalledWith(
      { perspective: 'AUTHOR', status: undefined, page: 1, size: 20 },
      expect.any(AbortSignal),
    );

    const cards = wrapper.findAll('[data-testid="my-trade-card"]');
    expect(cards).toHaveLength(3);

    const cancelledCard = wrapper.get('[data-reservation-id="9001"]');
    expect(cancelledCard.get('[data-testid="my-trade-reservation-status"]').text()).toBe(
      '예약 취소',
    );
    expect(cancelledCard.text()).toContain('예약 확정');
    expect(cancelledCard.text()).toContain('예약 취소');
    expect(cancelledCard.get('[data-testid="my-trade-partner-info"]').text()).toContain(
      '첫번째이웃',
    );

    const reReservedCard = wrapper.get('[data-reservation-id="9002"]');
    expect(reReservedCard.get('[data-testid="my-trade-reservation-status"]').text()).toBe(
      '예약 중',
    );
    expect(reReservedCard.text()).toContain('예약 확정');
    expect(reReservedCard.text()).not.toContain('예약 취소');
    expect(reReservedCard.get('[data-testid="my-trade-partner-info"]').text()).toContain(
      '두번째이웃',
    );

    const deletedCard = wrapper.get('[data-reservation-id="9003"]');
    expect(deletedCard.get('[data-testid="my-trade-deleted-badge"]').text()).toBe('삭제된 게시글');
    expect(deletedCard.text()).toContain('삭제된 아기 띠');
    expect(deletedCard.text()).toContain('35,000원');
    expect(deletedCard.get('[data-testid="my-trade-deleted-notice"]').text()).toContain(
      '삭제된 게시글이에요.',
    );
    expect(deletedCard.find('.wm-my-trades__thumb').exists()).toBe(false);
    expect(deletedCard.find('.wm-my-trades__region').exists()).toBe(false);
    expect(deletedCard.find('[data-testid="my-trade-detail-link"]').exists()).toBe(false);
    expect(deletedCard.get('[data-testid="my-trade-message-link"]').attributes('href')).toBe(
      '/messages?perspective=AUTHOR&post_id=502',
    );
  });

  it('switches to PARTNER tab without exposing other partner identity and applies status chip filter', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradesMock
      .mockResolvedValueOnce(SAMPLE_RE_RESERVATION_AND_DELETED_PAGE)
      .mockResolvedValueOnce({
        items: [
          {
            ...SAMPLE_RE_RESERVATION_AND_DELETED_PAGE.items[1],
            perspective: 'PARTNER',
          },
        ],
        page: 1,
        size: 20,
        has_next: false,
      })
      .mockResolvedValueOnce({
        items: [],
        page: 1,
        size: 20,
        has_next: false,
      });

    const { wrapper, router } = await mountMyTrades();

    await wrapper.get('[data-testid="my-trades-tab-PARTNER"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.perspective).toBe('PARTNER');
    expect(fetchMyTradesMock).toHaveBeenNthCalledWith(
      2,
      { perspective: 'PARTNER', status: undefined, page: 1, size: 20 },
      expect.any(AbortSignal),
    );
    expect(wrapper.get('[data-testid="my-trade-partner-info"]').text()).toBe('내가 예약한 거래');
    expect(wrapper.text()).not.toContain('두번째이웃');

    await wrapper.get('[data-testid="my-trades-status-COMPLETED"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.status).toBe('COMPLETED');
    expect(fetchMyTradesMock).toHaveBeenLastCalledWith(
      { perspective: 'PARTNER', status: 'COMPLETED', page: 1, size: 20 },
      expect.any(AbortSignal),
    );
  });

  it.each([
    ['SELLER', SELLER_PROFILE],
    ['ADMIN', ADMIN_PROFILE],
  ])('shows forbidden state and skips fetchMyTrades for %s', async (_role, profile) => {
    fetchMyProfileMock.mockResolvedValueOnce(profile);

    const { wrapper } = await mountMyTrades();

    expect(wrapper.find('[data-testid="my-trades-forbidden"]').exists()).toBe(true);
    expect(fetchMyTradesMock).not.toHaveBeenCalled();
  });

  it('distinguishes empty state and 503 error state and recovers on retry', async () => {
    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradesMock.mockResolvedValueOnce({
      items: [],
      page: 1,
      size: 20,
      has_next: false,
    });

    const emptyMount = await mountMyTrades();
    expect(emptyMount.wrapper.find('[data-testid="my-trades-empty"]').exists()).toBe(true);

    fetchMyProfileMock.mockResolvedValueOnce(MEMBER_PROFILE);
    fetchMyTradesMock
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 503,
          code: 'SERVICE_UNAVAILABLE',
          message: '일시적 오류입니다.',
        }),
      )
      .mockResolvedValueOnce(SAMPLE_RE_RESERVATION_AND_DELETED_PAGE);

    const errorMount = await mountMyTrades();
    expect(errorMount.wrapper.find('[data-testid="my-trades-error"]').exists()).toBe(true);

    await errorMount.wrapper.get('[data-testid="my-trades-error"] button').trigger('click');
    await flushPromises();

    expect(errorMount.wrapper.find('[data-testid="my-trades-error"]').exists()).toBe(false);
    expect(errorMount.wrapper.findAll('[data-testid="my-trade-card"]')).toHaveLength(3);
  });
});
