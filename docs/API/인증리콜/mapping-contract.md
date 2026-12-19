# 공식 인증·국내외 리콜 응답 매핑 계약 (`#79`)

- **확인일**: 2026-12-19
- **대상 API ID**:
  - 외부 API: `SAFETY-01` (KC 인증 상세 조회), `SAFETY-02` (국내 리콜 조회), `SAFETY-03` (국외 리콜 조회)
  - 내부 API: `PRODUCT-02` (`POST /api/v1/seller/product-checks`), `PUBLIC-05` (`GET /api/v1/sales/{sale_id}/certification`)
- **원문 근거**:
  - [Open_API_사용설명서_v2.1.pdf](Open_API_사용설명서_v2.1.pdf) (국가기술표준원 SafetyKorea v2.1, 2026-10-16)
  - [KC 인증 상세 조회.pdf](KC%20%EC%9D%B8%EC%A6%9D%20%EC%83%81%EC%84%B8%20%EC%A1%B0%ED%9A%8C.pdf) (`SAFETY-01`), [국내 리콜 조회.pdf](%EA%B5%AD%EB%82%B4%20%EB%A6%AC%EC%BD%9C%20%EC%A1%B0%ED%9A%8C.pdf) (`SAFETY-02`), [국외 리콜 조회.pdf](%EA%B5%AD%EC%99%B8%20%EB%A6%AC%EC%BD%9C%20%EC%A1%B0%ED%9A%8C.pdf) (`SAFETY-03`)
  - `docs/기능명세서.pdf` F-14~F-16, `docs/데이터베이스 설계도.pdf` §4.2(`category_certification_types`)·§4.4(`product_checks`)·§5.3·§8.5
  - `docs/API/상품∙판매 관리/상품 인증·리콜 사전 검사.pdf` (`PRODUCT-02`), `docs/API/공개탐색/인증리콜 정보 조회.pdf` (`PUBLIC-05`)

> **시크릿 보호 원칙**: 발급받은 SafetyKorea 서비스 ID(`AuthKey`)는 로컬 `backend/.env` (`SAFETY_KOREA_AUTH_KEY`) 또는 실행 환경변수로만 주입하며, 코드·문서·DB(`product_checks.result_data`)·로그에 절대 기록하지 않는다.

---

## 1. 외부 API 3종 지원·권한·실호출 대조 결과 (2026-12-19)

| API ID | 용도 | 엔드포인트 (`/openapi/api` 기준) | 인증/권한 | 실호출 확인(2026-12-19) |
| --- | --- | --- | --- | --- |
| `SAFETY-01` | KC 인증 상세 조회 | `GET /cert/certificationDetail.json?certNum={인증번호}` | `AuthKey` 헤더 필수 (SafetyKorea 서비스 ID) | HTTP·HTTPS 모두 `200`, 정상(`2000`)·0건(`2004`)·파라미터 오류(`4005`)·키 오류(`4000`) 확인 |
| `SAFETY-02` | 국내 리콜 조회 | `GET /recall/recallList.json?conditionKey={키}&conditionValue={값}` | `AuthKey` 헤더 필수 | 정상(`2000`, 배열)·0건(`2000`, 빈 배열 `[]`)·파라미터 누락(`4005`)·**미허용 `conditionKey` 시 전체 반환** 확인 |
| `SAFETY-03` | 국외 리콜 조회 | `GET /recall/fRecallList.json?conditionKey={키}&conditionValue={값}` | `AuthKey` 헤더 필수 | 정상(`2000`, 배열)·0건(`2004`)·미허용 `conditionKey`(`4005`) 확인 |

- **범위 제외 확인**: KC 인증 목록 조회(`/cert/certificationList.json`), 국내 리콜 상세 조회(`/recall/recallDetail.json`), 해외직구 안전성조사결과(`/recall/overseasList.json`)는 이번 연동 범위에 포함하지 않는다.

### 1.1 실호출로 확정된 프로토콜·응답 특성 (명세와 다른 주의점 포함)

