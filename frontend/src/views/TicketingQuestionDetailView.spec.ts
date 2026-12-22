import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fetchSaleDetail } from '../features/ticketing/api/saleDetailApi';
import {
  deleteProductQuestion,
  fetchProductQuestionDetail,
  updateProductQuestion,
} from '../features/ticketing/api/saleQnaApi';
import {
  clearQuestionDraft,
  editQuestionDraftKey,
  loadQuestionDraft,
} from '../features/ticketing/store/qnaDraftStore';
import type { ProductQuestion, SaleDetail } from '../features/ticketing/types';
import { ApiError } from '../types/apiError';
import TicketingQuestionDetailView from './TicketingQuestionDetailView.vue';

vi.mock('../features/ticketing/api/saleDetailApi', () => ({
  fetchSaleDetail: vi.fn(),
}));

vi.mock('../features/ticketing/api/saleQnaApi', () => ({
  fetchProductQuestionDetail: vi.fn(),
  updateProductQuestion: vi.fn(),
  deleteProductQuestion: vi.fn(),
}));

const mockedFetchSaleDetail = vi.mocked(fetchSaleDetail);
const mockedFetchQuestionDetail = vi.mocked(fetchProductQuestionDetail);
const mockedUpdateQuestion = vi.mocked(updateProductQuestion);
const mockedDeleteQuestion = vi.mocked(deleteProductQuestion);

function createSaleDetail(): SaleDetail {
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
  };
}

function createQuestion(overrides: Partial<ProductQuestion> = {}): ProductQuestion {
  return {
    id: '1201',
    sale_id: '801',
    author: { id: '7', nickname: '육아친구' },
    title: '보관함도 함께 들어 있나요?',
    body: '기본 구성에 보관함이 포함되는지 궁금합니다.',
    answer_status: 'WAITING',
    current_answer: null,
    created_at: '2026-12-14T01:00:00.000000Z',
    updated_at: '2026-12-14T01:00:00.000000Z',
    can_edit: true,
    can_delete: true,
    ...overrides,
  };
}

