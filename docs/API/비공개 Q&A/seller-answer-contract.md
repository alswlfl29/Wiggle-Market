# 업체 질문 목록·상세·답변 계약

확인일: 2026-12-22 · #125 · PRODUCT-09, QA-06~08. 관련 API PDF와 누락된 삭제 DTO를 [API 원문](https://app.notion.com/p/41b599fcb5db81149e58f1493dbe5c7f) §2의 Question/DeletedQuestion 및 [공통 스키마](https://app.notion.com/p/004599fcb5db82f8a9c8814fe9d952b6) §2.2와 대조했다. 전체 API 최신성·실호출 확인을 의미하지 않는다. 인증 전송은 [공통 HTTP](../common-http.md)의 쿠키·CSRF 계약을 따른다.

- PRODUCT-08: `GET /api/v1/seller/sales/{sale_id}/questions`, `q`(제목/본문), `from`·`to`(질문 생성 기간), `answer_status`(`WAITING`/`ANSWERED`), `page`·`size`. 미삭제 질문을 `created_at DESC,id DESC`로 반환하며 `data.sale`과 `counts:{all,waiting,answered}`를 함께 제공한다. 건수에는 검색·기간을 적용하고 답변 상태 필터만 제외한다. 본인 판매글과 질문 소속은 서버가 확인하며 질문을 주문과 연결하지 않는다. 로컬 PDF §Request·Response·처리/검증(2~4쪽)을 #146에서 2026-12-22 대조했다.
- PRODUCT-09: `GET /api/v1/seller/sales/{sale_id}/questions/{question_id}`. 본인 판매글과 질문 소속을 모두 확인한다. 정상은 Question, 삭제됨은 `{id,author_id,created_at,deleted_at}`만 반환한다. 삭제 DTO에는 제목·본문·현재 답변 연결 키를 넣지 않는다. 질문 수정·삭제 권한은 질문자에게만 있다.
- QA-06: `POST /api/v1/seller/questions/{question_id}/answers`, `{body:string1~2000}`. 201 `{question_id,current_answer:{id,body,created_at,updated_at},answer_status:ANSWERED}`. 삭제 질문은 409 `QUESTION_DELETED`, 현재 답변이 있으면 409 `ANSWER_EXISTS`.
- QA-07: `PATCH /api/v1/seller/answers/{answer_id}`, 동일 본문 입력. 200 `{id,question_id,body,created_at,updated_at}`. 현재 미삭제 본인 답변만 수정하며 과거 삭제·현재 연결 불일치는 409 `STATE_CONFLICT`.
- QA-08: `DELETE /api/v1/seller/answers/{answer_id}`, 204. 현재 답변 본문 제거·삭제 시각·질문 연결 해제를 원자 저장한다. 이미 삭제된 본인 행은 204이며 새 현재 답변은 보존한다.
- 비소유·미존재 자원은 404 `RESOURCE_NOT_FOUND`. 모든 쓰기는 질문→답변 순으로 잠그고 질문 잠금 후 현재 상태를 재검사한다. 답변 연결·해제·수정만으로 질문 `updated_at`을 변경하지 않는다. 재답변은 새 행을 만든다.
