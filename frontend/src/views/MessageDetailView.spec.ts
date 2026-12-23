import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSession } from '../features/auth/composables/useAuthSession';
import { ApiError } from '../types/apiError';
import type { Message, MessageHistory } from '../features/messages/types';
import MessageDetailView from './MessageDetailView.vue';

const api = vi.hoisted(() => ({
  profile: vi.fn(),
  detail: vi.fn(),
  history: vi.fn(),
  send: vi.fn(),
  seen: vi.fn(),
  stream: vi.fn(),
}));
vi.mock('../features/auth/api/authApi', () => ({ fetchMyProfile: api.profile }));
vi.mock('../features/messages/api/messageListApi', () => ({ fetchConversationDetail: api.detail }));
vi.mock('../features/trade/api/tradeDetailApi', () => ({
  fetchTradeDetail: vi.fn().mockRejectedValue(new Error('not mocked')),
}));
vi.mock('../features/messages/api/messageDetailApi', () => ({
  fetchMessages: api.history,
  sendMessage: api.send,
  saveSeen: api.seen,
  subscribeMessages: api.stream,
}));

function message(seq: string, overrides: Partial<Message> = {}): Message {
  return {
    id: seq,
    conversation_id: '201',
    kind: 'USER',
    sender: { id: '9', nickname: '상대' },
    sequence_no: seq,
    body: `쪽지 ${seq}`,
    system_event: null,
    created_at: '2026-12-23T09:00:00Z',
    ...overrides,
  };
}
function history(
  items: Message[] = [],
  hasMore = false,
  after = items.at(-1)?.sequence_no ?? '0',
): MessageHistory {
  return {
    items,
    has_more: hasMore,
    next_after_sequence: after,
    next_before_sequence: items[0]?.sequence_no ?? null,
    last_sequence: '99999',
  };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}
let wrapper: VueWrapper;
let events: (event: string, data: unknown) => Promise<void>;
let signal: AbortSignal;
async function setup(id = '201') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/messages/:conversationId', component: MessageDetailView }],
  });
  await router.push(`/messages/${id}`);
  await router.isReady();
  wrapper = mount(MessageDetailView, { global: { plugins: [router] } });
  await flushPromises();
  return router;
}
async function connected() {
  await events('connected', { conversation_id: '201' });
  await flushPromises();
}

