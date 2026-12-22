<script setup lang="ts">
import { computed } from 'vue';
import { UiBadge, UiButton, UiStateView, type UiBadgeTone } from '../../../components/ui';
import type { CheckResultStatus, ProductCheckAssessment, ProductRegistrationDraft } from '../types';
import {
  classifyAssessmentOutcome,
  DEFAULT_CERT_SOURCE_NAME,
  DEFAULT_DOMESTIC_RECALL_SOURCE_NAME,
  DEFAULT_FOREIGN_RECALL_SOURCE_NAME,
  findCertificationCheck,
  findRecallCheck,
  formatCertificationStatusLabel,
  formatCertificationTypeLabel,
  formatCheckDate,
  formatCheckResultLabel,
  formatMatchStatusLabel,
  formatRecallMatchLabel,
  formatRestrictionLabel,
  getRecallScopeDescription,
  isSafeHttpUrl,
} from '../utils/certificationCheck';

export interface CertificationResultViewProps {
  assessment: ProductCheckAssessment | null;
  requestError: string | null;
  loading: boolean;
  selectedCategoryLabel: string | null;
  draft: ProductRegistrationDraft;
}

const props = defineProps<CertificationResultViewProps>();

const emit = defineEmits<{
  retry: [];
  editCertification: [];
  editDetails: [];
}>();

const outcome = computed(() => classifyAssessmentOutcome(props.assessment, props.requestError));
const certCheck = computed(() => findCertificationCheck(props.assessment));
const recallCheck = computed(() => findRecallCheck(props.assessment));

const sellerInputs = computed(() => {
  const fromApi = props.assessment?.inputs;
  return {
    name: fromApi?.name ?? props.draft.basic.name,
    modelName: fromApi?.model_name ?? props.draft.productBase.model_name,
    derivativeModel: fromApi?.derivative_model ?? props.draft.productBase.derivative_model,
    manufacturer: fromApi?.manufacturer ?? props.draft.productBase.manufacturer,
    certificationType: fromApi?.certification_type ?? props.draft.certification.certificationType,
    certificationNumber:
      fromApi?.certification_number ?? props.draft.certification.certificationNumber,
  };
});

const guidanceList = computed<string[]>(() => {
  const merged = [...(props.assessment?.guidance ?? [])];
  const nonGuarantee =
    '조회 시점의 공공 데이터를 기준으로 하며 개별 상품의 안전을 보장하지 않아요.';
  const noFalseCert = '공식 조회 결과가 없거나 오류·미지원인 경우 인증 완료로 표시하지 않아요.';
  if (!merged.some((item) => item.includes('안전'))) {
    merged.push(nonGuarantee);
  }
  if (!merged.some((item) => item.includes('인증 완료'))) {
    merged.push(noFalseCert);
  }
  return merged;
});

function getResultBadgeTone(
  status: CheckResultStatus,
  restrictionFound: boolean | null,
  kind: 'CERTIFICATION' | 'RECALL',
): UiBadgeTone {
  if (restrictionFound === true || status === 'ERROR') {
    return 'error';
  }
  if (status === 'UNSUPPORTED') {
    return 'info';
  }
  if (status === 'EMPTY') {
    return kind === 'RECALL' && restrictionFound === false ? 'positive' : 'neutral';
  }
  if (kind === 'CERTIFICATION' && restrictionFound === false) {
    return 'positive';
  }
  return 'info';
}

function getRestrictionTone(restrictionFound: boolean | null): UiBadgeTone {
  if (restrictionFound === true) {
    return 'error';
  }
  if (restrictionFound === false) {
    return 'positive';
  }
  return 'warning';
}
</script>

