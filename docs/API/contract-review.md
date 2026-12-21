# API 계약 누락·잘림 대조

확인일: 2026-12-19 · 대상 이슈: [#74](https://github.com/alswlfl29/Wiggle-Market/issues/74). API PDF와 연결된 Notion 상세·공통 문서, 변환 전 API 원문을 대조했다. 이 문서의 **확인**은 기존 문서에서 근거를 찾았다는 뜻이다. 가상 예시·제안·상충한 내용을 사용자 확정 변경으로 승격하지 않는다. 미정 항목은 아래 질문과 영향 범위까지만 기록한다.

[변환 전 API 원문](https://app.notion.com/p/41b599fcb5db81149e58f1493dbe5c7f)은 잘리지 않은 표를 제공한다. [변환본 안내](https://app.notion.com/p/436599fcb5db8017b039d3c4d2cfff57)는 잘린 필드·중첩 구조의 가상 예시를 구현 계약과 구분한다. 원문과 상세 변환본의 내용이 다른 경우 편집일만으로 우선순위를 정하지 않았다. 원문·변환본은 Notion에서 unverified 상태로 조회됐으며 구현·실호출은 확인하지 않았다.

공통 HTTP·ID/Seq·오류 구조는 [로컬 공통 계약](common-http.md)에 정리했다. 아래 복원은 해당 항목만 보완하며 나머지는 기존 기준 명세를 따른다. PDF 사본을 교체하거나 외부 원문을 자동 동기화하지 않는다.

## META-02

출처: [품목별 등록 정책 조회 PDF](기준정보/품목별%20등록%20정책%20조회.pdf) p.2~4, [상세 원문](https://app.notion.com/p/1a5599fcb5db83d4b2e881052280c613) Response·처리·검증, 변환 전 API 원문 §2.1의 FieldDefinition·RegistrationPolicy 및 §4 META-02.

**확인:** `GET /api/v1/categories/{category_id}/registration-policy`, PUBLIC, `200 RegistrationPolicy`. 구조는 다음과 같다.

| DTO | 확인된 필드·조건 |
| --- | --- |
| FieldDefinition | `field_key`, `label`, `value_type: TEXT/NUMBER/DATE/MONTH/SELECT`, `required: boolean`, `source_field: string 또는 null`, `validation: object`, `display_order: number` |
| validation | 해당 타입의 `max_length/min/max/options/date_precision`만 제공 |
| RegistrationPolicy | `category: 품목`, `product_fields: FieldDefinition[]`, `notice_group_code`, `notice_fields: FieldDefinition[]`, `certification_types: 객체 배열`, `policy_ready: boolean` |
| certification_types의 각 객체 | `certification_type`, `number_required`, `lookup_supported`, `allow_cert_empty`, `allow_unsupported`, `match_required`, `guidance` |

`source_field`를 재사용하고 미완성 정책은 `policy_ready=false`·안내를 반환하며 서버 등록은 별도 차단한다. 오류는 `404 RESOURCE_NOT_FOUND`, `422 CATEGORY_POLICY_INVALID`다. 가상 응답의 certification_types 문자열 배열은 위 객체 배열의 계약 근거로 사용하지 않는다.

**미정·영향:** 인증 객체 각 필드의 타입·nullable·enum 전체, 품목별 실제 값·validation 옵션 구조는 위 행에 모두 정의돼 있지 않다. 해당 seed·등록 검증을 구현하기 전에 필요한 품목 정책을 확인해야 한다. 예시의 인증 유형·max_length=100을 모든 품목의 설정으로 복제하지 않는다.

## PUBLIC-02

출처: [티켓팅 판매 목록 조회 PDF](공개탐색/티켓팅%20판매%20목록%20조회.pdf) p.1~3, [상세 원문](https://app.notion.com/p/48b599fcb5db824fb68f819b426e5ed3) Request·처리·검증, 변환 전 API 원문 §4 PUBLIC-02.

**확인:** `GET /api/v1/sales`, PUBLIC·선택 MEMBER 인증, `200 Page<SaleSummary>`. 잘린 sort는 `STARTS_ASC` 기본, `STARTS_DESC` 허용이다. 시작 시각·ID로 정렬하며 검색·필터는 AND, 지역 필터는 금지다. 변환 전 요청 필드는 `q?`, `category_id?`, `display_status?`, `min_price?`, `max_price?`, `sort?`, `page?`, `size?`이며 display_status는 `SCHEDULED/ON_SALE/SOLD_OUT/ENDED/RESTRICTED`다. 표시 상태 우선순위는 제한→종료→예정→품절→판매 중, 오류는 `400 INVALID_INPUT`이다.

**미정·질문:** 상세 변환본의 URL·표에는 `sales_status`와 `start_date`가 추가됐고 `soon/onSale` 및 예시 `Soon`이 섞여 있다. 이를 원문의 display_status 대신 사용할지, start_date를 어떤 시각·기간 조건에 적용할지 명시한 계약이 없다. 필드명·enum·날짜 필터 의미를 확인해야 하며 별칭·대소문자 변환·날짜 기본값을 임의로 만들지 않는다. **영향:** sort 누락은 복원됐지만 목록 필터 DTO·화면 요청·서버 검증의 최종 정합성은 이 확인이 필요하다.

## FILE-01

출처: [이미지 업로드 PDF](파일/이미지%20업로드.pdf) p.1~2, [상세 원문](https://app.notion.com/p/245599fcb5db829a8df681eb0bd7902f) 처리·검증·Error, 변환 전 API 원문 §2.1 FileRef·§4 FILE-01.

**확인:** `POST /api/v1/files`, 인증 MEMBER/SELLER, multipart의 file 바이너리 1개와 purpose, `201 FileRef`. MEMBER는 `TRADE_IMAGE`, SELLER는 `PRODUCT_GALLERY/PRODUCT_BODY`만 사용한다. 실제 JPEG/PNG·5MB 검사 후 files를 저장하며 **개수·연속 순서는 글/상품 최종 연결 때 검증**한다. 가입 전 업체 파일 업로드는 없다. 업로드 201은 업무 첨부 연결 완료를 뜻하지 않는다.

오류는 `413 FILE_TOO_LARGE`, `415 UNSUPPORTED_MEDIA_TYPE`, `403 FILE_ACCESS_DENIED`, **`503 FILE_STORAGE_UNAVAILABLE`**다. PDF·상세 변환본에 남은 `FILE_STORAGE_UNAVAIL`은 잘린 표기이며 새 코드로 사용하지 않는다.

**DTO 확인·차이:** 원문의 FileRef는 `id`, `purpose`, `mime_type: image/jpeg 또는 image/png`, `byte_size: number`, `content_path: string`이다. 공개 연결 이미지 외에는 [#76 인증 쿠키](common-http.md#브라우저-인증-쿠키와-로그아웃)를 동반한 fetch 후 blob으로 표시한다. 가상 응답에는 `content_url`·`created_at`이 있으나 원문의 키를 대체·추가한다는 명시 계약이 없다. **질문·영향:** content_path/content_url의 최종 키와 created_at 포함 여부를 확인해야 파일·이미지 공통 DTO를 확정할 수 있다. 연결 개수·순서 복원만으로 업무별 전체 첨부 검증 계약을 확정하지 않는다.

## ORDER-01

출처: [주문 생성 PDF](주문∙결제/주문%20생성.pdf) p.2~3·6, [상세 원문](https://app.notion.com/p/1d3599fcb5db8299ba8c0126eb8055e4) 요청 계약·처리·검증·Error, 변환 전 API 원문 §1.2·§7 ORDER-01·§10.4.

**확인:** `POST /api/v1/orders`, MEMBER, 새 생성 `201 OrderResult`·같은 UUID/정규화 입력 `200 현재 OrderResult`, 다른 입력 `409 IDEMPOTENCY_CONFLICT`다. 잘린 과거 `PRODUCT` 오류는 변환 전 원문에서 **`409 PRODUCT_RESTRICTED`**로 확인된다. 이는 과거 주문·확보 통합 계약의 복원이며 현행 ORDER-01에 그대로 재도입하는 근거가 아니다.

상세 변환본·로컬 PDF는 `reservation_id`를 필수로 받고 본인 소유·유효·미사용 확보 건에 배송지·동의를 연결한다. sale_id·quantity가 확보 건과 같아야 하며 확보 시의 expires_at을 승계하고 연장하지 않는다. 판매 기간·재고·회원 한도 오류는 ORDER-10 단계로 이동했다고 명시한다. 변환 전 원문의 주문 시 신규 확보·생성+30분 설명과 구분한다. 실제 요청 금액을 서버 계산 근거로 신뢰하지 않는다.

| 미정·질문 | 대조 결과·영향 |
| --- | --- |
| 금액 오류 상태 | 공통·변환 전 원문은 `422 PAYMENT_AMOUNT_MISMATCH`, 상세 변환본·PDF 변경 후 표는 409다. 최종 HTTP 상태 확인 전 API 오류 매핑·클라이언트 분기를 확정하지 않는다 |
| 확보 건 오류 | 만료·사용됨·비소유·sale_id/quantity 불일치는 실패 조건만 있고 HTTP 상태·코드는 협의 필요로 남아 있다. 조건별 상태·코드·공개 가능한 문맥 확인이 필요하며 기존 STATE_CONFLICT 등의 코드를 임의 배정하지 않는다 |
| 공통 DTO 정합성 | 공통 OrderCreate 전사본은 reservation_id 없는 과거 구조다. ORDER-01/10의 선확보 계약과 맞춰야 하며 확보 ID의 예시 `rsv-901`을 ID 포맷 계약으로 채택하지 않는다 |

이 문서에서는 오류 복원과 차이 기록만 완료한다. 선확보 응답의 신규 제안 필드나 미정 오류를 확정하지 않는다.

## MSG-04

출처: [쪽지 이력 조회 PDF](쪽지/쪽지%20이력%20조회.pdf) p.1~2, [상세 원문](https://app.notion.com/p/93d599fcb5db822aab670136e5f24b62) 요청·응답·처리·검증, 변환 전 API 원문 §2.2 Message·§5 MSG-04·§10.1·§11.4.

**확인:** `GET /api/v1/conversations/{conversation_id}/messages`, 대화 참여 MEMBER, `200`의 data는 아래 5개 필드다. 잘린 마지막 부분은 `last_sequence: Seq`와 객체 닫힘이며 후속 필드를 추가하지 않는다.

| 필드 | 타입·의미 |
| --- | --- |
| items | `Message[]` |
| has_more | boolean, 해당 조회 방향의 후속 존재 |
| next_after_sequence | `Seq 또는 null`, 실제 반환 경계 |
| next_before_sequence | `Seq 또는 null`, 실제 반환 경계 |
| last_sequence | `Seq`, 서버의 관측 최대값, 다음 커서 대용 아님 |

Message는 `id`, `conversation_id`, `kind: USER/SYSTEM`, `sender: {id,nickname} 또는 null`, `sequence_no: Seq`, `body: string 1~65536`, `system_event: RESERVED/CANCELLED/COMPLETED 또는 null`, `created_at`이다. client_request_id는 본인 발신 메시지에만 반환한다. 가상 USER 응답에서 빠진 system_event를 전체 DTO의 삭제 근거로 삼지 않는다.

after_sequence는 Seq, before_sequence는 양의 Seq이며 동시 지정 금지, limit은 1~100·기본 50이다. after는 초과 순번 오름차순, before는 작은 순번 중 최근 limit개를 오름차순, 둘 다 없으면 최신 limit개를 오름차순 반환한다. 빈 after 조회는 기존 after를 next_after_sequence로 유지하고 has_more=false다. 실제 11·12를 받았고 last_sequence가 20이어도 다음 커서는 12다. 오류는 `400 INVALID_CURSOR`, `404 RESOURCE_NOT_FOUND`다.

[아키텍처 §5](../architecture.md#5-서비스데이터-정책)의 SSE 전환 보류는 유지한다. 이 복원은 HTTP 순번 계약의 확인이며 SSE 전환 확정이 아니다.

## SELLER-02

출처: [내 업체 프로필 수정 PDF](인증회원/내%20업체%20프로필%20수정.pdf) p.2·4~5, [상세 원문](https://app.notion.com/p/68a599fcb5db8231a36901a602abe34e) 요청·처리·검증, 변환 전 API 원문 §3 SELLER-02. 회원 문자열 기준은 [기능명세서](../기능명세서.pdf) §1·F-02(p.1~3), [DB 설계](../데이터베이스%20설계도.pdf) 서두·§4.1 members(p.5)·§5.1이다. 연관 API는 [AUTH-04](인증회원/일반%20회원%20가입.pdf) p.4~5다.

**확인:** `PATCH /api/v1/seller/profile`, SELLER, `200 SellerSelf`. DB ver6(`seller_profiles`)에서 `seller_type`·사업자·담당자·업체 확인 컬럼 10개가 제거되었으므로 유지되는 프로필 필드 중 변경 필드 하나 이상을 보내며, 주소 변경 시 `region_code: string 1~32`, `region_level: SIGUNGU/DONG`을 함께 보낸다. 오류는 `400 INVALID_INPUT`, `409 STATE_CONFLICT`, `422 REGION_MAPPING_FAILED`다.

| 근거 | 지역 표현 |
| --- | --- |
| SELLER-02 PDF·Notion 처리 | 주소 변경 시 검증된 지역 코드 매핑으로 `members.region_id`도 갱신 |
| 기능명세 §1·F-02 | 주소 검색의 동, 없으면 시군구의 최하위 지역명을 `members.region VARCHAR(100)`에 저장. API 코드·ID 표현은 바꾸지 않았으며 저장 어댑터를 구분 |
| DB 설계 서두·§4.1 | 회원은 `members.region` 문자열, 거래글은 region_id FK. members 컬럼표는 region·비어 있지 않은 1~100자 |
| DB 설계 §5.1·AUTH-04 | 여전히 판매자 주소 도출 region_id 및 `members.region_id` 저장 설명이 남아 있어 같은 저장 기준과 상충 |

**미정·질문:** SELLER-02 주소 변경의 회원 갱신 대상을 members.region 문자열로 맞출지 확인이 필요하다. 코드 검증→최하위 이름 저장 어댑터와 외부 Region 응답 유지 여부도 함께 확인해야 한다. 문자열 이름만으로 ID를 역추정하거나 members.region_id 컬럼을 새로 만드는 결정을 하지 않는다. **영향:** 업체 주소 변경·가입·회원 프로필 저장/조회 매핑의 정합성 확인이 필요하다. 기존 거래글 region_id를 변경하지 않는 규칙은 자료가 일치한다. 회원 활동지역에 전체 도로명·상세주소를 저장하지 않는다.

## 검증 결과

- 2026-12-19, macOS 로컬 worktree에서 PDFKit으로 위 PDF 관련 페이지의 텍스트·링크를 추출하고 렌더링을 대조했다. Notion fetch로 변환 전 원문의 해당 표·상세 변환본·공통 문서를 비교했다.
- 공통 래퍼·상태·ID/Seq, META-02 중첩 구조, PUBLIC-02 sort·필터 차이, FILE-01 연결 시점·503·FileRef 차이, ORDER-01 과거 오류·현행 충돌, MSG-04 순번 필드, SELLER-02 지역 저장 차이를 항목별 확인했다. 복원 근거가 없는 값은 추가하지 않았다.
- 실행 코드·DB·권한 정책 변경은 없다. 서버·DB·외부 API 실호출과 애플리케이션 회귀 테스트는 미실행이며 문서 대조 통과와 구분한다. 미정 사항은 각 절의 질문·영향 범위에 남겼다.
