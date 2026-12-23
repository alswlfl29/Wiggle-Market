import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { http } from '../lib/http';
import * as sellerProfileApi from '../features/seller/api/sellerProfileApi';
import * as checkApi from '../features/sellerProducts/api/sellerProductCheckApi';
import * as fileApi from '../features/sellerProducts/api/sellerFileApi';
import * as metaApi from '../features/sellerProducts/api/sellerProductMetaApi';
import ProductDescriptionStep from '../features/sellerProducts/components/ProductDescriptionStep.vue';
import type {
  CategoryGroup,
  ProductCheckAssessment,
  RegistrationPolicy,
  UploadedSellerFile,
} from '../features/sellerProducts/types';
import { ApiError } from '../types/apiError';
import SellerProductCreateView from './SellerProductCreateView.vue';

const MOCK_CATEGORIES: CategoryGroup[] = [
  {
    id: '1',
    code: 'MOBILITY',
    name: '외출·이동',
    display_order: 1,
    children: [
      { id: '101', code: 'STROLLER', name: '유모차', display_order: 1 },
      { id: '102', code: 'CAR_SEAT', name: '카시트', display_order: 2 },
      { id: '103', code: 'BABY_CARRIER', name: '아기띠·힙시트', display_order: 3 },
    ],
  },
];

const STROLLER_POLICY: RegistrationPolicy = {
  category: { id: '101', code: 'STROLLER', name: '유모차', parent_id: '1' },
  product_fields: [
    {
      field_key: 'model_name',
      label: '모델명',
      value_type: 'TEXT',
      required: true,
      source_field: 'model_name',
      validation: { max_length: 200 },
      display_order: 1,
    },
    {
      field_key: 'manufacturer',
      label: '제조사',
      value_type: 'TEXT',
      required: false,
      source_field: 'manufacturer',
      validation: { max_length: 200 },
      display_order: 2,
    },
    {
      field_key: 'manufactured_on',
      label: '제조년월',
      value_type: 'MONTH',
      required: false,
      source_field: 'manufactured_on',
      validation: { date_precision: 'MONTH' },
      display_order: 3,
    },
    {
      field_key: 'folding_type',
      label: '접이 방식',
      value_type: 'SELECT',
      required: false,
      source_field: null,
      validation: { options: ['원터치', '양손'] },
      display_order: 4,
    },
  ],
  notice_group_code: 'INFANT_GOODS',
  notice_fields: [
    {
      field_key: 'name',
      label: '품명',
      value_type: 'TEXT',
      required: true,
      source_field: 'name',
      validation: { max_length: 100 },
      display_order: 1,
    },
    {
      field_key: 'model_name',
      label: '모델명',
      value_type: 'TEXT',
      required: true,
      source_field: 'model_name',
      validation: { max_length: 200 },
      display_order: 2,
    },
    {
      field_key: 'certification_type',
      label: '인증 유형',
      value_type: 'TEXT',
      required: true,
      source_field: 'certification_type',
      validation: { max_length: 80 },
      display_order: 3,
    },
    {
      field_key: 'quality_assurance',
      label: '품질보증·A/S 안내',
      value_type: 'TEXT',
      required: true,
      source_field: 'quality_assurance',
      validation: { max_length: 2000 },
      display_order: 4,
    },
    {
      field_key: 'country_of_origin',
      label: '제조국',
      value_type: 'TEXT',
      required: true,
      source_field: null,
      validation: { max_length: 100 },
      display_order: 5,
    },
  ],
  certification_types: [
    {
      certification_type: 'SAFETY_CONFIRMATION',
      number_required: true,
      lookup_supported: true,
      allow_cert_empty: false,
      allow_unsupported: false,
      match_required: true,
      guidance: '안전확인 신고번호를 입력하세요.',
    },
  ],
  policy_ready: true,
};

