import { AxiosError, AxiosHeaders, type AxiosAdapter } from 'axios';
import { expect, it, vi } from 'vitest';
import { abortHttpRequests, http } from './client';

it('cancels in-flight session requests while allowing new requests and caller cancellation', async () => {
  const adapter = vi.fn<AxiosAdapter>(
    (config) =>
      new Promise((_resolve, reject) => {
        config.signal?.addEventListener?.('abort', () =>
          reject(new AxiosError('canceled', 'ERR_CANCELED', config)),
        );
      }),
  );
  const request = http.get('/me', { adapter });
  const canceled = expect(request).rejects.toMatchObject({ kind: 'canceled' });
  await vi.waitFor(() => expect(adapter).toHaveBeenCalledOnce());
  abortHttpRequests();
  await canceled;
  const response = await http.get('/sales', {
    adapter: async (config) => ({
      config,
      headers: new AxiosHeaders(),
      status: 200,
      statusText: 'OK',
      data: { data: [], meta: { request_id: 'test', server_time: '2026-12-23T00:00:00Z' } },
    }),
  });
  expect(response.status).toBe(200);
  const controller = new AbortController();
  const next = http.get('/me', { adapter, signal: controller.signal });
  const callerCanceled = expect(next).rejects.toMatchObject({ kind: 'canceled' });
  await vi.waitFor(() => expect(adapter).toHaveBeenCalledTimes(2));
  controller.abort();
  await callerCanceled;
});
