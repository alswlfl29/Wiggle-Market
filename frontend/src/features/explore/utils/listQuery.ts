import type { LocationQuery, LocationQueryRaw } from 'vue-router';
import type {
  ExploreCategoryItem,
  ExploreSaleDisplayStatus,
  ExploreSaleSort,
  ExploreSaleSummary,
  ExploreTradeSort,
  ExploreTradeStatus,
  ExploreTradeType,
  SaleListFilters,
  TradeListFilters,
} from '../types';

export const EXPLORE_PAGE_SIZE = 20;
export const MAX_SEARCH_QUERY_LENGTH = 100;
export const MAX_SALE_PRICE = 10_000_000;
export const MAX_TRADE_PRICE = 9_007_199_254_740_991;

const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;
const NUMBER_FORMATTER = new Intl.NumberFormat('ko-KR');
const SEOUL_TIMEZONE = 'Asia/Seoul';

export const TRADE_TYPE_FILTER_OPTIONS: readonly {
  key: ExploreTradeType | null;
  label: string;
}[] = [
  { key: null, label: '전체' },
  { key: 'GIVEAWAY', label: '나눔' },
  { key: 'USED', label: '중고' },
];

export const TRADE_SORT_OPTIONS: readonly {
  key: ExploreTradeSort;
  label: string;
}[] = [
  { key: 'LATEST', label: '최신순' },
  { key: 'PRICE_ASC', label: '낮은 가격순' },
];

export const SALE_STATUS_FILTER_OPTIONS: readonly {
  key: ExploreSaleDisplayStatus | null;
  label: string;
}[] = [
  { key: null, label: '전체' },
  { key: 'SCHEDULED', label: '판매 예정' },
  { key: 'ON_SALE', label: '판매 중' },
  { key: 'SOLD_OUT', label: '품절' },
  { key: 'ENDED', label: '판매 종료' },
];

export const SALE_SORT_OPTIONS: readonly {
  key: ExploreSaleSort;
  label: string;
}[] = [
  { key: 'DEFAULT', label: '기본순' },
  { key: 'STARTS_ASC', label: '시작 빠른순' },
  { key: 'STARTS_DESC', label: '시작 늦은순' },
];

export function getSaleSortOptions(displayStatus: ExploreSaleDisplayStatus | null): readonly {
  key: ExploreSaleSort;
  label: string;
}[] {
  if (displayStatus === null) {
    return SALE_SORT_OPTIONS;
  }
  return SALE_SORT_OPTIONS.filter((option) => option.key !== 'DEFAULT');
}

export function getDefaultSaleSort(
  displayStatus: ExploreSaleDisplayStatus | null,
): ExploreSaleSort {
  return displayStatus === null ? 'DEFAULT' : 'STARTS_ASC';
}

function firstQueryValue(raw: unknown): string | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value !== 'string') {
    return null;
  }
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

function parsePositiveId(raw: unknown): string | null {
  const value = firstQueryValue(raw);
  if (!value || !POSITIVE_ID_PATTERN.test(value)) {
    return null;
  }
  return value;
}

function parseNonNegativeInt(raw: unknown, max: number): number | null {
  const value = firstQueryValue(raw);
  if (!value || !/^[0-9]+$/.test(value)) {
    return null;
  }
  const parsed = Number(value);
  if (!Number.isSafeInteger(parsed) || parsed < 0 || parsed > max) {
    return null;
  }
  return parsed;
}

function parseTradeType(raw: unknown): ExploreTradeType | null {
  const value = firstQueryValue(raw);
  if (value === 'GIVEAWAY' || value === 'USED') {
    return value;
  }
  return null;
}

function parseTradeSort(raw: unknown): ExploreTradeSort {
  const value = firstQueryValue(raw);
  return value === 'PRICE_ASC' ? 'PRICE_ASC' : 'LATEST';
}

function parseSaleDisplayStatus(raw: unknown): ExploreSaleDisplayStatus | null {
  const value = firstQueryValue(raw);
  if (value === 'SCHEDULED' || value === 'ON_SALE' || value === 'SOLD_OUT' || value === 'ENDED') {
    return value;
  }
  return null;
}

function parseSaleSort(
  raw: unknown,
  displayStatus: ExploreSaleDisplayStatus | null,
): ExploreSaleSort {
  const value = firstQueryValue(raw);
  if (displayStatus === null) {
    if (value === 'STARTS_ASC' || value === 'STARTS_DESC' || value === 'DEFAULT') {
      return value;
    }
    return 'DEFAULT';
  }
  return value === 'STARTS_DESC' ? 'STARTS_DESC' : 'STARTS_ASC';
}