1. **HTTP 상태 코드**:
   - 3개 API 모두 정상(`2000`), 0건(`2004`), 인증키 오류(`4000`), 파라미터 오류(`4005`) 전부 **HTTP `200`**으로 응답한다 (`Content-Type: application/json;charset=UTF-8`).
   - 서버 어댑터는 HTTP 상태 코드만으로 성공을 판정하면 안 되며, 반드시 JSON 본문의 `resultCode`를 검사해야 한다.
   - HTTPS(`https://www.safetykorea.kr/openapi/api/...`) 호출 시에도 정상 응답(`HTTP 200`, `resultCode: "2000"`)을 확인했다.
2. **`resultCode` 타입 및 메시지**:
   - 실응답 3개 API 모두 `resultCode`가 **문자열**(`"2000"`, `"2004"`, `"4000"`, `"4005"`)로 반환되었다. (원문 3.2.1 예시의 숫자 `2000`과 다름 → 파서는 문자열·숫자 모두 문자열로 정규화해 수용한다.)
   - `2004`의 실제 `resultMsg`는 원문 표의 `"No Date"`가 아니라 `"Data not found."`이며, `resultData`는 `null`이다.
   - `4000`의 실제 `resultMsg`는 `"It's invalid Auth Key."`, `4005`는 `"It's invalid Parameters."`, 둘 다 `resultData`는 `null`이다.
   - 로컬 개발 환경에서는 별도 IP 등록 없이 3개 API 모두 정상 호출되었다(`4001 Invalid IP` 미발생). 단, 배포 서버 IP 변경 시 `4001` 발생 가능성은 오류(`ERROR`)로 매핑한다.
3. **0건(`EMPTY`) 응답의 API별 차이 (필수 분기)**:
   - `SAFETY-01` (KC 인증 상세): 없는 `certNum` 조회 → `resultCode: "2004"`, `resultData: null` → **`EMPTY`**
   - `SAFETY-02` (국내 리콜): 없는 `certNum` 조회 → **`resultCode: "2000"`, `resultData: []` (빈 배열)** → **`EMPTY`**
   - `SAFETY-03` (국외 리콜): 없는 `recallModelName` 조회 → `resultCode: "2004"`, `resultData: null` → **`EMPTY`**
   - **정규화 규칙**:
     - `resultCode == "2004"` → 정상 0건(`EMPTY`)
     - `resultCode == "2000"`이면서 `resultData`가 `null` 또는 빈 배열 `[]` → 정상 0건(`EMPTY`)
     - `resultCode`가 `"4000"` / `"4001"` / `"4005"` / `"5000"` / 기타 알 수 없는 코드, 또는 네트워크·타임아웃·JSON 파싱 실패 → **`ERROR`** (장애 재시도 대상은 네트워크·타임아웃·`5000`·5xx로 한정하며, `4000`·`4001`·`4005` 및 정상 0건은 무조건 반복 재시도하지 않음)
4. **`SAFETY-02` 잘못된 `conditionKey` 위험 동작 및 결과 건수 상한**:
   - 실호출에서 `SAFETY-02`에 미허용 `conditionKey=invalidKey&conditionValue=test`를 전달하자 `4005`가 아니라 **`resultCode: "2000"`, 전체 4,331건**이 반환되었다. (원문의 "최대 1,000줄" 설명과 다르게 `SAFETY-02` 4,331건, `SAFETY-03` `"완구"` 검색 3,901건이 실제 반환됨.)
   - 따라서 서버 어댑터는 호출 전 **허용 `conditionKey` 화이트리스트 검증과 `conditionValue` 공백·최소 길이 검증**을 필수로 수행하고, `all` 검색은 사용하지 않는다.
   - 리콜 조회는 구체 식별자 우선으로 수행하며, 동일 API를 여러 기준(예: 국내 리콜 `certNum` → `recallModelName` → 필요 시 `recallProductName`, 국외 리콜 `recallModelName` → `recallProductName`)으로 조회할 경우 `recallUid` / `fRecallUid` 기준으로 중복 제거한다.
5. **명세 표 vs 실응답 필드명·타입 확정**:

