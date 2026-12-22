import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../types/apiError';
import type { MemberProfile } from '../features/auth/types';
import {
  clearAuthSession,
  setAuthenticatedMember,
} from '../features/auth/composables/useAuthSession';
import type { ConversationDetail, ConversationSummary, TradeDetail } from '../features/trade/types';
import TradeDetailView from './TradeDetailView.vue';

const {
  fetchTradeDetailMock,
  fetchMyTradeConversationsMock,
  fetchConversationDetailMock,
  fetchMyProfileMock,
} = vi.hoisted(() => ({
  fetchTradeDetailMock: vi.fn(),
  fetchMyTradeConversationsMock: vi.fn(),
  fetchConversationDetailMock: vi.fn(),
  fetchMyProfileMock: vi.fn(),
}));

vi.mock('../features/trade/api/tradeDetailApi', () => ({
  fetchTradeDetail: fetchTradeDetailMock,
  fetchMyTradeConversations: fetchMyTradeConversationsMock,
  fetchConversationDetail: fetchConversationDetailMock,
  createOrGetTradeConversation: vi.fn(),
}));

vi.mock('../features/auth/api/authApi', () => ({
  fetchMyProfile: fetchMyProfileMock,
}));

function createMember(role: MemberProfile['role']): MemberProfile {
  return {
    id: role === 'MEMBER' ? '8' : '99',
    role,
    name: '테스터',
    nickname: '블록사랑',
    email: 'tester@example.com',
    phone: '01012345678',
    region: '역삼동',
    profile_image_url: null,
  };
}

function createTradeDetail(overrides: Partial<TradeDetail> = {}): TradeDetail {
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
    representative_image: {
      id: '502',
      purpose: 'TRADE_IMAGE',
      mime_type: 'image/jpeg',
      byte_size: 184320,
      content_url: '/api/v1/files/502/content',
    },
    created_at: '2026-12-22T06:00:00.000000Z',
    body: '아이가 아끼며 사용한 원목 장난감이에요.\n구성품 모두 있습니다.',
    meeting_place: '마포역 2번 출구',
    images: [
      {
        id: '502',
        purpose: 'TRADE_IMAGE',
        mime_type: 'image/jpeg',
        byte_size: 184320,
        content_url: '/api/v1/files/502/content',
      },
    ],
    author: {
      id: '7',
      nickname: '봄이네',
    },
    viewer: {
      is_author: false,
      can_edit: false,
      can_delete: false,
      can_message: true,
    },
    ...overrides,
  };
}

function createConversationSummary(id = '401'): ConversationSummary {
  return {
    id,
    post: {
      id: '101',
      title: '아이 원목 장난감 정리해요',
      trade_type: 'USED',
      price: 15000,
      status: 'RESERVED',
      representative_image: null,
    },
    other_member: { id: '7', nickname: '봄이네' },
    last_message: null,
    last_message_at: null,
    new_message_count: 0,
  };
}

