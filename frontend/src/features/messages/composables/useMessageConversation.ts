import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch, type Ref } from 'vue';
import { fetchMyProfile } from '../../auth/api/authApi';
import { useAuthSession } from '../../auth/composables/useAuthSession';
import { fetchConversationDetail } from '../api/messageListApi';
import {
  fetchMessages,
  saveSeen,
  sendMessage,
  subscribeMessages,
  type SendMessage,
} from '../api/messageDetailApi';
import { ApiError, isApiError } from '../../../types/apiError';
import type { ConversationDetail, Message } from '../types';

interface Session {
  id: string;
  controller: AbortController;
  stream?: AbortController;
  timer?: ReturnType<typeof setTimeout>;
  retry: number;
  detailVersion: number;
  applied: bigint;
  acknowledged: bigint;
  seenBusy: boolean;
  initialLoaded: boolean;
  recovery?: Promise<void>;
  pool: Map<string, Message>;
}

function invalidResponse(): never {
  throw new Error('Invalid message history');
}

function sequence(value: unknown): bigint {
  if (typeof value !== 'string' || !/^(0|[1-9]\d*)$/.test(value)) invalidResponse();
  return BigInt(value);
}

function validMessage(value: unknown, id: string): value is Message {
  if (!value || typeof value !== 'object') return false;
  const m = value as Message;
  return (
    typeof m.id === 'string' &&
    /^[1-9]\d*$/.test(m.id) &&
    m.conversation_id === id &&
    typeof m.sequence_no === 'string' &&
    /^[1-9]\d*$/.test(m.sequence_no) &&
    typeof m.body === 'string' &&
    typeof m.created_at === 'string' &&
    (m.kind === 'SYSTEM' || (m.kind === 'USER' && typeof m.sender?.id === 'string'))
  );
}