function normalizeSearchQuery(raw: unknown): string {
  const value = firstQueryValue(raw);
  if (!value) {
    return '';
  }
  return value.slice(0, MAX_SEARCH_QUERY_LENGTH);
}

export function createDefaultTradeFilters(): TradeListFilters {
  return {
    q: '',
    tradeType: null,
    categoryId: null,
    regionId: null,
    minPrice: null,
    maxPrice: null,
    excludeCompleted: false,
    sort: 'LATEST',
  };
}

export function createDefaultSaleFilters(): SaleListFilters {
  return {
    q: '',
    categoryId: null,
    displayStatus: null,
    minPrice: null,
    maxPrice: null,
    sort: 'DEFAULT',
  };
}

export function parseTradeFiltersFromQuery(query: LocationQuery): TradeListFilters {
  const minPrice = parseNonNegativeInt(query.min_price, MAX_TRADE_PRICE);
  const maxPrice = parseNonNegativeInt(query.max_price, MAX_TRADE_PRICE);
  const validRange = minPrice === null || maxPrice === null || minPrice <= maxPrice;

  return {
    q: normalizeSearchQuery(query.q ?? query.keyword),
    tradeType: parseTradeType(query.trade_type),
    categoryId: parsePositiveId(query.category_id),
    regionId: parsePositiveId(query.region_id),
    minPrice: validRange ? minPrice : null,
    maxPrice: validRange ? maxPrice : null,
    excludeCompleted: firstQueryValue(query.exclude_completed) === 'true',
    sort: parseTradeSort(query.sort),
  };
}

export function serializeTradeFiltersToQuery(filters: TradeListFilters): LocationQueryRaw {
  const query: LocationQueryRaw = {};
  const q = filters.q.trim();
  if (q) {
    query.q = q;
  }
  if (filters.tradeType) {
    query.trade_type = filters.tradeType;
  }
  if (filters.categoryId) {
    query.category_id = filters.categoryId;
  }
  if (filters.regionId) {
    query.region_id = filters.regionId;
  }
  if (filters.minPrice !== null) {
    query.min_price = String(filters.minPrice);
  }
  if (filters.maxPrice !== null) {
    query.max_price = String(filters.maxPrice);
  }
  if (filters.excludeCompleted) {
    query.exclude_completed = 'true';
  }
  if (filters.sort !== 'LATEST') {
    query.sort = filters.sort;
  }
  return query;
}

export function buildTradeFilterKey(filters: TradeListFilters): string {
  return JSON.stringify({
    q: filters.q.trim(),
    tradeType: filters.tradeType,
    categoryId: filters.categoryId,
    regionId: filters.regionId,
    minPrice: filters.minPrice,
    maxPrice: filters.maxPrice,
    excludeCompleted: filters.excludeCompleted,
    sort: filters.sort,
  });
}

export function buildTradeApiParams(
  filters: TradeListFilters,
  page: number,
  size = EXPLORE_PAGE_SIZE,
): Record<string, string | number | boolean> {
  const params: Record<string, string | number | boolean> = {
    sort: filters.sort,
    page,
    size,
  };
  const q = filters.q.trim();
  if (q) {
    params.q = q;
  }
  if (filters.tradeType) {
    params.trade_type = filters.tradeType;
  }
  if (filters.categoryId) {
    params.category_id = filters.categoryId;
  }
  if (filters.regionId) {
    params.region_id = filters.regionId;
  }
  if (filters.minPrice !== null) {
    params.min_price = filters.minPrice;
  }
  if (filters.maxPrice !== null) {
    params.max_price = filters.maxPrice;
  }
  if (filters.excludeCompleted) {
    params.exclude_completed = true;
  }
  return params;
}

export function parseSaleFiltersFromQuery(query: LocationQuery): SaleListFilters {
  const minPrice = parseNonNegativeInt(query.min_price, MAX_SALE_PRICE);
  const maxPrice = parseNonNegativeInt(query.max_price, MAX_SALE_PRICE);
  const validRange = minPrice === null || maxPrice === null || minPrice <= maxPrice;
  const displayStatus = parseSaleDisplayStatus(query.display_status);

  return {
    q: normalizeSearchQuery(query.q ?? query.keyword),
    categoryId: parsePositiveId(query.category_id),
    displayStatus,
    minPrice: validRange ? minPrice : null,
    maxPrice: validRange ? maxPrice : null,
    sort: parseSaleSort(query.sort, displayStatus),
  };
}

