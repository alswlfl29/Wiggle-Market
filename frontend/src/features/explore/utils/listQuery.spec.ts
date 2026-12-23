import { describe, expect, it } from 'vitest';
import {
  MAX_SALE_PRICE,
  SALE_STATUS_FILTER_OPTIONS,
  buildSaleApiParams,
  buildTradeApiParams,
  formatExploreTradePrice,
  formatSaleScheduleLabel,
  getSaleSortOptions,
  getTradeTypeLabel,
  mergeUniqueById,
  parseSaleFiltersFromQuery,
  parseTradeFiltersFromQuery,
  serializeSaleFiltersToQuery,
  serializeTradeFiltersToQuery,
  validatePriceRangeInputs,
} from './listQuery';

describe('listQuery utilities', () => {
  it('distinguishes GIVEAWAY 0 KRW from USED 0 KRW by trade_type', () => {
    expect(formatExploreTradePrice('GIVEAWAY', 0)).toBe('무료 나눔');
    expect(getTradeTypeLabel('GIVEAWAY')).toBe('나눔');

    expect(formatExploreTradePrice('USED', 0)).toBe('0원');
    expect(getTradeTypeLabel('USED')).toBe('중고');

    expect(formatExploreTradePrice('USED', 8000)).toBe('8,000원');
  });

  it('parses and serializes trade filters and builds TRADE-01 API params', () => {
    const filters = parseTradeFiltersFromQuery({
      q: ' 유모차 ',
      trade_type: 'USED',
      category_id: '11',
      region_id: '101',
      min_price: '0',
      max_price: '50000',
      exclude_completed: 'true',
      sort: 'PRICE_ASC',
    });

    expect(filters).toEqual({
      q: '유모차',
      tradeType: 'USED',
      categoryId: '11',
      regionId: '101',
      minPrice: 0,
      maxPrice: 50000,
      excludeCompleted: true,
      sort: 'PRICE_ASC',
    });

    expect(serializeTradeFiltersToQuery(filters)).toEqual({
      q: '유모차',
      trade_type: 'USED',
      category_id: '11',
      region_id: '101',
      min_price: '0',
      max_price: '50000',
      exclude_completed: 'true',
      sort: 'PRICE_ASC',
    });

    expect(buildTradeApiParams(filters, 2, 20)).toEqual({
      q: '유모차',
      trade_type: 'USED',
      category_id: '11',
      region_id: '101',
      min_price: 0,
      max_price: 50000,
      exclude_completed: true,
      sort: 'PRICE_ASC',
      page: 2,
      size: 20,
    });
  });

  it('excludes region filters from ticketing queries and supports home keyword param', () => {
    const filters = parseSaleFiltersFromQuery({
      keyword: '블록',
      display_status: 'ON_SALE',
      category_id: '11',
      region_id: '101',
      region: '역삼동',
      min_price: '10000',
      max_price: '50000',
      sort: 'STARTS_DESC',
    });

    expect(filters).toEqual({
      q: '블록',
      categoryId: '11',
      displayStatus: 'ON_SALE',
      minPrice: 10000,
      maxPrice: 50000,
      sort: 'STARTS_DESC',
    });

    const query = serializeSaleFiltersToQuery(filters);
    expect(query).toEqual({
      q: '블록',
      category_id: '11',
      display_status: 'ON_SALE',
      min_price: '10000',
      max_price: '50000',
      sort: 'STARTS_DESC',
    });
    expect('region_id' in query).toBe(false);
    expect('region' in query).toBe(false);

    const apiParams = buildSaleApiParams(filters, 1, 20);
    expect(apiParams).toEqual({
      q: '블록',
      category_id: '11',
      display_status: 'ON_SALE',
      min_price: 10000,
      max_price: 50000,
      sort: 'STARTS_DESC',
      page: 1,
      size: 20,
    });
    expect('region_id' in apiParams).toBe(false);
    expect('region' in apiParams).toBe(false);
    expect('sales_status' in apiParams).toBe(false);
    expect('start_date' in apiParams).toBe(false);
  });

  it('excludes RESTRICTED from status filters and limits DEFAULT sort to ALL filter', () => {
    expect(SALE_STATUS_FILTER_OPTIONS.some((opt) => opt.key === 'RESTRICTED')).toBe(false);

    expect(getSaleSortOptions(null).map((opt) => opt.key)).toEqual([
      'DEFAULT',
      'STARTS_ASC',
      'STARTS_DESC',
    ]);
    expect(getSaleSortOptions('ON_SALE').map((opt) => opt.key)).toEqual([
      'STARTS_ASC',
      'STARTS_DESC',
    ]);

    expect(parseSaleFiltersFromQuery({}).sort).toBe('DEFAULT');
    expect(parseSaleFiltersFromQuery({ display_status: 'RESTRICTED' })).toMatchObject({
      displayStatus: null,
      sort: 'DEFAULT',
    });
    expect(parseSaleFiltersFromQuery({ display_status: 'ON_SALE', sort: 'DEFAULT' })).toMatchObject(
      {
        displayStatus: 'ON_SALE',
        sort: 'STARTS_ASC',
      },
    );
  });

  it('deduplicates items by id while preserving order', () => {
    const existing = [
      { id: '101', title: 'A' },
      { id: '102', title: 'B' },
    ];
    const incoming = [
      { id: '102', title: 'B-duplicate' },
      { id: '103', title: 'C' },
      { id: '103', title: 'C-duplicate' },
      { id: '104', title: 'D' },
    ];

    expect(mergeUniqueById(existing, incoming)).toEqual([
      { id: '101', title: 'A' },
      { id: '102', title: 'B' },
      { id: '103', title: 'C' },
      { id: '104', title: 'D' },
    ]);
  });

  it('validates price range inputs', () => {
    expect(validatePriceRangeInputs('20000', '10000', MAX_SALE_PRICE).valid).toBe(false);
    expect(validatePriceRangeInputs('-1', '', MAX_SALE_PRICE).valid).toBe(false);
    expect(validatePriceRangeInputs('10000001', '', MAX_SALE_PRICE).valid).toBe(false);
    expect(validatePriceRangeInputs('0', '50000', MAX_SALE_PRICE)).toEqual({
      valid: true,
      minPrice: 0,
      maxPrice: 50000,
      error: null,
    });
  });

  it('formats sale schedule labels in Asia/Seoul timezone', () => {
    expect(
      formatSaleScheduleLabel(
        {
          display_status: 'ON_SALE',
          starts_at: '2026-12-14T01:00:00.000000Z',
          ends_at: '2026-12-14T09:00:00.000000Z',
        },
        '2026-12-14T02:00:00.000000Z',
      ),
    ).toBe('오늘 18:00 종료');

    expect(
      formatSaleScheduleLabel(
        {
          display_status: 'SCHEDULED',
          starts_at: '2026-12-14T05:00:00.000000Z',
          ends_at: '2026-12-14T09:00:00.000000Z',
        },
        '2026-12-14T02:00:00.000000Z',
      ),
    ).toBe('오늘 14:00 오픈');
  });
});
