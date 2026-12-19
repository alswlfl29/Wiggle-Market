# 확정된 명세 변경

기준 PDF·Notion API 명세 이후 사용자가 명시적으로 확정한 변경만 Codex가 기록합니다. 해당 부분만 새 결정을 따르고, 나머지는 기준 명세를 따릅니다. 기술 스택·개발 규칙은 [architecture.md](architecture.md)에서 관리합니다.

현재 등록된 확정 명세 변경은 아래 목록을 따릅니다.

- **기능명세서 F-11 · architecture.md §5 · MSG-04~06 · Figma WF05/E02** → 쪽지 전달 방식을 HTTP 주기 조회에서 **HTTP + SSE**로 전환 확정. 기존 `MSG-01~06` HTTP 계약과 `E01` 목록 HTTP 조회는 유지하고, `E02` 대화방 단위 SSE 구독(`MSG-07`: `GET /api/v1/conversations/{conversation_id}/stream`, `fetch` 스트리밍으로 `Authorization: Bearer` 헤더 직접 전송) 및 재연결 시 `MSG-04(after_sequence)` 누락 복구·`E02CONNECT`/`E02RECONNECT`/`E02RECOVER` 상태 매핑을 확정. 상세는 [sse-contract.md](API/쪽지/sse-contract.md) 참조. → **2026-12-19 · 사용자 승인 (`#78`)**

확정 시 **대상 명세·절/API ID → 변경 내용 → 확정일·사용자 결정 근거**만 짧게 남깁니다. 제안·보류·작업 경과는 변경 결정으로 기록하지 않습니다.
