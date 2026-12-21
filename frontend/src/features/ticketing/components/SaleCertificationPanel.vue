<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge, UiStateView, type UiBadgeTone } from '../../../components/ui';
import type {
  CertificationCheckItem,
  CheckResultStatus,
  RecallCheckItem,
  RecallScopeCheck,
  SaleCertificationView,
} from '../types';
import {
  formatCertificationStatusLabel,
  formatCertificationType,
  formatCheckResultLabel,
  formatDateYmd,
  formatMatchStatusLabel,
  formatRestrictionLabel,
  isSafeHttpUrl,
} from '../utils/formatters';

const DEFAULT_CERT_SOURCE = '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세';
const DEFAULT_DOMESTIC_RECALL_SOURCE = '국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜';
const DEFAULT_FOREIGN_RECALL_SOURCE = '국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜';

const props = defineProps<{
  certification: SaleCertificationView | null;
  loading: boolean;
  errorMessage: string | null;
}>();

const emit = defineEmits<{
  retry: [];
}>();

const certificationCheck = computed<CertificationCheckItem | null>(() => {
  const item = props.certification?.checks.find((check) => check.check_kind === 'CERTIFICATION');
  return item && item.check_kind === 'CERTIFICATION' ? item : null;
});

const recallCheck = computed<RecallCheckItem | null>(() => {
  const item = props.certification?.checks.find((check) => check.check_kind === 'RECALL');
  return item && item.check_kind === 'RECALL' ? item : null;
});

const guidanceList = computed<string[]>(() => {
  const fromApi = props.certification?.guidance ?? [];
  const defaults = [
    '조회 시점의 공공 데이터를 보여 주며 제품의 개별 안전성을 보장하지 않아요.',
    '조회 결과가 없거나 오류·미지원인 경우 인증 완료로 표시하지 않아요.',
  ];
  const merged = [...fromApi];
  for (const fallback of defaults) {
    if (!merged.some((item) => item.includes('안전'))) {
      merged.push(fallback);
      break;
    }
  }
  if (!merged.some((item) => item.includes('인증 완료'))) {
    merged.push('조회 결과가 없거나 오류·미지원인 경우 인증 완료로 표시하지 않아요.');
  }
  return merged;
});

function getResultBadgeTone(
  status: CheckResultStatus,
  restrictionFound: boolean | null,
  kind: 'CERTIFICATION' | 'RECALL',
): UiBadgeTone {
  if (restrictionFound === true) {
    return 'error';
  }
  if (status === 'ERROR') {
    return 'error';
  }
  if (status === 'UNSUPPORTED') {
    return 'warning';
  }
  if (status === 'EMPTY') {
    return kind === 'RECALL' && restrictionFound === false ? 'positive' : 'neutral';
  }
  if (kind === 'CERTIFICATION' && restrictionFound === false) {
    return 'positive';
  }
  return 'info';
}

function getRestrictionBadgeTone(restrictionFound: boolean | null): UiBadgeTone {
  if (restrictionFound === true) {
    return 'error';
  }
  if (restrictionFound === false) {
    return 'positive';
  }
  return 'warning';
}

function getCertificationStatusMessage(check: CertificationCheckItem): string {
  if (check.result_status === 'ERROR') {
    return '공식 인증 정보를 조회하지 못했어요. 리콜 조회가 정상 0건이더라도 인증 오류를 상쇄하지 않아요.';
  }
  if (check.result_status === 'UNSUPPORTED') {
    return '현재 품목 또는 인증 유형은 공식 자동 조회를 지원하지 않아요.';
  }
  if (check.result_status === 'EMPTY') {
    return '공식 조회 결과 일치하는 인증 기록이 없어요(정상 0건). 인증 완료로 표시하지 않아요.';
  }
  if (check.restriction_found === true) {
    return '공식 인증 기록에서 비적합 또는 판매 제한 사유가 확인되었어요.';
  }
  if (check.match_status === 'MISMATCH') {
    return '판매업체 입력 정보와 공식 인증 기록이 일치하지 않아요.';
  }
  if (check.match_status === 'INDETERMINATE') {
    return '공식 기록과 입력 정보의 일치 여부를 판정할 수 없어요.';
  }
  return '공식 인증 기록과 판매업체 입력 정보를 대조했어요.';
}

