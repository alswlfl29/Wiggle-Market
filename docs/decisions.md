# 확정된 명세 변경

기준 PDF·Notion API 명세 이후 사용자가 명시적으로 확정한 변경만 Codex가 기록합니다. 해당 부분만 새 결정을 따르고, 나머지는 기준 명세를 따릅니다. 기술 스택·개발 규칙은 [architecture.md](architecture.md)에서 관리합니다.

## DB ver6 · 2026-12-19

- 대상: [Notion DB ver6](https://app.notion.com/p/43b599fcb5db8134a6dbeb846125d25b) §1·3·4·5·7 및 [schema.sql](db/schema.sql).
- 사용자 확정: ver5의 수정된 컬럼표를 기준으로 불필요한 구조·기능을 제거하되 `order_reservations`는 11개 속성과 선확보→주문 전환을 유지한다. 총 26개 테이블·269개 컬럼.
- 제거: `member_tokens`·`seller_review_logs`·`report_processing_logs`, 업체 유형·사업자·별도 담당자·업체 확인 컬럼 10개, 판매글 신고·신고 처리 관련 컬럼 5개와 해당 기능·종속 제약/인덱스. 업체 등록정보 조회와 개인 거래 신고 접수·조회는 유지한다.
- `birth_date_enc`와 `reports.trade_post_id`의 NULL 허용은 컬럼표대로 유지한다. 생년월일은 입력 시 검증하고, 현재 신규 신고 접수는 서버가 거래글을 필수로 연결한다. 실제 DB 삭제·이관은 이번 요청 범위가 아니다.

## 쪽지 HTTP + SSE 전환 · 2026-12-19

- **기능명세서 F-11 · architecture.md §5 · MSG-04~06 · Figma WF05/E02** → 쪽지 전달 방식을 HTTP 주기 조회에서 **HTTP + SSE**로 전환 확정. 기존 `MSG-01~06` HTTP 계약과 `E01` 목록 HTTP 조회는 유지하고, `E02` 대화방 단위 SSE 구독(`MSG-07`: `GET /api/v1/conversations/{conversation_id}/stream`, `fetch` 스트리밍으로 `Authorization: Bearer` 헤더 직접 전송) 및 재연결 시 `MSG-04(after_sequence)` 누락 복구·`E02CONNECT`/`E02RECONNECT`/`E02RECOVER` 상태 매핑을 확정. 상세는 [sse-contract.md](API/쪽지/sse-contract.md) 참조. → **2026-12-19 · 사용자 승인 (`#78`)**

확정 시 **대상 명세·절/API ID → 변경 내용 → 확정일·사용자 결정 근거**만 짧게 남깁니다. 제안·보류·작업 경과는 변경 결정으로 기록하지 않습니다.
