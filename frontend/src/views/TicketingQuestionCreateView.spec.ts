import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fetchSaleDetail } from '../features/ticketing/api/saleDetailApi';
import { createProductQuestion } from '../features/ticketing/api/saleQnaApi';
import {
  clearQuestionDraft,
  createQuestionDraftKey,
  loadQuestionDraft,
  saveQuestionDraft,
} from '../features/ticketing/store/qnaDraftStore';
import type { ProductQuestion, SaleDetail } from '../features/ticketing/types';
import { ApiError } from '../types/apiError';
import TicketingQuestionCreateView from './TicketingQuestionCreateView.vue';

vi.mock('../features/ticketing/api/saleDetailApi', () => ({
  fetchSaleDetail: vi.fn(),
}));

vi.mock('../features/ticketing/api/saleQnaApi', () => ({
  createProductQuestion: vi.fn(),
}));

const mockedFetchSaleDetail = vi.mocked(fetchSaleDetail);
const mockedCreateProductQuestion = vi.mocked(createProductQuestion);

function createSaleDetail(overrides: Partial<SaleDetail> = {}): SaleDetail {
  return {
    id: '801',
    product_id: '601',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: { id: '20', display_name: '봄봄키즈' },
    unit_price: 24000,
    delivery_fee: 3000,
    starts_at: '2026-12-14T01:00:00.000000Z',
    ends_at: '2026-12-14T09:00:00.000000Z',
    display_status: 'ON_SALE',
    remaining_quantity: 28,
    per_member_limit: 2,
    product: {
      id: '601',
      category_id: '11',
      name: '아기 블록 기본 세트',
      gallery: [],
    },
    viewer: {
      remaining_limit: 2,
      purchasable_quantity: 2,
      pending_order_ids: [],
      action: 'BUY',
      role: 'MEMBER',
    },
    ...overrides,
  };
}

function createQuestionResponse(overrides: Partial<ProductQuestion> = {}): ProductQuestion {
  return {
    id: '1201',
    sale_id: '801',
    author: { id: '7', nickname: '육아친구' },
    title: '보관함 크기가 궁금합니다',
    body: '블록을 모두 넣은 보관함의 가로와 세로 크기를 알려 주세요.',
    answer_status: 'WAITING',
    current_answer: null,
    created_at: '2026-12-14T01:00:00.000000Z',
    updated_at: '2026-12-14T01:00:00.000000Z',
    can_edit: true,
    can_delete: true,
    ...overrides,
  };
}

