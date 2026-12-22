import { afterEach, describe, expect, it } from 'vitest';
import {
  clearOrderListSnapshot,
  patchCachedOrderSummary,
  peekOrderListSnapshot,
  saveOrderListSnapshot,
} from '../state/orderListCache';
import type { OrderDetail } from '../types';
import {
  getOrderStatusPresentation,
  isCancelRejected,
  isOrderUnresolved,
  isSystemLateApprovalCancel,
  isZeroAmountOrder,
  parseOrderFilterQuery,
  resolveOrderAllowedActions,
} from './orderState';

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';

function makeOrder(overrides: Partial<OrderDetail> = {}): OrderDetail {
  return {
    id: '901',
    order_number: 'TEST-20261214-000901',
    sale_id: '801',
    product_name: '아기 블록 기본 세트',
    quantity: 1,
    unit_price: 24000,
    delivery_fee: 3000,
    total_amount: 27000,
    status: 'PAID',
    payment_status: 'SUCCEEDED',
    allocation_state: 'SOLD',
    created_at: '2026-12-14T01:00:00.000000Z',
    expires_at: '2026-12-14T01:30:00.000000Z',
    paid_at: '2026-12-14T01:02:00.000000Z',
    cancelled_at: null,
    product_snapshot: null,
    dispatch_notice: null,
    address: null,
    latest_operation: null,
    ...overrides,
  };
}