function createConversationDetail(
  scope: 'THIS_CONVERSATION' | 'OTHER',
  id = '401',
): ConversationDetail {
  return {
    id,
    post: {
      id: '101',
      title: '아이 원목 장난감 정리해요',
      trade_type: 'USED',
      price: 15000,
      status: 'RESERVED',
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
    reservation:
      scope === 'OTHER'
        ? {
            id: null,
            post_id: '101',
            scope: 'OTHER',
            reserved_member: null,
            status: 'RESERVED',
            created_at: null,
            ended_at: null,
          }
        : {
            id: '901',
            post_id: '101',
            scope: 'THIS_CONVERSATION',
            reserved_member: { id: '8', nickname: '블록사랑' },
            status: 'RESERVED',
            created_at: '2026-12-22T06:10:00.000000Z',
            ended_at: null,
          },
  };
}

async function mountTradeDetail(initialPath = '/trades/101') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/trades', name: 'trades', component: { template: '<div />' } },
      { path: '/trades/:id', name: 'trade-detail', component: TradeDetailView },
      { path: '/trades/:id/contact', name: 'trade-contact', component: { template: '<div />' } },
      { path: '/trades/:id/edit', name: 'trade-edit', component: { template: '<div />' } },
      { path: '/trades/:id/report', name: 'trade-report', component: { template: '<div />' } },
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

  const wrapper = mount(TradeDetailView, {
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

describe('TradeDetailView (D01)', () => {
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

  it('renders photo, price, region, description, and member message/report entry without platform payment UI', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(createTradeDetail());

    const { wrapper, router } = await mountTradeDetail();

    expect(wrapper.find('[data-testid="trade-gallery-main-image"]').attributes('src')).toBe(
      '/api/v1/files/502/content',
    );
    expect(wrapper.find('[data-testid="trade-detail-title"]').text()).toBe(
      '아이 원목 장난감 정리해요',
    );
    expect(wrapper.find('[data-testid="trade-detail-price"]').text()).toBe('15,000원');
    expect(wrapper.find('[data-testid="trade-detail-region"]').text()).toBe(
      '서울특별시 마포구 서교동',
    );
    expect(wrapper.find('[data-testid="trade-meeting-place"]').text()).toBe('마포역 2번 출구');
    expect(wrapper.find('[data-testid="trade-detail-body"]').text()).toContain(
      '아이가 아끼며 사용한 원목 장난감이에요.',
    );

    // 플랫폼 결제·거래 신청서 문구가 노출되지 않아야 한다.
    const fullText = wrapper.text();
    expect(fullText).not.toContain('거래 신청서');
    expect(fullText).not.toContain('신청 내역');
    expect(fullText).not.toContain('바로 결제');

    await wrapper.find('[data-testid="trade-primary-cta"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/trades/101/contact');
  });

  it('shows edit/delete controls only for AVAILABLE author posts and hides report entry', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(
      createTradeDetail({
        status: 'AVAILABLE',
        viewer: { is_author: true, can_edit: true, can_delete: true, can_message: false },
      }),
    );

    const { wrapper, router } = await mountTradeDetail();

    expect(wrapper.find('[data-testid="trade-report-open-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-author-edit-button"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="trade-author-delete-button"]').exists()).toBe(true);

    await wrapper.find('[data-testid="trade-author-edit-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/trades/101/edit');
  });

  it('shows author inbox CTA and locks edit/delete when author post is RESERVED', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(
      createTradeDetail({
        status: 'RESERVED',
        viewer: { is_author: true, can_edit: false, can_delete: false, can_message: false },
      }),
    );

    const { wrapper, router } = await mountTradeDetail();

    expect(wrapper.find('[data-testid="trade-author-edit-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-author-delete-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-primary-cta"]').text()).toContain('받은 쪽지 확인');

    await wrapper.find('[data-testid="trade-primary-cta"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/messages?perspective=AUTHOR&post_id=101');
  });

  it('displays OTHER reservation notice without exposing reserved member identity', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(createTradeDetail({ status: 'RESERVED' }));
    fetchMyTradeConversationsMock.mockResolvedValue({
      items: [createConversationSummary('401')],
      page: 1,
      size: 1,
      has_next: false,
    });
    fetchConversationDetailMock.mockResolvedValue(createConversationDetail('OTHER', '401'));

    const { wrapper } = await mountTradeDetail();

    const notice = wrapper.find('[data-testid="trade-reservation-notice"]');
    expect(notice.exists()).toBe(true);
    expect(notice.attributes('data-reservation-scope')).toBe('OTHER');
    expect(notice.text()).toContain('다른 회원과 예약 중인 물품이에요');
    expect(wrapper.find('[data-testid="trade-primary-cta"]').text()).toContain(
      '기존 쪽지 이어가기',
    );
  });

  it('allows opening existing conversation on COMPLETED post, and blocks new conversation when none exists', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockResolvedValue(
      createTradeDetail({
        status: 'COMPLETED',
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
    );
    fetchMyTradeConversationsMock.mockResolvedValueOnce({
      items: [createConversationSummary('401')],
      page: 1,
      size: 1,
      has_next: false,
    });

    const first = await mountTradeDetail();
    expect(first.wrapper.find('[data-testid="trade-primary-cta"]').text()).toContain(
      '기존 대화 보기',
    );
    await first.wrapper.find('[data-testid="trade-primary-cta"]').trigger('click');
    await flushPromises();
    expect(first.router.currentRoute.value.fullPath).toBe('/messages/401');

    fetchMyTradeConversationsMock.mockResolvedValueOnce({
      items: [],
      page: 1,
      size: 1,
      has_next: false,
    });

    const second = await mountTradeDetail();
    const disabledBtn = second.wrapper.find('[data-testid="trade-primary-cta"]');
    expect(disabledBtn.attributes('disabled')).toBeDefined();
    expect(disabledBtn.text()).toContain('새 대화 불가');
  });

  it('redirects guest to login with return path when reporting a post', async () => {
    fetchTradeDetailMock.mockResolvedValue(
      createTradeDetail({
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
    );

    const { wrapper, router } = await mountTradeDetail();
    await wrapper.find('[data-testid="trade-report-open-button"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="trade-report-confirm-button"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=%2Ftrades%2F101%2Freport');
  });

  it('hides sticky action bar and report entry for ADMIN role', async () => {
    setAuthenticatedMember(createMember('ADMIN'));
    fetchTradeDetailMock.mockResolvedValue(
      createTradeDetail({
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
    );

    const { wrapper } = await mountTradeDetail();

    expect(wrapper.find('[data-testid="sticky-action-bar"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-report-open-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-action-helper"]').text()).toContain('관리자');
  });

  it('shows deleted guide with existing conversation inbox CTA and never exposes original post content on 404', async () => {
    setAuthenticatedMember(createMember('MEMBER'));
    fetchTradeDetailMock.mockRejectedValue(
      new ApiError({ kind: 'api', code: 'RESOURCE_NOT_FOUND', message: '삭제된 글', status: 404 }),
    );

    const { wrapper, router } = await mountTradeDetail();

    expect(wrapper.find('[data-testid="trade-detail-deleted"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="trade-detail-title"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-detail-body"]').exists()).toBe(false);

    await wrapper.find('[data-testid="trade-deleted-messages-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/messages');
  });
});
