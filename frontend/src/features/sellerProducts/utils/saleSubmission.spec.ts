import { describe, expect, it } from 'vitest';
import { ApiError } from '../../../types/apiError';
import {
  createEmptyProductRegistrationDraft,
  type CategoryGroup,
  type ProductCheckAssessment,
  type RegistrationPolicy,
  type SellerSaleEditSource,
} from '../types';
import {
  applySaleDetailToDraft,
  buildProductSaleRegisterRequest,
  buildProductSaleReplaceRequest,
  classifySubmitError,
  mapServerFieldErrors,
  validateAllStepsReadiness,
  validateDeliveryDraft,
} from './saleSubmission';

const POLICY: RegistrationPolicy = {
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
      field_key: 'weight_kg',
      label: '무게(kg)',
      value_type: 'NUMBER',
      required: false,
      source_field: null,
      validation: { min: 0, max: 50 },
      display_order: 2,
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
      field_key: 'quality_assurance',
      label: '품질보증기준',
      value_type: 'TEXT',
      required: true,
      source_field: 'quality_assurance',
      validation: { max_length: 2000 },
      display_order: 2,
    },
    {
      field_key: 'country_of_origin',
      label: '제조국',
      value_type: 'TEXT',
      required: true,
      source_field: null,
      validation: { max_length: 100 },
      display_order: 3,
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

const CATEGORIES: CategoryGroup[] = [
  {
    id: '1',
    code: 'MOBILITY',
    name: '외출·이동',
    display_order: 1,
    children: [{ id: '101', code: 'STROLLER', name: '유모차', display_order: 1 }],
  },
];

function createValidDraft() {
  const draft = createEmptyProductRegistrationDraft();
  draft.parentCategoryId = '1';
  draft.categoryId = '101';
  draft.basic = {
    name: '아기 블록 기본 세트',
    unitPrice: '24000',
    startsAt: '2026-12-30T10:00',
    endsAt: '2026-12-30T18:00',
    supplyQuantity: '30',
    perMemberLimit: '2',
  };
  draft.galleryImages = [
    {
      id: '10',
      purpose: 'PRODUCT_GALLERY',
      mime_type: 'image/png',
      byte_size: 1024,
      content_url: '/api/v1/files/10/content',
      created_at: '2026-12-22T01:00:00Z',
    },
  ];
  draft.descriptionDoc = {
    type: 'doc',
    content: [{ type: 'paragraph', content: [{ type: 'text', text: '상세설명 본문' }] }],
  };
  draft.productBase.model_name = 'BB-01';
  draft.productBase.manufactured_on = '2026-10';
  draft.productBase.quality_assurance = '관련 법령 및 소비자분쟁해결기준에 따름';
  draft.manufactureDatePrecision = 'MONTH';
  draft.attributeValues = { weight_kg: '4.5' };
  draft.noticeValues = { country_of_origin: '대한민국' };
  draft.certification = {
    certificationType: 'SAFETY_CONFIRMATION',
    certificationNumber: 'CB067R3162-6001',
  };
  draft.delivery = {
    deliveryFeeType: 'PAID',
    deliveryFee: '3000',
    dispatchNotice: '2026년 12월 31일 출고 예정',
  };
  return draft;
}

const PASS_ASSESSMENT: ProductCheckAssessment = {
  inputs: {
    category_id: '101',
    name: '아기 블록 기본 세트',
    model_name: 'BB-01',
    manufacturer: null,
    certification_type: 'SAFETY_CONFIRMATION',
    certification_number: 'CB067R3162-6001',
  },
  checks: [],
  registration_allowed: true,
  blocking_codes: [],
  guidance: [],
};

describe('saleSubmission', () => {
  it('validates paid vs free delivery fee and dispatch notice', () => {
    expect(
      validateDeliveryDraft({
        deliveryFeeType: 'PAID',
        deliveryFee: '0',
        dispatchNotice: '내일 출고',
      }).deliveryFee,
    ).toContain('1원 이상');

    expect(
      validateDeliveryDraft({
        deliveryFeeType: 'FREE',
        deliveryFee: '0',
        dispatchNotice: '내일 출고',
      }),
    ).toEqual({});

    expect(
      validateDeliveryDraft({
        deliveryFeeType: 'FREE',
        deliveryFee: '0',
        dispatchNotice: '   ',
      }).dispatchNotice,
    ).toContain('출고 예정 안내');
  });

  it('builds PRODUCT-03 and PRODUCT-05 payloads with typed numbers and versions', () => {
    const draft = createValidDraft();
    const registerReq = buildProductSaleRegisterRequest(draft, POLICY);

    expect(registerReq.product.category_id).toBe('101');
    expect(registerReq.product.attribute_values).toEqual({ weight_kg: 4.5 });
    expect(registerReq.product.notice_values).toEqual({ country_of_origin: '대한민국' });
    expect(registerReq.product.manufactured_date).toBe('2026-10');
    expect(registerReq.product.manufacture_date_precision).toBe('MONTH');
    expect(registerReq.product.gallery_image_ids).toEqual(['10']);
    expect(registerReq.sale.unit_price).toBe(24000);
    expect(registerReq.sale.delivery_fee).toBe(3000);
    expect(registerReq.sale.starts_at).toMatch(/Z$/);

    draft.delivery.deliveryFeeType = 'FREE';
    const replaceReq = buildProductSaleReplaceRequest(draft, POLICY, 2, 3);
    expect(replaceReq.sale.delivery_fee).toBe(0);
    expect(replaceReq.product_version).toBe(2);
    expect(replaceReq.sale_version).toBe(3);
  });

  it('evaluates 8-step readiness and allows untouched cert in edit mode', () => {
    const draft = createValidDraft();
    const now = new Date('2026-12-22T01:00:00Z');

    const createReady = validateAllStepsReadiness({
      draft,
      policy: POLICY,
      selectedCategoryLabel: '외출·이동 > 유모차',
      checkAssessment: PASS_ASSESSMENT,
      isEditMode: false,
      editCertUntouched: false,
      now,
    });
    expect(createReady.every((item) => item.complete)).toBe(true);

    const createMissingCert = validateAllStepsReadiness({
      draft,
      policy: POLICY,
      selectedCategoryLabel: '외출·이동 > 유모차',
      checkAssessment: null,
      isEditMode: false,
      editCertUntouched: false,
      now,
    });
    expect(createMissingCert.find((item) => item.stepId === 'certification')?.complete).toBe(false);

    const editUntouched = validateAllStepsReadiness({
      draft,
      policy: POLICY,
      selectedCategoryLabel: '외출·이동 > 유모차',
      checkAssessment: null,
      isEditMode: true,
      editCertUntouched: true,
      now,
    });
    expect(editUntouched.every((item) => item.complete)).toBe(true);
  });

  it('restores existing sale detail into draft for edit mode', () => {
    const draft = createEmptyProductRegistrationDraft();
    const detail: SellerSaleEditSource = {
      id: '55',
      product_id: '77',
      title: '기존 유모차',
      category_id: '101',
      seller: { id: '2', display_name: '봄봄키즈', customer_phone: '02-0000-0000' },
      representative_image: null,
      unit_price: 55000,
      delivery_fee: 0,
      starts_at: '2026-12-30T01:00:00Z',
      ends_at: '2026-12-30T09:00:00Z',
      display_status: 'SCHEDULED',
      remaining_quantity: 12,
      supply_quantity: 15,
      per_member_limit: 3,
      dispatch_notice: '2026년 12월 31일 순차 출고',
      product_version: 2,
      sale_version: 4,
      can_edit: true,
      product: {
        id: '77',
        category_id: '101',
        name: '기존 유모차',
        model_name: 'ST-99',
        brand: '봄봄',
        manufacturer: '봄봄제조',
        manufactured_date: '2026-09',
        manufacture_date_precision: 'MONTH',
        attribute_values: { weight_kg: 5.2 },
        notice_values: { country_of_origin: '한국' },
        quality_assurance: '법령 기준',
        description_doc: {
          type: 'doc',
          content: [{ type: 'paragraph', content: [{ type: 'text', text: '기존 설명' }] }],
        },
        certification_type: 'SAFETY_CONFIRMATION',
        certification_number: 'CB067R3162-9999',
        gallery_image_ids: ['21'],
        gallery: [
          {
            id: '21',
            purpose: 'PRODUCT_GALLERY',
            mime_type: 'image/jpeg',
            byte_size: 2048,
            content_url: '/api/v1/files/21/content',
            created_at: '2026-12-20T00:00:00Z',
          },
        ],
      },
    };

    applySaleDetailToDraft({ draft, detail, cached: null, categories: CATEGORIES });

    expect(draft.parentCategoryId).toBe('1');
    expect(draft.categoryId).toBe('101');
    expect(draft.basic.name).toBe('기존 유모차');
    expect(draft.basic.supplyQuantity).toBe('15');
    expect(draft.delivery.deliveryFeeType).toBe('FREE');
    expect(draft.delivery.deliveryFee).toBe('0');
    expect(draft.attributeValues.weight_kg).toBe('5.2');
    expect(draft.galleryImages).toHaveLength(1);
  });

  it('classifies submit errors and maps server field errors to steps', () => {
    const mapped = mapServerFieldErrors(
      [{ field: 'sale.delivery_fee', code: 'INVALID', message: '배송비 오류' }],
      POLICY,
    );
    expect(mapped.delivery.deliveryFee).toBe('배송비 오류');
    expect(mapped.firstTargetStepId).toBe('review');

    const conflict = classifySubmitError(
      new ApiError({ kind: 'api', status: 409, code: 'VERSION_CONFLICT', message: '버전 충돌' }),
      'edit',
      null,
    );
    expect(conflict.recoveryAction).toBe('reload-edit');

    const notEditable = classifySubmitError(
      new ApiError({ kind: 'api', status: 409, code: 'SALE_NOT_EDITABLE', message: '수정 불가' }),
      'edit',
      null,
    );
    expect(notEditable.recoveryAction).toBe('go-list');

    const startsAtElapsed = classifySubmitError(
      new ApiError({
        kind: 'api',
        status: 422,
        code: 'PRODUCT_CHECK_REJECTED',
        message: '시작 시각 경과',
        context: { blocking_codes: ['SALE_STARTS_AT_ELAPSED'] },
      }),
      'create',
      null,
    );
    expect(startsAtElapsed.targetStepId).toBe('basic');

    const networkLost = classifySubmitError(
      new ApiError({ kind: 'network', status: null, code: 'NETWORK_ERROR', message: '연결 끊김' }),
      'create',
      null,
    );
    expect(networkLost.uncertainResponse).toBe(true);
    expect(networkLost.recoveryAction).toBe('check-my-sales');
  });
});
