import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  deleteSellerAnswer,
  fetchSellerQuestion,
  fetchSellerQuestions,
  saveSellerAnswer,
} from './sellerQuestionApi';
import { questionListReturnTo } from '../utils/sellerQuestionQuery';
const { get, post, patch, remove } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  patch: vi.fn(),
  remove: vi.fn(),
}));
vi.mock('../../../lib/http', () => ({ http: { get, post, patch, delete: remove } }));
const signal = new AbortController().signal;
const sale = {
  id: '801',
  title: '상품',
  seller: { id: '20' },
  starts_at: 'a',
  ends_at: 'b',
  unit_price: 1,
  display_status: 'ON_SALE',
};
const answer = { id: '21', body: '답변', created_at: 'a', updated_at: 'b' };
const question = {
  id: '1',
  sale_id: '801',
  author: { id: '7', nickname: '질문자' },
  title: '제목',
  body: '문의',
  created_at: 'a',
  updated_at: 'b',
  current_answer: null,
  answer_status: 'WAITING',
};
beforeEach(() => vi.resetAllMocks());
describe('seller Q&A contract', () => {
  it('sends selected sale, status, keyword and KST period; preserves empty response', async () => {
    const data = {
      items: [],
      sale,
      counts: { all: 0, waiting: 0, answered: 0 },
      page: 1,
      size: 20,
      has_next: false,
    };
    get.mockResolvedValue({ data: { data } });
    expect(
      await fetchSellerQuestions(
        '801',
        { q: '블록', answer_status: 'WAITING', from: '2026-12-01', to: '2026-12-22' },
        1,
        signal,
      ),
    ).toBe(data);
    expect(get).toHaveBeenCalledWith('/seller/sales/801/questions', {
      signal,
      skipAuthHandler: true,
      params: {
        q: '블록',
        answer_status: 'WAITING',
        from: '2026-11-30T15:00:00.000Z',
        to: '2026-12-22T15:00:00.000Z',
        page: 1,
        size: 20,
      },
    });
  });
  it('rejects mixed sale/question IDs, invalid states and counts', async () => {
    get.mockResolvedValue({ data: { data: { ...question, sale_id: '802' } } });
    await expect(fetchSellerQuestion('801', '1', signal)).rejects.toThrow();
    get.mockResolvedValue({ data: { data: { ...question, id: '2' } } });
    await expect(fetchSellerQuestion('801', '1', signal)).rejects.toThrow();
    get.mockResolvedValue({ data: { data: { ...question, answer_status: 'ANSWERED' } } });
    await expect(fetchSellerQuestion('801', '1', signal)).rejects.toThrow();
    get.mockResolvedValue({
      data: {
        data: {
          items: [question],
          sale,
          counts: { all: -1, waiting: 0, answered: 0 },
          page: 1,
          has_next: false,
        },
      },
    });
    await expect(
      fetchSellerQuestions('801', { q: '', answer_status: null, from: '', to: '' }, 1, signal),
    ).rejects.toThrow();
  });
  it('removes any unexpected original text and answer from deleted DTO', async () => {
    get.mockResolvedValue({
      data: { data: { ...question, author_id: '7', deleted_at: 'c', current_answer: answer } },
    });
    expect(await fetchSellerQuestion('801', '1', signal)).toEqual({
      id: '1',
      author_id: '7',
      created_at: 'a',
      deleted_at: 'c',
    });
  });
  it('uses distinct create/current answer mutation endpoints and accepts 204 delete', async () => {
    post.mockResolvedValue({
      data: { data: { question_id: '1', current_answer: answer, answer_status: 'ANSWERED' } },
    });
    patch.mockResolvedValue({ data: { data: { ...answer, question_id: '1' } } });
    await saveSellerAnswer('1', null, '  답변  ', signal);
    await saveSellerAnswer('1', '21', '답변', signal);
    await deleteSellerAnswer('21', signal);
    expect(post).toHaveBeenCalledWith(
      '/seller/questions/1/answers',
      { body: '답변' },
      { signal, skipAuthHandler: true },
    );
    expect(patch).toHaveBeenCalledWith(
      '/seller/answers/21',
      { body: '답변' },
      { signal, skipAuthHandler: true },
    );
    expect(remove).toHaveBeenCalledWith('/seller/answers/21', { signal, skipAuthHandler: true });
  });
  it('rejects empty/overlong answers and unsafe return paths', async () => {
    await expect(saveSellerAnswer('1', null, ' ', signal)).rejects.toThrow();
    await expect(saveSellerAnswer('1', null, 'a'.repeat(2001), signal)).rejects.toThrow();
    expect(post).not.toHaveBeenCalled();
    expect(questionListReturnTo('//example.com', '801')).toBe('/seller/sales/801/questions');
    expect(questionListReturnTo('/seller/sales/802/questions', '801')).toBe(
      '/seller/sales/801/questions',
    );
  });
});