| API | 확인 항목 | 명세 표 / 예시 불일치 | 실호출 확정값 |
| --- | --- | --- | --- |
| `SAFETY-01` | `certUid` | 숫자 | `int` (정규화 시 문자열 변환) |
| `SAFETY-01` | `brandName`, `makerName`, `remark` | `null` 또는 문자열 | `null`, `""`(빈 문자열), `"-"` 혼재 → 공백·`"-"`는 `null`로 정규화 |
| `SAFETY-01` | `derivationModels`, `factories`, `certificationImageUrls` | 배열 | 최상위는 `list`(빈 경우 `[]`), `similarCertifications[]` 내부 요소에서는 `null` |
| `SAFETY-02` | 사업자 구분 필드명 | 표: `recallCmpnDivName` / 예시: `recallCmpnyDivName` | **`recallCmpnyDivName`** 확정 |
| `SAFETY-02` | `recallModelCnt` | 숫자 | **`int`** (`0`, `1` 등) |
| `SAFETY-02` | `recallModelName`, `certNum` | 쉼표 구분 문자열 | 문자열 (예: `"(모델명) DYS-061"`처럼 접두어 포함 가능, 쉼표 구분 시 분리·trim) |
| `SAFETY-02` | `recallFiles` | 목록 API 예시 `null` | 목록 API에서 `null` 확인 |
| `SAFETY-03` | URL 필드명 | 표: `recallurl` / 예시: `recallUrl` | **`recallUrl`** 확정 (값 끝에 `\n` 포함 사례 확인 → `trim()` 필수) |
| `SAFETY-03` | `recallModelCnt` | 문자열 예시 | **`str`** (`"1"`) 확인 → 파싱 시 정수 변환 허용 |
| `SAFETY-03` | `accidentCaseDscr` | 표: "소비자 행동요령" / 예시: 사고사례 | 실제 값은 `" "`·`"-"` 등 사고·위해 사례 성격 (`publishActionDscr`가 소비자 조치사항) |
| `SAFETY-03` | `imageUrl` | 쉼표 구분 문자열 | 쉼표 구분 문자열 확인 (URL 내 한글 파일명 포함 가능 → 분리·trim 후 배열화) |

---

## 2. `official_records` · `differences` · `source` 정규화 계약

`PRODUCT-02` (`CheckAssessment.checks[]`), `PUBLIC-05` (`CertificationView.checks[]`), `product_checks.result_data`에서 공통으로 사용하는 정규화 구조를 아래와 같이 정의한다.

### 2.1 `source` (출처 메타데이터)

각 검사 객체(`CERTIFICATION`, `RECALL.domestic`, `RECALL.foreign`)는 외부 원천 출처를 아래 구조로 포함한다.

```json
"source": {
  "provider": "SAFETY_KOREA",
  "api_id": "SAFETY-01",
  "endpoint": "/openapi/api/cert/certificationDetail.json",
  "display_name": "국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세",
  "query_conditions": [
    { "key": "certNum", "value": "CB067R3162-6001" }
  ],
  "external_result_code": "2000"
}
```

- `provider`: 고정 `"SAFETY_KOREA"`
- `api_id`: `"SAFETY-01"` | `"SAFETY-02"` | `"SAFETY-03"`
- `display_name`:
  - `SAFETY-01`: `"국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세"`
  - `SAFETY-02`: `"국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜"`
  - `SAFETY-03`: `"국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜"`
- `query_conditions`: 실제 호출에 사용한 검색 조건 배열 (`AuthKey`는 절대 포함 금지)
- `external_result_code`: 외부 응답 `resultCode` 문자열 (`"2000"`, `"2004"`, `"4000"` 등; 네트워크 오류 시 `null`)
- 공개 API(`PUBLIC-05`)에서는 최소 `provider`, `api_id`, `display_name`을 노출하며 내부 디버그 정보·인증키는 노출하지 않는다.

### 2.2 `official_records` 정규화 스키마

#### (1) `CERTIFICATION` (`SAFETY-01` → `official_records[]`)
`SAFETY-01`은 단일 객체(`resultData`)를 반환하므로 정상 1건이면 길이 1 배열, 정상 0건(`2004`)·오류·미지원이면 `[]`다.

