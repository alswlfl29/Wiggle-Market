import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { MemberProfile } from '../features/auth/types';
import { clearAuthSession } from '../features/auth/composables/useAuthSession';
import type {
  ConversationDetail,
  ConversationSummary,
  MyTradePostItem,
} from '../features/messages/types';
import { ApiError } from '../types/apiError';
import MessagesView from './MessagesView.vue';

const {
  fetchMyProfileMock,
  fetchMyTradePostsMock,
  fetchMyConversationsMock,
  fetchConversationDetailMock,
} = vi.hoisted(() => ({
  fetchMyProfileMock: vi.fn(),
  fetchMyTradePostsMock: vi.fn(),
  fetchMyConversationsMock: vi.fn(),
  fetchConversationDetailMock: vi.fn(),
}));

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: fetchMyProfileMock,
}));

vi.mock('../features/messages/api/messageListApi', () => ({
  fetchMyTradePosts: fetchMyTradePostsMock,
  fetchMyConversations: fetchMyConversationsMock,
  fetchConversationDetail: fetchConversationDetailMock,
}));

function createMember(role: MemberProfile['role'] = 'MEMBER'): MemberProfile {
  return {
    id: '8',
    role,
    name: '김꼬물',
    nickname: '블록사랑',
    email: 'member@example.com',
    phone: '01012345678',
    region: '서교동',
    profile_image_url: null,
  };
}

function createMyTradePost(overrides: Partial<MyTradePostItem> = {}): MyTradePostItem {
  return {
    id: '101',
    title: '아이 원목 교구 세트',
    trade_type: 'USED',
    price: 15000,
    status: 'AVAILABLE',
    category_id: '1',
    representative_image: null,
    created_at: '2026-12-22T06:00:00.000000Z',
    conversation_count: 2,
    new_message_count: 3,
    ...overrides,
  };
}

function createConversationSummary(
  overrides: Partial<ConversationSummary> = {},
): ConversationSummary {
  return {
    id: '201',
    post: {
      id: '101',
      title: '아이 원목 교구 세트',
      trade_type: 'USED',
      price: 15000,
      status: 'AVAILABLE',
      deleted: false,
      representative_image: null,
    },
    other_member: { id: '31', nickname: '봄이네' },
    last_message: {
      id: '501',
      conversation_id: '201',
      sequence_no: '1',
      sender: { id: '31', nickname: '봄이네' },
      kind: 'USER',
      body: '오늘 저녁 직거래 가능할까요?',
      system_event: null,
      created_at: '2026-12-22T09:00:00.000000Z',
    },
    last_message_at: '2026-12-22T09:00:00.000000Z',
    new_message_count: 2,
    ...overrides,
  };
}

function createConversationDetail(
  id: string,
  scope: 'THIS_CONVERSATION' | 'OTHER' | null = null,
): ConversationDetail {
  return {
    id,
    post: {
      id: '101',
      title: '아이 원목 교구 세트',
      trade_type: 'USED',
      price: 15000,
      status: scope ? 'RESERVED' : 'AVAILABLE',
      representative_image: null,
    },
    other_member: { id: '31', nickname: '봄이네' },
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
          id: scope === 'THIS_CONVERSATION' ? '901' : null,
          post_id: '101',
          scope,
          reserved_member: scope === 'THIS_CONVERSATION' ? { id: '31', nickname: '봄이네' } : null,
          status: 'RESERVED',
          created_at: null,
          ended_at: null,
        }
      : null,
  };
}

