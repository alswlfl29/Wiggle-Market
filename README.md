# 꼬물장터

![꼬물장터 서비스 로고](docs/assets/thumbnail.png)

프로젝트 식별 이름은 `wiggle-market`입니다. 백엔드·프론트 골격의 실행·빌드와 `wiggle_market` DB 연결을 검증했습니다. 업무 테이블·서비스 기능·CI는 아직 구성하지 않았습니다. 실행 방법은 [setup.md](docs/setup.md)를 참고합니다.

## 작업 시작

목표와 범위를 전달하면 Codex가 관련 명세 확인·구현·검증을 진행합니다. 정책·계약 변경과 리뷰·병합은 사람이 결정합니다. 원격 업로드·초안 PR까지 원하면 요청에 포함합니다. CI는 미구성이며 CD는 제외합니다.

작업 목록과 구현 명세는 [GitHub 이슈](https://github.com/alswlfl29/Wiggle-Market/issues)로 관리합니다. [기능 구현 템플릿](.github/ISSUE_TEMPLATE/feature.md)에 기능·API 근거, 구현 범위, 완료 조건과 검증 방법, 선행 이슈의 필요한 결과·해제 조건을 작성합니다. 구현 요청 시 이슈 번호를 전달하면 Codex가 해당 이슈와 선행 조건을 확인합니다. 작업 순서는 번호가 아닌 의존성을 따르며 진행 결과와 인수인계도 이슈에 남깁니다.

## 명세 기준

- 기획·요구사항·기능·DB 설계는 docs/의 PDF, API는 [Notion API 명세서](https://app.notion.com/p/API-436599fcb5db8017b039d3c4d2cfff57)를 따릅니다. Figma는 작업별 승인된 화면 링크를 확인하며 현재 연결은 미확인입니다.
- 필요한 명세 부분만 읽고 API의 확인된 로컬 계약은 재사용합니다. 읽기·충돌 처리 규칙은 [AGENTS.md](AGENTS.md), 사용자 확정 변경은 [decisions.md](docs/decisions.md)를 따릅니다.

## 개발 문서

| 문서                                    | 역할                       |
| --------------------------------------- | -------------------------- |
| [AGENTS.md](AGENTS.md)                  | AI 작업 경계와 완료 기준   |
| [architecture.md](docs/architecture.md) | 확정 기술 스택·구조·정책   |
| [setup.md](docs/setup.md)               | 실행 환경·명령·재현 방법   |
| [testing.md](docs/testing.md)           | 검증·CI·리뷰 기준          |
| [decisions.md](docs/decisions.md)       | 기준 명세 이후 확정된 변경 |

각 내용은 담당 문서 한곳에서 관리하고 링크로 참조합니다. 명세 전체나 작업 경과를 반복 복사하지 않습니다.