| 정규화 필드 | 타입 | 원문 필드 (`SAFETY-01`) | 정규화 규칙 |
| --- | --- | --- | --- |
| `record_id` | `string` | `certUid` | 문자열 변환 (`String.valueOf(certUid)`) |
| `certification_number` | `string` | `certNum` | `trim()` |
| `first_certification_number` | `string \| null` | `firstCertNum` | 공백/`"-"` → `null` |
| `certification_division` | `string \| null` | `certDiv` | `trim()` |
| `certification_status_raw` | `string` | `certState` | 원문 상태값 그대로 보존 (예: `"적합"`, `"기간만료"`, `"안전인증취소"`, `"안전확인신고 효력상실"`) |
| `certification_status` | `string` | `certState` 매핑 | `"VALID"` (`적합`) / `"INVALID"` (취소·효력상실·사용금지·기간만료·반납 등) / `"UNKNOWN"` (미정의 상태값) |
| `certification_organ` | `string \| null` | `certOrganName` | `trim()` |
| `certified_on` | `string \| null` | `certDate` | `yyyyMMdd` → `yyyy-MM-dd` (형식 불일치 시 원문 보존) |
| `registered_on` | `string \| null` | `signDate` | `yyyyMMdd` → `yyyy-MM-dd` |
| `product_name` | `string \| null` | `productName` | 공백/`"-"` → `null` |
| `brand_name` | `string \| null` | `brandName` | 공백/`"-"` → `null` |
| `model_name` | `string \| null` | `modelName` | 공백/`"-"` → `null` |
| `derivation_models` | `string[]` | `derivationModels` | `null` → `[]`, 각 항목 `trim()` 및 빈 값 제거 |
| `category_name` | `string \| null` | `categoryName` | 공백/`"-"` → `null` |
| `import_division` | `string \| null` | `importDiv` | `"수입"` / `"제조"` 등 |
| `manufacturer` | `string \| null` | `makerName` | 공백/`"-"` → `null` (없으면 `factories[0].makerName` 보조 참조 가능하되 원문 우선) |
| `manufacturer_country` | `string \| null` | `makerCntryName` | 공백/`"-"` → `null` |
| `importer` | `string \| null` | `importerName` | 공백/`"-"` → `null` |
| `image_urls` | `string[]` | `certificationImageUrls` | `null` → `[]`, 각 URL `trim()` |

#### (2) `RECALL.domestic` (`SAFETY-02` → `domestic.official_records[]`)
정상 0건(`resultData: []`)·오류·미지원이면 `[]`다. 복수 검색 조건 호출 시 `record_id`(`recallUid`) 기준 중복 제거한다.

| 정규화 필드 | 타입 | 원문 필드 (`SAFETY-02`) | 정규화 규칙 |
| --- | --- | --- | --- |
| `record_id` | `string` | `recallUid` | `trim()` (중복 제거 키) |
| `scope` | `string` | 고정값 | `"DOMESTIC"` |
| `product_name` | `string \| null` | `recallProductName` | 공백/`"-"` → `null` |
| `brand_name` | `string \| null` | `recallBrandName` | 공백/`"-"` → `null` |
| `model_names` | `string[]` | `recallModelName` | 쉼표(`,`) 분리 후 각 항목 `trim()`, 빈 값 제거. 원문 문자열은 `model_name_raw`에 보존 |
| `model_name_raw` | `string \| null` | `recallModelName` | 원문 보존 (예: `"(모델명) DYS-061"`) |
| `certification_numbers` | `string[]` | `certNum` | 쉼표(`,`) 분리 후 `trim()`, `"공급자적합성"`·`"-"`·`"없음"` 등 비인증번호 문구 구분 |
| `category_name` | `string \| null` | `categoryName` / `productItemName` | `categoryName` 우선, 없으면 `productItemName` |
| `recall_type` | `string \| null` | `recallTypeName` | 예: `"명령에따른리콜"`, `"자발적리콜"`, `"권고에따른리콜"` |
| `recall_means` | `string \| null` | `recallMeans` | 공백/`"-"` → `null` |
| `company_division` | `string \| null` | `recallCmpnyDivName` | 실응답 키 `recallCmpnyDivName` 사용 |
| `company_name` | `string \| null` | `recallCmpnyName` | 공백/`"-"` → `null` |
| `manufacturer` | `string \| null` | `makerName` | 공백/`"-"` → `null` |
| `making_country` | `string \| null` | `makingCntryName` | 공백/`"-"` → `null` |
| `published_on` | `string \| null` | `publishDate` | `yyyyMMdd` → `yyyy-MM-dd` |
| `hazard_summary` | `string \| null` | `harmDscr` | `\r\n` → `\n` 정규화 후 `trim()` |
| `accident_info` | `string \| null` | `accidentCaseDscr` | `\r\n` → `\n` 정규화 후 `trim()` |
| `consumer_action` | `string \| null` | `publishActionDscr` | `\r\n` → `\n` 정규화 후 `trim()` |

