import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  clearAuthSession,
  setAuthenticatedMember,
} from '../features/auth/composables/useAuthSession';
import type { MemberProfile } from '../features/auth/types';
import type { ExploreCategoryItem } from '../features/explore/types';
import type { TradeDetail } from '../features/trade/types';
import { ApiError } from '../types/apiError';
import TradeWriteView from './TradeWriteView.vue';

const {
  fetchMyProfileMock,
  fetchExploreCategoriesMock,
  fetchExploreRegionsMock,
  fetchTradeDetailMock,
  createTradePostMock,
  updateTradePostMock,
  deleteTradePostMock,
  uploadTradeImageMock,
  resolveTradeRegionMock,
  fetchMyTradePostsMock,
} = vi.hoisted(() => ({
  fetchMyProfileMock: vi.fn(),
  fetchExploreCategoriesMock: vi.fn(),
  fetchExploreRegionsMock: vi.fn(),
  fetchTradeDetailMock: vi.fn(),
  createTradePostMock: vi.fn(),
  updateTradePostMock: vi.fn(),
  deleteTradePostMock: vi.fn(),
  uploadTradeImageMock: vi.fn(),
  resolveTradeRegionMock: vi.fn(),
  fetchMyTradePostsMock: vi.fn(),
}));

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: fetchMyProfileMock,
}));

vi.mock('../features/explore/api/exploreApi', () => ({
  fetchExploreCategories: fetchExploreCategoriesMock,
  fetchExploreRegions: fetchExploreRegionsMock,
}));

vi.mock('../features/trade/api/tradeDetailApi', () => ({
  fetchTradeDetail: fetchTradeDetailMock,
}));

vi.mock('../features/trade/api/tradeWriteApi', () => ({
  createTradePost: createTradePostMock,
  updateTradePost: updateTradePostMock,
  deleteTradePost: deleteTradePostMock,
  uploadTradeImage: uploadTradeImageMock,
  resolveTradeRegion: resolveTradeRegionMock,
  fetchMyTradePosts: fetchMyTradePostsMock,
}));

const CATEGORIES: ExploreCategoryItem[] = [
  {
    id: '1',
    code: 'TOY',
    name: '장난감·놀이',
    display_order: 1,
    children: [{ id: '11', code: 'WOOD_TOY', name: '원목 장난감', display_order: 1 }],
  },
];

function createMember(role: MemberProfile['role']): MemberProfile {
  return {
    id: '7',
    role,
    name: '봄이맘',
    nickname: '봄이네',
    email: 'bom@example.com',
    phone: '01012345678',
    region: '서교동',
    profile_image_url: null,
  };
}

function createDetail(overrides: Partial<TradeDetail> = {}): TradeDetail {
  return {
    id: '101',
    title: '아이 원목 장난감 정리해요',
    trade_type: 'USED',
    price: 15000,
    status: 'AVAILABLE',
    region: {
      id: '31',
      code: '1144010400',
      name: '서교동',
      level: 'DONG',
      path: [
        { id: '1', name: '서울특별시', level: 'SIDO' },
        { id: '14', name: '마포구', level: 'SIGUNGU' },
        { id: '31', name: '서교동', level: 'DONG' },
      ],
    },
    category_id: '11',
    created_at: '2026-12-22T01:00:00Z',
    body: '구성품 모두 있습니다.',
    meeting_place: '마포역 2번 출구',
    images: [
      {
        id: '501',
        purpose: 'TRADE_IMAGE',
        mime_type: 'image/jpeg',
        byte_size: 120000,
        content_url: '/api/v1/files/501/content',
      },
    ],
    author: { id: '7', nickname: '봄이네' },
    viewer: { is_author: true, can_edit: true, can_delete: true, can_message: false },
    ...overrides,
  };
}

async function mountTradeWrite(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/trades', name: 'trades', component: { template: '<div>trades</div>' } },
      { path: '/trades/new', name: 'trade-create', component: TradeWriteView },
      { path: '/trades/:id', name: 'trade-detail', component: { template: '<div>detail</div>' } },
      { path: '/trades/:id/edit', name: 'trade-edit', component: TradeWriteView },
      { path: '/login', name: 'login', component: { template: '<div>login</div>' } },
      { path: '/messages', name: 'messages', component: { template: '<div>messages</div>' } },
    ],
  });

  await router.push(path);
  await router.isReady();

  const wrapper = mount(TradeWriteView, {
    global: {
      plugins: [router],
      stubs: { Teleport: true },
    },
  });

  await flushPromises();
  return { wrapper, router };
}