beforeEach(() => {
  vi.resetAllMocks();
  vi.useFakeTimers();
  clearAuthSession();
  Object.defineProperty(document, 'visibilityState', { configurable: true, value: 'visible' });
  api.profile.mockResolvedValue({ id: '8', role: 'MEMBER', nickname: '나' });
  api.detail.mockResolvedValue({
    id: '201',
    other_member: { id: '9', nickname: '상대' },
    post: {
      id: '101',
      title: '원목 교구',
      trade_type: 'USED',
      price: 10000,
      status: 'AVAILABLE',
      deleted: false,
    },
    can_send: true,
    seen_sequence: '0',
    last_sequence: '99999',
  });
  api.history.mockResolvedValue(history());
  api.seen.mockResolvedValue(undefined);
  api.stream.mockImplementation((_id, abort, onEvent) => {
    signal = abort;
    return new Promise<void>((resolve, reject) => {
      events = async (event, data) => {
        try {
          await onEvent(event, data);
        } catch (failure) {
          reject(failure);
        }
      };
      abort.addEventListener('abort', () => resolve(), { once: true });
    });
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.useRealTimers();
});

describe('message detail delivery and rendering', () => {
  it('renders before seen, follows every actual cursor, buffers gaps and deduplicates all channels', async () => {
    const middle = deferred<MessageHistory>();
    api.history
      .mockResolvedValueOnce(history([message('1')]))
      .mockResolvedValueOnce(history([message('2')], true))
      .mockReturnValueOnce(middle.promise);
    api.seen.mockImplementation(async (_id, seq) => {
      expect(wrapper.find(`[data-sequence="${seq}"]`).exists()).toBe(true);
    });
    await setup();
    const recovery = connected();
    await flushPromises();
    const ahead = events('message', message('4'));
    await flushPromises();
    expect(wrapper.find('[data-sequence="4"]').exists()).toBe(false);
    expect(api.seen.mock.calls.some((call) => call[1] === '99999' || call[1] === '4')).toBe(false);
    middle.resolve(history([message('3'), message('4')]));
    await recovery;
    await ahead;
    await events('message', message('4'));
    expect(
      wrapper.findAll('[data-message-id]').map((node) => node.attributes('data-sequence')),
    ).toEqual(['1', '2', '3', '4']);
    expect(api.history.mock.calls[1]?.[1]).toEqual({ after_sequence: '1' });
    expect(api.history.mock.calls[2]?.[1]).toEqual({ after_sequence: '2' });
    expect(api.seen.mock.calls.at(-1)?.[1]).toBe('4');
  });

  it('retains UUID and original body after lost send response while preserving a newly edited draft', async () => {
    await setup();
    await connected();
    api.send
      .mockRejectedValueOnce(new Error('response lost'))
      .mockResolvedValueOnce(message('1', { sender: { id: '8', nickname: '나' } }));
    await wrapper.get('textarea').setValue('  첫 쪽지  ');
    await wrapper.get('form').trigger('submit');
    await flushPromises();
    const request = api.send.mock.calls[0]?.[1];
    expect(request.client_request_id).toMatch(/^[\da-f-]{36}$/);
    expect(request.body).toBe('첫 쪽지');
    await wrapper.get('textarea').setValue('다음 쪽지');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '같은 쪽지 재시도')!
      .trigger('click');
    await flushPromises();
    expect(api.send.mock.calls[1]?.[1]).toEqual(request);
    expect(wrapper.get('textarea').element.value).toBe('다음 쪽지');
    await events(
      'message',
      message('1', {
        sender: { id: '8', nickname: '나' },
        client_request_id: request.client_request_id,
      }),
    );
    expect(wrapper.findAll('[data-message-id]')).toHaveLength(1);
  });

  it('handles empty after without advancing to server last_sequence and prepends older pages', async () => {
    api.history
      .mockResolvedValueOnce(history([message('10'), message('11')], true))
      .mockResolvedValueOnce(history([], false, '11'))
      .mockResolvedValueOnce(history([message('8'), message('9')]));
    await setup();
    await connected();
    expect(api.seen.mock.calls.at(-1)?.[1]).toBe('11');
    await wrapper
      .findAll('button')
      .find((node) => node.text() === '이전 쪽지 더 보기')!
      .trigger('click');
    await flushPromises();
    expect(api.history.mock.calls[2]?.[1]).toEqual({ before_sequence: '10' });
    expect(
      wrapper.findAll('[data-message-id]').map((node) => node.attributes('data-sequence')),
    ).toEqual(['8', '9', '10', '11']);
    expect(api.seen.mock.calls.at(-1)?.[1]).toBe('11');
  });

  it('does not confirm a hidden document, confirms system and own messages only after visible rendering', async () => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: 'hidden' });
    api.history.mockResolvedValueOnce(
      history([
        message('1', {
          kind: 'SYSTEM',
          sender: null,
          system_event: 'COMPLETED',
          body: '거래가 완료됐어요.',
        }),
        message('2', { sender: { id: '8', nickname: '나' } }),
      ]),
    );
    await setup();
    expect(api.seen).not.toHaveBeenCalled();
    expect(wrapper.get('[data-testid="system-message"]').text()).toContain('거래 완료');
    expect(wrapper.findAll('.wm-conversation__bubble--mine')).toHaveLength(1);
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    await flushPromises();
    expect(api.seen.mock.calls.at(-1)?.[1]).toBe('2');
  });

  it('aborts on logout and ignores late history and send results', async () => {
    const late = deferred<Message>();
    await setup();
    const streamSignal = signal;
    api.send.mockReturnValue(late.promise);
    await wrapper.get('textarea').setValue('전송 중');
    await wrapper.get('form').trigger('submit');
    clearAuthSession();
    late.resolve(message('1'));
    await flushPromises();
    expect(streamSignal.aborted).toBe(true);
    expect(wrapper.text()).toContain('로그인이 필요해요');
    expect(wrapper.findAll('[data-message-id]')).toHaveLength(0);
    await vi.advanceTimersByTimeAsync(60000);
    expect(api.stream).toHaveBeenCalledTimes(1);
  });

  it('changes rooms without allowing old profile results or draft to enter the new room', async () => {
    const lateProfile = deferred<unknown>();
    api.profile.mockReturnValueOnce(lateProfile.promise);
    const router = await setup();
    await router.push('/messages/202');
    await flushPromises();
    lateProfile.resolve({ id: '8', role: 'MEMBER' });
    await flushPromises();
    expect(api.detail).toHaveBeenCalledTimes(1);
    expect(api.detail.mock.calls[0]?.[0]).toBe('202');
  });

  it.each([401, 403, 404])('stops streams and hides private messages on %s', async (status) => {
    await setup();
    api.history.mockRejectedValueOnce(
      new ApiError({ kind: 'api', status, code: 'DENIED', message: '' }),
    );
    await connected();
    expect(signal.aborted).toBe(true);
    expect(wrapper.find('form').exists()).toBe(false);
    await vi.advanceTimersByTimeAsync(60000);
    expect(api.stream).toHaveBeenCalledTimes(1);
  });

  it('refreshes the post state and permissions on system messages and reconnect', async () => {
    await setup();
    const original = await api.detail();
    api.detail.mockResolvedValue({ ...original, post: { ...original.post, status: 'COMPLETED' } });
    await events(
      'message',
      message('1', {
        kind: 'SYSTEM',
        sender: null,
        system_event: 'COMPLETED',
        body: '완료되었어요.',
      }),
    );
    await flushPromises();
    expect(wrapper.text()).toContain('거래가 완료되었어요. 기존 대화는 계속할 수 있어요.');
    api.detail.mockResolvedValue({ ...original, can_send: false });
    api.history.mockResolvedValue(history([], false, '1'));
    await connected();
    expect(wrapper.get('textarea').attributes('disabled')).toBeDefined();
  });

  it('reconnects on stream end with backoff, and online immediately resets it', async () => {
    api.stream.mockResolvedValueOnce(undefined);
    await setup();
    expect(wrapper.text()).toContain('연결이 끊겼어요');
    await vi.advanceTimersByTimeAsync(1500);
    expect(api.stream).toHaveBeenCalledTimes(2);
    window.dispatchEvent(new Event('online'));
    await vi.advanceTimersByTimeAsync(0);
    expect(api.stream).toHaveBeenCalledTimes(3);
    await connected();
    expect(wrapper.find('[data-testid="message-connection-state"]').exists()).toBe(false);
  });

  it.each(['COMPLETED', 'AVAILABLE'])(
    'allows existing messages for %s including deleted posts',
    async (status) => {
      const room = await api.detail();
      api.detail.mockResolvedValue({
        ...room,
        post: { ...room.post, status, deleted: status === 'AVAILABLE' },
      });
      api.send.mockResolvedValue(message('1'));
      await setup();
      await wrapper.get('textarea').setValue('계속 대화');
      await wrapper.get('form').trigger('submit');
      await flushPromises();
      expect(api.send).toHaveBeenCalledTimes(1);
    },
  );

  it('shows read divider only for unread messages on entry, auto-scrolls at bottom, and shows button when scrolled up', async () => {
    const scrollToSpy = vi.fn();
    const originalScrollTo = window.scrollTo;
    window.scrollTo = scrollToSpy;
    try {
      const room = await api.detail();
      api.detail.mockResolvedValue({ ...room, seen_sequence: '10' });
      api.history
        .mockResolvedValueOnce(
          history([
            message('10', { sender: { id: '8', nickname: '나' } }),
            message('11', { sender: { id: '9', nickname: '상대' } }),
          ]),
        )
        .mockResolvedValueOnce(history([], false, '11'));
      api.send.mockResolvedValue(message('12', { sender: { id: '8', nickname: '나' } }));

      await setup();
      await connected();

      const dividers = wrapper.findAll('[data-testid="message-read-divider"]');
      expect(dividers).toHaveLength(1);
      expect(dividers[0]?.text()).toBe('여기까지 읽었습니다');
      expect(
        wrapper.get('[data-sequence="11"]').find('[data-testid="message-read-divider"]').exists(),
      ).toBe(true);
      expect(
        wrapper.get('[data-sequence="10"]').find('[data-testid="message-read-divider"]').exists(),
      ).toBe(false);

      // Sending own message clears divider and scrolls to bottom
      scrollToSpy.mockClear();
      await wrapper.get('textarea').setValue('답장 보냄');
      await wrapper.get('form').trigger('submit');
      await flushPromises();
      expect(wrapper.find('[data-testid="message-read-divider"]').exists()).toBe(false);
      expect(scrollToSpy).toHaveBeenCalled();

      // When user is already at the bottom, incoming message auto-scrolls without showing the button
      scrollToSpy.mockClear();
      await events('message', message('13', { sender: { id: '9', nickname: '상대' } }));
      await flushPromises();
      expect(wrapper.find('[data-testid="message-read-divider"]').exists()).toBe(false);
      expect(wrapper.find('[data-testid="new-message-notice"]').exists()).toBe(false);
      expect(scrollToSpy).toHaveBeenCalled();

      // When user scrolls up, incoming message keeps scroll position and shows the button
      Object.defineProperty(document.documentElement, 'scrollHeight', {
        configurable: true,
        value: 1400,
      });
      Object.defineProperty(window, 'innerHeight', { configurable: true, value: 600 });
      Object.defineProperty(window, 'scrollY', { configurable: true, value: 100 });
      window.dispatchEvent(new Event('scroll'));

      scrollToSpy.mockClear();
      await events('message', message('14', { sender: { id: '9', nickname: '상대' } }));
      await flushPromises();
      expect(scrollToSpy).not.toHaveBeenCalled();
      const newMessageButton = wrapper.find('[data-testid="new-message-notice"]');
      expect(newMessageButton.exists()).toBe(true);
      expect(newMessageButton.text()).toBe('새로운 쪽지가 도착했어요');

      const newItemEl = wrapper.get('[data-sequence="14"]').element as HTMLElement;
      const scrollIntoViewMock = vi.fn();
      newItemEl.scrollIntoView = scrollIntoViewMock;

      await newMessageButton.trigger('click');
      await flushPromises();
      expect(scrollIntoViewMock).toHaveBeenCalledWith({ behavior: 'smooth', block: 'start' });
      expect(wrapper.find('[data-testid="new-message-notice"]').exists()).toBe(false);

      // Another incoming message while scrolled up shows button again; scrolling to bottom dismisses it
      await events('message', message('15', { sender: { id: '9', nickname: '상대' } }));
      await flushPromises();
      expect(wrapper.find('[data-testid="new-message-notice"]').exists()).toBe(true);

      Object.defineProperty(window, 'scrollY', { configurable: true, value: 800 });
      window.dispatchEvent(new Event('scroll'));
      await flushPromises();
      expect(wrapper.find('[data-testid="new-message-notice"]').exists()).toBe(false);
    } finally {
      window.scrollTo = originalScrollTo;
    }
  });

  it('scrolls to the read divider when unread messages exist on entry, or to the last message when all read', async () => {
    const scrollIntoViewSpy = vi.fn();
    const scrollToSpy = vi.fn();
    const originalScrollIntoView = HTMLElement.prototype.scrollIntoView;
    const originalScrollTo = window.scrollTo;
    HTMLElement.prototype.scrollIntoView = scrollIntoViewSpy;
    window.scrollTo = scrollToSpy;
    try {
      const room = await api.detail();
      api.detail.mockResolvedValue({ ...room, seen_sequence: '10' });
      api.history
        .mockResolvedValueOnce(
          history([
            message('10', { sender: { id: '8', nickname: '나' } }),
            message('11', { sender: { id: '9', nickname: '상대' } }),
          ]),
        )
        .mockResolvedValueOnce(history([], false, '11'));

      await setup();
      await connected();

      expect(scrollIntoViewSpy).toHaveBeenCalledWith({ behavior: 'auto', block: 'center' });
      const firstCalledTarget = scrollIntoViewSpy.mock.contexts[0] as HTMLElement | undefined;
      expect(firstCalledTarget?.getAttribute('data-testid')).toBe('message-read-divider');

      wrapper.unmount();
      scrollIntoViewSpy.mockClear();
      scrollToSpy.mockClear();

      Object.defineProperty(document.documentElement, 'scrollHeight', {
        configurable: true,
        value: 1400,
      });
      api.detail.mockResolvedValue({ ...room, seen_sequence: '11' });
      api.history
        .mockResolvedValueOnce(
          history([
            message('10', { sender: { id: '8', nickname: '나' } }),
            message('11', { sender: { id: '9', nickname: '상대' } }),
          ]),
        )
        .mockResolvedValueOnce(history([], false, '11'));

      await setup();
      await connected();

      expect(scrollToSpy).toHaveBeenCalledWith({ top: 1400, behavior: 'auto' });
      expect(scrollIntoViewSpy).toHaveBeenCalledWith({ behavior: 'auto', block: 'end' });
      const secondCalledTarget = scrollIntoViewSpy.mock.contexts[0] as HTMLElement | undefined;
      expect(secondCalledTarget?.getAttribute('data-sequence')).toBe('11');
    } finally {
      HTMLElement.prototype.scrollIntoView = originalScrollIntoView;
      window.scrollTo = originalScrollTo;
    }
  });
});