const CAR_SEAT_POLICY: RegistrationPolicy = {
  category: { id: '102', code: 'CAR_SEAT', name: '카시트', parent_id: '1' },
  product_fields: [
    {
      field_key: 'model_name',
      label: '모델명',
      value_type: 'TEXT',
      required: true,
      source_field: 'model_name',
      validation: { max_length: 200 },
      display_order: 1,
    },
    {
      field_key: 'manufactured_on',
      label: '제조일자',
      value_type: 'DATE',
      required: false,
      source_field: 'manufactured_on',
      validation: { date_precision: 'DAY' },
      display_order: 2,
    },
    {
      field_key: 'installation_type',
      label: '설치 방식',
      value_type: 'SELECT',
      required: false,
      source_field: null,
      validation: { options: ['ISOFIX', '안전벨트'] },
      display_order: 3,
    },
  ],
  notice_group_code: 'INFANT_GOODS',
  notice_fields: [
    {
      field_key: 'name',
      label: '품명',
      value_type: 'TEXT',
      required: true,
      source_field: 'name',
      validation: { max_length: 100 },
      display_order: 1,
    },
    {
      field_key: 'country_of_origin',
      label: '제조국',
      value_type: 'TEXT',
      required: true,
      source_field: null,
      validation: { max_length: 100 },
      display_order: 2,
    },
  ],
  certification_types: [
    {
      certification_type: 'SAFETY_CERTIFICATION',
      number_required: true,
      lookup_supported: true,
      allow_cert_empty: false,
      allow_unsupported: false,
      match_required: true,
      guidance: '안전인증번호를 입력하세요.',
    },
  ],
  policy_ready: true,
};

const UNREADY_POLICY: RegistrationPolicy = {
  category: { id: '103', code: 'BABY_CARRIER', name: '아기띠·힙시트', parent_id: '1' },
  product_fields: [],
  notice_group_code: null,
  notice_fields: [],
  certification_types: [],
  policy_ready: false,
};

const PASSING_CHECK_ASSESSMENT: ProductCheckAssessment = {
  inputs: {
    category_id: '101',
    name: '디럭스 유모차',
    model_name: 'ST-101',
    derivative_model: null,
    manufacturer: null,
    certification_type: 'SAFETY_CONFIRMATION',
    certification_number: 'CB067R3162-6001',
  },
  checks: [
    {
      check_kind: 'CERTIFICATION',
      result_status: 'SUCCESS',
      match_status: 'MATCH',
      checked_at: '2026-12-22T01:00:00Z',
      restriction_found: false,
      source: {
        provider: 'SAFETY_KOREA',
        api_id: 'SAFETY-01',
        display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세',
      },
      official_records: [
        {
          record_id: '1',
          certification_number: 'CB067R3162-6001',
          certification_status: 'VALID',
          certification_status_raw: '적합',
          product_name: '디럭스 유모차',
          model_name: 'ST-101',
          manufacturer: '(주)꼬물완구',
        },
      ],
      differences: [],
    },
    {
      check_kind: 'RECALL',
      result_status: 'EMPTY',
      match_status: 'NOT_APPLICABLE',
      checked_at: '2026-12-22T01:00:01Z',
      restriction_found: false,
      domestic: {
        result_status: 'EMPTY',
        match_status: 'NOT_APPLICABLE',
        restriction_found: false,
        checked_at: '2026-12-22T01:00:00Z',
        source: {
          provider: 'SAFETY_KOREA',
          api_id: 'SAFETY-02',
          display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜',
        },
        official_records: [],
        differences: [],
      },
      foreign: {
        result_status: 'EMPTY',
        match_status: 'NOT_APPLICABLE',
        restriction_found: false,
        checked_at: '2026-12-22T01:00:01Z',
        source: {
          provider: 'SAFETY_KOREA',
          api_id: 'SAFETY-03',
          display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜',
        },
        official_records: [],
        differences: [],
      },
    },
  ],
  registration_allowed: true,
  blocking_codes: [],
  guidance: ['등록 가능한 검사 결과입니다. 조회 시점 이후의 변경 가능성을 확인해 주세요.'],
};

