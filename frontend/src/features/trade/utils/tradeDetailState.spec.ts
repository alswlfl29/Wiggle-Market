import { describe, expect, it } from 'vitest';
import { ApiError } from '../../../types/apiError';
import type { TradeDetail } from '../types';
import {
  buildLoginRedirectPath,
  formatTradePrice,
  formatTradeRegion,
  getTradeStatusBadge,
  getTradeTypeLabel,
  isSafeTradeImageUrl,
  resolveTradeContactError,
  resolveTradeDetailAction,
} from './tradeDetailState';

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
    representative_image: {
      id: '502',
      purpose: 'TRADE_IMAGE',
      mime_type: 'image/jpeg',
      byte_size: 184320,
      content_url: '/api/v1/files/502/content',
    },
    created_at: '2026-12-22T06:00:00.000000Z',
    body: '사용감 적은 원목 장난감입니다.',
    meeting_place: '홍대입구역 2번 출구',
    images: [],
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

describe('tradeDetailState', () => {
  it('formats trade price, type, status, region, and safe image URLs', () => {
    expect(formatTradePrice('GIVEAWAY', 0)).toBe('나눔');
    expect(formatTradePrice('USED', 15000)).toBe('15,000원');
    expect(getTradeTypeLabel('GIVEAWAY')).toBe('나눔');
    expect(getTradeTypeLabel('USED')).toBe('중고거래');
    expect(getTradeStatusBadge('AVAILABLE').label).toBe('거래 가능');
    expect(getTradeStatusBadge('RESERVED').label).toBe('예약 중');
    expect(getTradeStatusBadge('COMPLETED').label).toBe('거래 완료');

    expect(formatTradeRegion(createTrade().region)).toBe('서울특별시 마포구 서교동');
    expect(formatTradeRegion('서울 마포구')).toBe('서울 마포구');
    expect(formatTradeRegion(null)).toBe('지역 정보 없음');

    expect(isSafeTradeImageUrl('/api/v1/files/502/content')).toBe(true);
    expect(isSafeTradeImageUrl('https://cdn.example.com/a.jpg')).toBe(true);
    expect(isSafeTradeImageUrl('javascript:alert(1)')).toBe(false);
    expect(isSafeTradeImageUrl('//evil.example.com/a.jpg')).toBe(false);
    expect(buildLoginRedirectPath('/trades/101/contact')).toBe(
      '/login?redirect=%2Ftrades%2F101%2Fcontact',
    );
  });

  it('resolves author actions for AVAILABLE vs RESERVED/COMPLETED', () => {
    const availablePlan = resolveTradeDetailAction({
      trade: createTrade({
        status: 'AVAILABLE',
        viewer: { is_author: true, can_edit: true, can_delete: true, can_message: false },
      }),
      viewerRole: 'MEMBER',
    });
    expect(availablePlan.mode).toBe('AUTHOR_AVAILABLE');
    expect(availablePlan.showReportEntry).toBe(false);
    expect(availablePlan.primaryLabel).toBe('수정하기');
    expect(availablePlan.secondaryLabel).toBe('삭제하기');

    const reservedPlan = resolveTradeDetailAction({
      trade: createTrade({
        status: 'RESERVED',
        viewer: { is_author: true, can_edit: false, can_delete: false, can_message: false },
      }),
      viewerRole: 'MEMBER',
    });
    expect(reservedPlan.mode).toBe('AUTHOR_LOCKED');
    expect(reservedPlan.primaryLabel).toBe('받은 쪽지 확인');
    expect(reservedPlan.primaryTargetPath).toBe('/messages?perspective=AUTHOR&post_id=101');
  });

  it('resolves OTHER reservation notice without exposing reserved member identity', () => {
    const plan = resolveTradeDetailAction({
      trade: createTrade({ status: 'RESERVED' }),
      viewerRole: 'MEMBER',
      existingConversationId: '401',
      reservationScope: 'OTHER',
    });

    expect(plan.mode).toBe('MEMBER_MESSAGE');
    expect(plan.reservationNotice?.scope).toBe('OTHER');
    expect(plan.reservationNotice?.title).toContain('다른 회원과 예약 중');
  });

  it('restricts new conversations on COMPLETED posts while allowing existing conversation access', () => {
    const withExisting = resolveTradeDetailAction({
      trade: createTrade({
        status: 'COMPLETED',
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
      viewerRole: 'MEMBER',
      existingConversationId: '401',
    });
    expect(withExisting.mode).toBe('MEMBER_EXISTING_ONLY');
    expect(withExisting.primaryDisabled).toBe(false);
    expect(withExisting.primaryTargetPath).toBe('/messages/401');

    const withoutExisting = resolveTradeDetailAction({
      trade: createTrade({
        status: 'COMPLETED',
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
      viewerRole: 'MEMBER',
      existingConversationId: null,
    });
    expect(withoutExisting.mode).toBe('MEMBER_CLOSED');
    expect(withoutExisting.primaryDisabled).toBe(true);
  });

  it('hides trade and report actions for ADMIN and SELLER roles', () => {
    const adminPlan = resolveTradeDetailAction({
      trade: createTrade({
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
      viewerRole: 'ADMIN',
    });
    expect(adminPlan.mode).toBe('READ_ONLY_ROLE');
    expect(adminPlan.showStickyBar).toBe(false);
    expect(adminPlan.showReportEntry).toBe(false);

    const sellerPlan = resolveTradeDetailAction({
      trade: createTrade({
        viewer: { is_author: false, can_edit: false, can_delete: false, can_message: false },
      }),
      viewerRole: 'SELLER',
    });
    expect(sellerPlan.mode).toBe('READ_ONLY_ROLE');
    expect(sellerPlan.showStickyBar).toBe(false);
    expect(sellerPlan.showReportEntry).toBe(false);
  });

  it('maps MSG-01 API errors accurately', () => {
    expect(
      resolveTradeContactError(
        new ApiError({ kind: 'api', code: 'UNAUTHENTICATED', message: '인증 필요', status: 401 }),
      ).kind,
    ).toBe('UNAUTHENTICATED');

    expect(
      resolveTradeContactError(
        new ApiError({ kind: 'api', code: 'OWN_POST', message: '본인 글', status: 403 }),
      ).kind,
    ).toBe('OWN_POST');

    expect(
      resolveTradeContactError(
        new ApiError({ kind: 'api', code: 'TRADE_CLOSED', message: '종료됨', status: 409 }),
      ).kind,
    ).toBe('TRADE_CLOSED');

    expect(
      resolveTradeContactError(
        new ApiError({ kind: 'api', code: 'RESOURCE_NOT_FOUND', message: '없음', status: 404 }),
      ).kind,
    ).toBe('NOT_FOUND');
  });
});
