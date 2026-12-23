import { beforeEach, describe, expect, it } from 'vitest';
import { ApiError } from '../../../types/apiError';
import type {
  ConversationDetail,
  ConversationMessageSummary,
  TradeReservationMutationResult,
} from '../types';
import {
  applyReservationMutationSafely,
  clearTradeReservationSyncCache,
  compareNumericString,
  formatCompletedDateTime,
  mergeConversationMessages,
  pickNewerId,
  recordLatestReservationId,
  resolveConversationTradePanelState,
  resolveExpectedLatestReservationId,
  resolveTradeReservationError,
} from './tradeReservationState';

function createConversation(overrides: Partial<ConversationDetail> = {}): ConversationDetail {
  return {
    id: '401',
    post: {
      id: '101',
      title: '아이 원목 장난감 정리해요',
      trade_type: 'USED',
      price: 15000,
      status: 'AVAILABLE',
      deleted: false,
      representative_image: null,
    },
    other_member: {
      id: '8',
      nickname: '달래맘',
    },
    last_message: null,
    last_message_at: '2026-12-22T02:00:00Z',
    new_message_count: 0,
    seen_sequence: '1',
    last_sequence: '1',
    can_send: true,
    can_confirm: true,
    can_cancel: false,
    can_complete: false,
    reservation: null,
    ...overrides,
  };
}

function createMutationResult(
  overrides: Partial<TradeReservationMutationResult> = {},
): TradeReservationMutationResult {
  return {
    reservation: {
      id: '211',
      post_id: '101',
      reserved_member: { id: '8', nickname: '달래맘' },
      status: 'RESERVED',
      created_at: '2026-12-22T02:10:00Z',
      ended_at: null,
    },
    post_status: 'RESERVED',
    system_message: {
      id: '901',
      conversation_id: '401',
      kind: 'SYSTEM',
      sender: null,
      sequence_no: '2',
      body: '달래맘님이 거래 상대로 확정되어 게시글이 예약 중으로 변경됐어요.',
      system_event: 'RESERVED',
      created_at: '2026-12-22T02:10:00Z',
    },
    ...overrides,
  };
}

