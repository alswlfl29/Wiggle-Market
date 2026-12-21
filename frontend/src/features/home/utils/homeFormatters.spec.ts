import { describe, expect, it } from 'vitest';
import {
  buildLoginRedirectPath,
  extractViewerRegionName,
  formatHomePrice,
  formatSaleStatusMeta,
  formatTradePrice,
  formatTradeSubtitle,
  formatUpcomingStartLabel,
  resolveProtectedPath,
} from './homeFormatters';

describe('homeFormatters', () => {
  it('extracts region name from string or legacy object profile', () => {
    expect(extractViewerRegionName({ id: '7', role: 'MEMBER', region: '역삼동' })).toBe('역삼동');
    expect(extractViewerRegionName({ id: '7', role: 'MEMBER', region: { name: '서초동' } })).toBe(
      '서초동',
    );
    expect(extractViewerRegionName({ id: '7', role: 'MEMBER', region: '   ' })).toBeNull();
    expect(extractViewerRegionName(null)).toBeNull();
  });

  it('formats KRW prices and free share trades', () => {
    expect(formatHomePrice(24000)).toBe('24,000원');
    expect(formatTradePrice('SHARE', 0)).toBe('무료 나눔');
    expect(formatTradePrice('USED', 8000)).toBe('8,000원');
  });

  it('formats sale status meta in Asia/Seoul timezone', () => {
    expect(
      formatSaleStatusMeta(
        {
          display_status: 'ON_SALE',
          starts_at: '2026-12-14T00:00:00.000000Z',
          ends_at: '2026-12-14T09:00:00.000000Z',
        },
        '2026-12-14T01:00:00.000000Z',
      ),
    ).toBe('오늘 18:00까지 판매 중');

    expect(
      formatSaleStatusMeta(
        {
          display_status: 'ON_SALE',
          starts_at: '2026-12-14T00:00:00.000000Z',
          ends_at: '2026-12-16T09:00:00.000000Z',
        },
        '2026-12-14T01:00:00.000000Z',
      ),
    ).toBe('판매 중');

    expect(
      formatSaleStatusMeta({
        display_status: 'SOLD_OUT',
        starts_at: '2026-12-14T00:00:00.000000Z',
        ends_at: '2026-12-14T09:00:00.000000Z',
      }),
    ).toBe('품절');
  });

  it('formats upcoming sale start time in Asia/Seoul timezone', () => {
    expect(formatUpcomingStartLabel('2026-12-15T01:00:00.000000Z')).toBe(
      '12월 15일 오전 10시 시작',
    );
    expect(formatUpcomingStartLabel('2026-12-15T05:30:00.000000Z')).toBe(
      '12월 15일 오후 2시 30분 시작',
    );
  });

  it('formats relative trade subtitle', () => {
    expect(
      formatTradeSubtitle('역삼동', '2026-12-14T00:48:00.000000Z', '2026-12-14T01:00:00.000000Z'),
    ).toBe('역삼동에서 12분 전 등록');
    expect(
      formatTradeSubtitle('역삼동', '2026-12-14T00:59:45.000000Z', '2026-12-14T01:00:00.000000Z'),
    ).toBe('역삼동에서 방금 전 등록');
  });

  it('builds safe login redirect paths and protects guest actions', () => {
    expect(buildLoginRedirectPath('/trades/new')).toBe('/login?redirect=%2Ftrades%2Fnew');
    expect(buildLoginRedirectPath('https://evil.example/phish')).toBe('/login?redirect=%2F');
    expect(buildLoginRedirectPath('//evil.example')).toBe('/login?redirect=%2F');

    expect(resolveProtectedPath('/trades/new', false)).toBe('/login?redirect=%2Ftrades%2Fnew');
    expect(resolveProtectedPath('/trades/new', true)).toBe('/trades/new');
  });
});