async function mountCreateView(initialPath = '/ticketing/801/questions/new') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ticketing', component: { template: '<div>목록</div>' } },
      { path: '/ticketing/:id', component: { template: '<div>상세</div>' } },
      { path: '/ticketing/:id/questions/new', component: TicketingQuestionCreateView },
      {
        path: '/ticketing/:id/questions/:questionId',
        component: { template: '<div>문의상세</div>' },
      },
      { path: '/login', component: { template: '<div>로그인</div>' } },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(TicketingQuestionCreateView, {
    global: { plugins: [router] },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('TicketingQuestionCreateView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.sessionStorage.clear();
  });

  afterEach(() => {
    clearQuestionDraft(createQuestionDraftKey('801'));
  });

  it('shows login gate for guest viewers and preserves redirect', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail({ viewer: null }));

    const { wrapper, router } = await mountCreateView();

    expect(wrapper.find('[data-testid="question-create-guest"]').exists()).toBe(true);
    await wrapper.get('[data-testid="question-create-login-button"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.fullPath).toBe(
      '/login?redirect=%2Fticketing%2F801%2Fquestions%2Fnew',
    );
    wrapper.unmount();
  });

  it('submits a private question, blocks duplicate clicks, clears draft, and navigates to detail', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());

    let resolveCreate!: (value: ProductQuestion) => void;
    mockedCreateProductQuestion.mockImplementation(
      () =>
        new Promise<ProductQuestion>((resolve) => {
          resolveCreate = resolve;
        }),
    );

    const { wrapper, router } = await mountCreateView();

    await wrapper.get('input[name="title"]').setValue('보관함 크기가 궁금합니다');
    await wrapper
      .get('textarea[name="body"]')
      .setValue('블록을 모두 넣은 보관함의 가로와 세로 크기를 알려 주세요.');

    const submitBtn = wrapper.get('[data-testid="question-submit-button"]');
    await submitBtn.trigger('click');
    await submitBtn.trigger('click');

    expect(mockedCreateProductQuestion).toHaveBeenCalledTimes(1);
    expect(mockedCreateProductQuestion).toHaveBeenCalledWith(
      '801',
      {
        title: '보관함 크기가 궁금합니다',
        body: '블록을 모두 넣은 보관함의 가로와 세로 크기를 알려 주세요.',
      },
      expect.any(AbortSignal),
    );

    resolveCreate(createQuestionResponse());
    await flushPromises();

    expect(loadQuestionDraft(createQuestionDraftKey('801'))).toBeNull();
    expect(router.currentRoute.value.fullPath).toBe('/ticketing/801/questions/1201');
    wrapper.unmount();
  });

  it('preserves input and draft when session expires (401) and restores on return', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());
    mockedCreateProductQuestion.mockRejectedValue(
      new ApiError({
        kind: 'api',
        status: 401,
        code: 'TOKEN_EXPIRED',
        message: '인증이 만료되었습니다.',
      }),
    );

    const { wrapper } = await mountCreateView();

    await wrapper.get('input[name="title"]').setValue('세션 만료 테스트 제목');
    await wrapper.get('textarea[name="body"]').setValue('세션 만료되어도 본문이 남아야 합니다.');
    await wrapper.get('[data-testid="question-submit-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.get('[data-testid="question-submit-error"]').text()).toContain('로그인이 만료');
    expect((wrapper.get('input[name="title"]').element as HTMLInputElement).value).toBe(
      '세션 만료 테스트 제목',
    );
    expect((wrapper.get('textarea[name="body"]').element as HTMLTextAreaElement).value).toBe(
      '세션 만료되어도 본문이 남아야 합니다.',
    );
    expect(wrapper.find('[data-testid="question-relogin-button"]').exists()).toBe(true);
    expect(loadQuestionDraft(createQuestionDraftKey('801'))?.title).toBe('세션 만료 테스트 제목');

    wrapper.unmount();

    // 재방문 시 draft 복원
    const { wrapper: restoredWrapper } = await mountCreateView();
    expect(restoredWrapper.find('[data-testid="question-draft-restored"]').exists()).toBe(true);
    expect((restoredWrapper.get('input[name="title"]').element as HTMLInputElement).value).toBe(
      '세션 만료 테스트 제목',
    );
    restoredWrapper.unmount();
  });

  it('keeps input and guides user to check my-questions list when response is lost (network error)', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());
    mockedCreateProductQuestion.mockRejectedValue(
      new ApiError({
        kind: 'network',
        status: null,
        code: 'NETWORK_ERROR',
        message: '네트워크 오류',
      }),
    );

    const { wrapper, router } = await mountCreateView();

    await wrapper.get('input[name="title"]').setValue('응답 유실 문의');
    await wrapper.get('textarea[name="body"]').setValue('등록 여부를 목록에서 확인해야 합니다.');
    await wrapper.get('[data-testid="question-submit-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.get('[data-testid="question-submit-error"]').text()).toContain(
      '내 문의 목록을 먼저 확인',
    );
    expect((wrapper.get('input[name="title"]').element as HTMLInputElement).value).toBe(
      '응답 유실 문의',
    );

    await wrapper.get('[data-testid="question-check-list-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/ticketing/801?tab=qna');

    wrapper.unmount();
  });

  it('restores saved draft even when entered directly', async () => {
    saveQuestionDraft(createQuestionDraftKey('801'), '임시 제목', '임시 본문');
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());

    const { wrapper } = await mountCreateView();
    expect((wrapper.get('input[name="title"]').element as HTMLInputElement).value).toBe(
      '임시 제목',
    );
    expect((wrapper.get('textarea[name="body"]').element as HTMLTextAreaElement).value).toBe(
      '임시 본문',
    );
    wrapper.unmount();
  });
});