function getRecallScopeMessage(scope: RecallScopeCheck, scopeLabel: string): string {
  if (scope.result_status === 'ERROR') {
    return `${scopeLabel} 정보를 조회하지 못했어요(조회 오류). 정상 0건으로 간주하지 않아요.`;
  }
  if (scope.result_status === 'UNSUPPORTED') {
    return `${scopeLabel} 자동 조회를 지원하지 않아요(미지원).`;
  }
  if (scope.result_status === 'EMPTY') {
    return scope.restriction_found === false
      ? `${scopeLabel} 조회 결과 정상 0건이며 제한 사항이 확인되지 않았어요.`
      : `${scopeLabel} 조회 결과가 0건이에요.`;
  }
  if (scope.restriction_found === true) {
    return `${scopeLabel} 기록에서 제한 대상이 확인되었어요.`;
  }
  if (scope.restriction_found === false) {
    return `${scopeLabel} 후보 기록을 대조한 결과 해당 제품 제한이 확인되지 않았어요.`;
  }
  return `${scopeLabel} 후보 기록이 조회되었으며 제한 여부를 판정할 수 없어요.`;
}
</script>

<template>
  <section
    class="wm-cert-panel"
    aria-label="상품 인증 및 리콜 정보"
    data-testid="certification-panel"
  >
    <UiStateView
      v-if="loading"
      state="loading"
      compact
      title="인증·리콜 정보를 불러오는 중"
      description="저장된 공식 조회 결과와 출처 정보를 확인하고 있어요."
      :skeleton-count="2"
    />

    <UiStateView
      v-else-if="errorMessage"
      state="error"
      compact
      title="인증·리콜 정보를 불러오지 못했어요"
      :description="errorMessage"
      action-label="다시 시도"
      @action="emit('retry')"
    />

    <template v-else-if="certification">
      <!-- 판매업체 입력 인증정보 -->
      <section class="wm-cert-card" aria-labelledby="seller-cert-input-heading">
        <h3 id="seller-cert-input-heading" class="wm-cert-card__title">
          판매업체가 입력한 인증정보
        </h3>
        <dl class="wm-cert-dl">
          <div class="wm-cert-dl__row">
            <dt class="wm-cert-dl__term">유형</dt>
            <dd class="wm-cert-dl__value">
              {{ formatCertificationType(certification.seller_input.certification_type) }}
            </dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt class="wm-cert-dl__term">인증번호</dt>
            <dd class="wm-cert-dl__value">
              {{ certification.seller_input.certification_number || '미입력' }}
            </dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt class="wm-cert-dl__term">모델명</dt>
            <dd class="wm-cert-dl__value">
              {{ certification.seller_input.model_name || '미입력' }}
            </dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt class="wm-cert-dl__term">제조사</dt>
            <dd class="wm-cert-dl__value">
              {{ certification.seller_input.manufacturer || '미입력' }}
            </dd>
          </div>
        </dl>
      </section>

      <!-- 공식 인증 조회 정보 -->
      <section
        class="wm-cert-card"
        aria-labelledby="official-cert-heading"
        data-testid="certification-check-section"
      >
        <div class="wm-cert-card__head">
          <h3 id="official-cert-heading" class="wm-cert-card__title">공식 인증 조회 정보</h3>
          <UiBadge
            v-if="certificationCheck"
            :label="formatCheckResultLabel(certificationCheck.result_status, 'CERTIFICATION')"
            :tone="
              getResultBadgeTone(
                certificationCheck.result_status,
                certificationCheck.restriction_found,
                'CERTIFICATION',
              )
            "
            size="small"
            data-testid="cert-result-badge"
          />
        </div>

        <template v-if="certificationCheck">
          <div class="wm-cert-meta">
            <p class="wm-cert-meta__line">
              조회 출처: {{ certificationCheck.source?.display_name || DEFAULT_CERT_SOURCE }}
            </p>
            <p class="wm-cert-meta__line">
              조회일: {{ formatDateYmd(certificationCheck.checked_at) }}
            </p>
            <div class="wm-cert-badges">
              <UiBadge
                :label="formatMatchStatusLabel(certificationCheck.match_status)"
                :tone="certificationCheck.match_status === 'MATCH' ? 'positive' : 'neutral'"
                variant="outlined"
                size="small"
              />
              <UiBadge
                :label="formatRestrictionLabel(certificationCheck.restriction_found)"
                :tone="getRestrictionBadgeTone(certificationCheck.restriction_found)"
                variant="soft"
                size="small"
                data-testid="cert-restriction-badge"
              />
            </div>
          </div>

          <p class="wm-cert-message" data-testid="cert-status-message">
            {{ getCertificationStatusMessage(certificationCheck) }}
          </p>

          <!-- 공식 인증 기록 목록 -->
          <div
            v-if="certificationCheck.official_records.length > 0"
            class="wm-cert-records"
            data-testid="cert-official-records"
          >
            <article
              v-for="(record, idx) in certificationCheck.official_records"
              :key="record.record_id || `${record.certification_number}-${idx}`"
              class="wm-cert-record"
            >
              <dl class="wm-cert-dl">
                <div v-if="record.certification_number" class="wm-cert-dl__row">
                  <dt class="wm-cert-dl__term">공식 인증번호</dt>
                  <dd class="wm-cert-dl__value">{{ record.certification_number }}</dd>
                </div>
                <div
                  v-if="record.certification_status || record.certification_status_raw"
                  class="wm-cert-dl__row"
                >
                  <dt class="wm-cert-dl__term">인증 상태</dt>
                  <dd class="wm-cert-dl__value">
                    {{
                      formatCertificationStatusLabel(
                        record.certification_status,
                        record.certification_status_raw,
                      )
                    }}
                  </dd>
                </div>
                <div v-if="record.product_name" class="wm-cert-dl__row">
                  <dt class="wm-cert-dl__term">공식 제품명</dt>
                  <dd class="wm-cert-dl__value">{{ record.product_name }}</dd>
                </div>
                <div v-if="record.model_name" class="wm-cert-dl__row">
                  <dt class="wm-cert-dl__term">공식 모델명</dt>
                  <dd class="wm-cert-dl__value">{{ record.model_name }}</dd>
                </div>
                <div
                  v-if="record.derivation_models && record.derivation_models.length > 0"
                  class="wm-cert-dl__row"
                >
                  <dt class="wm-cert-dl__term">파생모델</dt>
                  <dd class="wm-cert-dl__value">{{ record.derivation_models.join(', ') }}</dd>
                </div>
                <div v-if="record.manufacturer" class="wm-cert-dl__row">
                  <dt class="wm-cert-dl__term">공식 제조사</dt>
                  <dd class="wm-cert-dl__value">{{ record.manufacturer }}</dd>
                </div>
                <div v-if="record.certification_organ" class="wm-cert-dl__row">
                  <dt class="wm-cert-dl__term">인증기관</dt>
                  <dd class="wm-cert-dl__value">{{ record.certification_organ }}</dd>
                </div>
                <div v-if="record.certified_on" class="wm-cert-dl__row">
                  <dt class="wm-cert-dl__term">인증일자</dt>
                  <dd class="wm-cert-dl__value">{{ formatDateYmd(record.certified_on) }}</dd>
                </div>
              </dl>
            </article>
          </div>

          <!-- 입력값 vs 공식 기록 차이 -->
          <div
            v-if="certificationCheck.differences.length > 0"
            class="wm-cert-diffs"
            data-testid="cert-differences"
          >
            <h4 class="wm-cert-subtitle">입력값과 공식 기록 차이</h4>
            <ul class="wm-cert-diff-list">
              <li
                v-for="(diff, idx) in certificationCheck.differences"
                :key="`${diff.field}-${diff.reason_code}-${idx}`"
                class="wm-cert-diff-item"
                :class="{ 'wm-cert-diff-item--blocking': diff.blocking }"
              >
                <div class="wm-cert-diff-item__head">
                  <UiBadge
                    :label="diff.blocking ? '차단 항목' : '경미 차이'"
                    :tone="diff.blocking ? 'error' : 'warning'"
                    size="small"
                  />
                  <span class="wm-cert-diff-item__msg">{{ diff.message }}</span>
                </div>
                <p class="wm-cert-diff-item__values">
                  입력값: {{ diff.seller_value || '-' }} · 공식 기록:
                  {{ diff.official_value || '-' }}
                </p>
              </li>
            </ul>
          </div>
        </template>

        <p v-else class="wm-cert-message">저장된 공식 인증 조회 기록이 없어요.</p>
      </section>

      <!-- 국내·국외 리콜 조회 정보 -->
      <section
        class="wm-cert-card"
        aria-labelledby="official-recall-heading"
        data-testid="recall-check-section"
      >
        <div class="wm-cert-card__head">
          <h3 id="official-recall-heading" class="wm-cert-card__title">국내·국외 리콜 조회 정보</h3>
          <UiBadge
            v-if="recallCheck"
            :label="formatCheckResultLabel(recallCheck.result_status, 'RECALL')"
            :tone="
              getResultBadgeTone(recallCheck.result_status, recallCheck.restriction_found, 'RECALL')
            "
            size="small"
            data-testid="recall-summary-badge"
          />
        </div>

        <template v-if="recallCheck">
          <div class="wm-cert-meta">
            <p class="wm-cert-meta__line">
              종합 조회일: {{ formatDateYmd(recallCheck.checked_at) }}
            </p>
            <div class="wm-cert-badges">
              <UiBadge
                :label="formatRestrictionLabel(recallCheck.restriction_found)"
                :tone="getRestrictionBadgeTone(recallCheck.restriction_found)"
                variant="soft"
                size="small"
                data-testid="recall-restriction-badge"
              />
            </div>
          </div>

          <!-- 국내 리콜 -->
          <article class="wm-recall-scope" data-testid="recall-domestic">
            <div class="wm-recall-scope__head">
              <h4 class="wm-cert-subtitle">국내 리콜</h4>
              <UiBadge
                v-if="recallCheck.domestic"
                :label="formatCheckResultLabel(recallCheck.domestic.result_status, 'RECALL')"
                :tone="
                  getResultBadgeTone(
                    recallCheck.domestic.result_status,
                    recallCheck.domestic.restriction_found,
                    'RECALL',
                  )
                "
                size="small"
              />
            </div>

            <template v-if="recallCheck.domestic">
              <p class="wm-cert-meta__line">
                출처:
                {{ recallCheck.domestic.source?.display_name || DEFAULT_DOMESTIC_RECALL_SOURCE }}
              </p>
              <p class="wm-cert-meta__line">
                조회일: {{ formatDateYmd(recallCheck.domestic.checked_at) }} ·
                {{ formatRestrictionLabel(recallCheck.domestic.restriction_found) }}
              </p>
              <p class="wm-cert-message">
                {{ getRecallScopeMessage(recallCheck.domestic, '국내 리콜') }}
              </p>

              <ul v-if="recallCheck.domestic.official_records.length > 0" class="wm-recall-records">
                <li
                  v-for="(record, idx) in recallCheck.domestic.official_records"
                  :key="record.record_id || `domestic-${idx}`"
                  class="wm-cert-record"
                >
                  <p class="wm-recall-record__title">
                    {{ record.product_name || '국내 리콜 기록' }}
                    <span v-if="record.recall_type">({{ record.recall_type }})</span>
                  </p>
                  <p v-if="record.model_name_raw" class="wm-recall-record__meta">
                    모델명: {{ record.model_name_raw }}
                  </p>
                  <p v-if="record.published_on" class="wm-recall-record__meta">
                    공표일: {{ formatDateYmd(record.published_on) }}
                  </p>
                  <p v-if="record.hazard_summary" class="wm-recall-record__body">
                    위해 내용: {{ record.hazard_summary }}
                  </p>
                  <p v-if="record.consumer_action" class="wm-recall-record__body">
                    조치사항: {{ record.consumer_action }}
                  </p>
                </li>
              </ul>
            </template>
            <p v-else class="wm-cert-message">국내 리콜 조회 정보가 없어요.</p>
          </article>

          <!-- 국외 리콜 -->
          <article class="wm-recall-scope" data-testid="recall-foreign">
            <div class="wm-recall-scope__head">
              <h4 class="wm-cert-subtitle">국외 리콜</h4>
              <UiBadge
                v-if="recallCheck.foreign"
                :label="formatCheckResultLabel(recallCheck.foreign.result_status, 'RECALL')"
                :tone="
                  getResultBadgeTone(
                    recallCheck.foreign.result_status,
                    recallCheck.foreign.restriction_found,
                    'RECALL',
                  )
                "
                size="small"
              />
            </div>

            <template v-if="recallCheck.foreign">
              <p class="wm-cert-meta__line">
                출처:
                {{ recallCheck.foreign.source?.display_name || DEFAULT_FOREIGN_RECALL_SOURCE }}
              </p>
              <p class="wm-cert-meta__line">
                조회일: {{ formatDateYmd(recallCheck.foreign.checked_at) }} ·
                {{ formatRestrictionLabel(recallCheck.foreign.restriction_found) }}
              </p>
              <p class="wm-cert-message">
                {{ getRecallScopeMessage(recallCheck.foreign, '국외 리콜') }}
              </p>

              <ul v-if="recallCheck.foreign.official_records.length > 0" class="wm-recall-records">
                <li
                  v-for="(record, idx) in recallCheck.foreign.official_records"
                  :key="record.record_id || `foreign-${idx}`"
                  class="wm-cert-record"
                >
                  <p class="wm-recall-record__title">
                    {{ record.product_name || '국외 리콜 기록' }}
                    <span v-if="record.published_country">({{ record.published_country }})</span>
                  </p>
                  <p v-if="record.model_name_raw" class="wm-recall-record__meta">
                    모델명: {{ record.model_name_raw }}
                  </p>
                  <p v-if="record.published_on" class="wm-recall-record__meta">
                    공표일: {{ formatDateYmd(record.published_on) }}
                  </p>
                  <p v-if="record.hazard_summary" class="wm-recall-record__body">
                    위해 내용: {{ record.hazard_summary }}
                  </p>
                  <p v-if="record.consumer_action" class="wm-recall-record__body">
                    조치사항: {{ record.consumer_action }}
                  </p>
                  <a
                    v-if="isSafeHttpUrl(record.reference_url)"
                    :href="record.reference_url!.trim()"
                    target="_blank"
                    rel="noopener noreferrer"
                    class="wm-recall-record__link"
                  >
                    공식 리콜 원문 보기
                  </a>
                </li>
              </ul>
            </template>
            <p v-else class="wm-cert-message">국외 리콜 조회 정보가 없어요.</p>
          </article>
        </template>

        <p v-else class="wm-cert-message">저장된 공식 리콜 조회 기록이 없어요.</p>
      </section>

      <!-- 조회 결과 안내 -->
      <section class="wm-cert-guidance" aria-labelledby="cert-guidance-heading">
        <h3 id="cert-guidance-heading" class="wm-cert-card__title">조회 결과 안내</h3>
        <ul class="wm-cert-guidance__list">
          <li v-for="(item, idx) in guidanceList" :key="idx" class="wm-cert-guidance__item">
            {{ item }}
          </li>
        </ul>
      </section>
    </template>
  </section>