<template>
  <section
    class="wm-cert-result"
    :data-outcome="outcome?.variant ?? 'none'"
    data-testid="certification-result-view"
  >
    <UiStateView
      v-if="loading"
      state="loading"
      compact
      title="공식 인증·국내외 리콜 정보를 다시 조회하고 있어요"
      description="입력한 내용은 그대로 유지되며 조회가 끝나면 최신 결과를 보여 드려요."
      :skeleton-count="2"
      data-testid="check-retrying-state"
    />

    <template v-else-if="outcome">
      <header class="wm-cert-result__header">
        <h2 class="wm-cert-result__headline" data-testid="check-outcome-headline">
          {{ outcome.headline }}
        </h2>
        <p class="wm-cert-result__subline">{{ outcome.subline }}</p>
      </header>

      <div
        class="wm-cert-result__alert"
        :class="`wm-cert-result__alert--${outcome.alertTone}`"
        role="status"
        data-testid="check-outcome-card"
      >
        <p class="wm-cert-result__alert-title">{{ outcome.alertTitle }}</p>
        <p class="wm-cert-result__alert-desc">{{ outcome.alertDescription }}</p>
      </div>

      <!-- 상태별 다음 동작 -->
      <div class="wm-cert-result__actions" data-testid="check-outcome-actions">
        <template v-if="outcome.variant === 'request-error' || outcome.variant === 'check-error'">
          <UiButton
            type="button"
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="retry-check-button"
            @click="emit('retry')"
          >
            다시 조회하기
          </UiButton>
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="medium"
            full-width
            data-testid="edit-cert-button"
            @click="emit('editCertification')"
          >
            인증정보 수정
          </UiButton>
        </template>

        <template v-else-if="outcome.variant === 'cert-empty-blocked'">
          <UiButton
            type="button"
            variant="solid"
            tone="brand"
            size="large"
            full-width
            data-testid="edit-cert-button"
            @click="emit('editCertification')"
          >
            입력한 인증정보 수정
          </UiButton>
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="medium"
            full-width
            data-testid="retry-check-button"
            @click="emit('retry')"
          >
            다시 조회하기
          </UiButton>
        </template>

        <template v-else-if="outcome.variant === 'unsupported-blocked'">
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="large"
            full-width
            data-testid="edit-cert-button"
            @click="emit('editCertification')"
          >
            인증정보로 돌아가기
          </UiButton>
        </template>

        <template
          v-else-if="outcome.variant === 'mismatch' || outcome.variant === 'recall-restricted'"
        >
          <UiButton
            type="button"
            variant="outlined"
            tone="neutral"
            size="large"
            full-width
            data-testid="edit-cert-button"
            @click="emit('editCertification')"
          >
            인증정보 확인
          </UiButton>
          <div class="wm-cert-result__secondary-row">
            <UiButton
              type="button"
              variant="text"
              tone="neutral"
              size="medium"
              data-testid="edit-details-button"
              @click="emit('editDetails')"
            >
              주요정보 수정
            </UiButton>
            <UiButton
              type="button"
              variant="text"
              tone="neutral"
              size="medium"
              data-testid="retry-check-button"
              @click="emit('retry')"
            >
              다시 조회하기
            </UiButton>
          </div>
        </template>

        <template v-else>
          <div class="wm-cert-result__secondary-row">
            <UiButton
              type="button"
              variant="text"
              tone="neutral"
              size="medium"
              data-testid="edit-details-button"
              @click="emit('editDetails')"
            >
              주요정보 수정 후 재조회
            </UiButton>
            <UiButton
              type="button"
              variant="text"
              tone="neutral"
              size="medium"
              data-testid="edit-cert-button"
              @click="emit('editCertification')"
            >
              인증정보 수정
            </UiButton>
            <UiButton
              type="button"
              variant="text"
              tone="neutral"
              size="medium"
              data-testid="retry-check-button"
              @click="emit('retry')"
            >
              다시 조회하기
            </UiButton>
          </div>
        </template>
      </div>

      <!-- 1. 판매자 입력값 -->
      <section class="wm-cert-section" data-testid="check-seller-inputs">
        <h3 class="wm-cert-section__title">입력한 상품</h3>
        <dl class="wm-cert-dl">
          <div class="wm-cert-dl__row">
            <dt>품목</dt>
            <dd>{{ selectedCategoryLabel || '미선택' }}</dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt>상품명</dt>
            <dd>{{ sellerInputs.name || '미입력' }}</dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt>인증 유형</dt>
            <dd>{{ formatCertificationTypeLabel(sellerInputs.certificationType) }}</dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt>인증번호</dt>
            <dd>{{ sellerInputs.certificationNumber || '미입력' }}</dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt>모델명</dt>
            <dd>{{ sellerInputs.modelName || '미입력' }}</dd>
          </div>
          <div v-if="sellerInputs.derivativeModel" class="wm-cert-dl__row">
            <dt>파생모델</dt>
            <dd>{{ sellerInputs.derivativeModel }}</dd>
          </div>
          <div class="wm-cert-dl__row">
            <dt>제조사</dt>
            <dd>{{ sellerInputs.manufacturer || '미입력' }}</dd>
          </div>
        </dl>
      </section>

      <!-- 2. 공식 인증 조회 결과 -->
      <section v-if="certCheck" class="wm-cert-section" data-testid="check-cert-section">
        <div class="wm-cert-section__head">
          <h3 class="wm-cert-section__title">인증정보 조회 결과</h3>
          <UiBadge
            :label="formatCheckResultLabel(certCheck.result_status, 'CERTIFICATION')"
            :tone="
              getResultBadgeTone(
                certCheck.result_status,
                certCheck.restriction_found,
                'CERTIFICATION',
              )
            "
            size="small"
            data-testid="check-cert-status-badge"
          />
        </div>

        <div class="wm-cert-badges">
          <UiBadge
            :label="formatMatchStatusLabel(certCheck.match_status)"
            :tone="certCheck.match_status === 'MATCH' ? 'positive' : 'neutral'"
            variant="outlined"
            size="small"
            data-testid="check-cert-match-badge"
          />
          <UiBadge
            :label="formatRestrictionLabel(certCheck.restriction_found)"
            :tone="getRestrictionTone(certCheck.restriction_found)"
            variant="soft"
            size="small"
            data-testid="check-cert-restriction-badge"
          />
        </div>

        <div class="wm-cert-meta">
          <p class="wm-cert-meta__line">
            출처: {{ certCheck.source?.display_name || DEFAULT_CERT_SOURCE_NAME }}
          </p>
          <p class="wm-cert-meta__line">조회일: {{ formatCheckDate(certCheck.checked_at) }}</p>
        </div>

        <div
          v-if="certCheck.official_records.length > 0"
          class="wm-cert-records"
          data-testid="check-cert-official-records"
        >
          <article
            v-for="(record, idx) in certCheck.official_records"
            :key="record.record_id || `${record.certification_number}-${idx}`"
            class="wm-cert-record"
          >
            <p class="wm-cert-record__heading">공식 인증 기록</p>
            <dl class="wm-cert-dl">
              <div v-if="record.certification_number" class="wm-cert-dl__row">
                <dt>공식 인증번호</dt>
                <dd>{{ record.certification_number }}</dd>
              </div>
              <div
                v-if="record.certification_status || record.certification_status_raw"
                class="wm-cert-dl__row"
              >
                <dt>인증 상태</dt>
                <dd>
                  {{
                    formatCertificationStatusLabel(
                      record.certification_status,
                      record.certification_status_raw,
                    )
                  }}
                </dd>
              </div>
              <div v-if="record.certification_division" class="wm-cert-dl__row">
                <dt>공식 구분</dt>
                <dd>{{ record.certification_division }}</dd>
              </div>
              <div v-if="record.product_name" class="wm-cert-dl__row">
                <dt>공식 제품명</dt>
                <dd>{{ record.product_name }}</dd>
              </div>
              <div v-if="record.model_name" class="wm-cert-dl__row">
                <dt>공식 모델명</dt>
                <dd>{{ record.model_name }}</dd>
              </div>
              <div
                v-if="record.derivation_models && record.derivation_models.length > 0"
                class="wm-cert-dl__row"
              >
                <dt>파생모델</dt>
                <dd>{{ record.derivation_models.join(', ') }}</dd>
              </div>
              <div v-if="record.manufacturer" class="wm-cert-dl__row">
                <dt>공식 제조사</dt>
                <dd>{{ record.manufacturer }}</dd>
              </div>
              <div v-if="record.certification_organ" class="wm-cert-dl__row">
                <dt>인증기관</dt>
                <dd>{{ record.certification_organ }}</dd>
              </div>
              <div v-if="record.certified_on" class="wm-cert-dl__row">
                <dt>인증일자</dt>
                <dd>{{ formatCheckDate(record.certified_on) }}</dd>
              </div>
            </dl>
          </article>
        </div>

        <div
          v-if="certCheck.differences.length > 0"
          class="wm-cert-diffs"
          data-testid="check-cert-differences"
        >
          <h4 class="wm-cert-subtitle">입력값과 공식 기록 차이</h4>
          <ul class="wm-cert-diff-list">
            <li
              v-for="(diff, idx) in certCheck.differences"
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
      </section>

      <!-- 3. 국내·국외 리콜 조회 결과 -->
      <section v-if="recallCheck" class="wm-cert-section" data-testid="check-recall-section">
        <div class="wm-cert-section__head">
          <h3 class="wm-cert-section__title">국내·국외 리콜 조회 결과</h3>
          <UiBadge
            :label="formatCheckResultLabel(recallCheck.result_status, 'RECALL')"
            :tone="
              getResultBadgeTone(recallCheck.result_status, recallCheck.restriction_found, 'RECALL')
            "
            size="small"
            data-testid="check-recall-status-badge"
          />
        </div>

        <div class="wm-cert-badges">
          <UiBadge
            :label="formatRecallMatchLabel(recallCheck.match_status)"
            :tone="recallCheck.restriction_found === true ? 'error' : 'neutral'"
            variant="outlined"
            size="small"
          />
          <UiBadge
            :label="formatRestrictionLabel(recallCheck.restriction_found)"
            :tone="getRestrictionTone(recallCheck.restriction_found)"
            variant="soft"
            size="small"
            data-testid="check-recall-restriction-badge"
          />
        </div>

        <p class="wm-cert-meta__line">종합 조회일: {{ formatCheckDate(recallCheck.checked_at) }}</p>

        <!-- 국내 리콜 -->
        <article class="wm-recall-scope" data-testid="check-recall-domestic">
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
              data-testid="check-recall-domestic-badge"
            />
          </div>

          <template v-if="recallCheck.domestic">
            <p class="wm-cert-meta__line">
              출처:
              {{ recallCheck.domestic.source?.display_name || DEFAULT_DOMESTIC_RECALL_SOURCE_NAME }}
            </p>
            <p class="wm-cert-meta__line">
              조회일: {{ formatCheckDate(recallCheck.domestic.checked_at) }} ·
              {{ formatRestrictionLabel(recallCheck.domestic.restriction_found) }}
            </p>
            <p class="wm-recall-scope__desc">
              {{ getRecallScopeDescription(recallCheck.domestic, '국내 리콜') }}
            </p>

            <ul
              v-if="recallCheck.domestic.official_records.length > 0"
              class="wm-recall-records"
              data-testid="check-recall-domestic-records"
            >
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
                  공식 모델명: {{ record.model_name_raw }}
                </p>
                <p v-if="record.published_on" class="wm-recall-record__meta">
                  공표일: {{ formatCheckDate(record.published_on) }}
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
          <p v-else class="wm-recall-scope__desc">국내 리콜 조회 정보가 없어요.</p>
        </article>

        <!-- 국외 리콜 -->
        <article class="wm-recall-scope" data-testid="check-recall-foreign">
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
              data-testid="check-recall-foreign-badge"
            />
          </div>

          <template v-if="recallCheck.foreign">
            <p class="wm-cert-meta__line">
              출처:
              {{ recallCheck.foreign.source?.display_name || DEFAULT_FOREIGN_RECALL_SOURCE_NAME }}
            </p>
            <p class="wm-cert-meta__line">
              조회일: {{ formatCheckDate(recallCheck.foreign.checked_at) }} ·
              {{ formatRestrictionLabel(recallCheck.foreign.restriction_found) }}
            </p>
            <p class="wm-recall-scope__desc">
              {{ getRecallScopeDescription(recallCheck.foreign, '국외 리콜') }}
            </p>

            <ul
              v-if="recallCheck.foreign.official_records.length > 0"
              class="wm-recall-records"
              data-testid="check-recall-foreign-records"
            >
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
                  공식 모델명: {{ record.model_name_raw }}
                </p>
                <p v-if="record.published_on" class="wm-recall-record__meta">
                  공표일: {{ formatCheckDate(record.published_on) }}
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
          <p v-else class="wm-recall-scope__desc">국외 리콜 조회 정보가 없어요.</p>
        </article>
      </section>

      <!-- 4. 안내 사항 -->
      <section class="wm-cert-guidance" data-testid="check-guidance-section">
        <h3 class="wm-cert-section__title">조회 안내</h3>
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
.wm-cert-result {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-4);
}

