import { describe, expect, it } from 'vitest';
import type { DescriptionDocNode } from '../../ticketing/types';
import { ApiError } from '../../../types/apiError';
import type { UploadedGalleryImage } from '../types';
import {
  MAX_DESCRIPTION_BYTES,
  MAX_DESCRIPTION_IMAGE_NODES,
  MAX_GALLERY_IMAGES,
  inspectDescriptionDoc,
  sanitizeDescriptionDoc,
  validateDescriptionDoc,
  validateGalleryImages,
} from './descriptionDoc';
import {
  MAX_IMAGE_FILE_BYTES,
  formatFileUploadErrorMessage,
  validateImageFileBeforeUpload,
} from './productImageUpload';

function makeGalleryImage(
  id: string,
  overrides: Partial<UploadedGalleryImage> = {},
): UploadedGalleryImage {
  return {
    id,
    purpose: 'PRODUCT_GALLERY',
    mime_type: 'image/png',
    byte_size: 1024,
    content_url: `/api/v1/files/${id}/content`,
    created_at: '2026-12-22T01:00:00Z',
    ...overrides,
  };
}

describe('productImageUpload', () => {
  it('허용된 JPEG/PNG 5MiB 이하 파일은 통과하고 5MiB 초과·비허용 형식·0바이트는 차단한다', () => {
    const validFile = new File([new Uint8Array(1024)], 'photo.png', { type: 'image/png' });
    expect(validateImageFileBeforeUpload(validFile)).toEqual({ valid: true, error: null });

    const exact5MiB = new File([new Uint8Array(MAX_IMAGE_FILE_BYTES)], 'exact.jpg', {
      type: 'image/jpeg',
    });
    expect(validateImageFileBeforeUpload(exact5MiB).valid).toBe(true);

    const over5MiB = new File([new Uint8Array(MAX_IMAGE_FILE_BYTES + 1)], 'huge.png', {
      type: 'image/png',
    });
    expect(validateImageFileBeforeUpload(over5MiB).valid).toBe(false);
    expect(validateImageFileBeforeUpload(over5MiB).error).toContain('5MiB');

    const svgFile = new File(['<svg></svg>'], 'evil.svg', { type: 'image/svg+xml' });
    expect(validateImageFileBeforeUpload(svgFile).valid).toBe(false);

    const emptyFile = new File([], 'empty.png', { type: 'image/png' });
    expect(validateImageFileBeforeUpload(emptyFile).valid).toBe(false);
  });

  it('서버 업로드 오류 코드를 사용자 안내 문구로 매핑한다', () => {
    expect(
      formatFileUploadErrorMessage(
        new ApiError({ kind: 'api', status: 413, code: 'FILE_TOO_LARGE', message: 'too large' }),
      ),
    ).toContain('5MiB');
    expect(
      formatFileUploadErrorMessage(
        new ApiError({
          kind: 'api',
          status: 415,
          code: 'UNSUPPORTED_MEDIA_TYPE',
          message: 'bad media',
        }),
      ),
    ).toContain('JPEG 또는 PNG');
    expect(
      formatFileUploadErrorMessage(
        new ApiError({
          kind: 'api',
          status: 403,
          code: 'FILE_ACCESS_DENIED',
          message: 'forbidden',
        }),
      ),
    ).toContain('소유 파일');
    expect(
      formatFileUploadErrorMessage(
        new ApiError({
          kind: 'api',
          status: 503,
          code: 'FILE_STORAGE_UNAVAILABLE',
          message: 'unavailable',
        }),
      ),
    ).toContain('일시적으로 사용할 수 없어요');
  });
});

