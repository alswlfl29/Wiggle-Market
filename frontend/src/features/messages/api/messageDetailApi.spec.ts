import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '../../../lib/http';
import { fetchMessages, saveSeen, sendMessage, subscribeMessages } from './messageDetailApi';

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe('message transport', () => {
  it('uses shared HTTP with actual sequence strings, UUID and abort signal', async () => {
    const controller = new AbortController();
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { data: { items: [] } } });
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { data: { id: '1' } } });
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { data: {} } });
    await fetchMessages('201', { after_sequence: '9007199254740993' }, controller.signal);
    expect(get).toHaveBeenCalledWith('/conversations/201/messages', {
      params: { after_sequence: '9007199254740993', limit: 50 },
      signal: controller.signal,
      skipAuthHandler: true,
    });
    const request = { body: '쪽지', client_request_id: '12345678-1234-1234-1234-123456789abc' };
    await sendMessage('201', request, controller.signal);
    expect(post).toHaveBeenCalledWith('/conversations/201/messages', request, {
      signal: controller.signal,
      skipAuthHandler: true,
    });
    await saveSeen('201', '9007199254740994', controller.signal);
    expect(put.mock.calls[0]?.[1]).toEqual({ seen_sequence: '9007199254740994' });
  });

  it('decodes byte-split UTF-8, CRLF and multiline data while ignoring comments and heartbeat', async () => {
    const bytes = new TextEncoder().encode(
      ': keepalive\r\nevent: connected\r\ndata: {"conversation_id":\r\ndata: "201"}\r\n\r\nevent: message\ndata: {"body":"쪽지😀"}\n\nevent: heartbeat\rdata: {}\r\r',
    );
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(
          new ReadableStream({
            start(controller) {
              for (const byte of bytes) controller.enqueue(new Uint8Array([byte]));
              controller.close();
            },
          }),
          { headers: { 'Content-Type': 'text/event-stream' } },
        ),
      ),
    );
    const onEvent = vi.fn().mockResolvedValue(undefined);
    const controller = new AbortController();
    await subscribeMessages('201', controller.signal, onEvent);
    expect(fetch).toHaveBeenCalledWith(expect.stringContaining('/conversations/201/stream'), {
      credentials: 'include',
      headers: { Accept: 'text/event-stream' },
      signal: controller.signal,
    });
    expect(onEvent.mock.calls).toEqual([
      ['connected', { conversation_id: '201' }],
      ['message', { body: '쪽지😀' }],
      ['heartbeat', {}],
    ]);
  });

  it.each([401, 403, 404, 503])(
    'retains HTTP status %s for stop/retry decisions',
    async (status) => {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('{}', { status })));
      await expect(
        subscribeMessages('201', new AbortController().signal, vi.fn()),
      ).rejects.toMatchObject({ status });
    },
  );

  it('cancels and releases the stream after callback failure', async () => {
    const cancel = vi.fn();
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(
          new ReadableStream({
            start(controller) {
              controller.enqueue(new TextEncoder().encode('event: connected\ndata: {}\n\n'));
            },
            cancel,
          }),
          { headers: { 'Content-Type': 'text/event-stream' } },
        ),
      ),
    );
    await expect(
      subscribeMessages('201', new AbortController().signal, async () => {
        throw new Error('stop');
      }),
    ).rejects.toThrow('stop');
    expect(cancel).toHaveBeenCalledOnce();
  });
});