export function serializeSaleFiltersToQuery(filters: SaleListFilters): LocationQueryRaw {
  const query: LocationQueryRaw = {};
  const q = filters.q.trim();
  if (q) {
    query.q = q;
  }
  if (filters.categoryId) {
    query.category_id = filters.categoryId;
  }
  if (filters.displayStatus) {
    query.display_status = filters.displayStatus;
  }
  if (filters.minPrice !== null) {
    query.min_price = String(filters.minPrice);
  }
  if (filters.maxPrice !== null) {
    query.max_price = String(filters.maxPrice);
  }
  if (filters.sort !== getDefaultSaleSort(filters.displayStatus)) {
    query.sort = filters.sort;
  }
  return query;
}

export function buildSaleFilterKey(filters: SaleListFilters): string {
  return JSON.stringify({
    q: filters.q.trim(),
    categoryId: filters.categoryId,
    displayStatus: filters.displayStatus,
    minPrice: filters.minPrice,
    maxPrice: filters.maxPrice,
    sort: filters.sort,
  });
}

export function buildSaleApiParams(
  filters: SaleListFilters,
  page: number,
  size = EXPLORE_PAGE_SIZE,
): Record<string, string | number> {
  // PUBLIC-02: 지역 필터(region_id/region)는 계약상 금지되어 절대 포함하지 않는다.
  const params: Record<string, string | number> = {
    sort: filters.sort,
    page,
    size,
  };
  const q = filters.q.trim();
  if (q) {
    params.q = q;
  }
  if (filters.categoryId) {
    params.category_id = filters.categoryId;
  }
  if (filters.displayStatus) {
    params.display_status = filters.displayStatus;
  }
  if (filters.minPrice !== null) {
    params.min_price = filters.minPrice;
  }
  if (filters.maxPrice !== null) {
    params.max_price = filters.maxPrice;
  }
  return params;
}

export interface PriceRangeValidationResult {
  valid: boolean;
  minPrice: number | null;
  maxPrice: number | null;
  error: string | null;
}

export function validatePriceRangeInputs(
  rawMin: string,
  rawMax: string,
  maxAllowed: number,
): PriceRangeValidationResult {
  const trimmedMin = rawMin.trim();
  const trimmedMax = rawMax.trim();

  let minPrice: number | null = null;
  let maxPrice: number | null = null;

  if (trimmedMin !== '') {
    if (!/^[0-9]+$/.test(trimmedMin)) {
      return {
        valid: false,
        minPrice: null,
        maxPrice: null,
        error: '최소 가격은 0 이상의 숫자만 입력해 주세요.',
      };
    }
    const parsed = Number(trimmedMin);
    if (!Number.isSafeInteger(parsed) || parsed < 0 || parsed > maxAllowed) {
      return {
        valid: false,
        minPrice: null,
        maxPrice: null,
        error: `최소 가격은 ${formatExplorePrice(maxAllowed)} 이하로 입력해 주세요.`,
      };
    }
    minPrice = parsed;
  }

  if (trimmedMax !== '') {
    if (!/^[0-9]+$/.test(trimmedMax)) {
      return {
        valid: false,
        minPrice: null,
        maxPrice: null,
        error: '최대 가격은 0 이상의 숫자만 입력해 주세요.',
      };
    }
    const parsed = Number(trimmedMax);
    if (!Number.isSafeInteger(parsed) || parsed < 0 || parsed > maxAllowed) {
      return {
        valid: false,
        minPrice: null,
        maxPrice: null,
        error: `최대 가격은 ${formatExplorePrice(maxAllowed)} 이하로 입력해 주세요.`,
      };
    }
    maxPrice = parsed;
  }

  if (minPrice !== null && maxPrice !== null && minPrice > maxPrice) {
    return {
      valid: false,
      minPrice,
      maxPrice,
      error: '최소 가격은 최대 가격보다 클 수 없어요.',
    };
  }

  return {
    valid: true,
    minPrice,
    maxPrice,
    error: null,
  };
}

export function mergeUniqueById<T extends { id: string }>(
  existing: readonly T[],
  incoming: readonly T[],
): T[] {
  const seen = new Set<string>();
  const merged: T[] = [];

  for (const item of existing) {
    if (!seen.has(item.id)) {
      seen.add(item.id);
      merged.push(item);
    }
  }

  for (const item of incoming) {
    if (!seen.has(item.id)) {
      seen.add(item.id);
      merged.push(item);
    }
  }

  return merged;
}

export function formatExplorePrice(amount: number): string {
  return `${NUMBER_FORMATTER.format(amount)}원`;
}

/**
 * TRADE-01: 나눔(GIVEAWAY)과 중고 0원(USED, price=0)을 타입으로 구분한다.
 */
