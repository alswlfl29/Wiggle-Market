import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import type { SaleFileImage } from '../types';
import ProductGallery from './ProductGallery.vue';

function createImages(count: number): SaleFileImage[] {
  return Array.from({ length: count }, (_, idx) => ({
    id: String(idx + 1),
    purpose: 'PRODUCT_GALLERY',
    mime_type: 'image/jpeg',
    byte_size: 1024,
    content_url: `/api/v1/files/${idx + 1}/content`,
    created_at: '2026-12-14T01:00:00.000000Z',
  }));
}

describe('ProductGallery', () => {
  it('caps gallery items at 10 images and supports button/keyboard navigation', async () => {
    const wrapper = mount(ProductGallery, {
      props: {
        images: createImages(12),
        productName: '아기 블록 기본 세트',
      },
    });

    expect(wrapper.get('[data-testid="gallery-counter"]').text()).toBe('1 / 10');
    expect(wrapper.findAll('[data-testid="gallery-thumbs"] button')).toHaveLength(10);

    await wrapper.get('[data-testid="gallery-next"]').trigger('click');
    expect(wrapper.get('[data-testid="gallery-counter"]').text()).toBe('2 / 10');

    await wrapper.get('[data-testid="product-gallery"]').trigger('keydown', { key: 'ArrowLeft' });
    expect(wrapper.get('[data-testid="gallery-counter"]').text()).toBe('1 / 10');

    wrapper.unmount();
  });

  it('shows fallback UI and allows retry when image load fails', async () => {
    const wrapper = mount(ProductGallery, {
      props: {
        images: createImages(2),
        productName: '아기 블록 기본 세트',
      },
    });

    await wrapper.get('[data-testid="gallery-main-image"]').trigger('error');

    expect(wrapper.find('[data-testid="gallery-image-fallback"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('이미지를 불러올 수 없어요');

    await wrapper.get('.wm-gallery__retry').trigger('click');
    const retriedImage = wrapper.get('[data-testid="gallery-main-image"]');
    expect(retriedImage.attributes('src')).toContain('retry=1');

    wrapper.unmount();
  });

  it('renders empty state when no images exist', () => {
    const wrapper = mount(ProductGallery, {
      props: {
        images: [],
        fallbackImage: null,
        productName: '아기 블록 기본 세트',
      },
    });

    expect(wrapper.find('[data-testid="gallery-empty"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('등록된 상품 이미지가 없어요');
    wrapper.unmount();
  });
});
