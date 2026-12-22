import { afterEach, describe, expect, it, vi } from 'vitest';
import { initNetworkStatus } from '../pwa/networkStatus';
import { createHttpClient } from './client';

describe('offline mutation guard', () => {
  afterEach(() => {
    window.dispatchEvent(new Event('online'));
  });

  it('오프라인에서는 변경 요청을 보내지 않고 OFFLINE 오류로 차단하며 조회는 허용한다', async () => {
    initNetworkStatus();
    const adapter = vi.fn(async (config) => ({
      data: { data: {}, meta: {} },
      status: 200,
      statusText: 'OK',
      headers: {},
      config,
    }));
    const client = createHttpClient({ adapter });

    window.dispatchEvent(new Event('offline'));
    await expect(client.post('/orders', {}, { responseType: 'text' })).rejects.toMatchObject({
      code: 'OFFLINE',
    });
    expect(adapter).not.toHaveBeenCalled();

    await expect(client.get('/orders', { responseType: 'text' })).resolves.toBeDefined();
    expect(adapter).toHaveBeenCalledTimes(1);

    window.dispatchEvent(new Event('online'));
    await expect(client.post('/orders', {}, { responseType: 'text' })).resolves.toBeDefined();
  });
});
