<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { UiBadge, UiButton, UiStateView, UiTextArea } from '../components/ui';
import { useMessageConversation } from '../features/messages/composables/useMessageConversation';
import { formatMessageTradePrice } from '../features/messages/utils/messageListState';
import { fetchTradeDetail } from '../features/trade/api/tradeDetailApi';
import TradeConversationActionPanel from '../features/trade/components/TradeConversationActionPanel.vue';
import type { TradeDetail } from '../features/trade/types';
import {
  buildLoginRedirectPath,
  getTradeStatusBadge,
  isSafeTradeImageUrl,
} from '../features/trade/utils/tradeDetailState';
import {
  consumeConversationTradeFeedback,
  recordLatestReservationId,
  resolveConversationTradePanelState,
} from '../features/trade/utils/tradeReservationState';

const route = useRoute();
const router = useRouter();
const conversationId = computed(() => String(route.params.conversationId ?? ''));
const {
  detail,
  messages,
  draft,
  loading,
  state,
  error,
  errorStatus,
  sendError,
  seenError,
  olderError,
  hasOlder,
  loadingOlder,
  sending,
  pending,
  readBoundarySequence,
  initialReady,
  canSend,
  validDraft,
  loadOlder,
  send,
  retryConnection,
  retrySeen,
  start,
  currentMember,
} = useMessageConversation(conversationId);

const tradeDetail = ref<TradeDetail | null>(null);
const tradeFeedback = ref<{ tone: 'positive' | 'normal'; message: string } | null>(null);
const composerFormRef = ref<HTMLFormElement | null>(null);
const messageListRef = ref<HTMLOListElement | null>(null);
const hasNewMessage = ref(false);
const newMessageStartSequence = ref<string | null>(null);
let tradeDetailAbort: AbortController | null = null;
let tradeDetailToken = 0;
let userInteractedWithScroll = false;
let pinnedToBottom = true;
let lastObservedSequence: bigint | null = null;
let initialScrollFrameId: number | null = null;

function clearNewMessage() {
  hasNewMessage.value = false;
  newMessageStartSequence.value = null;
}

watch(
  conversationId,
  (id) => {
    tradeFeedback.value = id ? consumeConversationTradeFeedback(id) : null;
    userInteractedWithScroll = false;
    pinnedToBottom = true;
    lastObservedSequence = null;
    clearNewMessage();
  },
  { immediate: true },
);

watch(
  () => ({
    postId: detail.value?.post.id ?? null,
    deleted: detail.value?.post.deleted ?? true,
    reservationId: detail.value?.reservation?.id ?? null,
  }),
  async ({ postId, deleted, reservationId }, prev) => {
    if (postId && reservationId) {
      recordLatestReservationId(postId, reservationId);
    }
    if (!postId || deleted) {
      tradeDetailAbort?.abort();
      tradeDetail.value = null;
      return;
    }
    if (
      prev &&
      prev.postId === postId &&
      prev.deleted === deleted &&
      tradeDetail.value?.id === postId
    ) {
      return;
    }
    tradeDetailAbort?.abort();
    tradeDetailAbort = new AbortController();
    const signal = tradeDetailAbort.signal;
    const token = ++tradeDetailToken;
    try {
      const fetched = await fetchTradeDetail(postId, signal);
      if (token === tradeDetailToken && !signal.aborted) {
        tradeDetail.value = fetched;
        if (initialReady.value && !userInteractedWithScroll) {
          await nextTick();
          scheduleInitialReadScroll();
        }
      }
    } catch {
      if (token === tradeDetailToken && !signal.aborted) {
        tradeDetail.value = null;
      }
    }
  },
  { immediate: true },
);

watch(
  initialReady,
  async (ready) => {
    if (!ready) {
      lastObservedSequence = null;
      clearNewMessage();
      return;
    }
    const last = messages.value.at(-1);
    lastObservedSequence = last ? BigInt(last.sequence_no) : 0n;
    await nextTick();
    scheduleInitialReadScroll();
  },
  { immediate: true },
);

