import type { DescriptionDocNode, DescriptionMark } from '../../ticketing/types';
import type { UploadedGalleryImage } from '../types';

export const MIN_GALLERY_IMAGES = 1;
export const MAX_GALLERY_IMAGES = 10;
export const MAX_DESCRIPTION_BYTES = 1024 * 1024;
export const MAX_DESCRIPTION_IMAGE_NODES = 100;

export const ALLOWED_DESCRIPTION_NODE_TYPES = new Set([
  'doc',
  'paragraph',
  'heading',
  'bulletList',
  'orderedList',
  'listItem',
  'hardBreak',
  'image',
  'text',
]);

export const ALLOWED_DESCRIPTION_MARK_TYPES = new Set(['bold']);

const INTERNAL_FILE_CONTENT_URL_PATTERN = /^\/api\/v1\/files\/([1-9][0-9]*)\/content$/;
const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;

export function isInternalFileContentUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  return INTERNAL_FILE_CONTENT_URL_PATTERN.test(url.trim());
}

export function extractFileIdFromContentUrl(url: string | null | undefined): string | null {
  if (!url) {
    return null;
  }
  const match = INTERNAL_FILE_CONTENT_URL_PATTERN.exec(url.trim());
  return match?.[1] ?? null;
}

export function createEmptyDescriptionDoc(): DescriptionDocNode {
  return {
    type: 'doc',
    content: [{ type: 'paragraph' }],
  };
}

export interface DescriptionSanitizeReport {
  doc: DescriptionDocNode;
  removedExternalImages: number;
  removedUnsafeNodes: number;
  removedUnsafeMarks: number;
}

function sanitizeMarks(
  marks: DescriptionMark[] | undefined,
  counters: { removedUnsafeMarks: number },
): DescriptionMark[] | undefined {
  if (!marks || marks.length === 0) {
    return undefined;
  }
  const kept: DescriptionMark[] = [];
  for (const mark of marks) {
    if (mark && typeof mark.type === 'string' && ALLOWED_DESCRIPTION_MARK_TYPES.has(mark.type)) {
      kept.push({ type: mark.type });
    } else {
      counters.removedUnsafeMarks += 1;
    }
  }
  return kept.length > 0 ? kept : undefined;
}

function sanitizeNode(
  node: DescriptionDocNode,
  counters: {
    removedExternalImages: number;
    removedUnsafeNodes: number;
    removedUnsafeMarks: number;
  },
): DescriptionDocNode | null {
  if (!node || typeof node.type !== 'string') {
    counters.removedUnsafeNodes += 1;
    return null;
  }

  if (!ALLOWED_DESCRIPTION_NODE_TYPES.has(node.type)) {
    counters.removedUnsafeNodes += 1;
    return null;
  }

  if (node.type === 'text') {
    const text = typeof node.text === 'string' ? node.text : '';
    const marks = sanitizeMarks(node.marks, counters);
    return marks ? { type: 'text', text, marks } : { type: 'text', text };
  }

  if (node.type === 'hardBreak') {
    return { type: 'hardBreak' };
  }

  if (node.type === 'image') {
    const src = typeof node.attrs?.src === 'string' ? node.attrs.src.trim() : '';
    const extractedId = extractFileIdFromContentUrl(src);
    if (!extractedId) {
      counters.removedExternalImages += 1;
      return null;
    }
    const rawFileId =
      typeof node.attrs?.file_id === 'string' ? node.attrs.file_id.trim() : extractedId;
    if (!POSITIVE_ID_PATTERN.test(rawFileId) || rawFileId !== extractedId) {
      counters.removedExternalImages += 1;
      return null;
    }
    const alt =
      typeof node.attrs?.alt === 'string' && node.attrs.alt.trim().length > 0
        ? node.attrs.alt.trim().slice(0, 200)
        : '상품 상세 이미지';
    return {
      type: 'image',
      attrs: {
        src: `/api/v1/files/${extractedId}/content`,
        file_id: extractedId,
        alt,
      },
    };
  }

  const sanitizedChildren = (node.content ?? [])
    .map((child) => sanitizeNode(child, counters))
    .filter((child): child is DescriptionDocNode => child !== null);

  if (node.type === 'heading') {
    const rawLevel = Number(node.attrs?.level ?? 2);
    const level = rawLevel === 3 ? 3 : 2;
    return {
      type: 'heading',
      attrs: { level },
      ...(sanitizedChildren.length > 0 ? { content: sanitizedChildren } : {}),
    };
  }

  return {
    type: node.type,
    ...(sanitizedChildren.length > 0 ? { content: sanitizedChildren } : {}),
  };
}

export function sanitizeDescriptionDoc(
  rawDoc: DescriptionDocNode | null | undefined,
): DescriptionSanitizeReport {
  const counters = {
    removedExternalImages: 0,
    removedUnsafeNodes: 0,
    removedUnsafeMarks: 0,
  };

  if (!rawDoc || rawDoc.type !== 'doc') {
    return {
      doc: createEmptyDescriptionDoc(),
      removedExternalImages: 0,
      removedUnsafeNodes: rawDoc ? 1 : 0,
      removedUnsafeMarks: 0,
    };
  }

  const children = (rawDoc.content ?? [])
    .map((child) => sanitizeNode(child, counters))
    .filter((child): child is DescriptionDocNode => child !== null);

  return {
    doc: {
      type: 'doc',
      content: children.length > 0 ? children : [{ type: 'paragraph' }],
    },
    ...counters,
  };
}

