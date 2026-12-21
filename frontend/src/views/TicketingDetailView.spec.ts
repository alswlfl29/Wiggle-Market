import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  fetchSaleCertification,
  fetchSaleDetail,
  fetchSaleNotice,
} from '../features/ticketing/api/saleDetailApi';
import type {
  SaleCertificationView,
  SaleDetail,
  SaleNoticeView,
} from '../features/ticketing/types';
import { ApiError } from '../types/apiError';
import TicketingDetailView from './TicketingDetailView.vue';

vi.mock('../features/ticketing/api/saleDetailApi', () => ({
  fetchSaleDetail: vi.fn(),
  fetchSaleNotice: vi.fn(),
  fetchSaleCertification: vi.fn(),
}));

const mockedFetchSaleDetail = vi.mocked(fetchSaleDetail);
const mockedFetchSaleNotice = vi.mocked(fetchSaleNotice);
const mockedFetchSaleCertification = vi.mocked(fetchSaleCertification);

function createSaleDetail(overrides: Partial<SaleDetail> = {}): SaleDetail {
  return {
    id: '801',
    product_id: '601',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: {
      id: '20',
      display_name: '꼬물 장난감 상점',
    },
    representative_image: {
      id: '501',
      purpose: 'PRODUCT_GALLERY',
      mime_type: 'image/jpeg',
      byte_size: 184320,
      content_url: '/api/v1/files/501/content',
      created_at: '2026-12-14T01:00:00.000000Z',
    },
    unit_price: 24000,
    delivery_fee: 3000,
    starts_at: '2026-12-14T01:00:00.000000Z',
    ends_at: '2026-12-14T09:00:00.000000Z',
    display_status: 'ON_SALE',
    remaining_quantity: 28,
    product: {
      id: '601',
      category_id: '11',
      name: '아기 블록 기본 세트',
      model_name: 'BB-01',
      seller_sku: 'BB001',
      brand: '꼬물토이',
      manufacturer: '꼬물완구',
      manufactured_date: '2026-10',
      manufacture_date_precision: 'MONTH',
      attribute_values: {
        material: '합성수지',
        recommended_age: '36개월 이상',
      },
      description_doc: {
        type: 'doc',
        content: [
          {
            type: 'paragraph',
            content: [
              { type: 'text', text: '블록 30개와 보관함으로 구성된 유아용 블록 세트입니다.' },
            ],
          },
        ],
      },
      gallery: [
        {
          id: '501',
          purpose: 'PRODUCT_GALLERY',
          mime_type: 'image/jpeg',
          byte_size: 184320,
          content_url: '/api/v1/files/501/content',
          created_at: '2026-12-14T01:00:00.000000Z',
        },
      ],
    },
    per_member_limit: 2,
    dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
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

function createNoticeView(): SaleNoticeView {
  return {
    sale_id: '801',
    notice_group_code: 'CHILDREN_TOY',
    fields: [
      { field_key: 'material', label: '재질', value: '합성수지' },
      { field_key: 'country_of_origin', label: '제조국', value: '대한민국' },
    ],
    quality_assurance: '구매일로부터 1년간 품질보증. A/S 02-1234-5678',
  };
}

function createCertificationView(
  overrides: Partial<SaleCertificationView> = {},
): SaleCertificationView {
  return {
    sale_id: '801',
    seller_input: {
      category_id: '11',
      name: '아기 블록 기본 세트',
      model_name: 'BB-01',
      manufacturer: '꼬물완구',
      certification_type: 'SAFETY_CONFIRMATION',
      certification_number: 'CB061R0000-6001',
    },
    checks: [
      {
        check_kind: 'CERTIFICATION',
        result_status: 'SUCCESS',
        match_status: 'MATCH',
        checked_at: '2026-12-14T01:00:00.000000Z',
        restriction_found: false,
        source: {
          provider: 'SAFETY_KOREA',
          api_id: 'SAFETY-01',
          display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세',
        },
        official_records: [
          {
            certification_number: 'CB061R0000-6001',
            product_name: '아기 블록 기본 세트',
            model_name: 'BB-01',
            manufacturer: '꼬물완구',
            certification_status: 'VALID',
            certification_status_raw: '적합',
          },
        ],
        differences: [],
      },
      {
        check_kind: 'RECALL',
        result_status: 'EMPTY',
        match_status: 'NOT_APPLICABLE',
        checked_at: '2026-12-14T01:00:00.000000Z',
        restriction_found: false,
        domestic: {
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          restriction_found: false,
          checked_at: '2026-12-14T01:00:00.000000Z',
          official_records: [],
          differences: [],
        },
        foreign: {
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          restriction_found: false,
          checked_at: '2026-12-14T01:00:00.000000Z',
          official_records: [],
          differences: [],
        },
      },
    ],
    guidance: ['조회 시점의 공공 데이터를 보여 주며 제품의 안전을 보장하지 않습니다.'],
    ...overrides,
  };
}

async function mountDetailView(initialPath = '/ticketing/801') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ticketing', component: { template: '<div>목록</div>' } },
      { path: '/ticketing/:id', component: TicketingDetailView },
      { path: '/ticketing/:id/order', component: { template: '<div>주문</div>' } },
      { path: '/login', component: { template: '<div>로그인</div>' } },
      { path: '/orders/:orderId', component: { template: '<div>주문 상세</div>' } },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(TicketingDetailView, {
    global: { plugins: [router] },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('TicketingDetailView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    document.body.innerHTML = '';
  });

  it('hides personal limit and private Q&A for guests and preserves redirect on login CTA', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail({ viewer: null }));

    const { wrapper, router } = await mountDetailView('/ticketing/801');

    expect(wrapper.get('[data-testid="sale-title"]').text()).toBe('아기 블록 기본 세트');
    expect(wrapper.get('[data-testid="sale-price"]').text()).toBe('24,000원');
    expect(wrapper.find('[data-testid="viewer-remaining-limit"]').exists()).toBe(false);

    // Q&A 탭 전환 시 비회원에게는 내 질문 대신 로그인 안내 표시
    await wrapper.get('[data-testid="tab-qna"]').trigger('click');
    await flushPromises();
    expect(wrapper.find('[data-testid="qna-guest-notice"]').exists()).toBe(true);
    expect(router.currentRoute.value.query.tab).toBe('qna');

    // 하단 CTA 클릭 시 현재 경로(탭 포함)로 복귀 가능한 로그인 경로 이동
    const cta = wrapper.get('[data-testid="sale-primary-cta"]');
    expect(cta.text()).toContain('로그인하고 구매하기');
    await cta.trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe(
      '/login?redirect=%2Fticketing%2F801%3Ftab%3Dqna',
    );

    wrapper.unmount();
  });

  it('routes to existing order instead of repurchase when member has a pending order', async () => {
    mockedFetchSaleDetail.mockResolvedValue(
      createSaleDetail({
        viewer: {
          remaining_limit: 1,
          purchasable_quantity: 1,
          pending_order_ids: ['9001'],
          action: 'CHECK_ORDER',
          role: 'MEMBER',
        },
      }),
    );

    const { wrapper, router } = await mountDetailView('/ticketing/801');

    expect(wrapper.find('[data-testid="pending-order-banner"]').exists()).toBe(true);
    const cta = wrapper.get('[data-testid="sale-primary-cta"]');
    expect(cta.text()).toContain('진행 중인 주문 확인');
    expect(cta.text()).not.toContain('구매하기');

    await cta.trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/orders/9001');

    wrapper.unmount();
  });

  it('shows disabled CTA with reason when member remaining limit is 0', async () => {
    mockedFetchSaleDetail.mockResolvedValue(
      createSaleDetail({
        viewer: {
          remaining_limit: 0,
          purchasable_quantity: 0,
          pending_order_ids: [],
          action: 'LIMIT_REACHED',
          role: 'MEMBER',
        },
      }),
    );

    const { wrapper } = await mountDetailView('/ticketing/801');

    expect(wrapper.get('[data-testid="viewer-remaining-limit"]').text()).toContain('한도 도달');
    const cta = wrapper.get('[data-testid="sale-primary-cta"]');
    expect(cta.attributes('disabled')).toBeDefined();
    expect(cta.text()).toContain('구매 한도 도달');
    expect(wrapper.get('[data-testid="cta-disabled-reason"]').text()).toContain('구매 한도(2개)');

    wrapper.unmount();
  });

  it('opens P08 notice sheet and supports error retry', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());
    mockedFetchSaleNotice
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'network',
          status: null,
          code: 'NETWORK_ERROR',
          message: '고시 정보를 불러오지 못했어요.',
        }),
      )
      .mockResolvedValueOnce(createNoticeView());

    const { wrapper } = await mountDetailView('/ticketing/801');

    await wrapper.get('[data-testid="open-notice-button"]').trigger('click');
    await flushPromises();

    expect(document.body.textContent).toContain('상품정보제공고시를 불러오지 못했어요');

    const retryBtn = Array.from(document.body.querySelectorAll('button')).find((button) =>
      button.textContent?.includes('다시 시도'),
    );
    expect(retryBtn).toBeTruthy();
    retryBtn!.click();
    await flushPromises();

    expect(document.body.textContent).toContain('완구 상품정보제공고시');
    expect(document.body.textContent).toContain('합성수지');
    expect(document.body.textContent).toContain('구매일로부터 1년간 품질보증');

    wrapper.unmount();
  });

  it('renders certification tab with source, checked date, and distinguishes ERROR/UNSUPPORTED/EMPTY/restriction', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());
    mockedFetchSaleCertification.mockResolvedValue(
      createCertificationView({
        checks: [
          {
            check_kind: 'CERTIFICATION',
            result_status: 'ERROR',
            match_status: 'INDETERMINATE',
            checked_at: '2026-12-14T01:00:00.000000Z',
            restriction_found: null,
            source: {
              provider: 'SAFETY_KOREA',
              api_id: 'SAFETY-01',
              display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세',
            },
            official_records: [],
            differences: [],
          },
          {
            check_kind: 'RECALL',
            result_status: 'UNSUPPORTED',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-14T01:00:00.000000Z',
            restriction_found: null,
            domestic: {
              result_status: 'EMPTY',
              match_status: 'NOT_APPLICABLE',
              restriction_found: false,
              checked_at: '2026-12-14T01:00:00.000000Z',
              official_records: [],
              differences: [],
            },
            foreign: {
              result_status: 'UNSUPPORTED',
              match_status: 'NOT_APPLICABLE',
              restriction_found: null,
              checked_at: '2026-12-14T01:00:00.000000Z',
              official_records: [],
              differences: [],
            },
          },
        ],
      }),
    );

    const { wrapper } = await mountDetailView('/ticketing/801?tab=certification');

    expect(mockedFetchSaleCertification).toHaveBeenCalledTimes(1);
    expect(wrapper.get('[data-testid="cert-result-badge"]').text()).toBe('조회 오류');
    expect(wrapper.get('[data-testid="cert-status-message"]').text()).toContain(
      '인증 오류를 상쇄하지 않아요',
    );
    expect(wrapper.get('[data-testid="recall-domestic"]').text()).toContain('정상 0건');
    expect(wrapper.get('[data-testid="recall-foreign"]').text()).toContain('조회 미지원');
    expect(wrapper.text()).toContain('2026.12.14');
    expect(wrapper.text()).toContain('SafetyKorea');

    wrapper.unmount();
  });

  it('renders 404 empty state when sale is not found', async () => {
    mockedFetchSaleDetail.mockRejectedValue(
      new ApiError({
        kind: 'api',
        status: 404,
        code: 'RESOURCE_NOT_FOUND',
        message: '상품을 찾을 수 없습니다.',
      }),
    );

    const { wrapper } = await mountDetailView('/ticketing/999999');

    expect(wrapper.text()).toContain('상품을 찾을 수 없어요');
    expect(wrapper.find('[data-testid="sale-primary-cta"]').exists()).toBe(false);

    wrapper.unmount();
  });

  it('opens B03 quantity bottom sheet when eligible member clicks 구매하기 without leaving detail view', async () => {
    mockedFetchSaleDetail.mockResolvedValue(createSaleDetail());

    const { wrapper, router } = await mountDetailView('/ticketing/801');

    const cta = wrapper.get('[data-testid="sale-primary-cta"]');
    expect(cta.text()).toContain('구매하기');
    await cta.trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.path).toBe('/ticketing/801');
    expect(document.body.querySelector('[data-testid="sale-quantity-sheet"]')).not.toBeNull();
    expect(document.body.textContent).toContain('수량 선택 중에는 재고가 확보되지 않아요.');

    wrapper.unmount();
  });
});