watch(state, async (nextState) => {
  if (nextState === 'ready' && initialReady.value && !userInteractedWithScroll) {
    await nextTick();
    scheduleInitialReadScroll();
  }
});

watch(
  () => messages.value.at(-1)?.sequence_no ?? null,
  async (latestSeqStr) => {
    if (!initialReady.value || !latestSeqStr) return;
    const latestSeq = BigInt(latestSeqStr);
    const prevSeq = lastObservedSequence;
    lastObservedSequence = latestSeq;
    if (prevSeq === null || latestSeq <= prevSeq) return;

    const appended = messages.value.filter((item) => BigInt(item.sequence_no) > prevSeq);
    if (appended.length === 0) return;

    const myMemberId = currentMember.value?.id;
    const hasOwnMessage = appended.some((item) => item.sender?.id === myMemberId);
    const firstIncoming = appended.find((item) => item.sender?.id !== myMemberId);

    if (hasOwnMessage) {
      clearNewMessage();
      pinnedToBottom = true;
      await nextTick();
      scrollToBottom('smooth');
      return;
    }

    if (firstIncoming && prevSeq > 0n) {
      if (pinnedToBottom) {
        await nextTick();
        scrollToBottom('smooth');
      } else {
        if (newMessageStartSequence.value === null) {
          newMessageStartSequence.value = firstIncoming.sequence_no;
        }
        hasNewMessage.value = true;
      }
    }
  },
);

onMounted(() => {
  if (typeof window !== 'undefined') {
    window.addEventListener('scroll', handleWindowScroll, { passive: true });
    window.addEventListener('wheel', markUserScrollInteraction, { passive: true });
    window.addEventListener('touchmove', markUserScrollInteraction, { passive: true });
  }
});

onBeforeUnmount(() => {
  tradeDetailAbort?.abort();
  if (typeof window !== 'undefined') {
    window.removeEventListener('scroll', handleWindowScroll);
    window.removeEventListener('wheel', markUserScrollInteraction);
    window.removeEventListener('touchmove', markUserScrollInteraction);
    if (initialScrollFrameId !== null) {
      window.cancelAnimationFrame(initialScrollFrameId);
      initialScrollFrameId = null;
    }
  }
});

const isAuthor = computed(() => {
  if (tradeDetail.value && detail.value && tradeDetail.value.id === detail.value.post.id) {
    return Boolean(tradeDetail.value.viewer.is_author);
  }
  if (!detail.value) return false;
  return Boolean(detail.value.can_confirm || detail.value.can_cancel || detail.value.can_complete);
});

const panelState = computed(() =>
  detail.value ? resolveConversationTradePanelState(detail.value, isAuthor.value) : null,
);

