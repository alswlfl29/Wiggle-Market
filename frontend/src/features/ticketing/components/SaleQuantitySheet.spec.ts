import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../../types/apiError';
import { createOrderReservation } from '../api/orderReservationApi';
import {
  clearActiveOrderReservation,
  getActiveOrderReservationForSale,
} from '../store/orderReservationStore';
import type { OrderReservation, SaleDetail } from '../types';
import SaleQuantitySheet from './SaleQuantitySheet.vue';

vi.mock('../api/orderReservationApi', () => ({
  createOrderReservation: vi.fn(),
  releaseOrderReservation: vi.fn(),
  releaseOrderReservationKeepalive: vi.fn(),
}));

const mockedCreateReservation = vi.mocked(createOrderReservation);

function createSale(overrides: Partial<SaleDetail> = {}): SaleDetail {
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

function createReservation(overrides: Partial<OrderReservation> = {}): OrderReservation {
  return {
    id: '901',
    sale_id: '801',
    quantity: 2,
    state: 'HELD',
    created_at: '2026-12-14T01:00:00.000000Z',
    expires_at: '2026-12-14T01:30:00.000000Z',
    ...overrides,
  };
}

describe('SaleQuantitySheet', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearActiveOrderReservation();
  });

  afterEach(() => {
    document.body.innerHTML = '';
    clearActiveOrderReservation();
  });

  it('enforces min/max bounds, calculates unit_price * qty + delivery_fee, and does not call API while changing quantity', async () => {
    const wrapper = mount(SaleQuantitySheet, {
      props: { open: true, sale: createSale() },
      attachTo: document.body,
    });
    await flushPromises();

    const decBtn = document.body.querySelector<HTMLButtonElement>(
      '[data-testid="quantity-decrease"]',
    )!;
    const incBtn = document.body.querySelector<HTMLButtonElement>(
      '[data-testid="quantity-increase"]',
    )!;
    const qtyEl = document.body.querySelector('[data-testid="quantity-value"]')!;
    const totalEl = document.body.querySelector('[data-testid="quantity-total-amount"]')!;
    const breakdownEl = document.body.querySelector('[data-testid="quantity-price-breakdown"]')!;

    expect(qtyEl.textContent?.trim()).toBe('1');
    expect(decBtn.disabled).toBe(true);
    expect(incBtn.disabled).toBe(false);
    expect(totalEl.textContent).toContain('27,000원');
    expect(breakdownEl.textContent).toContain('상품가 24,000원 + 배송비 3,000원');

    incBtn.click();
    await flushPromises();

    expect(qtyEl.textContent?.trim()).toBe('2');
    expect(decBtn.disabled).toBe(false);
    expect(incBtn.disabled).toBe(true);
    expect(totalEl.textContent).toContain('51,000원');
    expect(breakdownEl.textContent).toContain('상품가 24,000원 × 2 + 배송비 3,000원');
    expect(mockedCreateReservation).not.toHaveBeenCalled();

    wrapper.unmount();
  });

  it('blocks controls and submit when member remaining limit is 0', async () => {
    const wrapper = mount(SaleQuantitySheet, {
      props: {
        open: true,
        sale: createSale({
          viewer: {
            remaining_limit: 0,
            purchasable_quantity: 0,
            pending_order_ids: [],
            action: 'LIMIT_REACHED',
            role: 'MEMBER',
          },
        }),
      },
      attachTo: document.body,
    });
    await flushPromises();

    const submitBtn = document.body.querySelector<HTMLButtonElement>(
      '[data-testid="quantity-submit-cta"]',
    )!;
    expect(submitBtn.disabled).toBe(true);
    expect(document.body.querySelector('[data-testid="quantity-total-amount"]')).toBeNull();
    expect(
      document.body.querySelector('[data-testid="quantity-disabled-reason"]')?.textContent,
    ).toContain('구매 가능한 수량이 없어요');

    wrapper.unmount();
  });

  it('prevents duplicate submissions on double click and reuses same client_request_id on network retry', async () => {
    let rejectFirst: ((reason?: unknown) => void) | null = null;

    mockedCreateReservation
      .mockImplementationOnce(
        () =>
          new Promise((_resolve, reject) => {
            rejectFirst = reject;
          }),
      )
      .mockResolvedValueOnce({
        reservation: createReservation({ quantity: 1 }),
        serverTime: '2026-12-14T01:01:00.000000Z',
      });

    const wrapper = mount(SaleQuantitySheet, {
      props: { open: true, sale: createSale() },
      attachTo: document.body,
    });
    await flushPromises();

    const submitBtn = document.body.querySelector<HTMLButtonElement>(
      '[data-testid="quantity-submit-cta"]',
    )!;

    // 중복 클릭: 첫 요청이 진행 중이므로 1회만 호출되어야 한다.
    submitBtn.click();
    submitBtn.click();
    await flushPromises();
    expect(mockedCreateReservation).toHaveBeenCalledTimes(1);
    const firstClientRequestId = mockedCreateReservation.mock.calls[0]![0].client_request_id;
    expect(rejectFirst).toBeTruthy();

    // 응답 유실(네트워크 오류) 시뮬레이션
    rejectFirst!(
      new ApiError({
        kind: 'network',
        status: null,
        code: 'NETWORK_ERROR',
        message: '네트워크 오류',
      }),
    );
    await flushPromises();

    expect(
      document.body.querySelector('[data-testid="quantity-error-alert"]')?.textContent,
    ).toContain('같은 요청으로 다시 시도');
    expect(submitBtn.textContent).toContain('같은 요청으로 다시 시도');

    // 같은 수량으로 재시도 시 동일한 client_request_id를 재사용해야 한다.
    submitBtn.click();
    await flushPromises();

    expect(mockedCreateReservation).toHaveBeenCalledTimes(2);
    expect(mockedCreateReservation.mock.calls[1]![0].client_request_id).toBe(firstClientRequestId);
    expect(wrapper.emitted('reserved')).toHaveLength(1);
    expect(getActiveOrderReservationForSale('801')?.reservation.id).toBe('901');

    wrapper.unmount();
  });

  it('generates a new client_request_id when quantity changes after network error', async () => {
    mockedCreateReservation
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'network',
          status: null,
          code: 'NETWORK_ERROR',
          message: 'timeout',
        }),
      )
      .mockResolvedValueOnce({
        reservation: createReservation({ quantity: 2 }),
        serverTime: '2026-12-14T01:01:00.000000Z',
      });

    const wrapper = mount(SaleQuantitySheet, {
      props: { open: true, sale: createSale() },
      attachTo: document.body,
    });
    await flushPromises();

    const submitBtn = document.body.querySelector<HTMLButtonElement>(
      '[data-testid="quantity-submit-cta"]',
    )!;
    const incBtn = document.body.querySelector<HTMLButtonElement>(
      '[data-testid="quantity-increase"]',
    )!;

    submitBtn.click();
    await flushPromises();
    const firstId = mockedCreateReservation.mock.calls[0]![0].client_request_id;

    // 수량을 2로 변경하면 이전 UUID를 버리고 새 UUID를 발급해야 한다.
    incBtn.click();
    await flushPromises();
    submitBtn.click();
    await flushPromises();

    const secondId = mockedCreateReservation.mock.calls[1]![0].client_request_id;
    expect(secondId).not.toBe(firstId);
    expect(mockedCreateReservation.mock.calls[1]![0].quantity).toBe(2);

    wrapper.unmount();
  });

  it('shows error and emits refresh-sale on 409 SOLD_OUT', async () => {
    mockedCreateReservation.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'SOLD_OUT',
        message: '재고가 부족합니다.',
      }),
    );

    const wrapper = mount(SaleQuantitySheet, {
      props: { open: true, sale: createSale() },
      attachTo: document.body,
    });
    await flushPromises();

    document.body.querySelector<HTMLButtonElement>('[data-testid="quantity-submit-cta"]')!.click();
    await flushPromises();

    expect(
      document.body.querySelector('[data-testid="quantity-error-alert"]')?.textContent,
    ).toContain('남은 재고가 부족해요');
    expect(wrapper.emitted('refresh-sale')).toHaveLength(1);
    expect(wrapper.emitted('reserved')).toBeUndefined();

    wrapper.unmount();
  });

  it('rejects entering checkout when idempotent response returns already expired reservation', async () => {
    mockedCreateReservation.mockResolvedValueOnce({
      reservation: createReservation({
        expires_at: '2026-12-14T01:00:00.000000Z',
      }),
      serverTime: '2026-12-14T01:35:00.000000Z',
    });

    const wrapper = mount(SaleQuantitySheet, {
      props: { open: true, sale: createSale() },
      attachTo: document.body,
    });
    await flushPromises();

    document.body.querySelector<HTMLButtonElement>('[data-testid="quantity-submit-cta"]')!.click();
    await flushPromises();

    expect(wrapper.emitted('reserved')).toBeUndefined();
    expect(
      document.body.querySelector('[data-testid="quantity-error-alert"]')?.textContent,
    ).toContain('기한이 만료됐어요');

    wrapper.unmount();
  });
});