#### (3) `RECALL.foreign` (`SAFETY-03` → `foreign.official_records[]`)
정상 0건(`2004`)·오류·미지원이면 `[]`다. 복수 검색 조건 호출 시 `record_id`(`fRecallUid`) 기준 중복 제거한다.

| 정규화 필드 | 타입 | 원문 필드 (`SAFETY-03`) | 정규화 규칙 |
| --- | --- | --- | --- |
| `record_id` | `string` | `fRecallUid` | `trim()` (중복 제거 키) |
| `scope` | `string` | 고정값 | `"FOREIGN"` |
| `product_name` | `string \| null` | `recallProductName` | 공백/`"-"` → `null` |
| `brand_name` | `string \| null` | `recallBrandName` | 공백/`"-"` → `null` |
| `model_names` | `string[]` | `recallModelName` | 쉼표(`,`) 분리·`trim()` |
| `model_name_raw` | `string \| null` | `recallModelName` | 원문 보존 |
| `manufacturer` | `string \| null` | `makerName` | 공백/`"-"`/`"회사정보없음"` → `null` |
| `making_country` | `string \| null` | `makingCntryName` | 공백/`"-"` → `null` |
| `recall_type` | `string \| null` | `recallTypeName` | `trim()` |
| `recall_means` | `string \| null` | `recallMeans` | `trim()` |
| `published_country` | `string \| null` | `recallPblshCntryName` | `trim()` |
| `published_organ` | `string \| null` | `recallPblshOrgnName` | `trim()` |
| `published_on` | `string \| null` | `publishDate` | `yyyyMMdd` → `yyyy-MM-dd` |
| `registered_on` | `string \| null` | `signDttm` | `yyyyMMdd` → `yyyy-MM-dd` |
| `hazard_summary` | `string \| null` | `violateDscr` | `\r\n` → `\n` 정규화 후 `trim()` |
| `accident_info` | `string \| null` | `accidentCaseDscr` | 공백/`"-"` → `null` |
| `consumer_action` | `string \| null` | `publishActionDscr` | `\r\n` → `\n` 정규화 후 `trim()` |
| `product_description` | `string \| null` | `recallProductDscr` | `\r\n` → `\n` 정규화 후 `trim()` |
| `reference_url` | `string \| null` | `recallUrl` | 실응답 키 `recallUrl` 사용, `trim()` 필수 (끝 개행 제거) |
| `image_urls` | `string[]` | `imageUrl` | 쉼표(`,`) 분리 후 `trim()`, 빈 값 제거 |

### 2.3 `differences` 정규화 스키마

판매자 입력값과 공식 기록을 비교한 차이 목록이다. 정상 0건 또는 차이 없음이면 `[]`다.

```json
{
  "field": "manufacturer",
  "severity": "MINOR",
  "blocking": false,
  "seller_value": "꼬물완구",
  "official_value": "(주)꼬물완구",
  "reason_code": "MANUFACTURER_DIFF",
  "message": "입력한 제조사명과 공식 인증 기록의 제조사명이 다릅니다."
}
```

| 필드 | 허용값 / 규칙 |
| --- | --- |
| `field` | `"model_name"` \| `"derivation_model"` \| `"certification_status"` \| `"certification_division"` \| `"manufacturer"` \| `"category_name"` \| `"product_name"` |
| `severity` | `"BLOCKING"` (등록·수정 차단) \| `"MINOR"` (표시하되 단독 차단 안 함) |
| `blocking` | `boolean` (`severity == "BLOCKING"`이면 `true`, `"MINOR"`이면 `false`) |
| `seller_value` | `string \| null` |
| `official_value` | `string \| null` |
| `reason_code` | `MODEL_MISMATCH`, `MODEL_INDETERMINATE`, `CERT_STATE_INVALID`, `CERT_DIV_MISMATCH`, `MANUFACTURER_DIFF`, `CATEGORY_DIFF` |
| `message` | 화면 표시용 한국어 안내 문구 |