const badge = computed(() => (detail.value ? getTradeStatusBadge(detail.value.post.status) : null));
const thumbnail = computed(() => {
  const url = detail.value?.post.representative_image?.content_url;
  return isSafeTradeImageUrl(url) ? url : null;
});
const banner = computed(
  () =>
    ({
      connecting: ['연결하고 있어요', '최근 대화를 불러오고 있어요.'],
      reconnecting: ['연결이 끊겼어요', '다시 연결하고 있어요. 쪽지가 늦게 도착할 수 있어요.'],
      recovering: [
        '놓친 쪽지를 확인하고 있어요',
        '연결이 복구됐어요. 빠진 대화를 불러오고 있어요.',
      ],
      ready: null,
    })[state.value],
);
const notice = computed(() => {
  if (!detail.value) return '';
  if (detail.value.post.deleted) return '삭제된 게시글이에요. 기존 대화는 계속할 수 있어요.';
  if (detail.value.post.status === 'COMPLETED')
    return '거래가 완료되었어요. 기존 대화는 계속할 수 있어요.';
  if (detail.value.reservation?.scope === 'THIS_CONVERSATION')
    return '이 대화 상대와 거래가 확정되었어요. 장소와 시간을 쪽지로 확인해 주세요.';
  if (detail.value.reservation?.scope === 'OTHER') return '다른 상대와 예약 중인 게시글이에요.';
  return '장소와 시간을 쪽지로 확인해 주세요.';
});
const systemTitles = { RESERVED: '거래 확정', CANCELLED: '예약 취소', COMPLETED: '거래 완료' };
function formatTime(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? ''
    : date.toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit' });
}
function formatDate(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleDateString('ko-KR');
}
function errorAction() {
  if (errorStatus.value === 401) void router.push(buildLoginRedirectPath(route.fullPath));
  else if (errorStatus.value === 403) void router.push('/');
  else if (errorStatus.value === 404) void router.push('/messages');
  else void start();
}
function navigateTradeAction(subPath: string) {
  if (!conversationId.value) return;
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/${subPath}`);
}
function navigateToReport() {
  if (!conversationId.value) return;
  void router.push(`/messages/${encodeURIComponent(conversationId.value)}/report`);
}
function handleRequestViaMessage() {
  if (canSend.value && !draft.value.trim()) {
    draft.value =
      panelState.value?.mode === 'BUYER_RESERVED_THIS'
        ? '일정 변경 또는 예약 취소 문의드려요.'
        : '거래 확정 부탁드려요.';
  }
  const textarea = composerFormRef.value?.querySelector('textarea');
  textarea?.focus();
}
function isReadBoundaryBefore(index: number): boolean {
  if (!readBoundarySequence.value) return false;
  const boundary = BigInt(readBoundarySequence.value);
  const current = messages.value[index];
  if (!current || BigInt(current.sequence_no) <= boundary) return false;
  const prev = index > 0 ? messages.value[index - 1] : null;
  return !prev || BigInt(prev.sequence_no) <= boundary;
}
function isAtBottom(threshold = 80): boolean {
  if (typeof window === 'undefined' || typeof document === 'undefined') return true;
  const remaining = document.documentElement.scrollHeight - (window.scrollY + window.innerHeight);
  return remaining <= threshold;
}
function scrollToBottom(behavior: ScrollBehavior = 'auto') {
  if (typeof window !== 'undefined' && typeof document !== 'undefined') {
    window.scrollTo?.({
      top: document.documentElement.scrollHeight,
      behavior,
    });
  }
  const lastSeq = messages.value.at(-1)?.sequence_no;
  const lastEl = lastSeq
    ? messageListRef.value?.querySelector<HTMLElement>(`[data-sequence="${lastSeq}"]`)
    : null;
  lastEl?.scrollIntoView?.({ behavior, block: 'end' });
}
function markUserScrollInteraction() {
  userInteractedWithScroll = true;
}
function scrollToInitialReadPosition() {
  if (!messageListRef.value || messages.value.length === 0) return;
  const dividerEl = messageListRef.value.querySelector<HTMLElement>(
    '[data-testid="message-read-divider"]',
  );
  if (dividerEl) {
    dividerEl.scrollIntoView?.({ behavior: 'auto', block: 'center' });
    pinnedToBottom = isAtBottom(80);
    return;
  }
  scrollToBottom('auto');
  pinnedToBottom = true;
}
function scheduleInitialReadScroll() {
  scrollToInitialReadPosition();
  if (typeof window !== 'undefined' && typeof window.requestAnimationFrame === 'function') {
    if (initialScrollFrameId !== null) {
      window.cancelAnimationFrame(initialScrollFrameId);
    }
    initialScrollFrameId = window.requestAnimationFrame(() => {
      initialScrollFrameId = null;
      if (!userInteractedWithScroll) {
        scrollToInitialReadPosition();
      }
    });
  }
}
async function handleLoadOlder() {
  const beforeHeight =
    typeof document !== 'undefined' ? document.documentElement.scrollHeight : null;
  await loadOlder();
  if (beforeHeight !== null && typeof document !== 'undefined' && typeof window !== 'undefined') {
    await nextTick();
    const delta = document.documentElement.scrollHeight - beforeHeight;
    if (delta > 0) {
      window.scrollBy?.(0, delta);
    }
  }
}
function handleJumpToNewMessages() {
  const targetSeq = newMessageStartSequence.value;
  const firstNewEl = targetSeq
    ? messageListRef.value?.querySelector<HTMLElement>(`[data-sequence="${targetSeq}"]`)
    : null;
  const dividerEl = messageListRef.value?.querySelector<HTMLElement>(
    '[data-testid="message-read-divider"]',
  );
  (firstNewEl ?? dividerEl)?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
  clearNewMessage();
}
function handleWindowScroll() {
  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return;
  }
  pinnedToBottom = isAtBottom(80);
  if (hasNewMessage.value && isAtBottom(24)) {
    clearNewMessage();
  }
}
</script>

<template>
  <section class="wm-conversation" data-testid="message-detail-view">
    <UiStateView
      v-if="loading"
      state="loading"
      title="연결하고 있어요"
      description="최근 대화를 불러오고 있어요."
    />
    <UiStateView
      v-else-if="error"
      :state="errorStatus === 403 ? 'forbidden' : 'error'"
      :title="error"
      :description="
        errorStatus === 404
          ? '본인이 참여한 대화만 확인할 수 있어요.'
          : '접근 권한과 연결을 확인해 주세요.'
      "
      :action-label="
        errorStatus === 401
          ? '로그인하기'
          : errorStatus === 403
            ? '홈으로 이동'
            : errorStatus === 404
              ? '쪽지 목록으로'
              : '다시 시도'
      "
      @action="errorAction"
    />
    <template v-else-if="detail">
      <div class="wm-conversation__header">
        <h1 class="wm-conversation__name">{{ detail.other_member.nickname }}</h1>
        <UiButton
          type="button"
          variant="text"
          size="small"
          data-testid="message-report-button"
          @click="navigateToReport"
        >
          신고하기
        </UiButton>
      </div>
      <RouterLink
        v-if="!detail.post.deleted"
        :to="`/trades/${detail.post.id}`"
        class="wm-conversation__post"
        data-testid="message-open-post-detail"
      >
        <img v-if="thumbnail" :src="thumbnail" alt="게시글 대표 이미지" />
        <div>
          <strong>{{ detail.post.title }}</strong>
          <div>
            <UiBadge
              v-if="badge"
              :label="badge.label"
              :tone="badge.tone"
              :variant="badge.variant"
              size="small"
              data-testid="trade-summary-status-badge"
            />
          </div>
          <strong>{{ formatMessageTradePrice(detail.post.trade_type, detail.post.price) }}</strong>
        </div>
      </RouterLink>
      <div v-else class="wm-conversation__post"><strong>삭제된 게시글</strong></div>
      <div
        v-if="tradeFeedback"
        class="wm-conversation__feedback"
        :class="{ 'wm-conversation__feedback--positive': tradeFeedback.tone === 'positive' }"
        role="status"
        data-testid="conversation-trade-feedback"
      >
        {{ tradeFeedback.message }}
      </div>
      <TradeConversationActionPanel
        v-if="panelState"
        :conversation="detail"
        :panel-state="panelState"
        @open-confirm="navigateTradeAction('confirm')"
        @open-reservation="navigateTradeAction('reservation')"
        @open-complete-confirm="navigateTradeAction('complete-confirm')"
        @open-cancel-confirm="navigateTradeAction('cancel-confirm')"
        @open-complete-detail="navigateTradeAction('complete')"
        @request-via-message="handleRequestViaMessage"
      />
      <p class="wm-conversation__notice">{{ notice }}</p>
      <div
        v-if="banner"
        class="wm-conversation__banner"
        role="status"
        data-testid="message-connection-state"
      >
        <strong>{{ banner[0] }}</strong>
        <p>{{ banner[1] }}</p>
        <UiButton
          v-if="state === 'reconnecting'"
          variant="text"
          size="small"
          @click="retryConnection"
          >다시 연결</UiButton
        >
      </div>
      <UiButton v-if="hasOlder" variant="text" :loading="loadingOlder" @click="handleLoadOlder"
        >이전 쪽지 더 보기</UiButton
      >
      <p v-if="olderError" role="alert">이전 대화를 불러오지 못했어요. 다시 시도해 주세요.</p>
      <p v-if="messages.length === 0" class="wm-conversation__notice">
        아직 쪽지가 없어요. 첫 쪽지를 보내 보세요.
      </p>
      <ol
        ref="messageListRef"
        class="wm-conversation__messages"
        aria-label="쪽지 이력"
        aria-live="polite"
      >
        <li
          v-for="(message, index) in messages"
          :key="message.id"
          :data-message-id="message.id"
          :data-sequence="message.sequence_no"
        >
          <div
            v-if="isReadBoundaryBefore(index)"
            class="wm-conversation__read-divider"
            role="status"
            data-testid="message-read-divider"
          >
            <span>여기까지 읽었습니다</span>
          </div>
          <p
            v-if="
              index === 0 ||
              formatDate(messages[index - 1]!.created_at) !== formatDate(message.created_at)
            "
            class="wm-conversation__date"
          >
            {{ formatDate(message.created_at) }}
          </p>
          <div
            v-if="message.kind === 'SYSTEM'"
            class="wm-conversation__system"
            data-testid="system-message"
            :data-system-event="message.system_event ?? undefined"
          >
            <strong>{{
              message.system_event ? systemTitles[message.system_event] : '거래 안내'
            }}</strong>
            <p>{{ message.body }}</p>
          </div>
          <div
            v-else
            class="wm-conversation__bubble"
            :class="{ 'wm-conversation__bubble--mine': message.sender?.id === currentMember?.id }"
            data-testid="message-user-bubble"
          >
            <p>{{ message.body }}</p>
            <time :datetime="message.created_at">{{ formatTime(message.created_at) }}</time>
          </div>
        </li>
      </ol>
      <div v-if="seenError" role="alert">
        쪽지 확인 상태를 저장하지 못했어요.<UiButton variant="text" size="small" @click="retrySeen"
          >다시 저장</UiButton
        >
      </div>
      <div v-if="sendError" role="alert" class="wm-conversation__send-error">
        <p>{{ sendError }}</p>
        <template v-if="pending"
          ><p class="wm-conversation__retry-body">{{ pending.body }}</p>
          <UiButton :loading="sending" variant="outlined" @click="send(true)"
            >같은 쪽지 재시도</UiButton
          ></template
        >
      </div>
      <p v-if="!detail.can_send" class="wm-conversation__notice">현재 쪽지를 보낼 수 없어요.</p>
      <div class="wm-conversation__bottom">
        <button
          v-if="hasNewMessage"
          type="button"
          class="wm-conversation__new-message"
          role="status"
          aria-live="polite"
          data-testid="new-message-notice"
          @click="handleJumpToNewMessages"
        >
          새로운 쪽지가 도착했어요
        </button>
        <form ref="composerFormRef" class="wm-conversation__composer" @submit.prevent="send()">
          <UiTextArea
            v-model="draft"
            aria-label="쪽지 내용"
            placeholder="쪽지를 입력해 주세요"
            :rows="2"
            resize="vertical"
            :disabled="!canSend"
            :error="
              Array.from(draft.trim()).length > 65536
                ? '쪽지는 65,536자까지 입력할 수 있어요.'
                : undefined
            "
          />
          <UiButton
            type="submit"
            tone="action"
            :disabled="!canSend || !validDraft || !!pending"
            :loading="sending"
            data-testid="message-send-button"
            >전송</UiButton
          >
        </form>
      </div>
    </template>
  </section>
</template>

<style scoped>
.wm-conversation {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  padding-bottom: calc(108px + var(--wm-safe-area-bottom));
}
.wm-conversation__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}
.wm-conversation__name {
  margin: 0;
  font-size: var(--wm-text-title-size);
}
.wm-conversation__post {
  display: flex;
  align-items: center;
  gap: var(--wm-space-4);
  padding-bottom: var(--wm-space-4);
  border-bottom: 1px solid var(--wm-color-line);
  color: var(--wm-color-ink);
  text-decoration: none;
}
.wm-conversation__post img {
  width: 88px;
  height: 88px;
  object-fit: cover;
  border-radius: var(--wm-radius-md);
}
.wm-conversation__post > div {
  display: grid;
  gap: var(--wm-space-2);
}
.wm-conversation__notice,
.wm-conversation__date {
  color: var(--wm-color-sub);
  margin: 0;
}
.wm-conversation__banner {
  padding: var(--wm-space-3);
  border-radius: var(--wm-radius-md);
  background: var(--wm-color-soft);
}
.wm-conversation__banner p {
  margin: var(--wm-space-2) 0;
}
.wm-conversation__messages {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
  margin: 0;
  padding: 0;
}
.wm-conversation__messages > li {
  scroll-margin-top: 72px;
  scroll-margin-bottom: calc(116px + var(--wm-safe-area-bottom));
}
.wm-conversation__date {
  margin-bottom: var(--wm-space-4);
  font-size: var(--wm-text-caption-size);
}
.wm-conversation__bubble {
  width: fit-content;
  max-width: 85%;
  padding: var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  background: var(--wm-color-soft);
}
.wm-conversation__bubble--mine {
  margin-left: auto;
  background: var(--wm-color-brand-surface);
}
.wm-conversation__bubble p,
.wm-conversation__system p,
.wm-conversation__retry-body {
  margin: 0 0 var(--wm-space-2);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.wm-conversation__bubble time {
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
}
.wm-conversation__system {
  color: var(--wm-color-sub);
}
.wm-conversation__system strong {
  display: block;
  margin-bottom: var(--wm-space-2);
  color: var(--wm-color-ink);
}
.wm-conversation__read-divider {
  display: flex;
  justify-content: center;
  margin-bottom: var(--wm-space-4);
  scroll-margin-top: 72px;
}
.wm-conversation__read-divider span {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 6px 14px;
  border-radius: var(--wm-radius-full);
  background: var(--wm-color-gray);
  color: var(--wm-color-sub);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 500;
}
.wm-conversation__bottom {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: var(--wm-shell-max-width);
  box-sizing: border-box;
  z-index: var(--wm-z-sticky-action);
  pointer-events: none;
}
.wm-conversation__new-message {
  position: absolute;
  bottom: calc(100% + var(--wm-space-3));
  left: 50%;
  transform: translateX(-50%);
  z-index: 1;
  pointer-events: auto;
  white-space: nowrap;
  min-height: 36px;
  padding: var(--wm-space-2) var(--wm-space-4);
  border: 1px solid var(--wm-color-brand-secondary);
  border-radius: var(--wm-radius-full);
  background: var(--wm-color-brand-surface);
  color: var(--wm-color-ink);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  box-shadow: var(--wm-shadow-sm, 0 2px 8px rgba(0, 0, 0, 0.12));
  cursor: pointer;
}
.wm-conversation__new-message:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}
.wm-conversation__composer {
  pointer-events: auto;
  width: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: flex-end;
  gap: var(--wm-space-3);
  padding: var(--wm-space-3) var(--wm-gutter) calc(var(--wm-space-3) + var(--wm-safe-area-bottom));
  border-top: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-white);
}
@media (max-width: 359px) {
  .wm-conversation__composer {
    padding-left: var(--wm-gutter-narrow);
    padding-right: var(--wm-gutter-narrow);
  }
}
.wm-conversation__composer > :first-child {
  flex: 1;
  min-width: 0;
}
.wm-conversation__send-error {
  color: var(--wm-color-error);
}
.wm-conversation__feedback {
  padding: var(--wm-space-3) var(--wm-space-4);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-gray);
  border: 1px solid var(--wm-color-line);
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-ink);
}
.wm-conversation__feedback--positive {
  background-color: var(--wm-color-positive-surface, var(--wm-color-brand-surface));
  border-color: var(--wm-color-positive);
}
</style>