describe('orderState helpers', () => {
  afterEach(() => {
    clearOrderListSnapshot();
  });

  it('parses valid filter queries and falls back to ALL', () => {
    expect(parseOrderFilterQuery('PAID')).toBe('PAID');
    expect(parseOrderFilterQuery(['PAYMENT_PENDING'])).toBe('PAYMENT_PENDING');
    expect(parseOrderFilterQuery('INVALID')).toBe('ALL');
    expect(parseOrderFilterQuery(undefined)).toBe('ALL');
  });

  it('blocks re-payment and enables recheck for APPROVAL_UNKNOWN / APPROVING orders', () => {
    const order = makeOrder({
      status: 'PAYMENT_PENDING',
      payment_status: 'APPROVAL_UNKNOWN',
      allocation_state: 'HELD',
      paid_at: null,
      latest_operation: {
        id: '1601',
        kind: 'APPROVE',
        origin: 'BUYER',
        status: 'UNKNOWN',
        created_at: '2026-12-14T01:05:00.000000Z',
        updated_at: '2026-12-14T01:05:00.000000Z',
      },
    });

    expect(isOrderUnresolved(order)).toBe(true);
    const presentation = getOrderStatusPresentation(order, SERVER_TIME);
    expect(presentation.label).toBe('결제 확인 중');
    expect(presentation.processLabel).toBe('승인 결과 확인 중');
    expect(presentation.notice).toContain('다시 결제하지 마세요');

    const actions = resolveOrderAllowedActions(order, SERVER_TIME);
    expect(actions).toEqual({
      canPay: false,
      canCancel: false,
      canRecheck: true,
    });
  });

  it('distinguishes PAID with CANCELLING/CANCEL_UNKNOWN from completed PAID', () => {
    const cancellingOrder = makeOrder({
      status: 'PAID',
      payment_status: 'CANCEL_UNKNOWN',
      latest_operation: {
        id: '1602',
        kind: 'CANCEL',
        origin: 'BUYER',
        status: 'UNKNOWN',
        created_at: '2026-12-14T01:08:00.000000Z',
        updated_at: '2026-12-14T01:08:00.000000Z',
      },
    });

    const presentation = getOrderStatusPresentation(cancellingOrder, SERVER_TIME);
    expect(presentation.label).toBe('취소 확인 중');
    expect(presentation.isUnresolved).toBe(true);
    expect(presentation.unresolvedKind).toBe('CANCEL');

    const actions = resolveOrderAllowedActions(cancellingOrder, SERVER_TIME);
    expect(actions).toEqual({
      canPay: false,
      canCancel: false,
      canRecheck: true,
    });
  });

  it('allows cancel only for PAID/SUCCEEDED without active cancel operation', () => {
    const paidOrder = makeOrder({
      status: 'PAID',
      payment_status: 'SUCCEEDED',
    });

    const presentation = getOrderStatusPresentation(paidOrder, SERVER_TIME);
    expect(presentation.label).toBe('결제 완료');
    expect(presentation.processLabel).toBe('결제 승인 완료');

    expect(resolveOrderAllowedActions(paidOrder, SERVER_TIME)).toEqual({
      canPay: false,
      canCancel: true,
      canRecheck: false,
    });
  });

  it('allows pay only for positive READY order within expiry', () => {
    const readyOrder = makeOrder({
      status: 'PAYMENT_PENDING',
      payment_status: 'READY',
      allocation_state: 'HELD',
      paid_at: null,
      expires_at: '2026-12-14T01:30:00.000000Z',
    });

    expect(resolveOrderAllowedActions(readyOrder, SERVER_TIME)).toEqual({
      canPay: true,
      canCancel: false,
      canRecheck: false,
    });

    expect(resolveOrderAllowedActions(readyOrder, '2026-12-14T01:31:00.000000Z')).toEqual({
      canPay: false,
      canCancel: false,
      canRecheck: false,
    });
  });

  it('identifies SYSTEM_LATE_APPROVAL auto-cancelled orders', () => {
    const lateCancelOrder = makeOrder({
      status: 'CANCELLED',
      payment_status: 'CANCELLED',
      allocation_state: 'RELEASED',
      cancelled_at: '2026-12-14T01:40:00.000000Z',
      latest_operation: {
        id: '1603',
        kind: 'CANCEL',
        origin: 'SYSTEM_LATE_APPROVAL',
        status: 'SUCCEEDED',
        created_at: '2026-12-14T01:35:00.000000Z',
        updated_at: '2026-12-14T01:40:00.000000Z',
      },
    });

    const presentation = getOrderStatusPresentation(lateCancelOrder, SERVER_TIME);
    expect(presentation.label).toBe('취소');
    expect(presentation.processLabel).toBe('지연 승인 자동 전액 취소');
    expect(presentation.notice).toContain('자동으로 전액 취소');
  });

  it('detects SYSTEM_LATE_APPROVAL via cancel_origin or latest_operation', () => {
    expect(isSystemLateApprovalCancel(makeOrder({ cancel_origin: 'SYSTEM_LATE_APPROVAL' }))).toBe(
      true,
    );
    expect(
      isSystemLateApprovalCancel(
        makeOrder({
          cancel_origin: 'BUYER',
          latest_operation: {
            id: '1604',
            kind: 'CANCEL',
            origin: 'SYSTEM_LATE_APPROVAL',
            status: 'SUCCEEDED',
            created_at: '2026-12-14T01:35:00.000000Z',
            updated_at: '2026-12-14T01:40:00.000000Z',
          },
        }),
      ),
    ).toBe(true);
    expect(isSystemLateApprovalCancel(makeOrder({ cancel_origin: 'BUYER' }))).toBe(false);

    const presentation = getOrderStatusPresentation(
      makeOrder({
        status: 'CANCELLED',
        payment_status: 'CANCELLED',
        cancel_origin: 'SYSTEM_LATE_APPROVAL',
      }),
      SERVER_TIME,
    );
    expect(presentation.label).toBe('취소');
    expect(presentation.processLabel).toBe('지연 승인 자동 전액 취소');
    expect(presentation.notice).toContain('자동으로 전액 취소');
  });

  it('detects zero-amount orders and rejected cancel operations', () => {
    expect(isZeroAmountOrder(makeOrder({ total_amount: 0, payment_provider: 'TOSS_TEST' }))).toBe(
      true,
    );
    expect(
      isZeroAmountOrder(makeOrder({ total_amount: 1000, payment_provider: 'NO_CHARGE' })),
    ).toBe(true);
    expect(
      isZeroAmountOrder(makeOrder({ total_amount: 27000, payment_provider: 'TOSS_TEST' })),
    ).toBe(false);

    expect(
      isCancelRejected(
        makeOrder({
          status: 'PAID',
          payment_status: 'SUCCEEDED',
          latest_operation: {
            id: '1605',
            kind: 'CANCEL',
            origin: 'BUYER',
            status: 'FAILED',
            error_code: 'PROVIDER_REJECTED',
            created_at: '2026-12-14T01:35:00.000000Z',
            updated_at: '2026-12-14T01:36:00.000000Z',
          },
        }),
      ),
    ).toBe(true);
    expect(
      isCancelRejected(
        makeOrder({
          status: 'PAID',
          payment_status: 'SUCCEEDED',
          latest_operation: {
            id: '1606',
            kind: 'APPROVE',
            origin: 'BUYER',
            status: 'FAILED',
            created_at: '2026-12-14T01:35:00.000000Z',
            updated_at: '2026-12-14T01:36:00.000000Z',
          },
        }),
      ),
    ).toBe(false);
  });

  it('blocks CANCELLED to PAID regression in patchCachedOrderSummary', () => {
    const cancelledOrder = makeOrder({
      status: 'CANCELLED',
      payment_status: 'CANCELLED',
      allocation_state: 'RELEASED',
      cancelled_at: '2026-12-14T01:40:00.000000Z',
    });

    saveOrderListSnapshot({
      filter: 'ALL',
      items: [cancelledOrder],
      counts: { all: 1, payment_pending: 0, paid: 0, failed: 0, expired: 0, cancelled: 1 },
      page: 1,
      hasNext: false,
      serverTime: SERVER_TIME,
      scrollY: 0,
    });

    patchCachedOrderSummary(makeOrder({ status: 'PAID', payment_status: 'SUCCEEDED' }));

    const snapshot = peekOrderListSnapshot();
    expect(snapshot?.items[0]?.status).toBe('CANCELLED');
    expect(snapshot?.counts.cancelled).toBe(1);
    expect(snapshot?.counts.paid).toBe(0);
  });
});