export function useMessageConversation(conversationId: Ref<string>) {
  const auth = useAuthSession();
  const detail = ref<ConversationDetail | null>(null);
  const messages = ref<Message[]>([]);
  const draft = ref('');
  const loading = ref(true);
  const state = ref<'connecting' | 'reconnecting' | 'recovering' | 'ready'>('connecting');
  const error = ref<string | null>(null);
  const errorStatus = ref<number | null>(null);
  const sendError = ref<string | null>(null);
  const seenError = ref(false);
  const olderError = ref(false);
  const olderCursor = ref<string | null>(null);
  const hasOlder = ref(false);
  const loadingOlder = ref(false);
  const sending = ref(false);
  const pending = ref<SendMessage | null>(null);
  const readBoundarySequence = ref<string | null>(null);
  const initialReady = ref(false);
  let session: Session | null = null;
  let mounted = false;

  const alive = (s: Session) => session === s && !s.controller.signal.aborted;
  const canSend = computed(() => detail.value?.can_send && !loading.value && !error.value);
  const validDraft = computed(() => {
    const length = Array.from(draft.value.trim()).length;
    return length > 0 && length <= 65536;
  });

  function stop() {
    if (!session) return;
    session.controller.abort();
    session.stream?.abort();
    clearTimeout(session.timer);
    session = null;
  }

  function handleError(s: Session, failure: unknown): boolean {
    if (!alive(s)) return true;
    if (isApiError(failure) && [401, 403, 404].includes(failure.status ?? 0)) {
      const status = failure.status;
      stop();
      detail.value = null;
      messages.value = [];
      pending.value = null;
      draft.value = '';
      errorStatus.value = status;
      error.value =
        status === 401
          ? '로그인이 필요해요'
          : status === 403
            ? '이 화면을 볼 수 없어요'
            : '대화방을 찾을 수 없어요';
      loading.value = false;
      if (status === 401) auth.clearAuthSession();
      return true;
    }
    return false;
  }

  const isVisible = () => document.visibilityState !== 'hidden';

  async function markSeen(s: Session) {
    if (!alive(s) || !isVisible() || s.seenBusy) return;
    s.seenBusy = true;
    try {
      while (alive(s) && isVisible() && s.applied > s.acknowledged) {
        const target = s.applied;
        await saveSeen(s.id, String(target), s.controller.signal);
        if (!alive(s)) return;
        s.acknowledged = target;
        seenError.value = false;
      }
    } catch (failure) {
      if (!handleError(s, failure)) seenError.value = true;
    } finally {
      s.seenBusy = false;
    }
  }

  async function merge(s: Session, items: Message[]) {
    if (!alive(s)) return;
    for (const item of items) {
      if (!validMessage(item, s.id)) invalidResponse();
      s.pool.set(item.id, item);
    }
    const sorted = [...s.pool.values()].sort((a, b) =>
      sequence(a.sequence_no) < sequence(b.sequence_no) ? -1 : 1,
    );
    let next = s.applied;
    for (const item of sorted) {
      if (sequence(item.sequence_no) === next + 1n) next += 1n;
    }
    // A late send/SSE response may be ahead of a missing page. Keep it buffered until contiguous.
    messages.value = sorted.filter((item) => sequence(item.sequence_no) <= next);
    await nextTick();
    if (!alive(s)) return;
    s.applied = next > s.applied ? next : s.applied;
    void markSeen(s);
  }

  function recover(s: Session): Promise<void> {
    if (s.recovery) return s.recovery;
    const task = (async () => {
      let cursor = String(s.applied);
      do {
        const page = await fetchMessages(s.id, { after_sequence: cursor }, s.controller.signal);
        if (!alive(s)) return;
        const next = sequence(page.next_after_sequence);
        if (next < sequence(cursor) || (page.has_more && next <= sequence(cursor)))
          invalidResponse();
        // A cursor must refer to an actually returned message, never the server's last_sequence.
        if (page.items.length && next !== sequence(page.items.at(-1)?.sequence_no))
          invalidResponse();
        if (!page.items.length && (page.has_more || next !== sequence(cursor))) invalidResponse();
        let expected = sequence(cursor);
        for (const item of page.items) {
          expected += 1n;
          if (sequence(item.sequence_no) !== expected) invalidResponse();
        }
        await merge(s, page.items);
        cursor = String(next);
        if (!alive(s)) return;
        if (!page.has_more) {
          if ([...s.pool.values()].some((item) => sequence(item.sequence_no) > s.applied))
            invalidResponse();
          return;
        }
      } while (alive(s));
    })();
    s.recovery = task;
    void task
      .finally(() => {
        if (s.recovery === task) s.recovery = undefined;
      })
      .catch(() => {});
    return task;
  }

  async function refreshDetail(s: Session) {
    const version = ++s.detailVersion;
    const room = await fetchConversationDetail(s.id, s.controller.signal);
    if (alive(s) && version === s.detailVersion) detail.value = room;
  }

  function reconnect(s: Session, immediate = false) {
    if (!alive(s)) return;
    s.stream?.abort();
    clearTimeout(s.timer);
    state.value = 'reconnecting';
    if (immediate) s.retry = 0;
    const delay = immediate
      ? 0
      : Math.min(30000, 1000 * 2 ** Math.min(s.retry++, 5)) + Math.random() * 250;
    s.timer = setTimeout(() => {
      void connect(s);
    }, delay);
  }

  async function connect(s: Session) {
    if (!alive(s)) return;
    const stream = new AbortController();
    s.stream = stream;
    try {
      await subscribeMessages(s.id, stream.signal, async (event, data) => {
        if (!alive(s) || stream.signal.aborted) return;
        if (event === 'connected') {
          if (
            !data ||
            typeof data !== 'object' ||
            (data as { conversation_id?: unknown }).conversation_id !== s.id
          )
            invalidResponse();
          state.value = 'recovering';
          await recover(s);
          if (!alive(s) || stream.signal.aborted) return;
          await refreshDetail(s);
          if (!alive(s) || stream.signal.aborted) return;
          state.value = 'ready';
          s.retry = 0;
        } else if (event === 'message') {
          if (!validMessage(data, s.id)) invalidResponse();
          const isNewSystem = data.kind === 'SYSTEM' && !s.pool.has(data.id);
          await merge(s, [data]);
          if (isNewSystem && alive(s)) await refreshDetail(s);
          if (sequence(data.sequence_no) > s.applied) {
            state.value = 'recovering';
            await recover(s);
            if (alive(s) && !stream.signal.aborted) state.value = 'ready';
          }
        }
      });
      if (alive(s) && !stream.signal.aborted) reconnect(s);
    } catch (failure) {
      if (stream.signal.aborted) return;
      if (isApiError(failure) && failure.status === 404 && failure.code === 'STREAM_ERROR') {
        try {
          await refreshDetail(s);
          if (alive(s)) state.value = 'ready';
          return;
        } catch (detailFailure) {
          if (handleError(s, detailFailure)) return;
        }
      }
      if (handleError(s, failure)) return;
      reconnect(s);
    }
  }

  async function start() {
    stop();
    detail.value = null;
    messages.value = [];
    draft.value = '';
    pending.value = null;
    readBoundarySequence.value = null;
    initialReady.value = false;
    sendError.value = null;
    sending.value = false;
    seenError.value = false;
    olderError.value = false;
    loadingOlder.value = false;
    hasOlder.value = false;
    olderCursor.value = null;
    error.value = null;
    errorStatus.value = null;
    loading.value = true;
    state.value = 'connecting';
    if (!/^[1-9]\d*$/.test(conversationId.value)) {
      error.value = '대화방을 찾을 수 없어요';
      errorStatus.value = 404;
      loading.value = false;
      return;
    }
    const s: Session = {
      id: conversationId.value,
      controller: new AbortController(),
      retry: 0,
      detailVersion: 0,
      applied: 0n,
      acknowledged: 0n,
      seenBusy: false,
      initialLoaded: false,
      pool: new Map(),
    };
    session = s;
    try {
      const profile = await fetchMyProfile(s.controller.signal);
      if (!alive(s)) return;
      if (profile.role !== 'MEMBER') {
        throw new ApiError({ kind: 'api', status: 403, code: 'FORBIDDEN', message: '' });
      }
      auth.setAuthenticatedMember(profile);
      const [room, history] = await Promise.all([
        fetchConversationDetail(s.id, s.controller.signal),
        fetchMessages(s.id, {}, s.controller.signal),
      ]);
      if (!alive(s)) return;
      detail.value = room;
      const initialSeen = sequence(room.seen_sequence);
      s.acknowledged = initialSeen;
      s.applied = history.items.length ? sequence(history.items[0]?.sequence_no) - 1n : 0n;
      hasOlder.value = history.has_more;
      olderCursor.value = history.next_before_sequence;
      loading.value = false;
      await merge(s, history.items);
      if (alive(s)) {
        if (
          initialSeen > 0n &&
          messages.value.some(
            (item) =>
              sequence(item.sequence_no) > initialSeen &&
              item.sender?.id !== auth.currentMember.value?.id,
          )
        ) {
          readBoundarySequence.value = String(initialSeen);
        }
        s.initialLoaded = true;
        initialReady.value = true;
        void connect(s);
      }
    } catch (failure) {
      if (handleError(s, failure)) return;
      stop();
      detail.value = null;
      messages.value = [];
      error.value = '대화를 불러오지 못했어요';
      loading.value = false;
    }
  }

  async function loadOlder() {
    const s = session;
    const cursor = olderCursor.value;
    if (!s || !alive(s) || loadingOlder.value || !hasOlder.value || !cursor) return;
    loadingOlder.value = true;
    olderError.value = false;
    try {
      const page = await fetchMessages(s.id, { before_sequence: cursor }, s.controller.signal);
      if (!alive(s)) return;
      if (
        page.has_more &&
        (!page.next_before_sequence || sequence(page.next_before_sequence) >= sequence(cursor))
      )
        invalidResponse();
      await merge(s, page.items);
      if (!alive(s)) return;
      hasOlder.value = page.has_more;
      olderCursor.value = page.next_before_sequence;
    } catch (failure) {
      if (!handleError(s, failure)) olderError.value = true;
    } finally {
      if (alive(s)) loadingOlder.value = false;
    }
  }

  async function send(retry = false) {
    const s = session;
    if (!s || !alive(s) || !canSend.value || sending.value) return;
    if (!retry) {
      if (pending.value || !validDraft.value) return;
      pending.value = { client_request_id: crypto.randomUUID(), body: draft.value.trim() };
    }
    const request = pending.value;
    if (!request) return;
    sending.value = true;
    sendError.value = null;
    readBoundarySequence.value = null;
    try {
      const message = await sendMessage(s.id, { ...request }, s.controller.signal);
      if (!alive(s)) return;
      await merge(s, [message]);
      if (!alive(s)) return;
      if (draft.value.trim() === request.body) draft.value = '';
      pending.value = null;
      if (sequence(message.sequence_no) > s.applied) {
        try {
          await recover(s);
        } catch (failure) {
          if (!handleError(s, failure)) reconnect(s, true);
        }
      }
    } catch (failure) {
      if (handleError(s, failure)) return;
      sendError.value =
        isApiError(failure) && failure.status === 409
          ? '전송 요청이 충돌했어요. 내용을 확인해 주세요.'
          : '전송 결과를 확인하지 못했어요. 같은 쪽지를 다시 확인해 주세요.';
      // A definitive rejection can be edited; uncertain delivery must retain its UUID and body.
      if (isApiError(failure) && [400, 409, 422].includes(failure.status ?? 0))
        pending.value = null;
    } finally {
      if (alive(s)) sending.value = false;
    }
  }

  function retryConnection() {
    if (session) reconnect(session, true);
  }
  function retrySeen() {
    if (session) void markSeen(session);
  }
  function visibilityChanged() {
    if (document.visibilityState !== 'hidden' && session) {
      retrySeen();
      retryConnection();
    }
  }

  watch(
    conversationId,
    () => {
      if (mounted) void start();
    },
    { flush: 'sync' },
  );
  watch(
    auth.logoutVersion,
    () => {
      stop();
      detail.value = null;
      messages.value = [];
      draft.value = '';
      pending.value = null;
      readBoundarySequence.value = null;
      initialReady.value = false;
      loading.value = false;
      errorStatus.value = 401;
      error.value = '로그인이 필요해요';
    },
    { flush: 'sync' },
  );
  onMounted(() => {
    mounted = true;
    window.addEventListener('online', retryConnection);
    document.addEventListener('visibilitychange', visibilityChanged);
    void start();
  });
  onBeforeUnmount(() => {
    mounted = false;
    stop();
    window.removeEventListener('online', retryConnection);
    document.removeEventListener('visibilitychange', visibilityChanged);
  });

  return {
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
    currentMember: auth.currentMember,
  };
}
