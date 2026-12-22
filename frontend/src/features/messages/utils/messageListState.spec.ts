import { describe, expect, it } from 'vitest';
import { ApiError } from '../../../types/apiError';
import type { ConversationSummary, ReservationScopeMap } from '../types';
import {
  formatLastMessagePreview,
  formatMessageTradePrice,
  formatNewMessageBadge,
  getReservationBadgeLabel,
  normalizePerspective,
  normalizePositiveId,
  normalizeSearchQuery,
  resolveMessageListError,
  sortConversationsWithReservationPriority,
} from './messageListState';

function createConversationSummary(
  overrides: Partial<ConversationSummary> = {},
): ConversationSummary {
  return {
    id: '201',
    post: {
      id: '101',
      title: '아기 원목 교구',
      trade_type: 'USED',
      price: 15000,
      status: 'AVAILABLE',
      deleted: false,
      representative_image: null,
    },
    other_member: { id: '31', nickname: '봄이네' },
    last_message: {
      id: '501',
      conversation_id: '201',
      sequence_no: '1',
      sender: { id: '31', nickname: '봄이네' },
      kind: 'USER',
      body: '안녕하세요, 구매 가능할까요?',
      system_event: null,
      created_at: '2026-12-22T09:00:00.000000Z',
    },
    last_message_at: '2026-12-22T09:00:00.000000Z',
    new_message_count: 0,
    ...overrides,
  };
}

