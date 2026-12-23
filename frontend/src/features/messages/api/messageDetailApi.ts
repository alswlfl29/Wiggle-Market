import { http } from '../../../lib/http';
import { ApiError } from '../../../types/apiError';
import type { ApiResponse } from '../../../types/api';
import type { Message, MessageHistory } from '../types';

export async function fetchMessages(
  id: string,
  params: { after_sequence?: string; before_sequence?: string } = {},
  signal?: AbortSignal,
): Promise<MessageHistory> {
  const response = await http.get<ApiResponse<MessageHistory>>(`/conversations/${id}/messages`, {
    params: { ...params, limit: 50 },
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export interface SendMessage {
  client_request_id: string;
  body: string;
}

export async function sendMessage(id: string, body: SendMessage, signal: AbortSignal) {
  const response = await http.post<ApiResponse<Message>>(`/conversations/${id}/messages`, body, {
    signal,
    skipAuthHandler: true,
  });
  return response.data.data;
}

export async function saveSeen(id: string, sequence: string, signal: AbortSignal) {
  await http.put(
    `/conversations/${id}/seen`,
    { seen_sequence: sequence },
    { signal, skipAuthHandler: true },
  );
}

// fetch is required for an incrementally consumed SSE body. HTTP writes still use the shared client.
export async function subscribeMessages(
  id: string,
  signal: AbortSignal,
  onEvent: (event: string, data: unknown) => Promise<void>,
) {
  const base = String(http.defaults.baseURL ?? '/api/v1').replace(/\/$/, '');
  const response = await fetch(`${base}/conversations/${id}/stream`, {
    credentials: 'include',
    headers: { Accept: 'text/event-stream' },
    signal,
  });
  if (!response.ok) {
    throw new ApiError({
      kind: 'api',
      status: response.status,
      code: 'STREAM_ERROR',
      message: '쪽지 연결을 확인해 주세요.',
    });
  }
  if (!response.headers.get('content-type')?.includes('text/event-stream') || !response.body) {
    throw new Error('Invalid message stream');
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let event = 'message';
  let data: string[] = [];
  try {
    while (!signal.aborted) {
      const chunk = await reader.read();
      if (chunk.done) {
        if (buffer === '\r' && data.length && !signal.aborted) {
          await onEvent(event, JSON.parse(data.join('\n')));
        }
        break;
      }
      buffer += decoder.decode(chunk.value, { stream: true });
      let end: number;
      // Split lines rather than frames so CRLF and split multibyte/chunk boundaries are preserved.
      while ((end = buffer.search(/[\r\n]/)) >= 0) {
        if (buffer[end] === '\r' && end === buffer.length - 1) break;
        const line = buffer.slice(0, end);
        const width = buffer.slice(end, end + 2) === '\r\n' ? 2 : 1;
        buffer = buffer.slice(end + width);
        if (!line) {
          if (data.length && !signal.aborted) await onEvent(event, JSON.parse(data.join('\n')));
          event = 'message';
          data = [];
        } else if (!line.startsWith(':')) {
          const colon = line.indexOf(':');
          const field = colon < 0 ? line : line.slice(0, colon);
          const value = colon < 0 ? '' : line.slice(colon + 1).replace(/^ /, '');
          if (field === 'event') event = value;
          if (field === 'data') data.push(value);
        }
      }
    }
  } finally {
    await reader.cancel().catch(() => {});
    reader.releaseLock();
  }
}
