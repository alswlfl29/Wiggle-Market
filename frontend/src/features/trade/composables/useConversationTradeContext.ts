import { computed, onBeforeUnmount, ref, watch, type Ref } from 'vue';
import { fetchConversationDetail, fetchTradeDetail } from '../api/tradeDetailApi';
import type { ConversationDetail, TradeDetail } from '../types';
import {
  recordLatestReservationId,
  resolveConversationTradePanelState,
} from '../utils/tradeReservationState';
import { isApiError } from '../../../types/apiError';

export interface ConversationTradeContextError {
  kind: 'UNAUTHENTICATED' | 'FORBIDDEN' | 'NOT_FOUND' | 'GENERIC';
  title: string;
  description: string;
}

export function useConversationTradeContext(conversationId: Ref<string>) {
  const conversation = ref<ConversationDetail | null>(null);
  const trade = ref<TradeDetail | null>(null);
  const loading = ref(true);
  const loadError = ref<ConversationTradeContextError | null>(null);

  let activeAbort: AbortController | null = null;
  let requestToken = 0;

  const isAuthor = computed(() => {
    if (trade.value) {
      return Boolean(trade.value.viewer.is_author);
    }
    if (!conversation.value) {
      return false;
    }
    return Boolean(
      conversation.value.can_confirm ||
      conversation.value.can_cancel ||
      conversation.value.can_complete,
    );
  });

  const panelState = computed(() => {
    if (!conversation.value) {
      return null;
    }
    return resolveConversationTradePanelState(conversation.value, isAuthor.value);
  });

  async function load(options: { silent?: boolean } = {}): Promise<ConversationDetail | null> {
    const targetId = conversationId.value.trim();
    if (!targetId) {
      conversation.value = null;
      trade.value = null;
      loading.value = false;
      loadError.value = {
        kind: 'NOT_FOUND',
        title: '대화를 찾을 수 없어요',
        description: '쪽지함에서 다시 선택해 주세요.',
      };
      return null;
    }

    activeAbort?.abort();
    activeAbort = new AbortController();
    const signal = activeAbort.signal;
    const token = ++requestToken;

    if (!options.silent) {
      loading.value = true;
    }
    loadError.value = null;

    try {
      const convDetail = await fetchConversationDetail(targetId, signal);
      if (token !== requestToken || signal.aborted) {
        return null;
      }
      conversation.value = convDetail;
      if (convDetail.reservation?.id) {
        recordLatestReservationId(convDetail.post.id, convDetail.reservation.id);
      }

      if (!convDetail.post.deleted) {
        try {
          const postDetail = await fetchTradeDetail(convDetail.post.id, signal);
          if (token === requestToken && !signal.aborted) {
            trade.value = postDetail;
          }
        } catch {
          if (token === requestToken && !signal.aborted) {
            trade.value = null;
          }
        }
      } else {
        trade.value = null;
      }

      return convDetail;
    } catch (error) {
      if (token !== requestToken || signal.aborted || (isApiError(error) && error.isCanceled)) {
        return null;
      }
      if (!options.silent) {
        conversation.value = null;
        trade.value = null;
      }
      if (isApiError(error)) {
        if (error.status === 401 || error.code === 'UNAUTHENTICATED') {
          loadError.value = {
            kind: 'UNAUTHENTICATED',
            title: '로그인이 필요해요',
            description: '일반 회원으로 로그인한 뒤 대화를 확인해 주세요.',
          };
          return null;
        }
        if (error.status === 403 || error.code === 'FORBIDDEN') {
          loadError.value = {
            kind: 'FORBIDDEN',
            title: '접근할 수 없는 대화예요',
            description: '대화에 참여한 일반 회원만 확인할 수 있어요.',
          };
          return null;
        }
        if (error.status === 404 || error.code === 'RESOURCE_NOT_FOUND') {
          loadError.value = {
            kind: 'NOT_FOUND',
            title: '대화를 찾을 수 없어요',
            description: '존재하지 않거나 접근 권한이 없는 대화방이에요.',
          };
          return null;
        }
        loadError.value = {
          kind: 'GENERIC',
          title: '대화 정보를 불러오지 못했어요',
          description: error.message || '잠시 후 다시 시도해 주세요.',
        };
        return null;
      }
      loadError.value = {
        kind: 'GENERIC',
        title: '대화 정보를 불러오지 못했어요',
        description: '네트워크 상태를 확인한 뒤 다시 시도해 주세요.',
      };
      return null;
    } finally {
      if (token === requestToken) {
        loading.value = false;
      }
    }
  }

  watch(
    conversationId,
    () => {
      void load();
    },
    { immediate: true },
  );

  onBeforeUnmount(() => {
    activeAbort?.abort();
  });

  return {
    conversation,
    trade,
    loading,
    loadError,
    isAuthor,
    panelState,
    load,
  };
}