describe('messageListState', () => {
  describe('normalizePerspective', () => {
    it('returns REQUESTER when raw is requester (case-insensitive) and AUTHOR otherwise', () => {
      expect(normalizePerspective('REQUESTER')).toBe('REQUESTER');
      expect(normalizePerspective('requester')).toBe('REQUESTER');
      expect(normalizePerspective(['requester', 'AUTHOR'])).toBe('REQUESTER');
      expect(normalizePerspective('AUTHOR')).toBe('AUTHOR');
      expect(normalizePerspective('unknown')).toBe('AUTHOR');
      expect(normalizePerspective(undefined)).toBe('AUTHOR');
    });
  });

  describe('normalizePositiveId', () => {
    it('accepts positive integer strings and rejects invalid values', () => {
      expect(normalizePositiveId('101')).toBe('101');
      expect(normalizePositiveId(' 42 ')).toBe('42');
      expect(normalizePositiveId(['99', '100'])).toBe('99');
      expect(normalizePositiveId('0')).toBeNull();
      expect(normalizePositiveId('-5')).toBeNull();
      expect(normalizePositiveId('abc')).toBeNull();
      expect(normalizePositiveId('')).toBeNull();
      expect(normalizePositiveId(null)).toBeNull();
    });
  });

  describe('normalizeSearchQuery', () => {
    it('trims and caps query length at 100 chars', () => {
      expect(normalizeSearchQuery('  유모차  ')).toBe('유모차');
      expect(normalizeSearchQuery([' 아기띠 ', '기타'])).toBe('아기띠');
      expect(normalizeSearchQuery(null)).toBe('');
      expect(normalizeSearchQuery('a'.repeat(120))).toHaveLength(100);
    });
  });

  describe('formatMessageTradePrice', () => {
    it('formats GIVEAWAY, SHARE, and 0 price as 무료 나눔 and positive USED price with won', () => {
      expect(formatMessageTradePrice('GIVEAWAY', 15000)).toBe('무료 나눔');
      expect(formatMessageTradePrice('SHARE', 15000)).toBe('무료 나눔');
      expect(formatMessageTradePrice('USED', 0)).toBe('무료 나눔');
      expect(formatMessageTradePrice('USED', 15000)).toBe('15,000원');
    });
  });

  describe('formatLastMessagePreview', () => {
    it('formats text, SYSTEM events, and null messages', () => {
      expect(formatLastMessagePreview(null)).toBe('아직 주고받은 메시지가 없어요.');
      expect(
        formatLastMessagePreview({
          id: '1',
          conversation_id: '201',
          sequence_no: '1',
          sender: { id: '7', nickname: '구매자' },
          kind: 'USER',
          body: '  내일 오후 2시에 봬요  ',
          system_event: null,
          created_at: '2026-12-22T09:00:00Z',
        }),
      ).toBe('내일 오후 2시에 봬요');
      expect(
        formatLastMessagePreview({
          id: '2',
          conversation_id: '201',
          sequence_no: '2',
          sender: null,
          kind: 'SYSTEM',
          body: null,
          system_event: 'RESERVATION_CONFIRMED',
          created_at: '2026-12-22T09:01:00Z',
        }),
      ).toBe('예약이 확정되었어요.');
      expect(
        formatLastMessagePreview({
          id: '3',
          conversation_id: '201',
          sequence_no: '3',
          sender: null,
          kind: 'SYSTEM',
          body: null,
          system_event: 'RESERVATION_CANCELED',
          created_at: '2026-12-22T09:02:00Z',
        }),
      ).toBe('예약이 취소되었어요.');
      expect(
        formatLastMessagePreview({
          id: '4',
          conversation_id: '201',
          sequence_no: '4',
          sender: null,
          kind: 'SYSTEM',
          body: null,
          system_event: 'TRADE_COMPLETED',
          created_at: '2026-12-22T09:03:00Z',
        }),
      ).toBe('거래가 완료되었어요.');
    });
  });

  describe('formatNewMessageBadge', () => {
    it('formats 0 as null, 1~99 as string, and 100+ as 99+', () => {
      expect(formatNewMessageBadge(0)).toBeNull();
      expect(formatNewMessageBadge(null)).toBeNull();
      expect(formatNewMessageBadge(1)).toBe('1');
      expect(formatNewMessageBadge(99)).toBe('99');
      expect(formatNewMessageBadge(100)).toBe('99+');
      expect(formatNewMessageBadge(145)).toBe('99+');
    });
  });

  describe('getReservationBadgeLabel', () => {
    it('returns mode-specific labels for THIS_CONVERSATION and masked label for OTHER', () => {
      expect(getReservationBadgeLabel('author-post', 'AVAILABLE', 'THIS_CONVERSATION')).toBeNull();
      expect(getReservationBadgeLabel('author-post', 'RESERVED', undefined)).toBeNull();

      expect(getReservationBadgeLabel('author-post', 'RESERVED', 'THIS_CONVERSATION')).toEqual({
        label: '예약 상대',
        tone: 'info',
      });
      expect(getReservationBadgeLabel('requester', 'RESERVED', 'THIS_CONVERSATION')).toEqual({
        label: '내 예약',
        tone: 'info',
      });
      expect(getReservationBadgeLabel('author-post', 'RESERVED', 'OTHER')).toEqual({
        label: '다른 상대와 예약 중',
        tone: 'warning',
      });
      expect(getReservationBadgeLabel('requester', 'RESERVED', 'OTHER')).toEqual({
        label: '다른 상대와 예약 중',
        tone: 'warning',
      });
    });
  });

  describe('sortConversationsWithReservationPriority', () => {
    it('places THIS_CONVERSATION on RESERVED post first, then sorts by last_message_at DESC and id DESC', () => {
      const reservedTarget = createConversationSummary({
        id: '201',
        post: {
          id: '101',
          title: '유모차',
          trade_type: 'USED',
          price: 50000,
          status: 'RESERVED',
          representative_image: null,
        },
        last_message_at: '2026-12-22T08:00:00.000000Z',
      });
      const newerOther = createConversationSummary({
        id: '202',
        post: {
          id: '101',
          title: '유모차',
          trade_type: 'USED',
          price: 50000,
          status: 'RESERVED',
          representative_image: null,
        },
        last_message_at: '2026-12-22T10:00:00.000000Z',
      });
      const tieOlderId = createConversationSummary({
        id: '203',
        last_message_at: '2026-12-22T09:00:00.000000Z',
      });
      const tieNewerId = createConversationSummary({
        id: '209',
        last_message_at: '2026-12-22T09:00:00.000000Z',
      });
      const noTimestamp = createConversationSummary({
        id: '210',
        last_message_at: null,
      });

      const scopes: ReservationScopeMap = {
        '201': 'THIS_CONVERSATION',
        '202': 'OTHER',
      };

      const sorted = sortConversationsWithReservationPriority(
        [noTimestamp, tieOlderId, newerOther, reservedTarget, tieNewerId],
        scopes,
      );

      expect(sorted.map((item) => item.id)).toEqual(['201', '202', '209', '203', '210']);
    });
  });

  describe('resolveMessageListError', () => {
    it('maps 401, 403, 404 (author-post-conversations), and 500/network errors', () => {
      const unauth = resolveMessageListError(
        new ApiError({ kind: 'api', code: 'UNAUTHENTICATED', message: '인증 필요', status: 401 }),
        'author-posts',
      );
      expect(unauth.kind).toBe('UNAUTHENTICATED');
      expect(unauth.title).toBe('로그인이 필요해요');

      const forbidden = resolveMessageListError(
        new ApiError({ kind: 'api', code: 'FORBIDDEN', message: '권한 없음', status: 403 }),
        'profile',
      );
      expect(forbidden.kind).toBe('FORBIDDEN');
      expect(forbidden.title).toBe('이 화면을 볼 수 없어요');

      const notFound = resolveMessageListError(
        new ApiError({ kind: 'api', code: 'RESOURCE_NOT_FOUND', message: '없음', status: 404 }),
        'author-post-conversations',
      );
      expect(notFound.kind).toBe('NOT_FOUND');
      expect(notFound.title).toBe('게시글을 찾을 수 없어요');

      const serverError = resolveMessageListError(
        new ApiError({ kind: 'api', code: 'HTTP_500', message: '서버 오류', status: 500 }),
        'requester-conversations',
      );
      expect(serverError.kind).toBe('NETWORK_OR_SERVER');
      expect(serverError.title).toBe('연결을 확인해 주세요');

      const networkError = resolveMessageListError(new Error('Network Error'), 'author-posts');
      expect(networkError.kind).toBe('NETWORK_OR_SERVER');
    });
  });
});
