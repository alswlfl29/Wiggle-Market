import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createOrder, fetchOrderByRequestId } from '../api/orderApi';
import { ApiError } from '../../../types/apiError';
import { clearCheckoutDraft, useOrderCheckout } from './useOrderCheckout';
import type { OrderResult } from '../types';

vi.mock('../api/orderApi', () => ({ createOrder: vi.fn(), fetchOrderByRequestId: vi.fn() }));
const created = vi.mocked(createOrder);
const fetched = vi.mocked(fetchOrderByRequestId);
function setup() {
  const onResult = vi.fn<(_: OrderResult) => Promise<void>>().mockResolvedValue();
  const flow = useOrderCheckout('901', onResult);
  Object.assign(flow.state.address, {
    recipient_name: ' 테스트 수령인 ',
    phone: '010-0000-0000',
    postal_code: '06220',
    road_address: '테스트 도로명 212',
    detail_address: ' ',
    delivery_request: ' ',
  });
  flow.state.agreed = true;
  return { flow, onResult };
}
const apiFailure = (code: string, status = 409) =>
  new ApiError({ kind: 'api', code, status, message: code });

describe('checkout safety and validation', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    clearCheckoutDraft('901');
    sessionStorage.clear();
  });
  afterEach(() => clearCheckoutDraft('901'));

  it('normalizes optional address fields to null, retains draft between steps and does not fetch after successful creation', async () => {
    const { flow, onResult } = setup();
    created.mockResolvedValue({ result: 'READY' } as OrderResult);
    expect(useOrderCheckout('901', onResult).state).toBe(flow.state);
    await flow.submit('801', 1, true);
    expect(created.mock.calls[0]![0].address).toMatchObject({
      recipient_name: '테스트 수령인',
      phone: '01000000000',
      detail_address: null,
      delivery_request: null,
    });
    expect(onResult).toHaveBeenCalledOnce();
    expect(fetched).not.toHaveBeenCalled();
    expect(sessionStorage.getItem('wm:order-request:901')).toBe(flow.state.requestId);
    expect(JSON.stringify(sessionStorage)).not.toContain('수령인');
  });

  it('rejects invalid address limits, missing agreement and inactive reservations without sending', async () => {
    const { flow } = setup();
    flow.state.address.recipient_name = '가'.repeat(101);
    flow.state.address.detail_address = '가'.repeat(201);
    flow.state.address.delivery_request = '가'.repeat(501);
    expect(flow.validate()).toBe(false);
    expect(Object.keys(flow.fields.value)).toEqual([
      'recipient_name',
      'detail_address',
      'delivery_request',
    ]);
    await flow.submit('801', 1, true);
    Object.assign(flow.state.address, {
      recipient_name: '수령인',
      detail_address: '',
      delivery_request: '',
    });
    flow.state.agreed = false;
    await flow.submit('801', 1, true);
    flow.state.agreed = true;
    await flow.submit('801', 1, false);
    expect(created).not.toHaveBeenCalled();
  });

  it('blocks concurrent POSTs and recovers unknown results before another creation', async () => {
    const { flow } = setup();
    let rejectRequest!: (error: unknown) => void;
    created.mockReturnValue(
      new Promise((_, reject) => {
        rejectRequest = reject;
      }),
    );
    fetched.mockRejectedValue(new Error('offline'));
    const pending = flow.submit('801', 1, true);
    await flow.submit('801', 1, true);
    rejectRequest(new Error('lost'));
    await pending;
    expect(created).toHaveBeenCalledOnce();
    expect(fetched).toHaveBeenCalledWith(flow.state.requestId);
    await flow.submit('801', 1, true);
    expect(created).toHaveBeenCalledOnce();
    expect(flow.state.uncertain).toBe(true);
  });

  it('keeps the same UUID after conflict and does not resend a changed input', async () => {
    const { flow } = setup();
    created.mockRejectedValue(apiFailure('IDEMPOTENCY_CONFLICT'));
    fetched.mockRejectedValue(apiFailure('ORDER_REQUEST_NOT_FOUND', 404));
    await flow.submit('801', 1, true);
    const first = created.mock.calls[0]![0];
    flow.state.address.recipient_name = '바뀐 이름';
    await flow.submit('801', 1, true);
    expect(created.mock.calls[1]![0]).toEqual(first);
    expect(flow.state.requestId).toBe(first.client_request_id);
  });

  it('allows correcting a definite validation error while preserving the request UUID', async () => {
    const { flow } = setup();
    created.mockRejectedValue(apiFailure('INVALID_INPUT', 400));
    await flow.submit('801', 1, true);
    const id = flow.state.requestId;
    flow.state.address.phone = '0212345678';
    await flow.submit('801', 1, true);
    expect(created.mock.calls[1]![0].address.phone).toBe('0212345678');
    expect(flow.state.requestId).toBe(id);
    expect(fetched).not.toHaveBeenCalled();
  });
});
