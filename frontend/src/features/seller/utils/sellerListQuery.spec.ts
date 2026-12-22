import { describe, expect, it } from 'vitest';
import { dateRange, readSellerFilters, sellerListReturnTo } from './sellerListQuery';

describe('seller list query', () => {
  it('uses inclusive Korean calendar days with an exclusive next-day upper bound', () => {
    expect(dateRange('2026-12-22', '2026-12-22')).toEqual({
      from: '2026-12-21T15:00:00.000Z',
      to: '2026-12-22T15:00:00.000Z',
    });
    expect(dateRange('', '')).toEqual({ from: undefined, to: undefined });
    expect(() => dateRange('2026-12-23', '2026-12-22')).toThrow();
    expect(() => dateRange('2026-02-30', '')).toThrow();
    expect(() => dateRange('yesterday', '')).toThrow();
  });
  it('keeps display and question filters independent and limits questions to the Q&A tab', () => {
    const query = {
      q: ' 801 ',
      display_status: 'SOLD_OUT',
      question_filter: 'HAS_WAITING',
      seller_id: '999',
    };
    expect(readSellerFilters(query, 'questions')).toMatchObject({
      q: '801',
      display_status: 'SOLD_OUT',
      question_filter: 'HAS_WAITING',
    });
    expect(readSellerFilters(query, 'orders').question_filter).toBe('ALL');
    expect(
      readSellerFilters({ display_status: ['SCHEDULED'], question_filter: 'other' }, 'questions'),
    ).toMatchObject({ display_status: null, question_filter: 'ALL' });
  });
  it('only returns to seller index routes', () => {
    expect(sellerListReturnTo('/seller/questions?q=801', 'questions')).toBe(
      '/seller/questions?q=801',
    );
    for (const value of [
      'https://example.com',
      '//example.com',
      '/seller/sales/999/questions',
      ['/seller'],
    ]) {
      expect(sellerListReturnTo(value, 'orders')).toBe('/seller/orders');
    }
  });
});
