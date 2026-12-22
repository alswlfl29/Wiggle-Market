# 쪽지 전송·이력·화면 반영 계약 (MSG-04~06)

- 로컬 확인: 2026-12-23 · #120. MSG-04~06 로컬 PDF와 [공통 HTTP](../common-http.md), [MSG-04 복원 계약](../contract-review.md#msg-04)을 구현에 재사용했다. 외부 원문 최신성 확인을 뜻하지 않는다.
- 인증: #76 확정에 따라 회원 쿠키와 쓰기 요청 CSRF 검증을 적용한다. MEMBER가 아니면 403, 미인증/만료는 401, 대화 미존재·비참여자는 404 `RESOURCE_NOT_FOUND`다.
- [SSE 계약](sse-contract.md)의 MSG-07 구독과 분리된 HTTP 저장·복구 API다. 조회·전송만으로 seen을 변경하지 않는다.

## MSG-04 · GET /api/v1/conversations/{conversation_id}/messages

- `after_sequence`는 0 이상의 순번 문자열, `before_sequence`는 양의 순번 문자열이며 동시 지정할 수 없다. `limit`은 1~100, 기본 50이다. 잘못된 커서/limit은 400 `INVALID_CURSOR`다.
- after는 초과 순번부터 오름차순, before는 미만 순번 중 최근 limit건을 오름차순, 둘 다 없으면 최신 limit건을 오름차순 반환한다.
- 응답은 `{items,has_more,next_after_sequence,next_before_sequence,last_sequence}`다. `has_more`는 조회 방향 기준이며 다음 커서는 실제 반환 순번의 최댓값/최솟값이다. `last_sequence`로 커서를 대체하지 않는다. 빈 after는 입력 after를 유지하고 `has_more=false`, `next_before_sequence=null`이다.
- Message의 ID·순번은 문자열이고 `sender`와 `system_event`는 SYSTEM/USER 종류에 따라 null일 수 있다. `client_request_id`는 본인 발신 USER에만 포함한다.

## MSG-05 · POST /api/v1/conversations/{conversation_id}/messages

- 요청은 `{client_request_id: UUID, body: string}`이다. 필수 문자열은 공통 계약대로 trim하고 본문 길이는 Unicode 코드 포인트 기준 1~65536이다. UUID는 표준 형식을 검증하고 소문자로 저장한다.
- 발신자+UUID가 같고 대화·정규화 본문이 같으면 기존 Message를 200으로 반환한다. 대화 또는 본문이 다르면 409 `IDEMPOTENCY_CONFLICT`다. 새 저장은 201이다.
- 대화 행 잠금 안에서 순번 증가·메시지 삽입·최근 시각 갱신을 하나의 트랜잭션으로 처리한다. 기존 SYSTEM 작성 경로와 같은 대화 잠금을 사용한다. 실패·충돌은 순번을 소비하지 않는다.
- 완료/삭제된 거래글의 기존 대화 참여자는 계속 전송할 수 있다. 클라이언트의 kind/sender/system_event/sequence_no 등 추가 필드는 공통 400 `UNKNOWN_FIELD`로 거부한다.

## MSG-06 · PUT /api/v1/conversations/{conversation_id}/seen

- 요청은 `{seen_sequence: Seq}`이며 JSON 숫자가 아닌 0 이상의 순번 문자열이다. 서버 `last_sequence` 초과·잘못된 순번은 400 `INVALID_CURSOR`다.
- 참여자 자신의 값만 `max(현재 값, 요청 값)`으로 저장한다. 낮은 순번이 늦게 도착하면 거부 대신 현재 값을 유지한다. 응답은 `{conversation_id,seen_sequence,new_message_count}`다.
- 새 쪽지 수는 저장된 seen을 넘는 상대 USER만 COUNT한다. 본인 발신·SYSTEM은 제외하며 상대의 seen·읽음 시각은 반환하지 않는다.