---

## 3. 대조·판정 및 `certState` 처리 규칙

1. **인증 상태 (`certState`) 판정**:
   - `certState == "적합"` → `certification_status = "VALID"`, `restriction_found = false` (모델 대조·리콜 등 나머지 조건 통과 시 등록 가능).
   - 원문 설계서 3.2.1의 비적합 상태(`안전인증취소`, `안전확인신고 효력상실`, `안전인증표시 사용금지 2개월`, `안전인증표시 사용금지 4개월`, `안전확인신고표시 사용금지 2개월`, `개선명령`, `반납`, `청문실시`, `기간만료`) 및 미정의 상태 → `certification_status = "INVALID"` (또는 `"UNKNOWN"`), `restriction_found = true`, **`BLOCKING`으로 등록·수정 차단**.
   - *(미정 사항)*: `개선명령`·`청문실시`·`기간만료` 중 향후 별도 완화 정책이 필요한지는 정책 확정 전까지 모두 차단(보수적 기본값)으로 둔다.
2. **모델·파생모델 대조 (`match_status`)**:
   - DB 허용값 `MATCH` / `MISMATCH` / `INDETERMINATE` / `NOT_APPLICABLE`만 사용한다 (`NO_MATCH` 금지).
   - 비교 시 앞뒤 공백 제거, 연속 공백 단일화, 대소문자 무시(ASCII), 국내 리콜의 `"(모델명) "` 접두어 제거 등 최소 정규화를 적용하되 임의 부분문자열 일치로 `MATCH` 판정하지 않는다.
   - 판매자 입력 `model_name` 또는 `derivation_model`이 공식 `modelName` 또는 `derivationModels[]`와 일치하면 `MATCH`, 불일치하면 `MISMATCH`(차단), 공식 모델명이 비어 있거나 판정 불가하면 `INDETERMINATE`(`match_required=TRUE` 유형은 차단).
3. **경미 차이 (`MINOR`)**:
   - 모델·파생모델이 `MATCH`이고 `certState == "적합"`이며 리콜 제한이 없는 경우, 제조사(`manufacturer`)·분류(`category_name`)의 경미한 차이는 `differences[]`에 `severity: "MINOR", blocking: false`로 기록·표시하되 그 차이만으로 등록을 차단하지 않는다.
4. **리콜 종합 판정 (`RECALL`)**:
   - 국내·국외 모두 정상 완료 + 모두 0건 → 각 출처 및 종합 `result_status=EMPTY`, `match_status=NOT_APPLICABLE`, `restriction_found=false` (리콜 조건 통과).
   - 단, **인증 `ERROR`를 리콜 정상 0건으로 상쇄하지 않는다.**
   - 어느 한쪽 실패·미실행 → 종합 `ERROR`, `restriction_found=null`, `registration_allowed=false`.
   - 실패·미실행 없이 미지원 존재 → 종합 `UNSUPPORTED`, `restriction_found=null`, `registration_allowed=false`.
   - 후보 존재(`SUCCESS`) 시 대상 제품 대조로 `restriction_found`를 판정한다: 해당 제품으로 확인되면 `true`(차단), 모든 후보가 명백히 다른 제품임을 확인하면 `false`, 판정 불가면 `null`(차단).

---

## 4. 품목별 검증 현황 및 미지원/0건 허용 근거 (`category_certification_types`)

`데이터베이스 설계도.pdf` §4.2의 20개 어린이용 품목 초안을 기준으로, 2026-12-19 `SAFETY-01` 실호출로 **20개 전 품목**의 실제 응답을 대조했다.

> **구현 주의 (`certNum` 접두어 단정 금지)**: 실호출 결과 `자전거`(`B403W042-7001`), `보호장구·안전모`(`B241R088-5002B`), `스포츠용 구명복`(`B025B0487-5001A`)은 인증번호 접두어가 `CB`가 아닌 `B`이면서도 `certDiv`가 `어린이제품 특별법 대상>안전확인 대상`으로 반환된다. 따라서 인증 유형 일치 검증은 `certNum` 접두어가 아니라 **`certDiv`의 `안전인증` / `안전확인` 구분**을 기준으로 수행해야 한다.

