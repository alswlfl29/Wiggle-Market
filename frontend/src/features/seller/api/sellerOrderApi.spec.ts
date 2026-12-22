import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fetchSellerOrderDetail, fetchSellerOrders } from './sellerOrderApi';
const get = vi.fn();
vi.mock('../../../lib/http', () => ({ http: { get: (...args: unknown[]) => get(...args) } }));
const signal = new AbortController().signal;
const filters = { q: 'T-1', status: 'PAID' as const, from: '2026-12-01', to: '2026-12-22' };
const sale = {
  id: '801',
  title: 't',
  seller: { id: '20' },
  starts_at: 'a',
  ends_at: 'b',
  unit_price: 1,
  display_status: 'ON_SALE',
};
const counts = { all: 0, payment_pending: 0, paid: 0, failed: 0, expired: 0, cancelled: 0 };
beforeEach(() => get.mockReset());
describe('seller orders HTTP contract', () => {
  it('sends PRODUCT-06 query by sale ID and keeps an empty list with its sale', async () => {
    const data = { items: [], page: 1, size: 20, has_next: false, sale, counts };
    get.mockResolvedValue({ data: { data } });
    expect(await fetchSellerOrders('801', filters, 1, signal)).toBe(data);
    expect(get).toHaveBeenCalledWith('/seller/sales/801/orders', {
      signal,
      skipAuthHandler: true,
      params: {
        q: 'T-1',
        status: 'PAID',
        from: '2026-11-30T15:00:00.000Z',
        to: '2026-12-22T15:00:00.000Z',
        page: 1,
        size: 20,
      },
    });
  });
  it('rejects responses for another sale or order', async () => {
    get.mockResolvedValue({
      data: {
        data: { items: [], page: 1, size: 20, has_next: false, sale: { ...sale, id: '5' }, counts },
      },
    });
    await expect(fetchSellerOrders('801', filters, 1, signal)).rejects.toThrow();
    get.mockResolvedValue({ data: { data: { id: '2', sale_id: '801' } } });
    await expect(fetchSellerOrderDetail('801', '1', signal)).rejects.toThrow();
    await expect(fetchSellerOrderDetail('801', 'x', signal)).rejects.toThrow();
  });
});
