import { describe, expect, it } from 'vitest';
import type { SaleDetail } from '../types';
import { getSaleStatusBadge, resolveSaleCta } from './saleState';

function createBaseSale(overrides: Partial<SaleDetail> = {}): SaleDetail {
  return {
    id: '801',
    product_id: '601',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: {
      id: '20',
      display_name: '꼬물 장난감 상점',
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

describe('resolveSaleCta', () => {
  it('returns BUY CTA for eligible logged-in member on ON_SALE', () => {
    const cta = resolveSaleCta(createBaseSale(), '/ticketing/801');
    expect(cta).toMatchObject({
      kind: 'BUY',
      label: '구매하기',
      tone: 'action',
      disabled: false,
      targetPath: '/ticketing/801/order',
    });
  });

  it('returns LOGIN CTA with encoded redirect path for guest viewer on ON_SALE', () => {
    const cta = resolveSaleCta(createBaseSale({ viewer: null }), '/ticketing/801?tab=detail');
    expect(cta).toMatchObject({
      kind: 'LOGIN',
      label: '로그인하고 구매하기',
      tone: 'action',
      disabled: false,
      targetPath: '/login?redirect=%2Fticketing%2F801%3Ftab%3Ddetail',
    });
  });

  it('prioritizes CHECK_ORDER over BUY and never prompts repurchase when pending order exists', () => {
    const cta = resolveSaleCta(
      createBaseSale({
        viewer: {
          remaining_limit: 1,
          purchasable_quantity: 1,
          pending_order_ids: ['9001'],
          action: 'CHECK_ORDER',
          role: 'MEMBER',
        },
      }),
      '/ticketing/801',
    );
    expect(cta).toMatchObject({
      kind: 'CHECK_ORDER',
      label: '진행 중인 주문 확인',
      disabled: false,
      targetPath: '/orders/9001',
    });
    expect(cta.helperText).toContain('재결제하지 말고');
  });

  it('returns disabled LIMIT_REACHED when viewer remaining_limit is 0', () => {
    const cta = resolveSaleCta(
      createBaseSale({
        viewer: {
          remaining_limit: 0,
          purchasable_quantity: 0,
          pending_order_ids: [],
          action: 'LIMIT_REACHED',
          role: 'MEMBER',
        },
      }),
      '/ticketing/801',
    );
    expect(cta).toMatchObject({
      kind: 'LIMIT_REACHED',
      label: '구매 한도 도달',
      disabled: true,
    });
    expect(cta.helperText).toContain('구매 한도(2개)');
  });

  it('returns disabled ROLE_NOT_ALLOWED for SELLER or ADMIN role', () => {
    const sellerCta = resolveSaleCta(
      createBaseSale({
        viewer: {
          remaining_limit: null,
          purchasable_quantity: null,
          pending_order_ids: [],
          action: 'ROLE_NOT_ALLOWED',
          role: 'SELLER',
        },
      }),
      '/ticketing/801',
    );
    expect(sellerCta).toMatchObject({
      kind: 'ROLE_NOT_ALLOWED',
      label: '일반 회원만 구매 가능',
      disabled: true,
    });
  });

  it.each([
    ['SCHEDULED', '판매 시작 전'],
    ['SOLD_OUT', '품절'],
    ['ENDED', '판매 종료'],
    ['RESTRICTED', '판매 제한'],
  ] as const)('returns disabled CTA for %s display_status', (displayStatus, expectedLabel) => {
    const cta = resolveSaleCta(createBaseSale({ display_status: displayStatus }), '/ticketing/801');
    expect(cta.disabled).toBe(true);
    expect(cta.label).toBe(expectedLabel);
    expect(cta.helperText).toBeTruthy();

    const badge = getSaleStatusBadge(displayStatus, '2026-12-14T01:00:00.000000Z');
    expect(badge.label).toBe(expectedLabel);
  });
});