### 4.1 20개 품목 검증 표 (확인일: 2026-12-19)

| 품목 | 초안 `certification_type` | 실호출 검증 상태 | 확인된 실제 응답 근거 (`SAFETY-01`) | `lookup_supported` 권장 |
| --- | --- | --- | --- | --- |
| 카시트 | `SAFETY_CERTIFICATION` | **검증 완료** | `CA031H001-6002` (`어린이제품 특별법 대상>안전인증 대상`, `어린이>자동차용 어린이 보호장치`, `적합`) | `TRUE` |
| 유모차 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB132R070-4001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>유모차`) | `TRUE` |
| 유아용 캐리어 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB164R014-6001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>유아용 캐리어`, `적합`) | `TRUE` |
| 유아 의자 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB081R120-8001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>유아용 의자`) | `TRUE` |
| 유아 침대 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB142R037-4001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>유아용 침대`) | `TRUE` |
| 이층침대 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB052A002-6002` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>아동용 이단침대`, `적합`) | `TRUE` |
| 보행기 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB121H001-2002` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>보행기`, `적합`) | `TRUE` |
| 유아용 섬유제품 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB014A607-2001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>유아용 섬유제품`, `적합`) | `TRUE` |
| 합성수지제 어린이용품 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB021T058-6001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>합성수지제 어린이제품`, `적합`) | `TRUE` |
| 온열팩 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB155R0005-26001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>어린이용 온열팩 (주머니난로 포함)`, `적합`) | `TRUE` |
| 완구 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB067R3162-6001` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>완구`, `적합`, 국내 리콜 `10023330` 연동 확인) | `TRUE` |
| 어린이 놀이기구 | `SAFETY_CERTIFICATION` | **검증 완료** | `CA021H068-6084` (`어린이제품 특별법 대상>안전인증 대상`, `어린이>어린이 놀이기구`, `적합`) | `TRUE` |
| 비비탄총 | `SAFETY_CERTIFICATION` | **검증 완료 (전안법 분류 확인)** | `A091H010-9001` (`전기용품 및 생활용품 안전관리법 대상>안전인증대상 생활용품`, `생활용품>비비탄 총>청소년용 비비탄 총`, `적합`). SafetyKorea 데이터상 비비탄총은 어린이제품 특별법이 아닌 전안법 안전인증대상 생활용품으로 등록됨 | `TRUE` (`certDiv` 안전인증 허용) |
| 삼륜차 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB073R10004-6007` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>유아용 삼륜차`, `적합`) | `TRUE` |
| 자전거 | `SAFETY_CONFIRMATION` | **검증 완료** | `B403W042-7001` (`어린이제품 특별법 대상>안전확인 대상`, `이륜자전거`) | `TRUE` |
| 스케이트보드 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB041H001-1001r` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>어린이용 스케이트보드`, `적합`) | `TRUE` |
| 보호장구·안전모 | `SAFETY_CONFIRMATION` | **검증 완료** | `B241R088-5002B` (`어린이제품 특별법 대상>안전확인 대상`, `롤러스포츠보호장구`) | `TRUE` |
| 물놀이기구 | `SAFETY_CERTIFICATION` | **검증 완료** | `CA011R126-6002` (`어린이제품 특별법 대상>안전인증 대상`, `어린이>어린이용 물놀이기구`, `적합`) | `TRUE` |
| 스포츠용 구명복 | `SAFETY_CONFIRMATION` | **검증 완료** | `B025B0487-5001A` (`어린이제품 특별법 대상>안전확인 대상`, `스포츠용 구명복(부력 보조복)`, `적합`) | `TRUE` |
| 학용품 | `SAFETY_CONFIRMATION` | **검증 완료** | `CB114R245-2001A` (`어린이제품 특별법 대상>안전확인 대상`, `어린이>학용품`, `적합`) | `TRUE` |

### 4.2 미지원(`allow_unsupported`) · 정상 0건(`allow_cert_empty`) 허용 근거

- **현재 기준**: 20개 품목 모두 `allow_cert_empty = FALSE`, `allow_unsupported = FALSE` 유지.
- **근거**:
  - `기능명세서.pdf` F-14 및 `데이터베이스 설계도.pdf` §4.2·§5.3에 따라, 인증 정상 0건(`EMPTY`)이나 미지원(`UNSUPPORTED`)은 품목 정책에서 명시적으로 예외 허용이 확정되고 관련 입력·리콜 조건을 모두 충족할 때만 등록할 수 있다.
  - 아직 특정 품목에 대한 예외 허용 결정이 확정되지 않았으므로, 미검증 조합이나 예외 미확정 품목은 `FALSE`(차단)로 유지하며 모의 성공 결과로 우회하지 않는다.
  - 추후 예외 허용 품목이 확정되면 `docs/decisions.md`에 기록하고 해당 품목의 `category_certification_types` seed와 이 문서를 함께 갱신한다.

---

## 5. 실호출 · 테스트 응답 · 고정 대역(Stub) 구분 원칙

| 구분 | 용도 | 허용 범위 | 금지 사항 |
| --- | --- | --- | --- |
| **실호출 (Live)** | 계약 확인(`#79`), 스테이징/통합 검증(`#162`) | `SAFETY_KOREA_AUTH_KEY` 환경변수 주입 후 실제 `safetykorea.kr` 호출 | 키 값을 코드·문서·로그·DB에 저장 |
| **테스트 응답 (Recorded Fixture)** | 백엔드 단위/통합 테스트(`#98`, `#103` 등) | 실호출 구조와 동일한 JSON 픽스처로 정상·0건(`2004`/`2000+[]`)·`4000`·`4005`·부분 장애·재시도 검증 | 픽스처 통과를 "실호출 검증 완료"로 표기 |
| **고정 대역 (Stub / Mock)** | 키 없는 로컬 UI 개발·오프라인 시연 | 명시적으로 `stub` 프로필에서만 사용하며, 화면/문서에 모의 데이터임을 구분 | 모의 기록을 공식 인증 완료 결과나 품목 검증 완료 근거로 기록 |

