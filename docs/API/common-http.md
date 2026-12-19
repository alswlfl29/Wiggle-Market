# 공통 HTTP·전송 스키마

확인일: 2026-12-19. #74에서 API PDF가 참조하지만 로컬에 없던 공통 계약을 필요한 범위만 정리했다. 설계 문서 대조 결과이며 서버 구현·실호출·외부 API 최신성 검증 결과가 아니다.

출처: [API 원문](https://app.notion.com/p/41b599fcb5db81149e58f1493dbe5c7f) §1·§2, [공통 HTTP 변환본](https://app.notion.com/p/088599fcb5db829e8e2b0131af9ce4b7) §1.1~1.6, [공통 스키마 변환본](https://app.notion.com/p/004599fcb5db82f8a9c8814fe9d952b6) §2. 변환본의 잘린 DTO는 API 원문의 해당 행과 대조한다. API별 복원 내용·출처·미정 사항은 [계약 대조](contract-review.md)를 함께 읽는다. 원문 전체나 다른 API의 완전한 DTO 사전을 전사한 문서는 아니다.

## HTTP와 입력

- Base Path는 `/api/v1`, 배포 호스트는 미정이다. JSON 요청은 `Accept: application/json`과 본문이 있을 때 `Content-Type: application/json`을 사용한다. FILE-01은 `multipart/form-data`이며 boundary는 클라이언트가 구성한다.
- 인증 필요 API는 `Authorization: Bearer {access_token}`을 사용한다. JWT 12시간 만료 기반(stateless)이며, DB ver6(`member_tokens` 제거) 사용자 결정에 따라 서버 측 `jti` 폐기와 `TOKEN_REVOKED`는 사용하지 않고 로그아웃은 클라이언트 토큰 삭제로 처리한다. 회원 세션 쿠키·refresh token·자동 갱신은 없으며 OAuth 왕복용 임시 state와 회원 인증을 구분한다.
- 역할은 `MEMBER / SELLER / ADMIN` 중 하나다. ADMIN이 다른 역할 API에 자동 접근하지 않는다. 미인증 401, 역할 불일치 403, 비공개 개별 자원의 비소유·비참여는 404이며 목록에도 소유권 필터를 적용한다.
- 필수 문자열은 trim 후 공백만인 값을 거부하며 길이는 Unicode 코드 포인트 기준이다. 선택 공백은 null, 전화는 공백·하이픈 제거 후 숫자 9~11자리다.
- 명세에 없는 쓰기 키와 작성자·구매자·판매자 ID, 관리자 역할, 암호문·내부 작업키의 직접 입력을 거부한다. PATCH는 보낸 키만 변경하고 nullable 필드에만 null을 허용한다. PUT은 명시한 집계 입력 전체를 교체한다.
- 개인 데이터 API는 `Cache-Control: no-store`이며 PWA에서도 캐시하지 않는다. 자동 재시도는 안전한 GET과 명시적 멱등 동작만 허용한다. 중복보장 없는 생성·변경은 응답 유실 시 조회부터 확인한다.

## 공통 타입

| 타입 | 확인된 전송 계약 |
| --- | --- |
| ID | BIGINT 식별자는 양의 10진 **문자열**. JSON number로 바꾸지 않는다 |
| Seq | 순번도 10진 문자열. 확인 시작값 `"0"` 허용, 양의 Seq로 명시한 입력은 0 불가 |
| UUID | 표준 UUID 문자열. ID의 숫자 문자열 규칙과 구분 |
| Money | KRW 정수 number. 소수·음수·숫자 문자열 거부. 티켓팅 단가·배송비·주문총액 각각 0~10000000 |
| 개인 거래 가격 | 0~9007199254740991의 안전한 정수 number. 운영상 고액 거래 허용 정책을 의미하지 않음 |
| 수량 | 판매 재고 0~10000, 회원 한도 0~100이며 공급 이하, 주문 수량 1~100. 한도 0은 무제한이 아님 |
| Time | 입력은 ISO 8601 오프셋 필수, 응답은 UTC `Z`·마이크로초까지 보존, 화면은 Asia/Seoul |
| 날짜·제조 연월 | `YYYY-MM-DD` / `YYYY-MM` |
| `?` / `\|null` | 생략 가능 / null 허용을 각각 뜻하며 서로 대체하지 않음 |

JSON 키는 원문의 snake_case를 유지한다. nullable 키는 null, 권한상 제외한 키는 미전송이다. 공개·업체·관리자 DTO는 별도 직렬화하며 DB 모델·`SELECT *` 결과를 그대로 반환하지 않는다.

## 응답·목록 DTO

아래는 값 예시가 아닌 구조 표기다. API별 응답 계약은 `data` 내부 구조를 정의한다.

```text
성공 = { data: API별 구조, meta: { request_id: string, server_time: Time } }
오류 = {
  error: {
    code: string, message: string,
    fields: [{ field: string, code: string, message: string }],
    action: EDIT_INPUT | LOGIN | RELOAD | CHECK_ORDER | RETRY_LATER | NONE,
    context: 허용된 공개·본인 문맥의 객체
  },
  meta: { request_id: string, server_time: Time }
}
Page<T> = { items: T[], page: number, size: number, has_next: boolean }
```

`fields`는 필드 오류가 없으면 빈 배열이다. 화면은 message 문구보다 code로 분기한다. 내부 SQL·스택·토큰·외부 결제키·개인정보 원문을 오류에 담지 않는다. 204는 본문 없음, 302/303 리다이렉트와 파일 바이너리에는 JSON 래퍼를 적용하지 않는다.

일반 목록은 page 기본 1·최소 1, size 기본 20·1~100이다. 마지막 페이지 뒤는 빈 items·has_next=false다. 해당 API에서 허용할 때만 q(1~100자), from/to(시작 포함·끝 제외·from<to), min_price/max_price(min≤max)를 보낸다. 필터는 AND, 정렬 동률은 ID로 결정한다. 페이지 간 변경에 대비해 ID로 중복 제거하고 필터 변경 시 page=1부터 조회한다. 메시지는 Page 대신 순번 커서를 쓴다.

## HTTP 상태와 오류

| HTTP | 의미·공통 대표 코드 |
| --- | --- |
| 200 | 조회·수정·명확한 업무 결과·기존 멱등 결과. 결제 성공 자체를 뜻하지 않음 |
| 201 | 신규 자원 생성·Location은 상세 경로. 신규 0원 주문도 포함 |
| 202 | 승인·취소·결과 확인 미해결, 현재 OrderResult 반환. 성공 확정 아님 |
| 204 | 논리 삭제 완료 등 본문 없는 정상 처리 (로그아웃은 클라이언트 토큰 삭제) |
| 400 | `INVALID_INPUT`, `UNKNOWN_FIELD`, `INVALID_CURSOR`, `OAUTH_STATE_INVALID` |
| 401 | `UNAUTHENTICATED`, `TOKEN_EXPIRED`, `SIGNUP_TICKET_EXPIRED` |
| 403 | `FORBIDDEN`, `OWN_POST`, `FILE_ACCESS_DENIED` |
| 404 | `RESOURCE_NOT_FOUND`, `ORDER_REQUEST_NOT_FOUND` |
| 409 | `VERSION_CONFLICT`, `IDEMPOTENCY_CONFLICT`, `STATE_CONFLICT`, `DUPLICATE_ACCOUNT`, `DUPLICATE_REPORT`, `ANSWER_EXISTS`, `QUESTION_ALREADY_ANSWERED` |
| 409 판매 | `SALE_NOT_STARTED`, `SALE_ENDED`, `SOLD_OUT`, `MEMBER_LIMIT_EXCEEDED`, `ORDER_EXPIRED`, `PAYMENT_IN_PROGRESS`, `PRODUCT_RESTRICTED` |
| 413 / 415 | `FILE_TOO_LARGE` / `UNSUPPORTED_MEDIA_TYPE` |
| 422 | `PRODUCT_CHECK_REJECTED`, `CATEGORY_POLICY_INVALID`, `PAYMENT_AMOUNT_MISMATCH`, `PAYMENT_KEY_MISMATCH` |
| 429 | `RATE_LIMITED`·적용 시 Retry-After 제공, 배포 임계값 미정 |
| 502 / 503 | `EXTERNAL_LOOKUP_UNAVAILABLE` / `SERVICE_UNAVAILABLE`. 결제 결과 불명은 대신 202 |
| 500 | `INTERNAL_ERROR`. 변경 재요청 전 현재 상태 확인·RELOAD 또는 CHECK_ORDER 안내 |

위 표는 모든 API에 모든 오류가 발생한다는 뜻이 아니다. FILE-01의 `503 FILE_STORAGE_UNAVAILABLE`처럼 API별 추가 오류가 있다. ORDER-01의 `PAYMENT_AMOUNT_MISMATCH`는 상세 변환본의 409와 공통·변환 전 원문의 422가 충돌하므로 [미정 항목](contract-review.md#order-01)을 따른다.
