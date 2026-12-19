# 확정된 명세 변경

기준 PDF·Notion API 명세 이후 사용자가 명시적으로 확정한 변경만 Codex가 기록합니다. 해당 부분만 새 결정을 따르고, 나머지는 기준 명세를 따릅니다. 기술 스택·개발 규칙은 [architecture.md](architecture.md)에서 관리합니다.

현재 등록된 확정 명세 변경은 아래 목록을 따릅니다. SSE 전환은 검토·보류 상태입니다.

- **ORDER-10 · ORDER-01 · 요구사항정의서 §6 · 기능명세서 F-19~21** → 선확보(`ORDER-10`: `POST /api/v1/order-reservations`, 양의 정수 문자열 `id`, `400 INVALID_INPUT` 통일, `409 PRODUCT_RESTRICTED` 추가), 주문 연결 오류(`ORDER-01`: 비소유/미존재 `404 RESOURCE_NOT_FOUND`, 만료 `409 RESERVATION_EXPIRED`, 사용·해제됨 `409 RESERVATION_NOT_AVAILABLE`, 불일치 `409 RESERVATION_MISMATCH`, 금액 불일치 `422 PAYMENT_AMOUNT_MISMATCH` 유지), 이탈 시 즉시 자동 해제 정책 및 해제 API(`ORDER-11`: `DELETE /api/v1/order-reservations/{reservation_id}`) 확정. 상세는 [reservation-contract.md](API/주문∙결제/reservation-contract.md) 참조. → **2026-12-19 · 사용자 승인 (`#77`)**

확정 시 **대상 명세·절/API ID → 변경 내용 → 확정일·사용자 결정 근거**만 짧게 남깁니다. 제안·보류·작업 경과는 변경 결정으로 기록하지 않습니다.