export function formatExploreTradePrice(tradeType: ExploreTradeType, price: number): string {
  if (tradeType === 'GIVEAWAY') {
    return '무료 나눔';
  }
  return formatExplorePrice(price);
}

export function getTradeTypeLabel(tradeType: ExploreTradeType): string {
  return tradeType === 'GIVEAWAY' ? '나눔' : '중고';
}

export function getTradeStatusLabel(status: ExploreTradeStatus): string {
  switch (status) {
    case 'AVAILABLE':
      return '거래 가능';
    case 'RESERVED':
      return '예약 중';
    case 'COMPLETED':
      return '거래 완료';
  }
}

export function getSaleDisplayStatusLabel(status: ExploreSaleDisplayStatus): string {
  switch (status) {
    case 'ON_SALE':
      return '판매 중';
    case 'SCHEDULED':
      return '판매 예정';
    case 'SOLD_OUT':
      return '품절';
    case 'ENDED':
      return '판매 종료';
    case 'RESTRICTED':
      return '판매 제한';
  }
}

interface SeoulDateParts {
  year: number;
  month: number;
  day: number;
  hour: number;
  minute: number;
}

function getSeoulDateParts(date: Date): SeoulDateParts | null {
  if (Number.isNaN(date.getTime())) {
    return null;
  }
  const formatter = new Intl.DateTimeFormat('en-US', {
    timeZone: SEOUL_TIMEZONE,
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    minute: 'numeric',
    hourCycle: 'h23',
  });
  const parts = formatter.formatToParts(date);
  const read = (type: Intl.DateTimeFormatPartTypes): number => {
    const raw = parts.find((item) => item.type === type)?.value;
    return raw ? Number(raw) : 0;
  };
  return {
    year: read('year'),
    month: read('month'),
    day: read('day'),
    hour: read('hour'),
    minute: read('minute'),
  };
}

function padTwo(value: number): string {
  return String(value).padStart(2, '0');
}

function isSameSeoulDay(a: SeoulDateParts | null, b: SeoulDateParts | null): boolean {
  return Boolean(a && b && a.year === b.year && a.month === b.month && a.day === b.day);
}

export function formatSaleScheduleLabel(
  sale: Pick<ExploreSaleSummary, 'display_status' | 'starts_at' | 'ends_at'>,
  referenceIso?: string | null,
): string | null {
  const refParts = getSeoulDateParts(referenceIso ? new Date(referenceIso) : new Date());

  if (sale.display_status === 'ON_SALE') {
    const endParts = getSeoulDateParts(new Date(sale.ends_at));
    if (!endParts) {
      return null;
    }
    const timeText = `${padTwo(endParts.hour)}:${padTwo(endParts.minute)}`;
    return isSameSeoulDay(refParts, endParts)
      ? `오늘 ${timeText} 종료`
      : `${endParts.month}월 ${endParts.day}일 ${timeText} 종료`;
  }

  if (sale.display_status === 'SCHEDULED') {
    const startParts = getSeoulDateParts(new Date(sale.starts_at));
    if (!startParts) {
      return null;
    }
    const timeText = `${padTwo(startParts.hour)}:${padTwo(startParts.minute)}`;
    return isSameSeoulDay(refParts, startParts)
      ? `오늘 ${timeText} 오픈`
      : `${startParts.month}월 ${startParts.day}일 ${timeText} 오픈`;
  }

  return null;
}

export function findCategoryName(
  categories: readonly ExploreCategoryItem[],
  categoryId: string | null,
): string | null {
  if (!categoryId) {
    return null;
  }
  for (const parent of categories) {
    if (parent.id === categoryId) {
      return parent.name;
    }
    for (const child of parent.children ?? []) {
      if (child.id === categoryId) {
        return child.name;
      }
    }
  }
  return null;
}

export function formatPriceRangeLabel(
  minPrice: number | null,
  maxPrice: number | null,
): string | null {
  if (minPrice !== null && maxPrice !== null) {
    return `${formatExplorePrice(minPrice)} ~ ${formatExplorePrice(maxPrice)}`;
  }
  if (minPrice !== null) {
    return `${formatExplorePrice(minPrice)} 이상`;
  }
  if (maxPrice !== null) {
    return `${formatExplorePrice(maxPrice)} 이하`;
  }
  return null;
}

export function isSafeExploreImageUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  const trimmed = url.trim();
  if (trimmed.startsWith('/')) {
    return !trimmed.startsWith('//');
  }
  return /^https?:\/\//i.test(trimmed);
}
