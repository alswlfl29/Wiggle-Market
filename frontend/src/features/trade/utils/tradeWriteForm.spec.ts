import { describe, expect, it } from 'vitest';
import type { ExploreCategoryItem } from '../../explore/types';
import { ApiError } from '../../../types/apiError';
import type { TradeDetail } from '../types';
import {
  buildTradeCreatePayload,
  buildTradeUpdatePayload,
  MAX_TRADE_BODY_LENGTH,
  MAX_TRADE_IMAGE_BYTES,
  MAX_TRADE_TITLE_LENGTH,
  resolveTradeSubmitError,
  validateTradeImageFile,
  validateTradeImageSelection,
  validateTradeWriteForm,
  type TradeWriteFormValues,
} from './tradeWriteForm';

const CATEGORIES: ExploreCategoryItem[] = [
  {
    id: '1',
    code: 'TOY',
    name: '장난감·놀이',
    display_order: 1,
    children: [
      { id: '11', code: 'WOOD_TOY', name: '원목 장난감', display_order: 1 },
      { id: '12', code: 'BLOCK', name: '블록', display_order: 2 },
    ],
  },
];

function createValidValues(overrides: Partial<TradeWriteFormValues> = {}): TradeWriteFormValues {
  return {
    tradeType: 'USED',
    title: '아이 원목 장난감 정리해요',
    body: '구성품 모두 있고 깨끗하게 사용했습니다.',
    categoryId: '11',
    regionId: '31',
    priceInput: '15000',
    meetingPlace: '마포역 2번 출구',
    images: [],
    ...overrides,
  };
}

function createFakeFile(name: string, size: number, type: string): File {
  const file = new File([new Uint8Array(Math.min(size, 16))], name, { type });
  Object.defineProperty(file, 'size', { value: size });
  return file;
}