</template>

<style scoped>
.wm-cert-panel {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-5);
}

.wm-cert-card {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding-bottom: var(--wm-space-5);
  border-bottom: 1px solid var(--wm-color-line);
}

.wm-cert-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-cert-card__title {
  margin: 0;
  font-size: var(--wm-text-title-size);
  line-height: var(--wm-text-title-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-subtitle {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-dl {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-dl__row {
  display: grid;
  grid-template-columns: 96px minmax(0, 1fr);
  gap: var(--wm-space-3);
  align-items: start;
}

.wm-cert-dl__term {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
}

.wm-cert-dl__value {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: break-word;
}

.wm-cert-meta {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-meta__line {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cert-badges {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
  margin-top: var(--wm-space-1);
}

.wm-cert-message {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cert-records,
.wm-recall-records {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
}

.wm-cert-record {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-diffs {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-diff-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-diff-item {
  padding: var(--wm-space-3);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-sm);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-diff-item--blocking {
  border-color: var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
}

.wm-cert-diff-item__head {
  display: flex;
  align-items: center;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-cert-diff-item__msg {
  font-size: var(--wm-text-label-size);
  font-weight: 600;
  color: var(--wm-color-ink);
}

.wm-cert-diff-item__values {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-recall-scope {
  padding: var(--wm-card-padding);
  border: 1px solid var(--wm-color-line);
  border-radius: var(--wm-radius-card);
  background-color: var(--wm-color-white);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-recall-scope__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
}

.wm-recall-record__title {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-recall-record__meta {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
}

.wm-recall-record__body {
  margin: var(--wm-space-1) 0 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-recall-record__link {
  margin-top: var(--wm-space-1);
  color: var(--wm-color-action);
  font-size: var(--wm-text-label-size);
  font-weight: 600;
  text-decoration: underline;
  align-self: flex-start;
}

.wm-cert-guidance {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-guidance__list {
  margin: 0;
  padding-left: var(--wm-space-4);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-guidance__item {
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