describe('tradeReservationState', () => {
  beforeEach(() => {
    clearTradeReservationSyncCache();
  });

  it('compares numeric string IDs and maintains monotonic latest reservation ID', () => {
    expect(compareNumericString(null, '211')).toBe(-1);
    expect(compareNumericString('211', null)).toBe(1);
    expect(compareNumericString(null, undefined)).toBe(0);
    expect(compareNumericString('211', '212')).toBe(-1);
    expect(compareNumericString('212', '211')).toBe(1);
    expect(compareNumericString('212', '212')).toBe(0);
    expect(compareNumericString('9007199254740993', '9007199254740992')).toBe(1);

    expect(pickNewerId(null, '211')).toBe('211');
    expect(pickNewerId('211', '212')).toBe('212');
    expect(pickNewerId('212', '211')).toBe('212');
    expect(pickNewerId('212', null)).toBe('212');

    expect(resolveExpectedLatestReservationId('101', null)).toBeNull();
    expect(resolveExpectedLatestReservationId('101', '211')).toBe('211');
    // 오래된 ID나 null로 되돌아가지 않음
    expect(resolveExpectedLatestReservationId('101', null)).toBe('211');
    expect(resolveExpectedLatestReservationId('101', '210')).toBe('211');

    recordLatestReservationId('101', '212');
    expect(resolveExpectedLatestReservationId('101', '211')).toBe('212');
  });

  it('transitions AVAILABLE -> RESERVED -> AVAILABLE -> RESERVED -> COMPLETED safely', () => {
    const initial = createConversation();

    // 1. 확정 (211)
    const reserved211 = applyReservationMutationSafely(
      initial,
      createMutationResult({
        post_status: 'RESERVED',
        reservation: {
          id: '211',
          post_id: '101',
          reserved_member: { id: '8', nickname: '달래맘' },
          status: 'RESERVED',
          created_at: '2026-12-22T02:10:00Z',
          ended_at: null,
        },
        system_message: {
          id: '901',
          conversation_id: '401',
          kind: 'SYSTEM',
          sender: null,
          sequence_no: '2',
          body: '거래 확정',
          system_event: 'RESERVED',
          created_at: '2026-12-22T02:10:00Z',
        },
      }),
    );
    expect(reserved211.post.status).toBe('RESERVED');
    expect(reserved211.reservation?.id).toBe('211');
    expect(reserved211.can_confirm).toBe(false);
    expect(reserved211.can_cancel).toBe(true);
    expect(reserved211.can_complete).toBe(true);
    expect(reserved211.last_sequence).toBe('2');

    // 2. 취소 (211 -> AVAILABLE)
    const cancelled211 = applyReservationMutationSafely(
      reserved211,
      createMutationResult({
        post_status: 'AVAILABLE',
        reservation: {
          id: '211',
          post_id: '101',
          reserved_member: { id: '8', nickname: '달래맘' },
          status: 'CANCELLED',
          created_at: '2026-12-22T02:10:00Z',
          ended_at: '2026-12-22T02:15:00Z',
        },
        system_message: {
          id: '902',
          conversation_id: '401',
          kind: 'SYSTEM',
          sender: null,
          sequence_no: '3',
          body: '예약 취소',
          system_event: 'CANCELLED',
          created_at: '2026-12-22T02:15:00Z',
        },
      }),
    );
    expect(cancelled211.post.status).toBe('AVAILABLE');
    expect(cancelled211.reservation).toBeNull();
    expect(cancelled211.can_confirm).toBe(true);
    expect(cancelled211.can_cancel).toBe(false);
    expect(cancelled211.can_complete).toBe(false);
    expect(cancelled211.last_sequence).toBe('3');

    // 3. 재확정 (212)
    const reserved212 = applyReservationMutationSafely(
      cancelled211,
      createMutationResult({
        post_status: 'RESERVED',
        reservation: {
          id: '212',
          post_id: '101',
          reserved_member: { id: '8', nickname: '달래맘' },
          status: 'RESERVED',
          created_at: '2026-12-22T02:20:00Z',
          ended_at: null,
        },
        system_message: {
          id: '903',
          conversation_id: '401',
          kind: 'SYSTEM',
          sender: null,
          sequence_no: '4',
          body: '거래 확정',
          system_event: 'RESERVED',
          created_at: '2026-12-22T02:20:00Z',
        },
      }),
    );
    expect(reserved212.post.status).toBe('RESERVED');
    expect(reserved212.reservation?.id).toBe('212');
    expect(resolveExpectedLatestReservationId('101', null)).toBe('212');

    // 4. 완료 (212 -> COMPLETED)
    const completed212 = applyReservationMutationSafely(
      reserved212,
      createMutationResult({
        post_status: 'COMPLETED',
        reservation: {
          id: '212',
          post_id: '101',
          reserved_member: { id: '8', nickname: '달래맘' },
          status: 'COMPLETED',
          created_at: '2026-12-22T02:20:00Z',
          ended_at: '2026-12-22T02:30:00Z',
        },
        system_message: {
          id: '904',
          conversation_id: '401',
          kind: 'SYSTEM',
          sender: null,
          sequence_no: '5',
          body: '거래 완료',
          system_event: 'COMPLETED',
          created_at: '2026-12-22T02:30:00Z',
        },
      }),
    );
    expect(completed212.post.status).toBe('COMPLETED');
    expect(completed212.reservation?.status).toBe('COMPLETED');
    expect(completed212.can_confirm).toBe(false);
    expect(completed212.can_cancel).toBe(false);
    expect(completed212.can_complete).toBe(false);
    expect(completed212.last_sequence).toBe('5');
  });

  it('guards against stale responses and idempotent cancel overwrites', () => {
    const completed = createConversation({
      post: {
        id: '101',
        title: '아이 원목 장난감 정리해요',
        trade_type: 'USED',
        price: 15000,
        status: 'COMPLETED',
        deleted: false,
      },
      can_confirm: false,
      can_cancel: false,
      can_complete: false,
      last_sequence: '5',
      reservation: {
        id: '212',
        post_id: '101',
        scope: 'THIS_CONVERSATION',
        status: 'COMPLETED',
      },
    });

    // 1) 이미 COMPLETED 상태일 때 오래된 RESERVED/AVAILABLE 응답이 오면 되돌리지 않음
    const afterStaleReserved = applyReservationMutationSafely(
      completed,
      createMutationResult({ post_status: 'RESERVED' }),
    );
    expect(afterStaleReserved).toBe(completed);

    const afterStaleAvailable = applyReservationMutationSafely(
      completed,
      createMutationResult({
        post_status: 'AVAILABLE',
        reservation: { id: '211', post_id: '101', status: 'CANCELLED' },
      }),
    );
    expect(afterStaleAvailable).toBe(completed);

    // 2) 더 최신 reservation.id가 반영된 상태에서 이전 reservation.id 응답 무시
    const reserved212 = createConversation({
      post: {
        id: '101',
        title: '아이 원목 장난감 정리해요',
        trade_type: 'USED',
        price: 15000,
        status: 'RESERVED',
      },
      can_confirm: false,
      can_cancel: true,
      can_complete: true,
      last_sequence: '4',
      reservation: {
        id: '212',
        post_id: '101',
        scope: 'THIS_CONVERSATION',
        status: 'RESERVED',
      },
    });
    const afterOlder211 = applyReservationMutationSafely(
      reserved212,
      createMutationResult({
        post_status: 'AVAILABLE',
        reservation: { id: '211', post_id: '101', status: 'CANCELLED' },
      }),
    );
    expect(afterOlder211).toBe(reserved212);

    // 3) 취소 멱등 재전송에서 post_status가 이미 RESERVED/COMPLETED이면 AVAILABLE로 되돌리지 않음
    const afterIdempotentCancelWhileReserved = applyReservationMutationSafely(
      reserved212,
      createMutationResult({
        post_status: 'RESERVED',
        reservation: { id: '212', post_id: '101', status: 'CANCELLED' },
        system_message: {
          id: '905',
          conversation_id: '401',
          kind: 'SYSTEM',
          sender: null,
          sequence_no: '6',
          body: '예약 취소',
          system_event: 'CANCELLED',
          created_at: '2026-12-22T02:25:00Z',
        },
      }),
    );
    expect(afterIdempotentCancelWhileReserved.post.status).toBe('RESERVED');
    expect(afterIdempotentCancelWhileReserved.reservation?.id).toBe('212');
    expect(afterIdempotentCancelWhileReserved.can_cancel).toBe(true);
    expect(afterIdempotentCancelWhileReserved.last_sequence).toBe('6');
  });

  it('resolves conversation trade panel states for author, buyer, and deleted post', () => {
    const authorAvailable = resolveConversationTradePanelState(createConversation(), true);
    expect(authorAvailable).toEqual({
      mode: 'AUTHOR_CAN_CONFIRM',
      isAuthorActionsAllowed: true,
      canConfirm: true,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    });

    const authorReservedThis = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '아이 원목 장난감',
          trade_type: 'USED',
          price: 15000,
          status: 'RESERVED',
        },
        can_confirm: false,
        can_cancel: true,
        can_complete: true,
        reservation: {
          id: '211',
          post_id: '101',
          scope: 'THIS_CONVERSATION',
          status: 'RESERVED',
        },
      }),
      true,
    );
    expect(authorReservedThis).toEqual({
      mode: 'AUTHOR_RESERVED_THIS',
      isAuthorActionsAllowed: true,
      canConfirm: false,
      canCancel: true,
      canComplete: true,
      reservationId: '211',
    });

    const authorReservedOther = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '아이 원목 장난감',
          trade_type: 'USED',
          price: 15000,
          status: 'RESERVED',
        },
        can_confirm: false,
        can_cancel: false,
        can_complete: false,
        reservation: {
          id: '215',
          post_id: '101',
          scope: 'OTHER',
          status: 'RESERVED',
        },
      }),
      true,
    );
    expect(authorReservedOther).toEqual({
      mode: 'AUTHOR_RESERVED_OTHER',
      isAuthorActionsAllowed: true,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    });

    const authorCompleted = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '아이 원목 장난감',
          trade_type: 'USED',
          price: 15000,
          status: 'COMPLETED',
        },
        can_confirm: false,
        can_cancel: false,
        can_complete: false,
        reservation: {
          id: '212',
          post_id: '101',
          scope: 'THIS_CONVERSATION',
          status: 'COMPLETED',
        },
      }),
      true,
    );
    expect(authorCompleted.mode).toBe('AUTHOR_COMPLETED');
    expect(authorCompleted.isAuthorActionsAllowed).toBe(true);
    expect(authorCompleted.canConfirm).toBe(false);
    expect(authorCompleted.canCancel).toBe(false);
    expect(authorCompleted.canComplete).toBe(false);

    // 구매자(BUYER_*)는 어떤 상태에서도 액션 불가
    const buyerAvailable = resolveConversationTradePanelState(createConversation(), false);
    expect(buyerAvailable).toEqual({
      mode: 'BUYER_AVAILABLE',
      isAuthorActionsAllowed: false,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    });

    const buyerReservedThis = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '아이 원목 장난감',
          trade_type: 'USED',
          price: 15000,
          status: 'RESERVED',
        },
        can_confirm: false,
        can_cancel: true,
        can_complete: true,
        reservation: {
          id: '211',
          post_id: '101',
          scope: 'THIS_CONVERSATION',
          status: 'RESERVED',
        },
      }),
      false,
    );
    expect(buyerReservedThis.mode).toBe('BUYER_RESERVED_THIS');
    expect(buyerReservedThis.isAuthorActionsAllowed).toBe(false);
    expect(buyerReservedThis.canCancel).toBe(false);
    expect(buyerReservedThis.canComplete).toBe(false);

    const buyerReservedOther = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '아이 원목 장난감',
          trade_type: 'USED',
          price: 15000,
          status: 'RESERVED',
        },
        reservation: {
          id: '215',
          post_id: '101',
          scope: 'OTHER',
          status: 'RESERVED',
        },
      }),
      false,
    );
    expect(buyerReservedOther.mode).toBe('BUYER_RESERVED_OTHER');
    expect(buyerReservedOther.isAuthorActionsAllowed).toBe(false);

    const buyerCompleted = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '아이 원목 장난감',
          trade_type: 'USED',
          price: 15000,
          status: 'COMPLETED',
        },
      }),
      false,
    );
    expect(buyerCompleted.mode).toBe('BUYER_COMPLETED');
    expect(buyerCompleted.isAuthorActionsAllowed).toBe(false);

    const deletedPost = resolveConversationTradePanelState(
      createConversation({
        post: {
          id: '101',
          title: '삭제된 글',
          trade_type: 'USED',
          price: 15000,
          status: 'AVAILABLE',
          deleted: true,
        },
      }),
      true,
    );
    expect(deletedPost).toEqual({
      mode: 'DELETED_POST',
      isAuthorActionsAllowed: false,
      canConfirm: false,
      canCancel: false,
      canComplete: false,
      reservationId: null,
    });
  });

  it('maps reservation API errors (401, 403, 404, 409 variants)', () => {
    expect(
      resolveTradeReservationError(
        new ApiError({ kind: 'api', status: 401, code: 'UNAUTHENTICATED', message: '인증 필요' }),
      ).kind,
    ).toBe('UNAUTHENTICATED');

    expect(
      resolveTradeReservationError(
        new ApiError({ kind: 'api', status: 403, code: 'FORBIDDEN', message: '권한 없음' }),
      ).kind,
    ).toBe('FORBIDDEN');

    const notFound = resolveTradeReservationError(
      new ApiError({ kind: 'api', status: 404, code: 'RESOURCE_NOT_FOUND', message: '없음' }),
    );
    expect(notFound.kind).toBe('NOT_FOUND');
    expect(notFound.shouldReload).toBe(true);

    const preconditionFailed = resolveTradeReservationError(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'RESERVATION_PRECONDITION_FAILED',
        message: '이력 변경',
      }),
    );
    expect(preconditionFailed.kind).toBe('PRECONDITION_FAILED');
    expect(preconditionFailed.shouldReload).toBe(true);

    const alreadyReserved = resolveTradeReservationError(
      new ApiError({ kind: 'api', status: 409, code: 'ALREADY_RESERVED', message: '이미 예약됨' }),
    );
    expect(alreadyReserved.kind).toBe('ALREADY_RESERVED');
    expect(alreadyReserved.shouldReload).toBe(true);

    const alreadyCompleted = resolveTradeReservationError(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'RESERVATION_ALREADY_COMPLETED',
        message: '이미 완료됨',
      }),
    );
    expect(alreadyCompleted.kind).toBe('ALREADY_COMPLETED');
    expect(alreadyCompleted.shouldReload).toBe(true);

    const cancelled = resolveTradeReservationError(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'RESERVATION_CANCELLED',
        message: '이미 취소됨',
      }),
    );
    expect(cancelled.kind).toBe('RESERVATION_CANCELLED');
    expect(cancelled.shouldReload).toBe(true);

    const stateConflict = resolveTradeReservationError(
      new ApiError({ kind: 'api', status: 409, code: 'STATE_CONFLICT', message: '상태 충돌' }),
    );
    expect(stateConflict.kind).toBe('STATE_CONFLICT');
    expect(stateConflict.shouldReload).toBe(true);
  });

  it('merges conversation messages sorted by sequence_no without duplicates and formats completed time', () => {
    const msg1: ConversationMessageSummary = {
      id: '901',
      conversation_id: '401',
      kind: 'TEXT',
      sender: { id: '8', nickname: '달래맘' },
      sequence_no: '2',
      body: '오늘 저녁 가능할까요?',
      created_at: '2026-12-22T02:00:00Z',
    };
    const msg2: ConversationMessageSummary = {
      id: '902',
      conversation_id: '401',
      kind: 'SYSTEM',
      sender: null,
      sequence_no: '10',
      body: '거래 완료',
      system_event: 'COMPLETED',
      created_at: '2026-12-22T03:00:00Z',
    };
    const msg3: ConversationMessageSummary = {
      id: '900',
      conversation_id: '401',
      kind: 'TEXT',
      sender: { id: '7', nickname: '봄이네' },
      sequence_no: '1',
      body: '안녕하세요!',
      created_at: '2026-12-22T01:50:00Z',
    };

    const merged = mergeConversationMessages([msg2, msg1], [msg3, msg1]);
    expect(merged.map((m) => m.id)).toEqual(['900', '901', '902']);

    // KST (+09:00) 변환 확인: 2026-12-22T05:30:00Z -> 2026.12.22 14:30
    expect(formatCompletedDateTime('2026-12-22T05:30:00Z')).toBe('2026.12.22 14:30');
    expect(formatCompletedDateTime(null)).toBe('');
    expect(formatCompletedDateTime('invalid-date')).toBe('');
  });
});