describe('tradeWriteForm validation and mapping', () => {
  it('validates image file size and mime type', () => {
    expect(validateTradeImageFile(createFakeFile('empty.png', 0, 'image/png')).valid).toBe(false);
    expect(
      validateTradeImageFile(createFakeFile('huge.jpg', MAX_TRADE_IMAGE_BYTES + 1, 'image/jpeg'))
        .valid,
    ).toBe(false);
    expect(validateTradeImageFile(createFakeFile('anim.gif', 1024, 'image/gif')).valid).toBe(false);
    expect(validateTradeImageFile(createFakeFile('doc.pdf', 1024, 'application/pdf')).valid).toBe(
      false,
    );
    expect(validateTradeImageFile(createFakeFile('ok.jpg', 1024, 'image/jpeg')).valid).toBe(true);
    expect(validateTradeImageFile(createFakeFile('ok.png', 2048, 'image/png')).valid).toBe(true);
  });

  it('allows up to 10 images and rejects 11th image', () => {
    const tenFiles = Array.from({ length: 10 }, (_, idx) =>
      createFakeFile(`img-${idx}.png`, 1024, 'image/png'),
    );
    expect(validateTradeImageSelection(0, tenFiles).valid).toBe(true);

    const elevenFiles = [...tenFiles, createFakeFile('img-10.png', 1024, 'image/png')];
    const overflow = validateTradeImageSelection(0, elevenFiles);
    expect(overflow.valid).toBe(false);
    expect(overflow.error).toContain('최대 10장');

    const addWhenFull = validateTradeImageSelection(10, [
      createFakeFile('extra.jpg', 1024, 'image/jpeg'),
    ]);
    expect(addWhenFull.valid).toBe(false);
    expect(addWhenFull.error).toContain('최대 10장');
  });

  it('validates title/body lengths, leaf category, and 0-won giveaway rules', () => {
    const okZeroImages = validateTradeWriteForm(createValidValues({ images: [] }), CATEGORIES);
    expect(okZeroImages.valid).toBe(true);
    expect(okZeroImages.parsedPrice).toBe(15000);

    const tooLongTitle = validateTradeWriteForm(
      createValidValues({ title: '가'.repeat(MAX_TRADE_TITLE_LENGTH + 1) }),
      CATEGORIES,
    );
    expect(tooLongTitle.valid).toBe(false);
    expect(tooLongTitle.errors.title).toContain('100자');

    const tooLongBody = validateTradeWriteForm(
      createValidValues({ body: '나'.repeat(MAX_TRADE_BODY_LENGTH + 1) }),
      CATEGORIES,
    );
    expect(tooLongBody.valid).toBe(false);
    expect(tooLongBody.errors.body).toContain('750자');

    const parentCategoryRejected = validateTradeWriteForm(
      createValidValues({ categoryId: '1' }),
      CATEGORIES,
    );
    expect(parentCategoryRejected.valid).toBe(false);
    expect(parentCategoryRejected.errors.category_id).toContain('세부 품목');

    const giveawayZero = validateTradeWriteForm(
      createValidValues({ tradeType: 'GIVEAWAY', priceInput: '0' }),
      CATEGORIES,
    );
    expect(giveawayZero.valid).toBe(true);
    expect(giveawayZero.parsedPrice).toBe(0);

    const giveawayNonZero = validateTradeWriteForm(
      createValidValues({ tradeType: 'GIVEAWAY', priceInput: '5000' }),
      CATEGORIES,
    );
    expect(giveawayNonZero.valid).toBe(false);
    expect(giveawayNonZero.errors.price).toContain('0원');

    const usedZeroAllowed = validateTradeWriteForm(
      createValidValues({ tradeType: 'USED', priceInput: '0' }),
      CATEGORIES,
    );
    expect(usedZeroAllowed.valid).toBe(true);
    expect(usedZeroAllowed.parsedPrice).toBe(0);
  });

  it('builds create payload and minimal diff update payload', () => {
    const createPayload = buildTradeCreatePayload(
      createValidValues({ tradeType: 'GIVEAWAY', priceInput: '0', meetingPlace: '   ' }),
      0,
    );
    expect(createPayload).toEqual({
      trade_type: 'GIVEAWAY',
      title: '아이 원목 장난감 정리해요',
      body: '구성품 모두 있고 깨끗하게 사용했습니다.',
      category_id: '11',
      region_id: '31',
      price: 0,
      meeting_place: null,
      image_ids: [],
    });

    const original: TradeDetail = {
      id: '101',
      title: '아이 원목 장난감 정리해요',
      trade_type: 'USED',
      price: 15000,
      status: 'AVAILABLE',
      region: { id: '31', code: '1144010400', name: '서교동', level: 'DONG' },
      category_id: '11',
      created_at: '2026-12-22T01:00:00Z',
      body: '구성품 모두 있고 깨끗하게 사용했습니다.',
      meeting_place: '마포역 2번 출구',
      images: [
        {
          id: '501',
          purpose: 'TRADE_IMAGE',
          mime_type: 'image/jpeg',
          byte_size: 1000,
          content_url: '/api/v1/files/501/content',
        },
        {
          id: '502',
          purpose: 'TRADE_IMAGE',
          mime_type: 'image/jpeg',
          byte_size: 1000,
          content_url: '/api/v1/files/502/content',
        },
      ],
      author: { id: '7', nickname: '봄이네' },
      viewer: { is_author: true, can_edit: true, can_delete: true, can_message: false },
    };

    const reordered = buildTradeUpdatePayload(
      original,
      createValidValues({
        priceInput: '12000',
        images: [
          {
            id: '502',
            content_url: '/api/v1/files/502/content',
            mime_type: 'image/jpeg',
            byte_size: 1000,
          },
          {
            id: '501',
            content_url: '/api/v1/files/501/content',
            mime_type: 'image/jpeg',
            byte_size: 1000,
          },
        ],
      }),
      12000,
    );

    expect(reordered).toEqual({
      price: 12000,
      image_ids: ['502', '501'],
    });
  });

  it('maps server errors including conflict and response-lost on create', () => {
    const responseLost = resolveTradeSubmitError(
      new ApiError({ kind: 'network', code: 'NETWORK_ERROR', message: 'timeout', status: 0 }),
      'create',
    );
    expect(responseLost.kind).toBe('RESPONSE_LOST');

    const conflict = resolveTradeSubmitError(
      new ApiError({
        kind: 'api',
        code: 'TRADE_NOT_EDITABLE',
        message: '예약 중에는 수정할 수 없습니다.',
        status: 409,
      }),
      'edit',
    );
    expect(conflict.kind).toBe('CONFLICT');

    const invalidInput = resolveTradeSubmitError(
      new ApiError({
        kind: 'api',
        code: 'INVALID_INPUT',
        message: '입력값을 확인해 주세요.',
        status: 400,
        fields: [{ field: 'title', code: 'INVALID_LENGTH', message: '제목이 너무 깁니다.' }],
      }),
      'create',
    );
    expect(invalidInput.kind).toBe('VALIDATION');
    expect(invalidInput.fieldErrors.title).toBe('제목이 너무 깁니다.');
  });
});