async function mountDetailView(initialPath = '/ticketing/801/questions/1201') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ticketing/:id', component: { template: '<div>상품상세</div>' } },
      { path: '/ticketing/:id/questions/:questionId', component: TicketingQuestionDetailView },
      { path: '/login', component: { template: '<div>로그인</div>' } },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(TicketingQuestionDetailView, {
    global: { plugins: [router] },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('TicketingQuestionDetailView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.sessionStorage.clear();
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());
  });

  afterEach(() => {
    clearQuestionDraft(editQuestionDraftKey('1201'));
    document.body.innerHTML = '';
  });

  it('allows editing waiting question and updates content on save', async () => {
    mockedFetchQuestionDetail.mockResolvedValue(createQuestion());
    mockedUpdateQuestion.mockResolvedValue(
      createQuestion({
        title: '보관함 전체 크기 문의',
        body: '보관함의 가로, 세로, 높이를 알려 주세요.',
      }),
    );

    const { wrapper } = await mountDetailView();

    expect(wrapper.get('[data-testid="question-status-badge"]').text()).toBe('답변 대기');
    expect(wrapper.find('[data-testid="question-edit-button"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="question-delete-button"]').exists()).toBe(true);

    await wrapper.get('[data-testid="question-edit-button"]').trigger('click');
    await wrapper.get('input[name="edit-title"]').setValue('보관함 전체 크기 문의');
    await wrapper
      .get('textarea[name="edit-body"]')
      .setValue('보관함의 가로, 세로, 높이를 알려 주세요.');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(mockedUpdateQuestion).toHaveBeenCalledWith(
      '1201',
      {
        title: '보관함 전체 크기 문의',
        body: '보관함의 가로, 세로, 높이를 알려 주세요.',
      },
      expect.any(AbortSignal),
    );
    expect(wrapper.get('[data-testid="question-title"]').text()).toBe('보관함 전체 크기 문의');
    expect(loadQuestionDraft(editQuestionDraftKey('1201'))).toBeNull();
    wrapper.unmount();
  });

  it('restricts edit button for answered question (B01QA) while keeping delete available', async () => {
    mockedFetchQuestionDetail.mockResolvedValue(
      createQuestion({
        answer_status: 'ANSWERED',
        can_edit: false,
        can_delete: true,
        current_answer: {
          id: '1251',
          body: '36개월 이상 사용을 권장합니다.',
          created_at: '2026-12-14T02:00:00.000000Z',
          updated_at: '2026-12-14T02:00:00.000000Z',
        },
      }),
    );

    const { wrapper } = await mountDetailView();

    expect(wrapper.get('[data-testid="question-status-badge"]').text()).toBe('답변 완료');
    expect(wrapper.get('[data-testid="question-answer-body"]').text()).toContain(
      '36개월 이상 사용을 권장합니다.',
    );
    expect(wrapper.find('[data-testid="question-edit-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="question-edit-restricted-notice"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="question-delete-button"]').exists()).toBe(true);
    wrapper.unmount();
  });

  it('syncs answered state when edit fails with 409 QUESTION_ALREADY_ANSWERED', async () => {
    mockedFetchQuestionDetail.mockResolvedValueOnce(createQuestion()).mockResolvedValueOnce(
      createQuestion({
        answer_status: 'ANSWERED',
        can_edit: false,
        can_delete: true,
        current_answer: {
          id: '1251',
          body: '보관함 포함입니다.',
          created_at: '2026-12-14T02:00:00.000000Z',
          updated_at: '2026-12-14T02:00:00.000000Z',
        },
      }),
    );

    mockedUpdateQuestion.mockRejectedValue(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'QUESTION_ALREADY_ANSWERED',
        message: '이미 답변이 등록되어 수정할 수 없습니다.',
      }),
    );

    const { wrapper } = await mountDetailView();

    await wrapper.get('[data-testid="question-edit-button"]').trigger('click');
    await wrapper.get('input[name="edit-title"]').setValue('수정 시도');
    await wrapper.get('form').trigger('submit');
    await flushPromises();

    expect(wrapper.find('[data-testid="question-edit-form"]').exists()).toBe(false);
    expect(wrapper.get('[data-testid="question-answer-body"]').text()).toContain(
      '보관함 포함입니다.',
    );
    expect(wrapper.find('[data-testid="question-edit-button"]').exists()).toBe(false);
    wrapper.unmount();
  });

  it('requires confirmation dialog before deleting and navigates back to Q&A tab', async () => {
    mockedFetchQuestionDetail.mockResolvedValue(createQuestion());
    mockedDeleteQuestion.mockResolvedValue();

    const { wrapper, router } = await mountDetailView();

    await wrapper.get('[data-testid="question-delete-button"]').trigger('click');
    await flushPromises();

    expect(document.body.textContent).toContain('문의를 삭제할까요?');
    const confirmBtn = Array.from(document.body.querySelectorAll('button')).find((button) =>
      button.textContent?.includes('삭제하기'),
    );
    expect(confirmBtn).toBeTruthy();
    confirmBtn!.click();
    await flushPromises();

    expect(mockedDeleteQuestion).toHaveBeenCalledWith('1201', expect.any(AbortSignal));
    expect(router.currentRoute.value.fullPath).toBe('/ticketing/801?tab=qna&qnaNotice=deleted');
    wrapper.unmount();
  });

  it('blocks access to other users or deleted questions (404) without exposing existence', async () => {
    mockedFetchQuestionDetail.mockRejectedValue(
      new ApiError({
        kind: 'api',
        status: 404,
        code: 'RESOURCE_NOT_FOUND',
        message: '문의를 찾을 수 없습니다.',
      }),
    );

    const { wrapper } = await mountDetailView('/ticketing/801/questions/9999');

    expect(wrapper.find('[data-testid="question-detail-not_found"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('문의를 찾을 수 없어요');
    expect(wrapper.find('[data-testid="question-edit-button"]').exists()).toBe(false);
    wrapper.unmount();
  });

  it('prompts login when unauthenticated (401) accesses question detail', async () => {
    mockedFetchQuestionDetail.mockRejectedValue(
      new ApiError({
        kind: 'api',
        status: 401,
        code: 'UNAUTHORIZED',
        message: '로그인이 필요합니다.',
      }),
    );

    const { wrapper, router } = await mountDetailView('/ticketing/801/questions/1201');

    expect(wrapper.find('[data-testid="question-detail-auth"]').exists()).toBe(true);
    await wrapper.get('button').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe(
      '/login?redirect=%2Fticketing%2F801%2Fquestions%2F1201',
    );
    wrapper.unmount();
  });
});