.wm-cert-result__header {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-result__headline {
  margin: 0;
  font-size: var(--wm-text-h2-size);
  line-height: var(--wm-text-h2-line);
  font-weight: 700;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cert-result__subline {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cert-result__alert {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-result__alert--positive {
  border-color: var(--wm-color-positive);
  background-color: var(--wm-color-soft);
}

.wm-cert-result__alert--error {
  border-color: var(--wm-color-error);
  background-color: var(--wm-color-error-surface);
}

.wm-cert-result__alert--info {
  border-color: var(--wm-color-info);
  background-color: var(--wm-color-soft);
}

.wm-cert-result__alert--neutral {
  border-color: var(--wm-color-line);
  background-color: var(--wm-color-soft);
}

.wm-cert-result__alert-title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-result__alert-desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cert-result__actions {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-result__secondary-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-cert-section {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-3);
  padding-top: var(--wm-space-4);
  border-top: 1px solid var(--wm-color-line);
}

.wm-cert-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--wm-space-2);
  flex-wrap: wrap;
}

.wm-cert-section__title {
  margin: 0;
  font-size: var(--wm-text-body-size);
  line-height: var(--wm-text-body-line);
  font-weight: 700;
  color: var(--wm-color-ink);
}

.wm-cert-subtitle {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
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
  grid-template-columns: 92px minmax(0, 1fr);
  gap: var(--wm-space-3);
  align-items: start;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
}

.wm-cert-dl__row dt {
  color: var(--wm-color-sub);
}

.wm-cert-dl__row dd {
  margin: 0;
  color: var(--wm-color-ink);
  word-break: break-word;
}

.wm-cert-badges {
  display: flex;
  flex-wrap: wrap;
  gap: var(--wm-space-2);
}

.wm-cert-meta {
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-1);
}

.wm-cert-meta__line {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}

.wm-cert-records,
.wm-recall-records {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-record {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
  background-color: var(--wm-color-soft);
  display: flex;
  flex-direction: column;
  gap: var(--wm-space-2);
}

.wm-cert-record__heading {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  font-weight: 700;
  color: var(--wm-color-sub);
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
  border-radius: var(--wm-radius-sm);
  border: 1px solid var(--wm-color-line);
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
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  color: var(--wm-color-ink);
  word-break: keep-all;
}

.wm-cert-diff-item__values {
  margin: 0;
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: break-word;
}

.wm-recall-scope {
  padding: var(--wm-card-padding);
  border-radius: var(--wm-radius-card);
  border: 1px solid var(--wm-color-line);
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

.wm-recall-scope__desc {
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  word-break: keep-all;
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
  margin: 0;
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  color: var(--wm-color-ink);
  white-space: pre-line;
  word-break: keep-all;
}

.wm-recall-record__link {
  color: var(--wm-color-action);
  font-size: var(--wm-text-label-size);
  font-weight: 600;
  text-decoration: underline;
  align-self: flex-start;
}

.wm-cert-guidance {
  padding-top: var(--wm-space-4);
  border-top: 1px solid var(--wm-color-line);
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
  font-size: var(--wm-text-caption-size);
  line-height: var(--wm-text-caption-line);
  color: var(--wm-color-sub);
  word-break: keep-all;
}
</style>