describe('descriptionDoc & gallery validation', () => {
  it('갤러리 0장·11장·잘못된 경로를 차단하고 1~10장을 허용한다', () => {
    expect(validateGalleryImages([])).toContain('최소 1장');

    const tenImages = Array.from({ length: MAX_GALLERY_IMAGES }, (_, idx) =>
      makeGalleryImage(String(idx + 1)),
    );
    expect(validateGalleryImages(tenImages)).toBeNull();

    const elevenImages = [...tenImages, makeGalleryImage('11')];
    expect(validateGalleryImages(elevenImages)).toContain('최대 10장');

    const externalUrlImage = [makeGalleryImage('1', { content_url: 'https://evil.example/a.png' })];
    expect(validateGalleryImages(externalUrlImage)).toContain('소유 이미지');
  });

  it('허용된 노드(텍스트·굵게·목록·내부 이미지)만 유지하고 악성 노드·스크립트·외부 이미지를 제거한다', () => {
    const maliciousDoc: DescriptionDocNode = {
      type: 'doc',
      content: [
        {
          type: 'paragraph',
          content: [
            { type: 'text', text: '정상 설명', marks: [{ type: 'bold' }] },
            {
              type: 'text',
              text: '링크 제거',
              marks: [{ type: 'link', attrs: { href: 'javascript:alert(1)' } }],
            },
          ],
        },
        { type: 'script', content: [{ type: 'text', text: 'alert(1)' }] },
        { type: 'image', attrs: { src: 'https://evil.example/track.png', alt: '외부' } },
        { type: 'image', attrs: { src: 'javascript:alert(1)', alt: '스크립트' } },
        {
          type: 'image',
          attrs: { src: '/api/v1/files/701/content', file_id: '701', alt: '본문 이미지' },
        },
      ],
    };

    // 원본 악성 문서는 검증 단계에서 차단
    const rawValidation = validateDescriptionDoc(maliciousDoc);
    expect(rawValidation.valid).toBe(false);
    expect(rawValidation.stats.invalidNodeTypes).toContain('script');
    expect(rawValidation.stats.invalidImageUrls).toContain('https://evil.example/track.png');

    // sanitize 후에는 허용된 구조와 내부 이미지만 남음
    const report = sanitizeDescriptionDoc(maliciousDoc);
    expect(report.removedUnsafeNodes).toBe(1);
    expect(report.removedExternalImages).toBe(2);
    expect(report.removedUnsafeMarks).toBe(1);

    const sanitizedValidation = validateDescriptionDoc(report.doc);
    expect(sanitizedValidation.valid).toBe(true);
    expect(sanitizedValidation.stats.imageNodeCount).toBe(1);
    expect(sanitizedValidation.stats.referencedFileIds).toEqual(['701']);
  });

  it('본문 이미지 노드 100개는 허용하고 101개는 차단한다', () => {
    const makeImagesDoc = (count: number): DescriptionDocNode => ({
      type: 'doc',
      content: Array.from({ length: count }, (_, idx) => ({
        type: 'image',
        attrs: {
          src: `/api/v1/files/${idx + 1}/content`,
          file_id: String(idx + 1),
          alt: `img-${idx + 1}`,
        },
      })),
    });

    const atLimit = validateDescriptionDoc(makeImagesDoc(MAX_DESCRIPTION_IMAGE_NODES));
    expect(atLimit.valid).toBe(true);
    expect(atLimit.stats.imageNodeCount).toBe(100);

    const overLimit = validateDescriptionDoc(makeImagesDoc(MAX_DESCRIPTION_IMAGE_NODES + 1));
    expect(overLimit.valid).toBe(false);
    expect(overLimit.error).toContain('100개');
  });

  it('본문 UTF-8 직렬화 용량이 1MiB를 초과하면 차단한다', () => {
    const hugeText = '가'.repeat(400_000); // UTF-8 1.2MB
    const doc: DescriptionDocNode = {
      type: 'doc',
      content: [{ type: 'paragraph', content: [{ type: 'text', text: hugeText }] }],
    };

    const stats = inspectDescriptionDoc(doc);
    expect(stats.byteSize).toBeGreaterThan(MAX_DESCRIPTION_BYTES);

    const result = validateDescriptionDoc(doc);
    expect(result.valid).toBe(false);
    expect(result.error).toContain('1MiB');
  });
});
