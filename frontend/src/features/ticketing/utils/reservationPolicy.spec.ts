import { describe, expect, it } from 'vitest';
import { ApiError } from '../../../types/apiError';
import type { SaleDetail } from '../types';
import {
  calculateOrderTotal,
  clampQuantity,
  formatRemainingCountdown,
  generateClientRequestId,
  MAX_ORDER_QUANTITY,
  MIN_ORDER_QUANTITY,
  resolveQuantityBounds,
  resolveReservationError,
} from './reservationPolicy';

function createBaseSale(overrides: Partial<SaleDetail> = {}): SaleDetail {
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
    per_member_limit: 5,
    product: {
      id: '601',
      category_id: '11',
      name: '아기 블록 기본 세트',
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

describe('reservationPolicy', () => {
  it('caps max quantity by stock, member limit, purchasable quantity, and 100', () => {
    const byLimit = resolveQuantityBounds(createBaseSale());
    expect(byLimit.status).toBe('AVAILABLE');
    expect(byLimit.min).toBe(MIN_ORDER_QUANTITY);
    expect(byLimit.max).toBe(2);

    const byHardCap = resolveQuantityBounds(
      createBaseSale({
        remaining_quantity: 250,
        per_member_limit: 150,
        viewer: {
          remaining_limit: 150,
          purchasable_quantity: 150,
          pending_order_ids: [],
          action: 'BUY',
          role: 'MEMBER',
        },
      }),
    );
    expect(byHardCap.max).toBe(MAX_ORDER_QUANTITY);

    const byStock = resolveQuantityBounds(
      createBaseSale({
        remaining_quantity: 3,
        per_member_limit: 10,
        viewer: {
          remaining_limit: 10,
          purchasable_quantity: 3,
          pending_order_ids: [],
          action: 'BUY',
          role: 'MEMBER',
        },
      }),
    );
    expect(byStock.max).toBe(3);
  });

  it('returns max=0 with reason when member limit is 0 or sold out', () => {
    const limitZero = resolveQuantityBounds(
      createBaseSale({
        viewer: {
          remaining_limit: 0,
          purchasable_quantity: 0,
          pending_order_ids: [],
          action: 'LIMIT_REACHED',
          role: 'MEMBER',
        },
      }),
    );
    expect(limitZero.status).toBe('LIMIT_REACHED');
    expect(limitZero.max).toBe(0);
    expect(limitZero.disabledReason).toContain('구매 가능한 수량이 없어요');

    const soldOut = resolveQuantityBounds(
      createBaseSale({ display_status: 'SOLD_OUT', remaining_quantity: 0 }),
    );
    expect(soldOut.status).toBe('SOLD_OUT');
    expect(soldOut.max).toBe(0);
  });

  it('calculates unit_price * quantity + fixed delivery_fee', () => {
    expect(calculateOrderTotal(24000, 1, 3000)).toEqual({
      unitPrice: 24000,
      quantity: 1,
      itemTotal: 24000,
      deliveryFee: 3000,
      totalAmount: 27000,
    });
    expect(calculateOrderTotal(24000, 2, 3000)).toEqual({
      unitPrice: 24000,
      quantity: 2,
      itemTotal: 48000,
      deliveryFee: 3000,
      totalAmount: 51000,
    });
    expect(calculateOrderTotal(0, 2, 0).totalAmount).toBe(0);
    expect(calculateOrderTotal(24000, 0, 3000)).toEqual({
      unitPrice: 24000,
      quantity: 0,
      itemTotal: 0,
      deliveryFee: 0,
      totalAmount: 0,
    });
  });

  it('clamps quantity safely', () => {
    expect(clampQuantity(0, 1, 5)).toBe(1);
    expect(clampQuantity(9, 1, 5)).toBe(5);
    expect(clampQuantity(3, 1, 0)).toBe(0);
  });

  it('generates UUID v4 strings', () => {
    const id = generateClientRequestId();
    expect(id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i);
  });

  it('preserves client_request_id on network error and resets on deterministic 409 errors', () => {
    const netFeedback = resolveReservationError(
      new ApiError({
        kind: 'network',
        status: null,
        code: 'NETWORK_ERROR',
        message: 'timeout',
      }),
    );
    expect(netFeedback.keepClientRequestId).toBe(true);
    expect(netFeedback.actionKind).toBe('RETRY');

    const soldOutFeedback = resolveReservationError(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'SOLD_OUT',
        message: '재고 부족',
      }),
    );
    expect(soldOutFeedback.keepClientRequestId).toBe(false);
    expect(soldOutFeedback.shouldRefreshSale).toBe(true);

    const limitFeedback = resolveReservationError(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'MEMBER_LIMIT_EXCEEDED',
        message: '한도 초과',
      }),
    );
    expect(limitFeedback.keepClientRequestId).toBe(false);
    expect(limitFeedback.title).toContain('구매 한도');

    const conflictFeedback = resolveReservationError(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'IDEMPOTENCY_CONFLICT',
        message: '멱등 충돌',
      }),
    );
    expect(conflictFeedback.keepClientRequestId).toBe(false);
    expect(conflictFeedback.actionKind).toBe('RETRY');
  });

  it('formats countdown without extending expiration', () => {
    const expiresAt = '2026-12-14T01:30:00.000000Z';
    const before = Date.parse('2026-12-14T01:05:30.000000Z');
    expect(formatRemainingCountdown(expiresAt, before)).toEqual({
      remainingMs: 24 * 60 * 1000 + 30 * 1000,
      isExpired: false,
      formatted: '24:30',
    });

    const atExpiry = Date.parse(expiresAt);
    expect(formatRemainingCountdown(expiresAt, atExpiry)).toEqual({
      remainingMs: 0,
      isExpired: true,
      formatted: '00:00',
    });
  });
});