export interface DescriptionDocStats {
  byteSize: number;
  imageNodeCount: number;
  totalNodeCount: number;
  hasTextContent: boolean;
  hasMeaningfulContent: boolean;
  referencedFileIds: string[];
  invalidNodeTypes: string[];
  invalidMarkTypes: string[];
  invalidImageUrls: string[];
}

export function getUtf8ByteLength(value: string): number {
  if (typeof TextEncoder !== 'undefined') {
    return new TextEncoder().encode(value).length;
  }
  return unescape(encodeURIComponent(value)).length;
}

export function inspectDescriptionDoc(
  doc: DescriptionDocNode | null | undefined,
): DescriptionDocStats {
  const stats: DescriptionDocStats = {
    byteSize: 0,
    imageNodeCount: 0,
    totalNodeCount: 0,
    hasTextContent: false,
    hasMeaningfulContent: false,
    referencedFileIds: [],
    invalidNodeTypes: [],
    invalidMarkTypes: [],
    invalidImageUrls: [],
  };

  if (!doc) {
    return stats;
  }

  stats.byteSize = getUtf8ByteLength(JSON.stringify(doc));
  const seenFileIds = new Set<string>();

  function walk(node: DescriptionDocNode) {
    if (!node || typeof node.type !== 'string') {
      stats.invalidNodeTypes.push('(unknown)');
      return;
    }
    stats.totalNodeCount += 1;

    if (!ALLOWED_DESCRIPTION_NODE_TYPES.has(node.type)) {
      stats.invalidNodeTypes.push(node.type);
    }

    if (node.type === 'text') {
      if (typeof node.text === 'string' && node.text.trim().length > 0) {
        stats.hasTextContent = true;
      }
      for (const mark of node.marks ?? []) {
        if (!mark || !ALLOWED_DESCRIPTION_MARK_TYPES.has(mark.type)) {
          stats.invalidMarkTypes.push(mark?.type ?? '(unknown)');
        }
      }
    }

    if (node.type === 'image') {
      stats.imageNodeCount += 1;
      const src = typeof node.attrs?.src === 'string' ? node.attrs.src.trim() : '';
      const extractedId = extractFileIdFromContentUrl(src);
      const rawFileId =
        typeof node.attrs?.file_id === 'string' ? node.attrs.file_id.trim() : extractedId;
      if (!extractedId || !rawFileId || rawFileId !== extractedId) {
        stats.invalidImageUrls.push(src || '(empty)');
      } else if (!seenFileIds.has(extractedId)) {
        seenFileIds.add(extractedId);
        stats.referencedFileIds.push(extractedId);
      }
    }

    for (const child of node.content ?? []) {
      walk(child);
    }
  }

  walk(doc);
  stats.hasMeaningfulContent =
    stats.hasTextContent || (stats.imageNodeCount > 0 && stats.invalidImageUrls.length === 0);
  return stats;
}

export interface DescriptionValidationResult {
  valid: boolean;
  error: string | null;
  stats: DescriptionDocStats;
}

export function validateDescriptionDoc(
  doc: DescriptionDocNode | null | undefined,
): DescriptionValidationResult {
  const stats = inspectDescriptionDoc(doc);

  if (stats.invalidNodeTypes.length > 0 || stats.invalidMarkTypes.length > 0) {
    return {
      valid: false,
      error:
        '허용되지 않은 문서 구조나 스크립트가 포함되어 있어요. 텍스트·굵게·목록·본문 이미지만 사용할 수 있어요.',
      stats,
    };
  }

  if (stats.invalidImageUrls.length > 0) {
    return {
      valid: false,
      error:
        '외부 이미지 URL이나 잘못된 파일 경로는 사용할 수 없어요. 본문 이미지 첨부로 업로드한 소유 파일만 넣어 주세요.',
      stats,
    };
  }

  if (stats.byteSize > MAX_DESCRIPTION_BYTES) {
    return {
      valid: false,
      error: '상세설명 본문 용량은 1MiB 이하로 작성해 주세요.',
      stats,
    };
  }

  if (stats.imageNodeCount > MAX_DESCRIPTION_IMAGE_NODES) {
    return {
      valid: false,
      error: `본문 이미지는 최대 ${MAX_DESCRIPTION_IMAGE_NODES}개까지 첨부할 수 있어요.`,
      stats,
    };
  }

  if (!stats.hasMeaningfulContent) {
    return {
      valid: false,
      error: '상품 상세설명을 입력하거나 본문 이미지를 1개 이상 첨부해 주세요.',
      stats,
    };
  }

  return {
    valid: true,
    error: null,
    stats,
  };
}

export function validateGalleryImages(images: UploadedGalleryImage[]): string | null {
  if (images.length < MIN_GALLERY_IMAGES) {
    return '대표 이미지를 포함해 최소 1장의 상품 이미지를 등록해 주세요.';
  }
  if (images.length > MAX_GALLERY_IMAGES) {
    return `상품 갤러리 이미지는 최대 ${MAX_GALLERY_IMAGES}장까지 등록할 수 있어요.`;
  }
  for (const image of images) {
    if (image.purpose !== 'PRODUCT_GALLERY' || !isInternalFileContentUrl(image.content_url)) {
      return '상품 갤러리 용도로 업로드한 본인 소유 이미지만 등록할 수 있어요.';
    }
  }
  return null;
}