async function mountView() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/seller', name: 'seller-home', component: { template: '<div>seller</div>' } },
      {
        path: '/seller/products/new',
        name: 'seller-product-create',
        component: SellerProductCreateView,
      },
    ],
  });
  await router.push('/seller/products/new');
  await router.isReady();

  const wrapper = mount(SellerProductCreateView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

function setInputFiles(input: HTMLInputElement, files: File[]) {
  Object.defineProperty(input, 'files', {
    value: files,
    configurable: true,
  });
}

async function uploadGalleryImageInStep(wrapper: ReturnType<typeof mount>, files: File[]) {
  const input = wrapper.find('[data-testid="gallery-file-input"]').element as HTMLInputElement;
  setInputFiles(input, files);
  await wrapper.find('[data-testid="gallery-file-input"]').trigger('change');
  await flushPromises();
}

async function fillDescriptionInStep(
  wrapper: ReturnType<typeof mount>,
  text: string = '안전한 유모차 상세설명입니다.',
) {
  const descStep = wrapper.findComponent(ProductDescriptionStep);
  descStep.vm.$emit('updateDoc', {
    type: 'doc',
    content: [{ type: 'paragraph', content: [{ type: 'text', text }] }],
  });
  await flushPromises();
}

describe('SellerProductCreateView', () => {
  let postSpy: ReturnType<typeof vi.spyOn>;
  let uploadSeq = 500;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-22T10:00:00'));
    uploadSeq = 500;

    vi.spyOn(sellerProfileApi, 'fetchMySellerProfile').mockResolvedValue({
      id: '2',
      display_name: '봄봄키즈',
      customer_phone: '02-0000-0000',
      introduction: '육아용품 전문',
      store_url: null,
      legal_name: '김대표',
      birth_date_masked: null,
      postal_code: '06000',
      road_address: '서울 강남구 테헤란로 1',
      detail_address: null,
      created_at: '2026-12-01T00:00:00Z',
      updated_at: '2026-12-01T00:00:00Z',
    });
    vi.spyOn(metaApi, 'fetchCategories').mockResolvedValue(MOCK_CATEGORIES);
    vi.spyOn(metaApi, 'fetchCategoryRegistrationPolicy').mockImplementation(async (categoryId) => {
      if (categoryId === '101') return STROLLER_POLICY;
      if (categoryId === '102') return CAR_SEAT_POLICY;
      if (categoryId === '103') return UNREADY_POLICY;
      throw new ApiError({
        kind: 'api',
        status: 422,
        code: 'CATEGORY_POLICY_INVALID',
        message: '등록 정책이 올바르지 않습니다.',
      });
    });
    vi.spyOn(checkApi, 'runProductSafetyCheck').mockResolvedValue(PASSING_CHECK_ASSESSMENT);
    vi.spyOn(fileApi, 'uploadSellerImage').mockImplementation(
      async (file, purpose): Promise<UploadedSellerFile> => {
        uploadSeq += 1;
        const id = String(uploadSeq);
        return {
          id,
          purpose,
          mime_type: file.type || 'image/png',
          byte_size: file.size || 1024,
          content_url: `/api/v1/files/${id}/content`,
          created_at: '2026-12-22T01:00:00Z',
        };
      },
    );
    postSpy = vi.spyOn(http, 'post');
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('미완성 품목 정책(policy_ready=false) 선택 시 진행을 차단하고 사유를 안내한다', async () => {
    const { wrapper } = await mountView();

    await wrapper.find('[data-category-id="103"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="policy-not-ready"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="step-next-button"]').attributes('disabled')).toBeDefined();
    expect(postSpy).not.toHaveBeenCalled();
  });

  it('기본 판매정보의 필수·재고0·한도0·기간 오류를 위치별로 표시하고, 이전/다음 이동 시 입력을 유지하며 서버 등록하지 않는다', async () => {
    const { wrapper } = await mountView();

    // 1단계: 유모차 선택 → 2단계 이동
    await wrapper.find('[data-category-id="101"]').trigger('click');
    await flushPromises();
    expect(wrapper.find('[data-testid="policy-ready"]').exists()).toBe(true);

    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.text()).toContain('2 단계 상품명·가격·판매기간·재고');

    // 2단계: 잘못된 값 입력 후 다음 시도 → 위치별 오류 표시 및 이동 차단
    await wrapper.find('#wm-sale-unit-price').setValue('0');
    await wrapper.find('#wm-sale-starts-at').setValue('2026-12-22T09:00');
    await wrapper.find('#wm-sale-ends-at').setValue('2026-12-22T08:00');
    await wrapper.find('#wm-sale-supply-quantity').setValue('0');
    await wrapper.find('#wm-sale-per-member-limit').setValue('0');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    expect(wrapper.text()).toContain('상품명을 입력해 주세요.');
    expect(wrapper.text()).toContain('현재 시각 이후');
    expect(wrapper.text()).toContain('판매 시작일시보다 이후');
    expect(wrapper.text()).toContain('재고수량은 1개 이상');
    expect(wrapper.text()).toContain('회원별 누적 구매 한도는 1개 이상');
    expect(wrapper.text()).toContain('2 단계 상품명·가격·판매기간·재고');

    // 유효 값으로 수정 (판매가 0원 허용)
    await wrapper.find('#wm-sale-name').setValue('디럭스 유모차');
    await wrapper.find('#wm-sale-starts-at').setValue('2026-12-23T10:00');
    await wrapper.find('#wm-sale-ends-at').setValue('2026-12-23T18:00');
    await wrapper.find('#wm-sale-supply-quantity').setValue('20');
    await wrapper.find('#wm-sale-per-member-limit').setValue('2');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    // 3단계 도달 → 이전으로 복귀 시 입력값 유지 확인
    expect(wrapper.text()).toContain('3 단계 대표·추가 이미지');
    await wrapper.find('[data-testid="step-prev-button"]').trigger('click');
    expect((wrapper.find('#wm-sale-name').element as HTMLInputElement).value).toBe('디럭스 유모차');

    // 3단계(갤러리 1장 업로드) → 4단계(상세설명 작성) → 5단계(상품 주요정보) 이동
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await uploadGalleryImageInStep(wrapper, [
      new File([new Uint8Array(128)], 'main.png', { type: 'image/png' }),
    ]);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await fillDescriptionInStep(wrapper);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.text()).toContain('5 단계 모델·제조사·상품 속성');

    // 5단계: 제조년월 MONTH 타입 렌더링 확인 및 필수 누락 차단
    expect(wrapper.find('#wm-policy-product-manufactured_on').attributes('type')).toBe('month');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.text()).toContain('모델명 항목을 입력해 주세요.');

    await wrapper.find('#wm-policy-product-model_name').setValue('ST-101');
    await wrapper.find('#wm-policy-product-manufactured_on').setValue('2026-10');
    await wrapper.find('#wm-policy-product-folding_type').setValue('원터치');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    // 6단계(인증정보 입력 및 사전 검사) → 조회 통과 → 7단계(고시) 이동
    expect(wrapper.text()).toContain('6 단계 인증·리콜 확인');
    await wrapper.find('#wm-cert-type').setValue('SAFETY_CONFIRMATION');
    await wrapper.find('#wm-cert-number').setValue('CB067R3162-6001');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await flushPromises();
    expect(wrapper.find('[data-testid="certification-result-view"]').exists()).toBe(true);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    // 7단계: 앞 단계 source_field 자동 재사용 검증
    expect(wrapper.text()).toContain('7 단계 품목별 상품정보제공고시');
    expect((wrapper.find('#wm-policy-notice-name').element as HTMLInputElement).value).toBe(
      '디럭스 유모차',
    );
    expect((wrapper.find('#wm-policy-notice-model_name').element as HTMLInputElement).value).toBe(
      'ST-101',
    );
    expect(
      (wrapper.find('#wm-policy-notice-certification_type').element as HTMLInputElement).value,
    ).toBe('SAFETY_CONFIRMATION');

    // 고시 필수 누락 시 위치별 오류 표시
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.text()).toContain('품질보증·A/S 안내 항목을 입력해 주세요.');
    expect(wrapper.text()).toContain('제조국 항목을 입력해 주세요.');

    await wrapper.find('#wm-policy-notice-quality_assurance').setValue('1년 품질보증');
    await wrapper.find('#wm-policy-notice-country_of_origin').setValue('대한민국');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    // 8단계 도달, 서버 등록 POST는 한 번도 호출되지 않음
    expect(wrapper.text()).toContain('8 단계 연락처·배송비·최종 확인');
    expect(wrapper.text()).toContain('디럭스 유모차');
    expect(postSpy).not.toHaveBeenCalled();
  });

  it('품목 전환(유모차 MONTH → 카시트 DAY) 시 이전 품목 전용 속성과 불일치 제조일자를 정리하고 새 동적 양식을 렌더링한다', async () => {
    const { wrapper } = await mountView();

    // 1단계 유모차 선택 → 5단계까지 이동 후 유모차 속성 + MONTH 제조일자 입력
    await wrapper.find('[data-category-id="101"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    await wrapper.find('#wm-sale-name').setValue('변환 테스트 상품');
    await wrapper.find('#wm-sale-unit-price').setValue('50000');
    await wrapper.find('#wm-sale-starts-at').setValue('2026-12-23T10:00');
    await wrapper.find('#wm-sale-ends-at').setValue('2026-12-23T18:00');
    await wrapper.find('#wm-sale-supply-quantity').setValue('10');
    await wrapper.find('#wm-sale-per-member-limit').setValue('1');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await uploadGalleryImageInStep(wrapper, [
      new File([new Uint8Array(128)], 'rep.png', { type: 'image/png' }),
    ]);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await fillDescriptionInStep(wrapper);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    await wrapper.find('#wm-policy-product-model_name').setValue('SHARED-MODEL');
    await wrapper.find('#wm-policy-product-manufactured_on').setValue('2026-10');
    await wrapper.find('#wm-policy-product-folding_type').setValue('원터치');

    // 1단계로 되돌아가 카시트로 품목 변경
    await wrapper.find('[data-testid="step-prev-button"]').trigger('click');
    await wrapper.find('[data-testid="step-prev-button"]').trigger('click');
    await wrapper.find('[data-testid="step-prev-button"]').trigger('click');
    await wrapper.find('[data-testid="step-prev-button"]').trigger('click');
    expect(wrapper.text()).toContain('1 단계 카테고리');

    await wrapper.find('[data-category-id="102"]').trigger('click');
    await flushPromises();
    expect(wrapper.find('[data-testid="policy-reconcile-notice"]').exists()).toBe(true);

    // 5단계로 다시 이동해 카시트 양식(DAY 단위 제조일자 + 설치 방식)과 정리된 상태 확인
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    expect(wrapper.find('#wm-policy-product-folding_type').exists()).toBe(false);
    expect(wrapper.find('#wm-policy-product-installation_type').exists()).toBe(true);
    expect(wrapper.find('#wm-policy-product-manufactured_on').attributes('type')).toBe('date');
    expect(
      (wrapper.find('#wm-policy-product-manufactured_on').element as HTMLInputElement).value,
    ).toBe('');
    expect((wrapper.find('#wm-policy-product-model_name').element as HTMLInputElement).value).toBe(
      'SHARED-MODEL',
    );
    expect(postSpy).not.toHaveBeenCalled();
  });

  it('인증 사전 검사 통과 후 입력을 변경하면 과거 결과가 무효화되고, 장애 시 입력을 유지한 채 재조회할 수 있다', async () => {
    const checkSpy = vi.spyOn(checkApi, 'runProductSafetyCheck');
    checkSpy
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'network',
          status: null,
          code: 'NETWORK_ERROR',
          message: '네트워크 연결이 불안정해요.',
        }),
      )
      .mockResolvedValueOnce(PASSING_CHECK_ASSESSMENT);

    const { wrapper } = await mountView();

    await wrapper.find('[data-category-id="101"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    await wrapper.find('#wm-sale-name').setValue('디럭스 유모차');
    await wrapper.find('#wm-sale-unit-price').setValue('50000');
    await wrapper.find('#wm-sale-starts-at').setValue('2026-12-23T10:00');
    await wrapper.find('#wm-sale-ends-at').setValue('2026-12-23T18:00');
    await wrapper.find('#wm-sale-supply-quantity').setValue('10');
    await wrapper.find('#wm-sale-per-member-limit').setValue('1');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await uploadGalleryImageInStep(wrapper, [
      new File([new Uint8Array(128)], 'rep.png', { type: 'image/png' }),
    ]);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await fillDescriptionInStep(wrapper);
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    await wrapper.find('#wm-policy-product-model_name').setValue('ST-101');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    await wrapper.find('#wm-cert-type').setValue('SAFETY_CONFIRMATION');
    await wrapper.find('#wm-cert-number').setValue('CB067R3162-6001');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await flushPromises();

    // 1차 장애 발생: 입력 유지 안내 + 다음 버튼 비활성화
    expect(
      wrapper.find('[data-testid="certification-result-view"]').attributes('data-outcome'),
    ).toBe('request-error');
    expect(wrapper.text()).toContain('입력한 내용은 유지돼요');
    expect(wrapper.find('[data-testid="step-next-button"]').attributes('disabled')).toBeDefined();

    // 재조회 성공 → 통과
    await wrapper.find('[data-testid="retry-check-button"]').trigger('click');
    await flushPromises();
    expect(
      wrapper.find('[data-testid="certification-result-view"]').attributes('data-outcome'),
    ).toBe('allowed');
    expect(wrapper.find('[data-testid="step-next-button"]').attributes('disabled')).toBeUndefined();

    // 입력 수정으로 돌아가 인증번호 변경 → 과거 결과 무효화 배너 표시
    await wrapper.find('[data-testid="edit-cert-button"]').trigger('click');
    expect((wrapper.find('#wm-cert-number').element as HTMLInputElement).value).toBe(
      'CB067R3162-6001',
    );
    await wrapper.find('#wm-cert-number').setValue('CB067R3162-9999');
    expect(wrapper.find('[data-testid="check-invalidated-notice"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="view-last-check-result"]').exists()).toBe(false);
  });

  it('갤러리 대표 지정·순서 변경·삭제·10/11장 제한·5MiB 초과·업로드 실패 시 입력을 유지하고, 본문 이미지는 별도로 첨부 및 모바일 미리보기할 수 있다', async () => {
    const uploadSpy = vi.spyOn(fileApi, 'uploadSellerImage');
    const { wrapper } = await mountView();

    await wrapper.find('[data-category-id="101"]').trigger('click');
    await flushPromises();
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    await wrapper.find('#wm-sale-name').setValue('프리미엄 유모차');
    await wrapper.find('#wm-sale-unit-price').setValue('24000');
    await wrapper.find('#wm-sale-starts-at').setValue('2026-12-23T10:00');
    await wrapper.find('#wm-sale-ends-at').setValue('2026-12-23T18:00');
    await wrapper.find('#wm-sale-supply-quantity').setValue('10');
    await wrapper.find('#wm-sale-per-member-limit').setValue('2');
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');

    // 0장 상태에서 다음 이동 차단
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.text()).toContain('최소 1장');
    expect(wrapper.text()).toContain('3 단계 대표·추가 이미지');

    // 3장 업로드 후 대표 지정·순서 변경·삭제 확인
    await uploadGalleryImageInStep(wrapper, [
      new File([new Uint8Array(64)], 'first.png', { type: 'image/png' }),
      new File([new Uint8Array(64)], 'second.png', { type: 'image/png' }),
      new File([new Uint8Array(64)], 'third.png', { type: 'image/png' }),
    ]);
    expect(wrapper.find('[data-testid="gallery-item-0"]').text()).toContain('first.png');
    expect(wrapper.find('[data-testid="gallery-item-badge-0"]').text()).toBe('대표');

    // 3번째 이미지를 대표로 지정
    await wrapper.find('[data-testid="gallery-set-rep-2"]').trigger('click');
    expect(wrapper.find('[data-testid="gallery-item-0"]').text()).toContain('third.png');

    // 대표 삭제 시 다음 이미지(first.png)가 대표로 승계
    await wrapper.find('[data-testid="gallery-remove-0"]').trigger('click');
    expect(wrapper.find('[data-testid="gallery-item-0"]').text()).toContain('first.png');

    // 5MiB 초과 파일은 업로드 차단 + 기존 2장 유지
    const hugeFile = new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'huge.png', {
      type: 'image/png',
    });
    await uploadGalleryImageInStep(wrapper, [hugeFile]);
    expect(wrapper.find('[data-testid="gallery-upload-error"]').text()).toContain('5MiB');
    expect(wrapper.findAll('[data-testid^="gallery-item-badge-"]')).toHaveLength(2);

    // 서버 업로드 실패 시 기존 목록 유지
    uploadSpy.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 503,
        code: 'FILE_STORAGE_UNAVAILABLE',
        message: '저장소 오류',
      }),
    );
    await uploadGalleryImageInStep(wrapper, [
      new File([new Uint8Array(64)], 'retry.png', { type: 'image/png' }),
    ]);
    expect(wrapper.find('[data-testid="gallery-upload-error"]').text()).toContain('저장소');
    expect(wrapper.findAll('[data-testid^="gallery-item-badge-"]')).toHaveLength(2);

    // 9장 추가 시도(현재 2장 + 9장 = 11장) → 10장까지만 등록되고 초과 1장 제외 안내
    const nineFiles = Array.from(
      { length: 9 },
      (_, idx) => new File([new Uint8Array(64)], `extra-${idx + 1}.png`, { type: 'image/png' }),
    );
    await uploadGalleryImageInStep(wrapper, nineFiles);
    expect(wrapper.findAll('[data-testid^="gallery-item-badge-"]')).toHaveLength(10);
    expect(wrapper.find('[data-testid="gallery-upload-error"]').text()).toContain('최대 10장');
    expect(wrapper.find('[data-testid="gallery-add-button"]').attributes('disabled')).toBeDefined();

    // 4단계(상세설명) 이동: 갤러리 10장이어도 본문 이미지(PRODUCT_BODY) 별도 첨부 가능
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.text()).toContain('4 단계 상품 상세설명');
    expect(wrapper.find('[data-testid="body-gallery-separation"]').text()).toContain('10/10');

    // 본문 비어있을 때 다음 차단
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.find('[data-testid="description-error"]').text()).toContain('상세설명');

    // 본문 작성 + 본문 이미지 첨부 + 모바일 미리보기 전환/복귀
    const descStep = wrapper.findComponent(ProductDescriptionStep);
    descStep.vm.$emit('updateDoc', {
      type: 'doc',
      content: [
        {
          type: 'paragraph',
          content: [{ type: 'text', text: '굵은 설명', marks: [{ type: 'bold' }] }],
        },
        {
          type: 'image',
          attrs: {
            src: '/api/v1/files/901/content',
            file_id: '901',
            alt: '본문 사진',
          },
        },
      ],
    });
    await flushPromises();

    await wrapper.find('[data-testid="open-mobile-preview-button"]').trigger('click');
    expect(wrapper.find('[data-testid="product-mobile-preview"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="preview-product-name"]').text()).toBe('프리미엄 유모차');
    expect(wrapper.find('[data-testid="preview-product-price"]').text()).toBe('24,000원');
    expect(wrapper.find('[data-testid="safe-description-doc"]').text()).toContain('굵은 설명');
    expect(wrapper.find('[data-testid="safe-description-doc"] img').attributes('src')).toBe(
      '/api/v1/files/901/content',
    );

    // 편집 화면으로 돌아가기 클릭 시 편집 상태 유지
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    expect(wrapper.find('[data-testid="product-description-step"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="description-image-stat"]').text()).toContain('1 / 100개');
  });

  it('scrolls to top when advancing to the next registration step', async () => {
    const scrollToSpy = vi.spyOn(window, 'scrollTo').mockImplementation(() => {});
    const { wrapper } = await mountView();

    await wrapper.find('[data-category-id="101"]').trigger('click');
    await flushPromises();

    scrollToSpy.mockClear();
    await wrapper.find('[data-testid="step-next-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.text()).toContain('2 단계 상품명·가격·판매기간·재고');
    expect(scrollToSpy).toHaveBeenCalledWith({ top: 0, left: 0, behavior: 'auto' });
    scrollToSpy.mockRestore();
  });
});
