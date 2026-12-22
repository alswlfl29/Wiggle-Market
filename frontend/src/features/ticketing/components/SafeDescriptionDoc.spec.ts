import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import type { DescriptionDocNode } from '../types';
import SafeDescriptionDoc from './SafeDescriptionDoc.vue';

describe('SafeDescriptionDoc', () => {
  it('renders structured document nodes safely without v-html and blocks unsafe URLs', async () => {
    const doc: DescriptionDocNode = {
      type: 'doc',
      content: [
        {
          type: 'heading',
          attrs: { level: 1 },
          content: [{ type: 'text', text: '놀이가 자라는 시간' }],
        },
        {
          type: 'paragraph',
          content: [
            { type: 'text', text: '<script>alert(1)</script> ' },
            {
              type: 'text',
              text: '안전 링크',
              marks: [{ type: 'link', attrs: { href: 'https://example.com/guide' } }],
            },
            { type: 'text', text: ' / ' },
            {
              type: 'text',
              text: '차단 링크',
              marks: [{ type: 'link', attrs: { href: 'javascript:alert(1)' } }],
            },
          ],
        },
        {
          type: 'image',
          attrs: { src: 'javascript:alert(1)', alt: '차단 이미지' },
        },
        {
          type: 'image',
          attrs: { src: 'https://evil.example/external.png', alt: '외부 차단 이미지' },
        },
        {
          type: 'image',
          attrs: { src: '/api/v1/files/502/content', alt: '상세 이미지' },
        },
      ],
    };

    const wrapper = mount(SafeDescriptionDoc, {
      props: { doc },
    });

    expect(wrapper.find('script').exists()).toBe(false);
    expect(wrapper.text()).toContain('<script>alert(1)</script>');

    const links = wrapper.findAll('a');
    expect(links).toHaveLength(1);
    expect(links[0]!.attributes('href')).toBe('https://example.com/guide');
    expect(links[0]!.attributes('rel')).toBe('noopener noreferrer');
    expect(wrapper.text()).toContain('차단 링크');

    // javascript: 및 외부 https:// 이미지는 즉시 폴백 처리됨
    expect(wrapper.findAll('[data-testid="doc-image-fallback"]')).toHaveLength(2);
    expect(wrapper.findAll('img')).toHaveLength(1);
    expect(wrapper.get('img').attributes('src')).toBe('/api/v1/files/502/content');

    // 정상 경로 이미지도 로드 실패 시 폴백으로 전환됨
    await wrapper.get('img').trigger('error');
    expect(wrapper.findAll('[data-testid="doc-image-fallback"]')).toHaveLength(3);

    wrapper.unmount();
  });

  it('renders empty message when doc is missing', () => {
    const wrapper = mount(SafeDescriptionDoc, {
      props: { doc: null },
    });
    expect(wrapper.get('[data-testid="safe-doc-empty"]').text()).toContain(
      '등록된 상품 상세 설명이 없어요.',
    );
    wrapper.unmount();
  });
});