async function mountMessagesView(initialPath = '/messages') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: { template: '<div />' } },
      { path: '/trades', name: 'trades', component: { template: '<div />' } },
      { path: '/messages', name: 'messages', component: MessagesView },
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

  const wrapper = mount(MessagesView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('MessagesView (E01 / E01L / E01B)', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    clearAuthSession();
    window.sessionStorage.clear();
    fetchMyProfileMock.mockResolvedValue(createMember('MEMBER'));
    fetchMyTradePostsMock.mockResolvedValue({
      items: [],
      page: 1,
      size: 20,
      has_next: false,
    });
    fetchMyConversationsMock.mockResolvedValue({
      items: [],
      page: 1,
      size: 20,
      has_next: false,
    });
  });

  it('shows unauthenticated state instead of empty list when 401 occurs', async () => {
    fetchMyProfileMock.mockRejectedValue(
      new ApiError({ kind: 'api', code: 'UNAUTHENTICATED', message: '로그인 필요', status: 401 }),
    );

    const { wrapper, router } = await mountMessagesView();

    const authState = wrapper.find('[data-testid="messages-auth-state"]');
    expect(authState.exists()).toBe(true);
    expect(authState.text()).toContain('로그인이 필요해요');
    expect(wrapper.find('[data-testid="messages-empty-state"]').exists()).toBe(false);

    await authState.find('button').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=%2Fmessages');
  });

  it('shows FORBIDDEN state when member role is SELLER', async () => {
    fetchMyProfileMock.mockResolvedValue(createMember('SELLER'));

    const { wrapper } = await mountMessagesView();

    const authState = wrapper.find('[data-testid="messages-auth-state"]');
    expect(authState.exists()).toBe(true);
    expect(authState.text()).toContain('이 화면을 볼 수 없어요');
    expect(fetchMyTradePostsMock).not.toHaveBeenCalled();
  });

  it('renders E01 post list, handles search query sync, and distinguishes empty search vs empty list', async () => {
    fetchMyTradePostsMock
      .mockResolvedValueOnce({
        items: [
          createMyTradePost({
            id: '101',
            title: '아이 원목 교구 세트',
            trade_type: 'USED',
            price: 15000,
            conversation_count: 2,
            new_message_count: 3,
          }),
          createMyTradePost({
            id: '102',
            title: '신생아 속싸개 나눔',
            trade_type: 'GIVEAWAY',
            price: 0,
            conversation_count: 1,
            new_message_count: 0,
          }),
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
      })
      .mockResolvedValueOnce({
        items: [],
        page: 1,
        size: 20,
        has_next: false,
      });

    const { wrapper, router } = await mountMessagesView();

    const list = wrapper.find('[data-testid="author-posts-list"]');
    expect(list.exists()).toBe(true);
    expect(list.text()).toContain('대화 2개');
    expect(list.text()).toContain('새 쪽지 3');
    expect(list.text()).toContain('15,000원');
    expect(list.text()).toContain('무료 나눔');

    const searchInput = wrapper.find('[data-testid="messages-search-field"] input');
    await searchInput.setValue('유모차');
    await wrapper
      .find('[data-testid="messages-search-field"] button[aria-label="검색"]')
      .trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.q).toBe('유모차');
    expect(fetchMyTradePostsMock).toHaveBeenLastCalledWith(
      { q: '유모차', page: 1, size: 20 },
      expect.any(AbortSignal),
    );
    expect(wrapper.find('[data-testid="messages-empty-state"]').text()).toContain(
      '검색 결과가 없어요',
    );

    await wrapper.find('[data-testid="messages-empty-state"] button').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.q).toBeUndefined();
    expect(wrapper.find('[data-testid="messages-empty-state"]').text()).toContain(
      '등록한 판매·나눔 글이 없어요',
    );
  });

  it('navigates E01 -> E01L, resolves reservation priority/masking, navigates to detail, and returns to E01', async () => {
    fetchMyTradePostsMock.mockResolvedValue({
      items: [
        createMyTradePost({
          id: '101',
          title: '아이 원목 교구 세트',
          status: 'RESERVED',
          conversation_count: 2,
          new_message_count: 1,
        }),
      ],
      page: 1,
      size: 20,
      has_next: false,
    });

    const otherConv = createConversationSummary({
      id: '202',
      post: {
        id: '101',
        title: '아이 원목 교구 세트',
        trade_type: 'USED',
        price: 15000,
        status: 'RESERVED',
        deleted: false,
        representative_image: null,
      },
      other_member: { id: '32', nickname: '하늘맘' },
      last_message_at: '2026-12-22T10:00:00.000000Z',
    });
    const reservedConv = createConversationSummary({
      id: '201',
      post: {
        id: '101',
        title: '아이 원목 교구 세트',
        trade_type: 'USED',
        price: 15000,
        status: 'RESERVED',
        deleted: false,
        representative_image: null,
      },
      other_member: { id: '31', nickname: '봄이네' },
      last_message_at: '2026-12-22T08:00:00.000000Z',
    });

    fetchMyConversationsMock.mockResolvedValue({
      items: [otherConv, reservedConv],
      page: 1,
      size: 20,
      has_next: false,
    });
    fetchConversationDetailMock.mockImplementation(async (id: string) => {
      if (id === '201') {
        return createConversationDetail('201', 'THIS_CONVERSATION');
      }
      return createConversationDetail('202', 'OTHER');
    });

    const { wrapper, router } = await mountMessagesView();

    await wrapper.find('[data-testid="message-post-card-101"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query).toEqual({ perspective: 'AUTHOR', post_id: '101' });
    expect(wrapper.find('[data-testid="selected-post-summary"]').text()).toContain(
      '아이 원목 교구 세트',
    );

    const cards = wrapper.findAll('[data-testid^="conversation-card-"]');
    expect(cards).toHaveLength(2);
    expect(cards[0]?.attributes('data-testid')).toBe('conversation-card-201');
    expect(wrapper.find('[data-testid="conversation-reservation-badge-201"]').text()).toBe(
      '예약 상대',
    );
    expect(wrapper.find('[data-testid="conversation-reservation-badge-202"]').text()).toBe(
      '다른 상대와 예약 중',
    );
    expect(wrapper.find('[data-testid="conversation-card-202"]').text()).not.toContain('봄이네');

    await wrapper.find('[data-testid="conversation-card-201"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/messages/201');

    await router.push('/messages?perspective=AUTHOR&post_id=101');
    await flushPromises();

    await wrapper.find('[data-testid="back-to-author-posts"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.query.post_id).toBeUndefined();
    expect(wrapper.find('[data-testid="author-posts-list"]').exists()).toBe(true);
  });

  it('renders E01B requester tab with 내 예약 / 다른 상대와 예약 중 and deleted post badge', async () => {
    const myReserved = createConversationSummary({
      id: '301',
      post: {
        id: '105',
        title: '아기띠 새상품',
        trade_type: 'USED',
        price: 30000,
        status: 'RESERVED',
        deleted: false,
        representative_image: null,
      },
      other_member: { id: '41', nickname: '판매자A' },
    });
    const otherReservedDeleted = createConversationSummary({
      id: '302',
      post: {
        id: '106',
        title: '접이식 아기 욕조',
        trade_type: 'GIVEAWAY',
        price: 0,
        status: 'RESERVED',
        deleted: true,
        representative_image: null,
      },
      other_member: { id: '42', nickname: '판매자B' },
    });

    fetchMyConversationsMock.mockResolvedValue({
      items: [myReserved, otherReservedDeleted],
      page: 1,
      size: 20,
      has_next: false,
    });
    fetchConversationDetailMock.mockImplementation(async (id: string) => {
      if (id === '301') {
        return createConversationDetail('301', 'THIS_CONVERSATION');
      }
      return createConversationDetail('302', 'OTHER');
    });

    const { wrapper, router } = await mountMessagesView();

    await wrapper.find('[data-testid="tab-requester"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.perspective).toBe('REQUESTER');
    expect(fetchMyConversationsMock).toHaveBeenCalledWith(
      { perspective: 'REQUESTER', post_id: undefined, q: undefined, page: 1, size: 20 },
      expect.any(AbortSignal),
    );
    expect(wrapper.find('[data-testid="conversation-reservation-badge-301"]').text()).toBe(
      '내 예약',
    );
    const secondCard = wrapper.find('[data-testid="conversation-card-302"]');
    expect(secondCard.text()).toContain('다른 상대와 예약 중');
    expect(secondCard.text()).toContain('삭제된 글');
    expect(secondCard.text()).not.toContain('블록사랑');
  });

  it('shows error states without empty list on 500, 404, or invalid post_id and preserves q on retry', async () => {
    fetchMyTradePostsMock
      .mockRejectedValueOnce(
        new ApiError({ kind: 'api', code: 'HTTP_500', message: '서버 오류', status: 500 }),
      )
      .mockResolvedValueOnce({
        items: [createMyTradePost({ id: '101', title: '유모차' })],
        page: 1,
        size: 20,
        has_next: false,
      });

    const { wrapper, router } = await mountMessagesView('/messages?perspective=AUTHOR&q=유모차');

    expect(wrapper.find('[data-testid="messages-error-state"]').text()).toContain(
      '연결을 확인해 주세요',
    );
    expect(wrapper.find('[data-testid="messages-empty-state"]').exists()).toBe(false);
    expect(router.currentRoute.value.query.q).toBe('유모차');

    await wrapper.find('[data-testid="messages-error-state"] button').trigger('click');
    await flushPromises();

    expect(fetchMyTradePostsMock).toHaveBeenLastCalledWith(
      { q: '유모차', page: 1, size: 20 },
      expect.any(AbortSignal),
    );
    expect(wrapper.find('[data-testid="author-posts-list"]').exists()).toBe(true);

    fetchMyConversationsMock.mockRejectedValueOnce(
      new ApiError({ kind: 'api', code: 'RESOURCE_NOT_FOUND', message: '없음', status: 404 }),
    );
    await router.push('/messages?perspective=AUTHOR&post_id=999');
    await flushPromises();

    expect(wrapper.find('[data-testid="messages-error-state"]').text()).toContain(
      '게시글을 찾을 수 없어요',
    );
    expect(wrapper.find('[data-testid="messages-empty-state"]').exists()).toBe(false);

    await router.push('/messages?perspective=AUTHOR&post_id=abc');
    await flushPromises();

    expect(wrapper.find('[data-testid="messages-error-state"]').text()).toContain(
      '게시글을 찾을 수 없어요',
    );
    expect(wrapper.find('[data-testid="messages-empty-state"]').exists()).toBe(false);
  });
});
