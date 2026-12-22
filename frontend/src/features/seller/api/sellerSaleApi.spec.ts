import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fetchSellerSaleContext, fetchSellerSales } from './sellerSaleApi';
const get = vi.fn();
vi.mock('../../../lib/http', () => ({ http: { get: (...args: unknown[]) => get(...args) } }));
const signal = new AbortController().signal;
const filters = {
  q: '801',
  display_status: 'ON_SALE' as const,
  question_filter: 'HAS_WAITING' as const,
  from: '2026-12-01',
  to: '2026-12-22',
};
beforeEach(() => get.mockReset());
describe('seller sales HTTP contract', () => {
  it('sends PRODUCT-01 query with no seller ID or client-side count calculation', async () => {
    const data = {
      items: [],
      page: 1,
      has_next: false,
      counts: { all: 9, scheduled: 2, on_sale: 3, sold_out: 1, ended: 2, restricted: 1 },
    };
    get.mockResolvedValue({ data: { data } });
    expect(await fetchSellerSales(filters, 1, signal)).toBe(data);
    expect(get).toHaveBeenCalledWith('/seller/sales', {
      signal,
      skipAuthHandler: true,
      params: {
        q: '801',
        display_status: 'ON_SALE',
        question_filter: 'HAS_WAITING',
        from: '2026-11-30T15:00:00.000Z',
        to: '2026-12-22T15:00:00.000Z',
        page: 1,
        size: 20,
      },
    });
  });
  it('does not convert errors or malformed responses into empty success', async () => {
    get.mockRejectedValueOnce(new Error('offline'));
    await expect(fetchSellerSales(filters, 1, signal)).rejects.toThrow('offline');
    get.mockResolvedValue({ data: { data: { items: [], page: 2 } } });
    await expect(fetchSellerSales(filters, 1, signal)).rejects.toThrow();
  });
  it('loads the selected sale through its ownership-checked endpoint and rejects mismatched context', async () => {
    get.mockResolvedValue({
      data: {
        data: {
          sale: {
            id: '801',
            title: '시연 상품',
            seller: { id: '20' },
            starts_at: '2026-12-23T00:00:00Z',
            ends_at: '2026-12-24T00:00:00Z',
            unit_price: 24000,
            display_status: 'ON_SALE',
          },
          counts: { all: 0 },
        },
      },
    });
    expect(await fetchSellerSaleContext('801', 'orders', signal)).toMatchObject({
      count: 0,
      sale: { id: '801' },
    });
    expect(get).toHaveBeenCalledWith(
      '/seller/sales/801/orders',
      expect.objectContaining({ signal }),
    );
    await expect(fetchSellerSaleContext('802', 'questions', signal)).rejects.toThrow();
    get.mockClear();
    await expect(fetchSellerSaleContext('../999', 'questions', signal)).rejects.toThrow();
    expect(get).not.toHaveBeenCalled();
  });
});