---

## 6. 검증 기록 및 미해결·미정 사항

### 6.1 실행한 실호출 대조 (2026-12-19, macOS 로컬 환경)
- `SAFETY-01` 정상(20개 어린이용 품목 전 조합 포함, HTTP/HTTPS 모두 `200` / `"2000"`), 0건(`NONEXISTENT-999999` → `2004`), 파라미터 누락(`4005`), 잘못된 키(`4000`) 확인 완료.
- `SAFETY-02` 정상(`recallProductName=완구` 664건, `certNum=CB067R3162-6001` 1건), 0건(`certNum=NONEXISTENT-999999` → `2000` + `[]`), 파라미터 누락(`4005`), 미허용 `conditionKey` 전체 반환(4,331건) 확인 완료.
- `SAFETY-03` 정상(`fRecallUid=42` 1건, `recallProductName=완구` 3,901건), 0건(`recallModelName=NONEXISTENT-MODEL-999999` → `2004`), 미허용 `conditionKey=certNum`(`4005`) 확인 완료.
- **미실행 항목**:
  - `4001 Invalid IP` 및 `5000 Internal Server Error` 실호출 재현: 외부 제공기관 제어 불가로 미실행(단위 테스트 픽스처로 검증 예정).
  - 부분 장애(예: 인증 성공 + 국내 리콜 타임아웃 + 국외 리콜 정상 0건) 통합 실행: 서버 어댑터 구현 이슈(`#98`)에서 테스트로 검증 예정.

### 6.2 후속 확인 사항 (운영·정책 선택)
1. **운영/스테이징 서버 고정 IP에서 `4001 Invalid IP` 여부**: 로컬 IP에서는 별도 등록 없이 정상 호출됨을 확인했으며, 배포 환경 구축 후 1회 호출로 동일 여부 확인.
2. **예외 허용 및 `certState` 완화 여부**: 현재 MVP 기본 정책으로 전 품목 `allow_cert_empty=FALSE`·`allow_unsupported=FALSE`, `certState == "적합"` 외 전부 차단을 적용한다. 추후 예외 허용이 필요한 품목이나 완화 상태가 생기면 `docs/decisions.md`에 기록하고 갱신한다.
