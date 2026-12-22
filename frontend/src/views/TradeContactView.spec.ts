import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../types/apiError';
import type { MemberProfile } from '../features/auth/types';
import {
  clearAuthSession,
  setAuthenticatedMember,
} from '../features/auth/composables/useAuthSession';
import type { ConversationDetail, TradeDetail } from '../features/trade/types';
import TradeContactView from './TradeContactView.vue';

const {
  fetchTradeDetailMock,
  createOrGetTradeConversationMock,
  fetchMyTradeConversationsMock,
  fetchConversationDetailMock,
  fetchMyProfileMock,
} = vi.hoisted(() => ({
  fetchTradeDetailMock: vi.fn(),
  createOrGetTradeConversationMock: vi.fn(),
  fetchMyTradeConversationsMock: vi.fn(),
  fetchConversationDetailMock: vi.fn(),
  fetchMyProfileMock: vi.fn(),
}));

vi.mock('../features/trade/api/tradeDetailApi', () => ({
  fetchTradeDetail: fetchTradeDetailMock,
  createOrGetTradeConversation: createOrGetTradeConversationMock,
  fetchMyTradeConversations: fetchMyTradeConversationsMock,
  fetchConversationDetail: fetchConversationDetailMock,
}));

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: fetchMyProfileMock,
}));

function createMember(role: MemberProfile['role']): MemberProfile {
  return {
    id: '8',
    role,
    name: '테스터',
    nickname: '블록사랑',
    email: 'tester@example.com',
    phone: '01012345678',
    region: '역삼동',
    profile_image_url: null,
  };
}

function createTrade(overrides: Partial<TradeDetail> = {}): TradeDetail {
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
    representative_image: null,
    created_at: '2026-12-22T06:00:00.000000Z',
    body: '사용감 적은 원목 장난감입니다.',
    meeting_place: null,
    images: [],
    author: { id: '7', nickname: '봄이네' },
    viewer: { is_author: false, can_edit: false, can_delete: false, can_message: true },
    ...overrides,
  };
}

function createConversationResponse(
  id = '401',
  scope: 'OTHER' | 'THIS_CONVERSATION' | null = null,
): ConversationDetail {
  return {
    id,
    post: {
      id: '101',
      title: '아이 원목 장난감 정리해요',
      trade_type: 'USED',
      price: 15000,
      status: scope ? 'RESERVED' : 'AVAILABLE',
      representative_image: null,
    },
    other_member: { id: '7', nickname: '봄이네' },
    last_message: null,
    last_message_at: null,
    new_message_count: 0,
    seen_sequence: '0',
    last_sequence: '0',
    can_send: true,
    can_confirm: false,
    can_cancel: false,
    can_complete: false,
    reservation: scope
      ? {
          id: scope === 'OTHER' ? null : '901',
          post_id: '101',
          scope,
          reserved_member: scope === 'OTHER' ? null : { id: '8', nickname: '블록사랑' },
          status: 'RESERVED',
          created_at: null,
          ended_at: null,
        }
      : null,
  };
}

async function mountTradeContact(initialPath = '/trades/101/contact') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/trades', name: 'trades', component: { template: '<div />' } },
      { path: '/trades/:id/contact', name: 'trade-contact', component: TradeContactView },
      { path: '/messages', name: 'messages', component: { template: '<div />' } },
      {
        path: '/messages/:conversationId',
        name: 'message-detail',
        component: { template: '<div />' },
      },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(TradeContactView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('TradeContactView (D03)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearAuthSession();
    fetchMyProfileMock.mockRejectedValue(
      new ApiError({ kind: 'api', code: 'UNAUTHENTICATED', message: '로그인 필요', status: 401 }),
    );
    fetchMyTradeConversationsMock.mockResolvedValue({
      items: [],
      page: 1,
      size: 1,
      has_next: false,
    });
  });

  it('redirects guest to login with D03 return path', async () => {
    fetchTradeDetailMock.mockResolvedValue(
      createTrade({
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
    );

    const { wrapper, router } = await mountTradeContact();

    expect(wrapper.find('[data-testid="trade-contact-submit-button"]').text()).toContain(
      '로그인하고 쪽지로 이동',
    );
    await wrapper.find('[data-testid="trade-contact-submit-button"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=%2Ftrades%2F101%2Fcontact');
  });

  it('calls MSG-01 and navigates to conversation room for authenticated MEMBER', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(createTrade());
    createOrGetTradeConversationMock.mockResolvedValue(createConversationResponse('401'));

    const { wrapper, router } = await mountTradeContact();

    await wrapper.find('[data-testid="trade-contact-submit-button"]').trigger('click');
    await flushPromises();

    expect(createOrGetTradeConversationMock).toHaveBeenCalledWith('101', expect.any(AbortSignal));
    expect(router.currentRoute.value.fullPath).toBe('/messages/401');
  });

  it('displays OTHER reservation notice on RESERVED posts without leaking reserved member info', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(createTrade({ status: 'RESERVED' }));

    const { wrapper } = await mountTradeContact();

    const notice = wrapper.find('[data-testid="trade-contact-reservation-notice"]');
    expect(notice.exists()).toBe(true);
    expect(notice.attributes('data-reservation-scope')).toBe('OTHER');
    expect(notice.text()).toContain('다른 회원과 예약 중인 물품이에요');
  });

  it('handles 409 TRADE_CLOSED error by blocking new conversation and offering inbox navigation', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(createTrade({ status: 'AVAILABLE' }));
    createOrGetTradeConversationMock.mockRejectedValue(
      new ApiError({ kind: 'api', code: 'TRADE_CLOSED', message: '거래 종료', status: 409 }),
    );

    const { wrapper, router } = await mountTradeContact();

    await wrapper.find('[data-testid="trade-contact-submit-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="trade-contact-submit-error"]').text()).toContain(
      '새 대화를 시작할 수 없어요',
    );
    await wrapper.find('[data-testid="trade-contact-error-messages-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/messages');
  });

  it('shows deleted state without exposing post content when TRADE-02 returns 404', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockRejectedValue(
      new ApiError({ kind: 'api', code: 'RESOURCE_NOT_FOUND', message: '삭제됨', status: 404 }),
    );

    const { wrapper } = await mountTradeContact();

    expect(wrapper.find('[data-testid="trade-contact-deleted"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="trade-contact-summary"]').exists()).toBe(false);
  });
});