describe('TradeWriteView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearAuthSession();
    fetchExploreCategoriesMock.mockResolvedValue(CATEGORIES);
    fetchExploreRegionsMock.mockResolvedValue([]);
    fetchMyProfileMock.mockRejectedValue(
      new ApiError({ kind: 'api', code: 'UNAUTHENTICATED', message: '로그인 필요', status: 401 }),
    );
  });

  it('blocks SELLER accounts with forbidden guidance', async () => {
    setAuthenticatedMember(createMember('SELLER'));
    const { wrapper } = await mountTradeWrite('/trades/new');

    expect(wrapper.find('[data-testid="trade-write-blocked"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('일반 회원만 이용할 수 있어요');
  });

  it('preserves form inputs and existing photos when edit hits 409 reservation conflict', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValueOnce(createDetail()).mockResolvedValueOnce(
      createDetail({
        status: 'RESERVED',
        viewer: { is_author: true, can_edit: false, can_delete: false, can_message: false },
      }),
    );
    updateTradePostMock.mockRejectedValue(
      new ApiError({
        kind: 'api',
        code: 'TRADE_NOT_EDITABLE',
        message: '현재 상태에서는 수정할 수 없습니다.',
        status: 409,
      }),
    );

    const { wrapper } = await mountTradeWrite('/trades/101/edit');

    const titleInput = wrapper.find('[data-testid="trade-title-input"] input');
    await titleInput.setValue('수정된 원목 장난감 제목');
    await wrapper.find('[data-testid="trade-write-form"]').trigger('submit');
    await flushPromises();

    const banner = wrapper.find('[data-testid="trade-write-submit-banner"]');
    expect(banner.exists()).toBe(true);
    expect(banner.attributes('data-banner-kind')).toBe('CONFLICT');
    expect(banner.text()).toContain('현재 상태: 예약 중');
    expect((titleInput.element as HTMLInputElement).value).toBe('수정된 원목 장난감 제목');
    expect(wrapper.find('[data-testid="trade-image-item-0"]').exists()).toBe(true);
  });

  it('shows response-lost banner without auto-retry and lets user check my posts', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchExploreRegionsMock
      .mockResolvedValueOnce([{ id: '1', code: '1100000000', name: '서울특별시', level: 'SIDO' }])
      .mockResolvedValueOnce([
        { id: '14', parent_id: '1', code: '1144000000', name: '마포구', level: 'SIGUNGU' },
      ])
      .mockResolvedValueOnce([]);
    createTradePostMock.mockRejectedValue(
      new ApiError({ kind: 'network', code: 'NETWORK_ERROR', message: 'timeout', status: 0 }),
    );
    fetchMyTradePostsMock.mockResolvedValue({
      items: [
        {
          id: '202',
          title: '응답 유실 테스트 글',
          trade_type: 'GIVEAWAY',
          price: 0,
          status: 'AVAILABLE',
          region: { id: '14', code: '1144000000', name: '마포구', level: 'SIGUNGU' },
          category_id: '11',
          created_at: '2026-12-22T02:00:00Z',
        },
      ],
      page: 1,
      size: 10,
      has_next: false,
    });

    const { wrapper, router } = await mountTradeWrite('/trades/new');

    await wrapper.find('[data-testid="trade-type-giveaway"]').trigger('click');
    await wrapper.find('[data-testid="trade-title-input"] input').setValue('응답 유실 테스트 글');
    await wrapper.find('[data-testid="trade-parent-category-select"] select').setValue('1');
    await wrapper.find('[data-testid="trade-child-category-select"] select').setValue('11');
    await wrapper
      .find('[data-testid="trade-body-input"] textarea')
      .setValue('응답 유실 시 자동 재등록하지 않습니다.');

    await wrapper.find('[data-testid="trade-region-trigger"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="trade-region-sido-1"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="trade-region-sigungu-14"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="trade-region-confirm-button"]').trigger('click');
    await flushPromises();

    await wrapper.find('[data-testid="trade-write-form"]').trigger('submit');
    await flushPromises();

    expect(createTradePostMock).toHaveBeenCalledTimes(1);
    const banner = wrapper.find('[data-testid="trade-write-submit-banner"]');
    expect(banner.attributes('data-banner-kind')).toBe('RESPONSE_LOST');
    expect(banner.text()).toContain('자동으로 다시 등록하지 않으니');

    await wrapper.find('[data-testid="trade-write-check-my-posts-button"]').trigger('click');
    await flushPromises();

    expect(fetchMyTradePostsMock).toHaveBeenCalledTimes(1);
    await wrapper.find('[data-testid="trade-my-post-item-202"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/trades/202');
  });

  it('auto-opens delete dialog on ?mode=delete and navigates to /trades after delete', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(createDetail());
    deleteTradePostMock.mockResolvedValue(undefined);

    const { wrapper, router } = await mountTradeWrite('/trades/101/edit?mode=delete');

    const dialog = wrapper.find('[data-testid="trade-write-delete-dialog"]');
    expect(dialog.exists()).toBe(true);

    const confirmBtn = dialog.findAll('button').find((btn) => btn.text().includes('삭제하기'));
    expect(confirmBtn).toBeDefined();
    await confirmBtn!.trigger('click');
    await flushPromises();

    expect(deleteTradePostMock).toHaveBeenCalledWith('101');
    expect(router.currentRoute.value.fullPath).toBe('/trades');
  });
});
