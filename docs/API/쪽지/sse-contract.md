# 쪽지 HTTP + SSE 전달 방식 및 화면 상태 확정 계약

- **확정일**: 2026-12-19
- **대상 이슈**: [#78](https://github.com/alswlfl29/Wiggle-Market/issues/78) (`[문서] 쪽지 HTTP 폴링과 SSE 디자인 충돌 해소`)
- **기준 문서**:
  - [decisions.md](../../decisions.md) · [architecture.md](../../architecture.md) §5
  - [기능명세서.pdf](../../기능명세서.pdf) F-11 (`REQ-F-015, REQ-F-072`)
  - [MSG-04 쪽지 이력 조회.pdf](쪽지%20이력%20조회.pdf) · [MSG-05 쪽지 전송.pdf](쪽지%20전송.pdf) · [MSG-06 본인 화면 반영 순번 저장.pdf](본인%20화면%20반영%20순번%20저장%28새로운%20쪽지%20확인한%20경우%20호출%29.pdf)
  - Figma `WF05` · `E02CONNECT` · `E02RECONNECT` · `E02RECOVER` (`docs/피그마디자인/Page/05. 쪽지와 마이페이지/`)
- **적용 범위**: 본 문서는 사용자 승인(2026-12-19)으로 보류 중이던 쪽지 SSE 전환을 확정한 로컬 계약이며, 변경 요약은 [decisions.md](../../decisions.md)와 [architecture.md](../../architecture.md#5-서비스데이터-정책)에 반영한다. 기존 PDF 원본은 교체하지 않는다.

---

## 1. 전달 방식 확정 요약

- **확정 방향**: **HTTP + SSE 전환 확정** (대화방 `E02` 실시간 수신에 SSE 도입).
- **기존 HTTP API(`MSG-01~06`) 유지**:
  - `E01`/`E01L`/`E01B` 대화방 목록과 새 쪽지 수는 기존 `MSG-01` HTTP 조회(진입·복귀·수동 새로고침)를 유지한다.
  - `E02` 대화방의 초기 이력 조회·이전 이력 페이지네이션·재연결 누락 복구는 `MSG-04`, 전송은 `MSG-05`, 본인 화면 반영 순번 저장은 `MSG-06`을 그대로 사용한다.
- **제외 범위 유지**: WebSocket·상대 읽음/확인 시각·메시지 수정/삭제·파일 첨부·통화·푸시는 `F-11` 기준대로 계속 제외한다.

---

## 2. 신규 SSE 구독 API 확정 계약 (`MSG-07`)

| 항목 | 확정 내용 |
| --- | --- |
| API ID | `MSG-07` (대화방 SSE 구독, `#78`에서 신규 확정) |
| Method / Path | `GET /api/v1/conversations/{conversation_id}/stream` |
| 인증 / 권한 | [#76 쿠키 인증 결정](../../decisions.md#브라우저-인증-쿠키--2026-12-21)에 따른 `HttpOnly` 회원 인증 쿠키 필수 · 대화 참여 `MEMBER` |
| 클라이언트 연결 | 동일 출처 `fetch` 스트리밍(`ReadableStream`)으로 인증 쿠키 자동 전송. URL 쿼리 JWT·별도 티켓 API는 사용하지 않음 |
| 응답 헤더 | `Content-Type: text/event-stream; charset=utf-8`, `Cache-Control: no-cache`, `X-Accel-Buffering: no` |
| 화면 / 요구사항 | 화면 `E02S` / `E02B` (`E02CONNECT` · `E02RECONNECT` · `E02RECOVER`) · `REQ-F-015, REQ-F-072` |

### 2.1 SSE 이벤트 형식

1. **`connected`** (연결 수립 직후 1회 전송):
   ```text
   event: connected
   data: {"conversation_id":"401","last_sequence":"12","server_time":"2026-12-14T01:00:00.000000Z"}
   ```
2. **`message`** (신규 `USER` 쪽지 또는 거래 상태 변경 `SYSTEM` 메시지 DB 커밋 완료 후 발행):
   - `id:` 필드에 `sequence_no`(양의 정수 문자열)를 설정한다.
   - `data:` JSON은 `MSG-04`의 `Message` DTO(`id`, `conversation_id`, `kind`, `sender`, `sequence_no`, `body`, `system_event`, `created_at`, 본인 발신 시 `client_request_id`)와 동일한 구조를 따른다.
   - DB 트랜잭션 커밋 전에는 이벤트를 발행하지 않는다.
3. **`heartbeat`** (유휴 연결 유지용 주기 송신, 예: 15~30초 간격):
   ```text
   event: heartbeat
   data: {"server_time":"2026-12-14T01:00:30.000000Z"}
   ```

### 2.2 스트림 수립 전 오류 계약

스트림 수립 전 인증·권한·존재 검증 실패 시 공통 HTTP 오류 JSON으로 응답한다.

| HTTP 상태 | 오류 코드 | 조건 | 클라이언트 처리 |
| --- | --- | --- | --- |
| `401` | `UNAUTHENTICATED` / `TOKEN_EXPIRED` | 미인증·JWT 만료 (stateless JWT 기준, 서버 `jti` 폐기 미사용) | 재연결 즉시 중단, 로그인 복귀 처리 |
| `403` | `FORBIDDEN` | `MEMBER` 역할 불일치 | 재연결 즉시 중단 |
| `404` | `RESOURCE_NOT_FOUND` | 대화방 미존재 또는 비참여 회원 | 재연결 즉시 중단 (비공개 대화 존재 노출 방지) |

---

## 3. 재연결 · 누락 복구 · 중복 제거 · `seen` 규칙

1. **초기 진입**: `E02` 진입 시 `MSG-04`(최신 이력 조회)와 `MSG-07` SSE 구독을 시작한다.
2. **재연결 정책**:
   - 네트워크 단절·스트림 예기치 않은 종료·`5xx` 응답 시 지수 백오프(예: 1초 → 2초 → 4초 → 최대 30초 + jitter)로 자동 재연결한다.
   - 브라우저 `online` 이벤트 복귀 또는 사용자의 수동 재시도 시 백오프를 초기화하고 즉시 재연결한다.
   - **`401`/`403`/`404`·로그아웃·대화방 이탈(`AbortController.abort()`)** 시에는 재연결 및 스트림을 즉시 중단한다.
3. **누락 복구 (`MSG-04` 기준)**:
   - 재연결로 `connected` 이벤트를 수신하면(또는 초기 연결 중 공백이 발생하면), 클라이언트가 화면에 마지막으로 반영한 `sequence_no`를 기준으로 `GET /api/v1/conversations/{conversation_id}/messages?after_sequence={last_applied_seq}&limit=50`을 `has_more=false`가 될 때까지 순차 호출한다.
   - 복구 구간(`next_after_sequence` 추적) 규칙은 `MSG-04` 계약을 그대로 따르며 `last_sequence`를 다음 커서 대용으로 사용하지 않는다.
4. **중복 제거·정렬**:
   - `MSG-04` 복구 응답, `MSG-05` 전송 응답, `MSG-07` SSE `message` 이벤트가 중복 도착할 수 있으므로 메시지 `id` 기준으로 중복을 제거하고 `sequence_no` 오름차순으로 병합한다.
5. **`seen` 반영 (`MSG-06`) 불변식 유지**:
   - SSE `message` 수신이나 `MSG-04` 조회만으로 자동 확인 처리하지 않는다.
   - 실제 화면에 렌더링된 최신 `sequence_no`에 대해서만 `PUT /api/v1/conversations/{conversation_id}/seen`을 단조 증가로 호출한다.

---

## 4. Figma 화면 상태 매핑 (`E02CONNECT` · `E02RECONNECT` · `E02RECOVER`)

기존 Figma 디자인의 3개 상태 배너는 이미 SSE 흐름 기준으로 작성되어 있으므로 디자인 수정 없이 아래와 같이 그대로 매핑한다.

| 화면 ID | Figma 문구 | 진입 조건 | 해제 조건 |
| --- | --- | --- | --- |
| `E02CONNECT` | **연결하고 있어요** / 최근 대화를 불러오고 있어요. | `E02` 최초 진입 후 초기 `MSG-04` 이력 조회 및 `MSG-07` 최초 SSE 연결 수립 중 | 초기 이력 로드 및 `connected` 수신 완료 시 배너 숨김 |
| `E02RECONNECT` | **연결이 끊겼어요** / 다시 연결하고 있어요. 쪽지가 늦게 도착할 수 있어요. | 스트림 단절·오프라인·일시 서버 오류로 지수 백오프 재연결 대기/시도 중 | 재연결 성공 시 `E02RECOVER`로 전환 (단 `401`/`403`/`404`·이탈 시 즉시 중단) |
| `E02RECOVER` | **놓친 쪽지를 확인하고 있어요** / 연결이 복구됐어요. 빠진 대화를 불러오고 있어요. | 재연결 `connected` 수신 후 `MSG-04(after_sequence)`로 누락 이력 동기화 중 | `has_more=false`까지 누락 반영 및 중복 제거 완료 시 배너 숨김 |

---

## 5. 명세·문서 교차 대조 결과

| 출처 | 기존 내용 | `#78` 확정 결과 |
| --- | --- | --- |
| `docs/decisions.md` | SSE 전환은 검토·보류 상태 | **해소**: 2026-12-19 사용자 승인으로 HTTP+SSE 전환 확정 기록 |
| `docs/architecture.md` §5 | HTTP+SSE 방향과 HTTP 폴링 계약 충돌로 보류, SSE 인증·재연결 미확정 | **갱신**: 대화방 `E02` SSE 구독(`fetch` 스트리밍) + `MSG-04` 누락 복구 정책 반영. 인증은 #76의 쿠키 방식으로 후속 변경 |
| `기능명세서.pdf` F-11 (p.5) | HTTP 주기 조회·수동 새로고침 기준, SSE 제외 | **부분 변경**: `E02` 실시간 수신을 SSE(`MSG-07`)로 전환. `MSG-01~06`·`seen` 단조 증가·중복 제거·인증 만료/이탈 시 중단·기타 제외 항목(WebSocket·상대 읽음·수정/삭제·첨부·통화·푸시)은 유지 |
| `MSG-04` · `MSG-05` · `MSG-06` PDF | 순번 커서 조회·UUID 멱등 전송·화면 반영 `seen` 저장 | **유지**: 기존 HTTP 계약 변경 없이 `MSG-07` SSE 구독을 보완 계층으로 추가 |
| Figma `WF05` · `E02CONNECT`/`RECONNECT`/`RECOVER` | SSE 연결·재연결·누락 복구 배너 표시 | **일치 확정**: 디자인 수정 없이 §4 상태 전이 표대로 구현 (`#120`, `#140`) |

- **구현·검증 경계**: 본 문서는 계약 확정 문서이며, 백엔드(`#120`)·프론트엔드(`#140`) SSE 구현 및 실서버·브라우저 검증 완료를 의미하지 않는다.
