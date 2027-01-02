# 여백 API 명세 (계약)

> 기반 문서: [`PRD.md`](PRD.md) · 상태: **구현 계약**
> 이 문서는 백엔드 구현과 Android 연동이 따르는 API 계약의 기준이다. 런타임 OpenAPI 스펙(`/v3/api-docs`)과 Swagger UI(`/docs`)도 이 계약을 따른다.

## 목차

- [0. 공통 규약](#0-공통-규약)
- [1. 회원](#1-회원)
  - [계정 관리](#계정-관리)
  - [사용자 차단 관리](#사용자-차단-관리)
  - [최근 이용 기록](#최근-이용-기록)
- [2. 도서](#2-도서)
- [3. 모임](#3-모임)
  - [모임 생성·참여·탈퇴](#모임-생성참여탈퇴)
  - [모임 목록·상세](#모임-목록상세)
  - [모임 본문·진도](#모임-본문진도)
  - [모임 댓글](#모임-댓글)
  - [모임 AI 참여·답변](#모임-ai-참여답변)
  - [모임 알림](#모임-알림)
- [4. 공개방](#4-공개방)
  - [공개방 공통 규칙과 데이터](#공개방-공통-규칙과-데이터)
  - [공개방 목록·상세](#공개방-목록상세)
  - [공개방 방문](#공개방-방문)
  - [공개방 본문·진도](#공개방-본문진도)
  - [공개방 댓글](#공개방-댓글)
- [5. 댓글](#5-댓글)
- [6. 알림](#6-알림)
- [7. 관리자](#7-관리자)
  - [관리자 통계](#관리자-통계)
  - [관리자 도서 관리](#관리자-도서-관리)
  - [관리자 AI 페르소나 관리](#관리자-ai-페르소나-관리)
  - [관리자 AI 생성 작업 대응](#관리자-ai-생성-작업-대응)
  - [관리자 작가 조회](#관리자-작가-조회)
  - [관리자 화면](#관리자-화면)
- [8. 엔드포인트 전체 목록](#8-엔드포인트-전체-목록)

## 0. 공통 규약

- Base path: `/api` (호스트는 배포 후 공유)
- 요청/응답 본문: JSON (UTF-8), 필드는 camelCase
- **회원 식별**: 회원 생성을 제외한 모든 API는 `X-Member-Id: {회원ID}` 헤더 필수.
  클라이언트는 회원 생성 시 받은 ID를 기기에 저장하고 인터셉터로 전 요청에 첨부한다.
- 시각 필드: ISO-8601 (`2026-08-05T14:30:00`)
- 에러 응답: 상태 코드 + `{ "code": "CLUB_NOT_FOUND", "message": "사람이 읽을 수 있는 설명" }`
  - API는 다음 상태 코드를 사용한다:
    - `401` 인증 실패 (관리자 토큰 누락·불일치)
    - `403` 권한 없음 (모임 미소속, 남의 댓글 등)
    - `404` 요청 경로에 해당하는 엔드포인트나 정적 리소스 없음
    - `400` 그 외 모든 클라이언트 오류. 상세 원인은 바디의 `code`로 구분한다
    - `500` 서버 내부 처리 오류
  - `X-Member-Id` 누락 또는 존재하지 않는 회원: `400`
  - `message`는 예외 발생 지점의 문맥을 설명하는 표시용 값이며 계약이 아니다. 같은 `code`에서도
    요청 문맥에 따라 달라질 수 있으므로 클라이언트 분기는 `code`로만 한다

### 에러 코드

| code | 상태 | 의미 |
|---|---|---|
| `INVALID_REQUEST` | 400 | 본문·파라미터·헤더 형식 오류, 필드 검증 실패 전반 |
| `ROUTE_NOT_FOUND` | 404 | 요청 경로에 해당하는 엔드포인트나 정적 리소스 없음 |
| `DUPLICATE_NICKNAME` | 400 | 회원 생성·닉네임 변경 시 다른 회원이 사용 중인 닉네임이에요. |
| `MEMBER_NOT_FOUND` | 400 | `X-Member-Id` 또는 경로의 `memberId`가 가리키는 회원 없음 |
| `BOOK_NOT_FOUND` | 400 | 대상 도서 없음 |
| `BOOK_NOT_AVAILABLE` | 400 | 대상 도서가 삭제되어 더 이상 이용할 수 없음 |
| `CLUB_NOT_FOUND` | 400 | 대상 모임 없음 |
| `PUBLIC_ROOM_NOT_FOUND` | 400 | 대상 공개방 없음 |
| `JOIN_CODE_NOT_FOUND` | 400 | 참여 코드에 해당하는 모임 없음 |
| `PASSAGE_NOT_FOUND` | 400 | 대상 본문 없음 |
| `SENTENCE_NOT_FOUND` | 400 | 대상 문장 없음 |
| `SENTENCE_NOT_IN_CLUB_BOOK` | 400 | 문장은 존재하지만 해당 모임 도서 소속이 아님 |
| `COMMENT_NOT_FOUND` | 400 | 대상 댓글이 없거나 신고·좋아요 요청자에게 보이지 않음 |
| `AI_PERSONA_NOT_FOUND` | 400 | 대상 페르소나 없음 |
| `AI_PERSONA_IN_USE` | 400 | 모임에 초대된 적 있는 페르소나는 삭제 불가 |
| `AI_PARTICIPANT_NOT_FOUND` | 400 | 해당 AI가 모임에 참여 중이지 않음 |
| `AI_ALREADY_PARTICIPATING` | 400 | 이미 모임에 참여 중인 AI 초대 시도 |
| `AI_REPLY_JOB_NOT_FOUND` | 400 | 볼 수 있는 질문에 연결된 AI 답변 작업 없음. (관리자) 대상 AI 답변 작업 없음 |
| `AI_REPLY_FAILED` | 400 | AI 답변 생성 실패. 나중에 답변이 달릴 수 있음 |
| `AI_REPLY_REJECTED` | 400 | 외부 AI가 정책 위반으로 거절함. 다시 시도하지 않음 |
| `AI_REPLY_CANCELLED` | 400 | 질문 삭제·AI 추방으로 생성 취소, 또는 답변 삭제 |
| `AI_AUTO_COMMENT_JOB_NOT_FOUND` | 400 | (관리자) 대상 AI 자동 댓글 작업 없음 |
| `AI_JOB_NOT_FAILED` | 400 | (관리자) 재처리·응답 제출 대상이 실패(`FAILED`)한 AI 작업이 아님 |
| `AI_RESPONSE_INVALID` | 400 | (관리자) 제출한 AI 응답 원문을 워커와 같은 규칙으로 댓글로 쓸 수 없음 |
| `NOTIFICATION_REGISTRATION_NOT_FOUND` | 400 | 현재 회원과 FID에 해당하는 알림 등록 정보가 없어요. |
| `CANNOT_REPORT_OWN_COMMENT` | 400 | 본인이 작성한 댓글 신고 시도 |
| `CANNOT_BLOCK_SELF` | 400 | 자기 자신을 차단하려는 시도 |
| `AUTHOR_NOT_FOUND` | 400 | (관리자) `authorId`가 가리키는 작가 없음 |
| `DUPLICATE_AUTHOR` | 400 | (관리자) 한 업로드 안에 같은 작가 중복 기재 |
| `AUTHOR_NAME_MISMATCH` | 400 | (관리자) ISNI로 찾은 기존 작가와 요청의 이름 불일치 |
| `DUPLICATE_BOOK` | 400 | (관리자) 제목·출판사·출판연도·작가 구성이 동일한 도서 존재 |
| `NOT_CLUB_MEMBER` | 403 | 모임에 참여하지 않은 회원의 접근 |
| `NOT_COMMENT_OWNER` | 403 | 본인 댓글이 아닌 수정·삭제 시도 |
| `UNAUTHORIZED` | 401 | 관리자 토큰 누락·불일치 (서버에 토큰 미설정 시 관리자 API 전부 이 응답) |
| `INTERNAL_ERROR` | 500 | 서버 내부 처리 중 발생한 예상하지 못한 오류 |

### 도서 상태

모임 목록·상세와 마지막 읽기처럼 삭제된 도서의 식별 정보를 보존해야 하는 응답은 도서
객체에 `status`를 포함한다.

| status | 의미 | Android 처리 |
|---|---|---|
| `ACTIVE` | 현재 이용 가능한 도서 | 기존 읽기 흐름을 제공한다 |
| `DELETED` | 관리자가 삭제하여 이용할 수 없는 도서 | “더 이상 읽을 수 없는 책이에요”를 표시하고 읽기 진입을 막는다 |

현재 값은 `ACTIVE`, `DELETED` 두 개다. `status`는 확장 가능한 enum 계약이므로 Android는
`ACTIVE`일 때만 읽기 기능을 허용하고, 지원하지 않는 미래 값은 이용 불가로 안전하게 처리해야 한다.

### 삭제된 도서가 기존 API에 미치는 영향

| API 영역 | 삭제 전 | 삭제 후 |
|---|---|---|
| 도서 목록·검색 | 결과에 포함 | 결과에서 제외 |
| 도서 상세 | 도서·목차 반환 | `BOOK_NOT_AVAILABLE` |
| 모임 생성 | 도서 선택 가능 | `BOOK_NOT_AVAILABLE` |
| 기존 모임 참여 | 참여 가능 | `BOOK_NOT_AVAILABLE` |
| 내 모임·모임 상세 | `book.status=ACTIVE` | 모임을 유지하고 `book.status=DELETED` |
| 본문·진도 | 조회·갱신 가능 | `BOOK_NOT_AVAILABLE` |
| 마지막 읽기 | 가장 최근 기록 반환 | 같은 기록과 `book.status=DELETED` 반환 |
| 댓글 조회·작성·수정·삭제·신고·좋아요 | 가능 | 데이터를 보존하고 `BOOK_NOT_AVAILABLE` |
| 관리자 작가·작품 목록 | `status=ACTIVE`로 표시 | 삭제 도서도 `status=DELETED`로 표시 |
| 동일 도서 업로드 | 활성 중복이면 차단 | 삭제된 중복만 있으면 새 ID로 허용 |

### 정밀 이어 읽기 위치 (구현 예정)

진도는 공간별로 독립적으로 저장하며 같은 책의 공개방·다른 모임과 섞지 않는다.

저장 위치는 **일반 뷰어의 화면 상단 읽기 영역에
처음 보이는 본문 줄의 시작 위치**다. 문장이 화면 위로 일부 가려져 있으면 해당 문장 안에서
처음 보이는 줄의 시작 글자를 사용한다. 문단 사이 여백이면 다음으로 보이는 본문 줄을 기준으로 한다.

| v2 요청 필드 | 필수 | 의미 |
|---|---|---|
| `passageId` | 예 | 시작 위치가 속한 문단 ID |
| `sentenceId` | 예 | 시작 위치가 속한 문장 ID. `passageId`의 문단에 속해야 한다 |
| `characterOffset` | 예 | 문장 `content` 안의 0부터 시작하는 UTF-16 코드 단위 위치. 첫 글자는 `0` |

- offset은 서버가 반환한 문장 원문 기준이다. 공백·개행도 포함하고, 화면 표시를 위해 추가한
  문자·구분자나 텍스트 가공 결과를 기준으로 계산하지 않는다. 픽셀·줄 번호는 저장하지 않는다.
- 최신 클라이언트는 진도 저장 v2를 사용한다. v2는 `passageId`·`sentenceId`·`characterOffset`이
  모두 필수이며, 하나라도 누락되거나 `null`이면 서버가 `400 INVALID_REQUEST`로 거절한다.
  v2에는 첫 문장·offset `0`으로 보정하는 호환 로직을 적용하지 않는다.
  정밀 위치가 전송되면 문장 ID는 양의 정수, offset은 `0 <= characterOffset < content.length`인 정수다.
  `content.length`는 UTF-16 코드 단위 개수이며, 서로게이트 쌍이나 하나의 표시 문자
  (결합 문자·이모지 조합 등) 중간을 가리키는 위치는 허용하지 않는다.
- 존재하지 않는 문장은 `400 SENTENCE_NOT_FOUND`, 존재하지만 요청 문단에 속하지 않는 문장,
  필드 조합·타입·범위·문자 경계 오류는 `400 INVALID_REQUEST`다. 오류 시 저장 위치와 시각을 변경하지 않는다.
  문단과 책의 소속 검증 및 권한 검증은 각 API의 기존 규칙을 따른다.
- 기존 진도 저장 v1은 구버전의 `{ "passageId": 1042 }` 요청 계약을 유지한다.
  서버가 요청 문단의 첫 문장 ID와 offset `0`을 채워 저장한다. 첫 문장은 문단 내 `sequence`가
  가장 작은 문장이다. v1의 `passageId`도 필수이며 누락·`null`이면 `400 INVALID_REQUEST`다.
- v1과 v2는 같은 공간의 같은 진도 기록을 갱신한다. 어느 버전이든 문단·문장·offset·`lastReadAt`을
  한 번에 갱신한다. v1 요청은 기존 정밀 위치가 있어도 요청 문단의 첫 문장·offset `0`으로 덮어쓴다.
- 기존 저장 기록의 문장·offset도 저장 문단의 첫 문장 ID와 `0`으로 채운다. 기존 정밀 위치가
  있는 기록은 유지하며, 이 데이터 보완으로 `lastReadAt`·진도율·최근 읽기 순서는 변경하지 않는다.
  저장 기록이 없는 회원에게 새 진도를 만들지는 않는다. 새 응답 계약 적용 전에 데이터 보완을 완료한다.
- 진도 응답의 `lastReadSentenceId`와 `lastReadCharacterOffset`은 필수이며 `null`을 허용하지 않는다.
  모임 목록·상세 및 공개방 목록·방문 목록·상세의 `myProgress`, 본문 응답의 `resumePosition`,
  통합 최근 읽기, 모임·공개방의 진도 저장 v2 성공 응답에 동일하게 적용한다.
  진도 저장 v1은 정밀 위치 필드를 추가하지 않고 기존 응답 구조를 유지한다.
- 저장 기록이 없으면 `myProgress`·`resumePosition` 객체 자체가 `null`이다. 객체가 있으면 문장·offset은
  항상 값이 있으며, 해당 문장·글자가 있는 줄부터 복원한다.
  글꼴·화면 너비가 달라져도 같은 본문 위치를 기준으로 다시 배치한다.
- 진도율은 기존 문단 기준 계산을 유지한다. 같은 문단 안에서 문장·offset만 바뀌어도 새 위치와
  `lastReadAt`을 저장하며, 클라이언트는 문단 ID만 같다는 이유로 저장을 생략하지 않는다.
- 이어 읽기 시 상세 조회의 `myProgress.lastReadPassageSequence`로 본문 범위를 정하고,
  본문과 텍스트 레이아웃을 준비한 뒤 정밀 위치로 한 번 이동한다. 복원 완료 전 임시 화면 위치를
  저장하지 않는다. 저장 문장을 찾지 못하거나 offset으로 복원할 수 없으면 저장 문단의 처음으로 이동한다.

### 댓글 공통 규칙

`commentId`는 모임·공개방 전체에서 댓글 하나를 유일하게 식별한다. 댓글 수정·삭제·신고·좋아요는
공통 `/api/comments/{commentId}` 경로를 사용하며 공간 종류나 ID를 추가로 보내지 않는다.

모임 소속·탈퇴 조건은 모임 댓글에만 적용한다.

모임의 댓글 목록 조회와 작성은 문장을 대상으로 한다. 존재하지 않는 문장을 지정하면 `400`
(`SENTENCE_NOT_FOUND`), 문장은 존재하지만 모임 도서에 속하지 않으면 `400`
(`SENTENCE_NOT_IN_CLUB_BOOK`)을 반환한다.

댓글은 요청 회원마다 다음 조회 상태를 갖는다.

| `viewStatus` | 의미 | 전환 조건 |
|---|---|---|
| `NEW` | 댓글 상세를 직접 확인하지 않은 댓글 | 해당 회원·댓글의 확인 기록이 없음 |
| `VIEWED` | 문장을 선택해 댓글 목록을 직접 확인한 댓글 | 문장의 댓글 상세 조회 성공 또는 본인이 댓글 작성 |

- 서버는 회원·댓글별 확인 기록만 저장한다. 기록이 하나라도 있으면 `VIEWED`, 없으면 `NEW`다.
  사전에 확인 기록을 조회해 없는 것만 저장하되, 동시 최초 조회로 생기는 중복 행은 허용한다.
  조회·집계는 기록 존재 여부로 판단해 중복 행이 응답을 바꾸지 않게 한다.
- 상태는 `NEW → VIEWED` 방향으로만 전환한다. 댓글 문장 목록 조회는 상태를 바꾸지 않는다.
  댓글 수정도 상태를 바꾸지 않으며 `createdAt`을 그대로 유지한다.
- 기능 도입 전에 존재한 댓글과 신규 참여 전에 작성된 댓글은 해당 회원에게 `NEW`로 시작한다.
- 모임에서 탈퇴해도 조회 상태를 보존한다. 재가입하면 기존 상태를 복원하고, 탈퇴 기간에 작성된
  댓글은 `NEW`로 추가한다.
- 댓글 수·목록·상태 전환은 요청자가 차단하지 않은 작성자의 댓글만 대상으로 한다.
- 댓글 발견 API에서 진도 안쪽은 댓글 문장이 속한 문단의 `sequence`가 요청의
  `currentPassageId`가 가리키는 문단 `sequence` 이하인 범위다. 서버에 저장된 최근 열람 문단은
  이 경계 계산에 사용하지 않으며, `currentPassageId`도 저장된 진도나 `lastReadAt`을 변경하지 않는다.

### 기기 식별

기기는 FID로 구분하는 앱 설치 단위다. 앱을 재설치해 FID가 바뀌면 별도 등록으로 취급한다.

### 댓글 문장에서 본문으로 이동

댓글 바텀시트의 “보러 가기”는 별도 뷰어 모드를 만들지 않고 일반 뷰어의 해당 위치로 이동한다.
댓글 문장 목록 응답의 `passageSequence`를 `from`·`to` 범위에 포함해 기존 본문 범위 조회 API로
본문을 불러오고 `sentenceId`를 화면 이동 대상으로 사용한다.

- 이동한 화면은 본문 이동·목차·글자 크기·문장별 댓글 조회와 작성, 진도 저장을 포함해 일반
  뷰어의 모든 동작 규칙을 따른다.
- 클라이언트는 이동 직전 일반 뷰어에서 읽던 문단을 화면 상태로 기억하고, 그 위치로 쉽게
  돌아갈 수 있는 동작을 제공한다.
- 돌아가기는 기억한 문단으로 일반 뷰어를 다시 이동하는 동작이다. 서버에 이전 진도를 보관하거나
  복원하는 별도 API를 추가하지 않으며, 돌아간 뒤에도 일반 뷰어의 진도 저장 규칙을 적용한다.

## 1. 회원

### 계정 관리

#### 회원 생성
`POST /api/members` — 헤더 불필요 (최초 진입)

요청:
```json
{ "nickname": "민서" }
```
- `nickname`은 공백뿐인 값이 아닌 1~20자를 받아요. 이미 사용 중인 닉네임이면 `400 DUPLICATE_NICKNAME`을
  반환해요.
- 영문 대소문자와 악센트만 다른 닉네임도 중복으로 판단한다. 예를 들어 `Reader`가 사용 중이면
  `reader`로 회원을 생성할 수 없다.
- DB의 `UNIQUE(nickname)` 제약으로 동시 요청의 중복도 차단한다.

응답 `201`:
```json
{ "memberId": 1, "nickname": "민서" }
```

#### 닉네임 변경

`PUT /api/members/me/nickname`

요청:
```json
{ "nickname": "새닉네임" }
```

- 요청 회원 ID로 변경 대상을 찾고 해당 회원의 닉네임만 변경한다.
- 닉네임은 회원 생성과 동일하게 공백뿐인 값이 아닌 1~20자를 받는다. 앞뒤 공백을 자동으로 제거하지 않는다.
- 영문 대소문자와 악센트만 다른 닉네임도 중복으로 판단한다. 예를 들어 다른 회원이 `Reader`를 사용 중이면
  `reader`로 변경할 수 없다.
- 현재 닉네임을 다시 요청해도 성공해요. 다른 회원이 사용 중인 닉네임이면 `400 DUPLICATE_NICKNAME`과
  `이미 사용 중인 닉네임입니다.` 메시지를 반환해요. 동시 요청도 DB 유일성 제약으로 중복을 차단해요.
- 누락·`null`·잘못된 형식은 `400 INVALID_REQUEST`, 존재하지 않는 회원은 `400 MEMBER_NOT_FOUND`로 거절한다.
- 변경 후 조회하는 기존 댓글 작성자와 모임 회원 목록에도 현재 닉네임이 표시된다.
- 클라이언트는 성공 응답의 닉네임으로 기기에 저장한 닉네임과 화면 상태를 갱신해야 한다.

응답 `200`:
```json
{ "memberId": 1, "nickname": "새닉네임" }
```

닉네임 중복 응답 `400`:
```json
{ "code": "DUPLICATE_NICKNAME", "message": "이미 사용 중인 닉네임입니다." }
```

#### 설문 필요 여부 조회

`GET /api/members/me/survey-requirement`

요청 본문은 없다.

응답 `200`:
```json
{ "surveyRequired": true }
```

- 기간 제한 없이 모임 또는 공개방의 댓글 조회 기록이 하나라도 있으면 `true`를 반환한다.
- 댓글 작성 시 자동 생성되는 본인 조회 기록도 포함하므로, 댓글 작성 경험만 있어도 대상이 된다. 조회 기록이 없으면 `false`를 반환한다.
- 현재 남아 있는 댓글 조회 기록을 기준으로 판단한다. 댓글 삭제 시 연결된 조회 기록도 삭제되므로 대상 여부가 바뀔 수 있다.
- 이 API는 조회 기록을 변경하지 않으며, 설문 응답 완료 여부는 판단하지 않는다.

#### 계정 삭제
`DELETE /api/members/me`

요청 본문은 없다.

응답 `204 No Content`. 응답이 반환된 시점에 다음 삭제가 모두 완료된다.

- 요청 회원의 계정
- 요청 회원이 모임·공개방에 작성한 모든 댓글
- 요청 회원의 모든 모임 참여 기록과 저장된 진도
- 요청 회원의 모든 공개방 방문 기록과 저장된 진도
- 요청 회원에게 귀속된 모든 댓글 조회 상태
- 요청 회원이 누른 좋아요와 요청 회원이 작성한 댓글에 연결된 모든 좋아요
- 요청 회원이 차단했거나 요청 회원을 차단한 모든 차단 관계
- 요청 회원의 모든 기기에 등록된 알림 정보와 유형별 알림 설정도 삭제해요.

삭제된 댓글은 이후 서버 조회의 댓글 목록과 문장별 `commentCount`에서 제외된다.
다만 클라이언트가 이미 받은 댓글 문장 목록과 과거 집계는 현재 탐색 동안 유지할 수 있으며,
새 목록 요청부터 삭제를 반영한다.
삭제된 모임 참여 기록은 모임 상세의 `members`와 내 모임 목록의 `memberCount`에서 제외된다.
삭제된 회원의 공개방 방문은 인기순 집계에서도 제외한다. 공개방 자체와 다른 회원의 데이터는 유지한다.

삭제 성공 후 클라이언트는 기기에 저장한 회원 ID를 제거하고 최초 회원 생성 화면으로 이동한다.
삭제된 ID를 `X-Member-Id`로 사용하는 이후 요청은 `400` (`MEMBER_NOT_FOUND`)을 반환한다.

### 사용자 차단 관리

#### 차단 목록
`GET /api/members/me/blocks`

응답 `200`:
```json
{
  "blockedMembers": [
    { "memberId": 2, "nickname": "지수" }
  ]
}
```

- `blockedMembers`는 요청 회원이 차단한 회원만 반환한다.
- 닉네임 오름차순으로 정렬하고, 닉네임이 같으면 `memberId` 오름차순으로 정렬한다.

#### 사용자 차단
`PUT /api/members/me/blocks/{memberId}`

요청 본문은 없다. 응답 `204 No Content`.

- 차단은 서비스 전체에 적용되는 단방향 관계다. A가 B를 차단하면 A에게만 B의 댓글이 보이지
  않으며, B는 A의 댓글을 계속 볼 수 있다.
- 이미 차단한 회원을 다시 차단해도 `204`를 반환한다 (멱등).
- 자기 자신을 차단하려 하면 `400` (`CANNOT_BLOCK_SELF`)을 반환한다.
- 존재하지 않는 회원을 차단하려 하면 `400` (`MEMBER_NOT_FOUND`)을 반환한다.
- 차단은 양쪽 회원의 모임 참여 상태와 댓글 작성·수정·삭제 권한을 변경하지 않는다.

#### 사용자 차단 해제
`DELETE /api/members/me/blocks/{memberId}`

응답 `204 No Content`.

- 차단 관계가 없어도 `204`를 반환한다 (멱등).
- 존재하지 않는 회원이면 `400` (`MEMBER_NOT_FOUND`)을 반환한다.

### 최근 이용 기록

#### 통합 최근 읽기 (홈)

`GET /api/members/me/recent-reading`

공개방과 현재 참여 중인 모임에서 저장한 진도 중 `lastReadAt`이 가장 최근인 기록 하나를 반환한다.
방문만 하고 진도를 저장하지 않은 공개방은 후보가 아니며, 후보가 없으면 `204 No Content`다.
동일한 최신 시각의 후보가 여러 개면 그중 하나를 반환하며 동률 선택 기준에 의존하지 않는다.

공개방 응답 `200`:

```json
{
  "space": { "type": "PUBLIC_ROOM", "publicRoomId": 12 },
  "book": {
    "bookId": 1,
    "title": "운수 좋은 날",
    "authors": ["현진건"],
    "coverImageUrl": null,
    "passageCount": 312,
    "status": "ACTIVE"
  },
  "lastReadPassageSequence": 42,
  "lastReadSentenceId": 5012,
  "lastReadCharacterOffset": 7,
  "progressRate": 13,
  "lastReadAt": "2026-09-23T14:35:00"
}
```

모임인 경우 같은 응답 구조의 `space`가 다음 객체다.

```json
{ "type": "CLUB", "clubId": 1, "clubName": "교환독서 1기" }
```

| `space.type` | 필수 필드 | 포함하지 않는 필드 |
|---|---|---|
| `PUBLIC_ROOM` | `publicRoomId` | `clubId`, `clubName` |
| `CLUB` | `clubId`, `clubName` | `publicRoomId` |

- `space`, `book`, 진도 필드는 모두 필수이며 `null`이 아니다. `book.coverImageUrl`만 `null`일 수 있다.
  정밀 위치와 기존 데이터 보완 규칙은 [정밀 이어 읽기 위치](#정밀-이어-읽기-위치-구현-예정)을 따른다.
  Android는 `space.type`을 먼저 판별하여 해당 공간의 API·화면으로 이동한다.
- 탈퇴한 모임의 기록은 제외한다. 가장 최근 기록의 도서가 삭제됐더라도 건너뛰지 않고
  `book.status=DELETED`와 저장된 진도를 반환한다. Android는 이어 읽기를 막는다.

#### 방문한 공개방 목록

`GET /api/members/me/public-rooms`

요청 본문과 쿼리 파라미터는 없다. 응답 `200`:

```json
{
  "publicRooms": [
    {
      "publicRoomId": 12,
      "book": {
        "bookId": 1,
        "title": "운수 좋은 날",
        "authors": ["현진건"],
        "coverImageUrl": null,
        "passageCount": 312,
        "status": "ACTIVE"
      },
      "myProgress": null,
      "lastVisitedAt": "2026-09-23T14:30:00"
    }
  ]
}
```

- 각 항목은 [공개방 요약](#공개방-응답-데이터)과 `lastVisitedAt`(최근 방문 시각, `null` 불가)이다. 방마다 최대 한 항목만 반환한다.
- `lastVisitedAt` 내림차순이며 재방문하면 맨 앞으로 이동한다. 같은 시각끼리의 상대 순서는 보장하지 않는다.
- 삭제 도서의 공개방은 숨긴다. 남은 항목이 없으면 `publicRooms: []`다.
- 조회는 방문·진도·댓글 확인 상태를 변경하지 않는다.

## 2. 도서

### 도서 목록 · 검색 (모임 생성 시 선택용)
`GET /api/books?keyword={검색어}`

- `keyword`(선택): 제목 **또는** 작가 이름에 부분 일치하는 도서만 반환. 미지정·공백이면 전체 목록.
- 삭제된 도서는 목록과 검색 결과에서 제외한다.

응답 `200`:
```json
{
  "books": [
    {
      "bookId": 1,
      "title": "운수 좋은 날",
      "authors": ["현진건"],
      "coverImageUrl": "https://<public-base-url>/yeobaek/book-covers/550e8400-e29b-41d4-a716-446655440000",
      "publisher": "자체 제작",
      "publishedYear": 1924,
      "passageCount": 312,
      "genres": ["비극", "사실주의"],
      "hashtags": ["엇갈린하루", "가족"]
    }
  ]
}
```

### 도서 상세 + 목차
`GET /api/books/{bookId}`

응답 `200`:
```json
{
  "bookId": 1,
  "title": "운수 좋은 날",
  "authors": ["현진건"],
  "coverImageUrl": "https://<public-base-url>/yeobaek/book-covers/550e8400-e29b-41d4-a716-446655440000",
  "publisher": "자체 제작",
  "publishedYear": 1924,
  "passageCount": 312,
  "description": null,
  "pageCount": 28,
  "genres": ["비극", "사실주의"],
  "hashtags": ["엇갈린하루", "가족"],
  "chapters": [
    { "chapterId": 1, "title": "1장", "sequence": 1, "startPassageSequence": 1, "endPassageSequence": 105 }
  ]
}
```
- `coverImageUrl`: 공개 표지 이미지 URL. 표지가 없는 도서는 `null`이며 클라이언트가 기본 이미지를 표시한다.
- `startPassageSequence`/`endPassageSequence`: 해당 챕터에 속한 본문의 전체 순서 범위. 리더의 챕터 이동·범위 조회에 사용.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`). 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`).

- `description`: 책 소개. 없으면 `null`이며 클라이언트는 소개 영역을 생략한다.
- `genres`: 자유 입력 장르 목록. 한 책에 여러 장르를 지정할 수 있으며, 없으면 `[]`이다.
- `hashtags`: 해시태그 문구 목록. 없으면 `[]`이다.
- 두 필드는 도서 목록·상세, 공개방·모임의 책 정보, 관리자 도서 목록에 포함된다.
- `pageCount`: 본문을 700자당 1쪽으로 환산하여 올림한 정수. 실제 종이책 쪽수가 아니다.
  문단의 문장을 순서대로 합친 뒤 NFC 정규화하고 Unicode 코드 포인트를 센다. 공백·문장부호는 포함하고
  CR/LF/탭과 제목·목차·소개는 제외한다. 책 전체를 합산한 뒤 한 번만 올림한다.
  예: 198,376자 → 284쪽. API는 표시용 10쪽 단위 반올림을 하지 않는다.
- 기존 도서의 글자 수를 아직 보완하지 않았다면 `pageCount`는 `null`이다. 조회는 성공하며,
  기능 준비 완료 전 활성 도서의 미집계 건수가 0인지 확인한다.


기존 도서의 미집계 본문 글자 수는 앱 시작 시 Flyway V5 마이그레이션이 자동으로 보충한다.

## 3. 모임

### 모임 생성·참여·탈퇴

#### 모임 생성
`POST /api/clubs`

요청:
```json
{ "name": "교환독서 1기", "bookId": 1 }
```
- `name`: 1~20자, 공백만은 불가.

응답 `201` — 생성자는 자동으로 모임에 참여된다:
```json
{
  "clubId": 1,
  "name": "교환독서 1기",
  "joinCode": "A3F9KQ",
  "book": { "bookId": 1, "title": "운수 좋은 날", "authors": ["현진건"], "coverImageUrl": null, "passageCount": 312, "status": "ACTIVE" }
}
```
- `joinCode`: 서버 발급, 전역 unique, 영구 고정.
- 삭제된 도서 ID로 생성 시도: `400` (`BOOK_NOT_AVAILABLE`).

#### 참여 코드로 모임 참여
`POST /api/clubs/join`

요청:
```json
{ "joinCode": "A3F9KQ" }
```

- 참여 코드는 대문자·숫자 6자리이다. 누락·`null`·형식 오류는 `400` (`INVALID_REQUEST`)로 거부한다.

응답 `200`:
```json
{
  "clubId": 1,
  "name": "교환독서 1기",
  "book": { "bookId": 1, "title": "운수 좋은 날", "authors": ["현진건"], "coverImageUrl": null, "passageCount": 312, "status": "ACTIVE" }
}
```
- 존재하지 않는 코드: `400` (`JOIN_CODE_NOT_FOUND`). 이미 참여한 모임: `200`과 동일 응답 (멱등).
- 탈퇴한 모임에 재가입하면 기존 참여 정보와 진도를 복구한다.
- 삭제된 도서를 읽는 모임에는 새로 참여하거나 재가입할 수 없으며 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

#### 모임 탈퇴
`DELETE /api/clubs/{clubId}/members/me`

응답 `204 No Content`.

- 참여 정보는 삭제하지 않고 `LEFT`로 변경하며, 기존 댓글·작성자 정보·진도는 보존한다.
- 이미 탈퇴한 회원의 중복 요청도 `204`로 처리한다 (멱등).
- 가입 이력이 없는 회원: `403` (`NOT_CLUB_MEMBER`). 존재하지 않는 모임: `400` (`CLUB_NOT_FOUND`).
- 탈퇴 회원은 재가입 전까지 모임 상세·본문·진도·댓글 조회 및 작성과 기존 댓글 수정·삭제를 사용할 수 없다.

### 모임 목록·상세

#### 내 모임 목록
`GET /api/clubs`

응답 `200`:
```json
{
  "clubs": [
    {
      "clubId": 1,
      "name": "교환독서 1기",
      "memberCount": 4,
      "book": { "bookId": 1, "title": "운수 좋은 날", "authors": ["현진건"], "coverImageUrl": null, "passageCount": 312, "status": "DELETED" },
      "myProgress": {
        "lastReadPassageSequence": 42,
        "lastReadSentenceId": 5012,
        "lastReadCharacterOffset": 7,
        "progressRate": 13,
        "lastReadAt": "2026-08-05T14:30:00"
      }
    }
  ]
}
```
- `myProgress`: 아직 읽기 시작 전이면 `null`.
- `progressRate`: 0~100 정수 (반올림). `lastReadPassageSequence ÷ passageCount × 100`.
- 탈퇴한 모임은 목록에서 제외되며 `memberCount`는 참여 중인 회원만 집계한다.
- 삭제된 도서의 모임도 목록에서 제거하지 않는다. 도서 식별 정보와 저장된 진도는 그대로
  반환하고 `book.status`만 `DELETED`로 내려준다.

#### 모임 상세

- `GET /api/v2/clubs/{clubId}`는 모임 상세에 회원과 AI 참여자를 반환한다.
- `GET /api/clubs/{clubId}`는 구버전 호환 API다(deprecated). `members`에 회원만 반환하며, 원소는 `memberId`, `nickname`, `mine`, `blocked`로 구성된다.

응답 `200`:
```json
{
  "clubId": 1,
  "name": "교환독서 1기",
  "joinCode": "A3F9KQ",
  "book": { "bookId": 1, "title": "운수 좋은 날", "authors": ["현진건"], "coverImageUrl": null, "passageCount": 312, "status": "DELETED" },
  "myProgress": {
    "lastReadPassageSequence": 42,
    "lastReadSentenceId": 5012,
    "lastReadCharacterOffset": 7,
    "progressRate": 13,
    "lastReadAt": "2026-08-05T14:30:00"
  },
  "members": [
    { "memberId": 1, "nickname": "민서", "mine": true, "blocked": false,
      "type": "MEMBER", "aiParticipantId": null, "profileImageUrl": null },
    { "memberId": null, "nickname": "소크라테스", "mine": false, "blocked": false,
      "type": "AI", "aiParticipantId": 12, "profileImageUrl": "https://images.example/yeobaek/profiles/ai-personas/550e8400-e29b-41d4-a716-446655440000" }
  ]
}
```
- `myProgress`: 내 모임 목록과 동일 형태. 아직 읽기 시작 전이면 `null`.
- `members`는 참여 중인 회원과 AI를 반환한다. 회원을 먼저 반환한 뒤 AI를 나열한다.
  `type`은 `MEMBER` 또는 `AI`다. AI는 `memberId=null`, `mine=false`, `blocked=false`이며
  `aiParticipantId`와 `profileImageUrl`을 제공한다. 회원은 두 AI 필드가 `null`이다.
- `blocked`: 요청자가 해당 회원을 차단했는지 여부. 단방향 차단 관계만 반영하며 요청자 본인은
  항상 `false`다. 차단된 회원도 `members`와 `memberCount`에서 제외하지 않는다.
- 모임 미소속 회원: `403` (`NOT_CLUB_MEMBER`). 존재하지 않는 모임: `400` (`CLUB_NOT_FOUND`).
- 삭제된 도서의 기존 모임도 상세 정보를 반환한다. 모임·참여자·초대 코드·저장된 진도는
  유지하고 `book.status`를 `DELETED`로 반환하지만, 해당 코드로 신규 참여하는 요청은 차단한다.

### 모임 본문·진도

#### 모임 본문 범위 조회

- `GET /api/v2/clubs/{clubId}/passages?from={sequence}&to={sequence}`는 문장별 `commentCount`에 AI 답변을 포함한다.
- `GET /api/clubs/{clubId}/passages?from={sequence}&to={sequence}`는 구버전 호환 API다(deprecated). 문장별 `commentCount`에는 회원 댓글만 포함된다.

- `from`·`to`: 전체 순서 기준 범위 (양 끝 포함). `to - from + 1 ≤ 100`, 초과 시 `400`.
- 모임 미소속 회원: `403`.

응답 `200`:
```json
{
  "passages": [
    {
      "passageId": 1042,
      "sequence": 42,
      "chapterId": 2,
      "sentences": [
        {
          "sentenceId": 5012,
          "sequence": 1,
          "content": "새침하게 흐린 품이 눈이 올 듯하더니...",
          "commentCount": 3
        }
      ]
    }
  ],
  "resumePosition": {
    "lastReadPassageSequence": 42,
    "lastReadSentenceId": 5012,
    "lastReadCharacterOffset": 7
  }
}
```
- `resumePosition`: 요청 회원의 해당 모임 마지막 저장 위치. 기록이 없으면 `null`이다.
  객체가 있으면 위 세 필드는 모두 필수이며 `null`을 허용하지 않는다.
  조회 범위 밖의 저장 위치도 그대로 반환한다. `passages: []`여도 저장 기록이 있으면 객체를 반환한다.
- `resumePosition`은 반환된 본문의 시작 위치가 아니라 저장된 재개 위치다. 추가 본문 로딩·목차 이동·
  댓글 문장 이동 때는 자동 복원하지 않으며, 최초 이어 읽기에서만 사용한다. 현재 요청 범위 밖이면
  해당 문단이 포함된 범위를 먼저 불러온다. 본문 조회 자체는 저장 위치·`lastReadAt`을 변경하지 않는다.
- `Passage`는 문단을 나타내는 컨테이너이며 문단 원문이나 문단 전체 댓글 수를 별도 필드로 제공하지 않는다.
- `sentences`는 문단에 속한 문장을 `sequence` 오름차순으로 반환한다.
- 문장의 `sequence`는 해당 문단 안에서 1부터 시작하는 순서다. `commentCount`는 이 모임에서 해당
  문장에 작성된 댓글 중 요청자에게 보이는 댓글 수다. 요청자가 차단한 회원의 댓글은 집계에서 제외한다.
- 문장 `content`에는 원문의 공백과 개행이 그대로 포함된다. 서버는 앞뒤 공백을 제거하지 않으며,
  한 문단의 문장 `content`를 `sequence` 순서로 연결하면 원래 문단 원문이 복원된다.
- 모임 도서가 삭제된 경우 본문을 반환하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

#### 모임 진도 갱신 v2 (구현 예정)

`PUT /api/v2/clubs/{clubId}/progress`

요청:
```json
{ "passageId": 1042, "sentenceId": 5012, "characterOffset": 7 }
```

응답 `200`:
```json
{
  "lastReadPassageSequence": 42,
  "lastReadSentenceId": 5012,
  "lastReadCharacterOffset": 7,
  "progressRate": 13,
  "lastReadAt": "2026-08-05T14:30:00"
}
```
- 항상 마지막 열람 본문으로 덮어쓴다 (앞부분 재열람 시 진도율 후퇴 — PRD 3.4 트레이드오프).
- 클라이언트는 일반 뷰어를 종료할 때 화면 상단 읽기 위치의 문단 ID·문장 ID·offset으로 호출한다.
  v2의 필수 필드 검증·복원은 [정밀 이어 읽기 위치](#정밀-이어-읽기-위치-구현-예정)을 따른다. 본문을 읽는 동안에는 진도 갱신
  호출을 늘리지 않고, 댓글 발견 API에 현재 문단 ID를 조회 경계로 전달한다.
- 모임 도서가 삭제된 경우 저장된 진도를 변경하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

#### 모임 진도 갱신 v1 (구버전 호환)

`PUT /api/clubs/{clubId}/progress`

요청:

```json
{ "passageId": 1042 }
```

응답 `200` (기존 구조 유지):

```json
{
  "lastReadPassageSequence": 42,
  "progressRate": 13,
  "lastReadAt": "2026-08-05T14:30:00"
}
```

- 서버가 요청 문단의 첫 문장 ID와 offset `0`으로 보정해 저장한다. v1 응답에는 정밀 위치를
  추가하지 않지만, 조회 API에서는 보정된 위치를 반환한다.
- 권한·도서 이용 가능 여부·문단 소속 검증 및 최근 열람 덮어쓰기 정책은 v2와 동일하다.
  최신 클라이언트는 v2를 사용한다.

### 모임 댓글

#### 탑바 새 댓글 개수

- `GET /api/v2/clubs/{clubId}/comments/new-count?currentPassageId={passageId}`는 AI 답변까지 집계한다.
- `GET /api/clubs/{clubId}/comments/new-count?currentPassageId={passageId}`는 구버전 호환 API다(deprecated). 회원 댓글만 집계한다.

- `currentPassageId`(필수): 댓글 발견 진도 경계로 사용할 일반 뷰어의 현재 문단 ID다. 이 문단까지를
  진도 안쪽으로 계산한다. 값이 없거나 숫자가 아니거나, 해당 모임 도서에 속한 문단이 아니면 `400`
  (`INVALID_REQUEST`)을 반환한다.

응답 `200`:
```json
{ "newCommentCount": 3 }
```

- 현재 진도 안쪽에 있으면서 `NEW`인 보이는 댓글의 총개수다. 미래 진도의 `NEW` 댓글은 세지 않는다.
- 기능 도입 후 본인이 작성한 댓글은 생성 즉시 `VIEWED`이므로 개수에 포함되지 않는다.
  기능 도입 전에 작성한 본인 댓글은 확인 기록이 없으므로 `NEW`이며 다른 기존 댓글과 동일하게 처리한다.
- 조회 상태를 변경하지 않는 부작용 없는 API다. 호출 시점과 주기는 클라이언트가 결정하며,
  서버 푸시는 이 계약의 범위에 포함하지 않는다.
- 모임이 존재하지 않거나 참여 중인 회원이 아니면 `403` (`NOT_CLUB_MEMBER`)을 반환한다.
  모임 도서가 삭제된 경우 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

#### 댓글 문장 목록 전체 조회 (deprecated)
`GET /api/clubs/{clubId}/commented-sentences?currentPassageId=1042`

구버전 호환 API다. 회원 댓글만 대상으로 기존 응답과 정렬을 유지한다. AI 답변을 볼 수 있는 앱은 아래 v3 API를 사용한다.

- `currentPassageId`(필수 쿼리 파라미터): 요청 시점의 일반 뷰어 현재 문단 ID다. 이 문단까지를
  진도 안쪽으로 계산한다. 값이 없거나 숫자가 아니거나 해당 모임 도서의 문단이 아니면 `400`
  (`INVALID_REQUEST`)을 반환한다.
- 모임 책 전체에서 보이는 댓글이 있는 모든 문장을 한 번에 반환한다. 페이지 크기와 커서를
  사용하지 않으며 서버에 탐색별 스냅샷을 저장하지 않는다.
- 클라이언트는 받은 목록·순서·집계·가림 상태를 현재 탐색 동안 유지한다. 이후 댓글 작성·수정·삭제,
  조회 상태 또는 차단 관계 변경과 작성자 계정 삭제가 발생해도 이미 받은 목록은 유지할 수 있다.
  목록을 새로 요청하면 현재 데이터와 요청의 `currentPassageId`를 반영한다.
- 댓글 상세 조회에는 현재 가시성·인가를 적용한다. 과거 목록에 있던 문장도 현재 댓글이 모두
  삭제됐거나 차단됐다면 상세 응답의 댓글은 빈 배열일 수 있다.
- 당장은 모임당 문장 데이터가 수천 개 미만일 것으로 예상해 전체 응답을 선택했다. 네트워크 비용이
  문제가 되면 이 API의 하위호환을 유지하고 페이지네이션을 적용한 새 API를 제공한다.

응답 `200`:
```json
{
  "commentedSentences": [
    {
      "sentenceId": 5012,
      "content": "새침하게 흐린 품이 눈이 올 듯하더니...",
      "passageId": 1043,
      "passageSequence": 43,
      "sentenceSequence": 1,
      "future": true,
      "commentCount": 3,
      "unreadCommentCount": 2,
      "contentVisibility": "REVEAL_REQUIRED",
      "latestCommentCreatedAt": "2026-08-05T14:30:00"
    }
  ]
}
```

- `commentedSentences`에는 모임 책 전체에서 요청 회원에게 보이는 댓글이 하나라도 있는 문장을
  담는다. 댓글 본문과 작성자 정보는 포함하지 않으며, 문장 선택 후 댓글 상세 조회 API를 사용한다.
- `commentCount`는 해당 문장에서 요청 회원에게 보이는 전체 댓글 수다.
  `unreadCommentCount`는 그중 상태가 `NEW`인 댓글 수이며 `0` 이상 `commentCount` 이하다.
- 댓글 문장 목록 조회는 조회 상태를 변경하지 않는다. 같은 문장을 목록에서 여러 번 보더라도
  `unreadCommentCount`는 줄어들지 않으며, 댓글 상세 조회가 성공한 뒤 목록을 새로 요청할 때 갱신된다.
- `future`는 목록 요청의 `currentPassageId`를 기준으로 해당 문장이 진도 밖인지 나타낸다.
- `contentVisibility`는 문장 내용을 최초에 바로 노출할 수 있는지 나타내는 서버의 권위 있는
  정책 값이다.
  - `VISIBLE`: 문장 내용을 바로 노출할 수 있다.
  - `REVEAL_REQUIRED`: 사용자의 명시적인 해제 동작 전까지 문장 내용을 가려야 한다.
- 서버는 `future=true`이면서 `unreadCommentCount>0`일 때만 `REVEAL_REQUIRED`를 반환하고, 그 외에는
  `VISIBLE`을 반환한다. 클라이언트는 `future`와 `unreadCommentCount`를 조합해 노출 정책을 다시
  계산하지 않고 `contentVisibility`를 따른다.
- `REVEAL_REQUIRED`여도 응답의 `content`는 포함한다. 클라이언트는 블러·덮개 등 구체적인 표현과
  사용자가 현재 화면에서 해제했는지를 관리한다. 해제만으로 서버 상태와 응답 필드는 변경되지 않는다.
- 정렬 그룹은 다음 순서다. 같은 그룹에서는 책의 앞부분에 있는 문장이 먼저 오도록
  `passageSequence` 오름차순, 같은 문단에서는 `sentenceSequence` 오름차순으로 정렬한다.
  두 순번이 모두 같으면 `sentenceId` 내림차순으로 정렬한다.
  `latestCommentCreatedAt`은 응답에 포함하지만 정렬 기준으로 사용하지 않는다.
  1. `future=false`이고 `unreadCommentCount>0`인 새 댓글 문장
  2. `future=true`이고 `unreadCommentCount>0`인 미래 문장
  3. 진도와 관계없이 `unreadCommentCount=0`인 확인한 문장
- 결과가 비어 있으면 `commentedSentences`는 빈 배열이다.
- 모임이 존재하지 않거나 참여 중인 회원이 아니면 `403` (`NOT_CLUB_MEMBER`)을 반환한다.
  모임 도서가 삭제된 경우 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

#### 댓글 문장 목록 조회 v2
`GET /api/v2/clubs/{clubId}/commented-sentences?currentPassageId=1042&filter=ALL`

모임의 v2 경로는 구버전 호환 API다(deprecated). 회원 댓글만 대상으로 문장을 조회하고 집계한다.
`GET /api/v3/clubs/{clubId}/commented-sentences`는 AI 답변도 포함한다. 두 버전은 전체 댓글·새 댓글 탭의 문장 목록을 책 순서로 반환한다.
요청·응답 형태와 탭 동작은 아래 규칙을 따른다. 공개방의 v2 경로에도 같은 요청·응답 형태와 탭 동작을 적용한다.

필수 쿼리:

- `currentPassageId`는 현재 읽고 있는 문단 ID다. 저장 진도와 별개로 목록 범위와 미래 문장 가림을 판단하는 기준이다.
- `filter=ALL`(전체 댓글)은 보이는 댓글이 있는 책 전체의 문장을 반환한다.
- `filter=NEW`(새 댓글)는 현재 문단까지 `unreadCommentCount > 0`인 문장만 반환한다.

필수 값 누락, 형식 오류, `ALL`·`NEW` 이외의 `filter` 값은 `400 INVALID_REQUEST`다.

응답은 `200 {"commentedSentences": [...]}`이며, 문장 항목의 10개 필드는 [기존 목록 응답](#댓글-문장-목록-전체-조회-deprecated)과 같다.
결과가 없으면 빈 배열이다. 차단·접근 권한·도서 검증과 전체 반환·탐색 중 목록 유지 규칙도 기존과 같다.

- **정렬:** `passageSequence` 오름차순 → `sentenceSequence` 오름차순.
- **댓글 수:** `commentCount`는 보이는 전체 댓글 수, `unreadCommentCount`는 그중 미확인 수다.
- `ALL`에서 `future=true`이고 `unreadCommentCount > 0`이면 `contentVisibility=REVEAL_REQUIRED`다.
  그 외에는 `VISIBLE`이다. `content`는 항상 포함하므로 클라이언트가 `contentVisibility`에 따라 가린다.
- **읽음 처리:** 목록 조회는 댓글 확인 상태·저장 진도·방문 시각을 변경하지 않는다.
  댓글 상세 조회 후 목록을 다시 요청하면 읽은 댓글이 반영되고, 미확인 댓글이 없어진 문장은 `NEW`에서 빠진다.
- 상단 배지와 `NEW`는 둘 다 현재 문단까지를 대상으로 한다. 배지는 미확인 댓글 수를 표시하고, `NEW`는 해당 댓글이 달린 문장 목록을 반환한다.

#### 문장의 댓글 상세 조회 + 직접 확인
`POST /api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views`

회원 댓글과 AI 답변을 조회하고 반환한 댓글을 읽음 처리한다. 요청 본문은 없다.

`POST /api/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views`는 구버전 호환 API다(deprecated).
회원 댓글만 조회하고 읽음 처리하며, 기존 필드 `commentId`, `memberId`, `nickname`, `content`, `createdAt`, `updatedAt`, `mine`, `likeCount`, `likedByMe`를 반환한다.

응답 `200` — 작성일 오름차순:
```json
{
  "comments": [
    {
      "commentId": 7,
      "memberId": 2,
      "nickname": "지수",
      "content": "이 문장에서 멈칫했어요.",
      "createdAt": "2026-08-05T14:30:00",
      "updatedAt": null,
      "mine": false,
      "likeCount": 3,
      "likedByMe": true,
      "writerType": "MEMBER",
      "aiParticipantId": null,
      "profileImageUrl": null,
      "questionTargetAiParticipantId": null,
      "questionTargetName": null,
      "aiReplyStatus": null
    }
  ]
}
```
- 응답 생성과 함께 그 시점에 요청 회원에게 보이는 해당 문장의 댓글을 모두 `VIEWED`로
  전환한다. 응답 생성과 상태 전환은 서버 트랜잭션 하나로 처리한다. 서버가 트랜잭션을 완료하지
  못하면 상태를 변경하지 않지만, 커밋 후 네트워크에서 응답만 유실된 경우에는 상태 전환이 유지된다.
- `mine`은 요청자 본인 작성 여부다. `updatedAt`은 수정된 적 없으면 `null`이다.
- `writerType`은 `MEMBER` 또는 `AI`다. AI 댓글은 `memberId=null`이며 `nickname`에 페르소나 이름,
  `aiParticipantId`에 모임 참여 ID, `profileImageUrl`에 이미지를 반환한다. 회원 댓글의 두 AI 작성자 필드는 `null`이다.
- AI 질문은 `questionTargetAiParticipantId`와 `questionTargetName`으로 구분한다. 일반 댓글과
  AI 답변은 두 필드가 `null`이다. AI가 추방된 뒤 보존된 댓글도 작성자 정보를 제공한다.
- `aiReplyStatus`는 AI 질문의 답변 상태다. `PENDING`이면 작성자와 다른 모임 회원 모두 해당
  `commentId`로 답변 조회 API를 호출해 게시를 기다릴 수 있다. 그 밖의 상태로는
  `SUCCEEDED`(게시), `FAILED`(생성 실패. 나중에 답변이 달릴 수 있음),
  `REJECTED`(외부 AI가 정책 위반으로 거절함. 같은 질문의 다른 처리가 성공하면 답변이 게시될 수 있음),
  `CANCELLED`(취소 또는 답변 삭제)가 있다.
  연결된 작업이 없으면 `null`이다.
- `likeCount`: 좋아요 총개수(0 이상의 정수). `likedByMe`: 요청 회원의 좋아요 여부(boolean).
  댓글 조회(호환 API 포함)·작성·수정 응답에 두 필드를 항상 포함하며 `null`을 허용하지 않는다.
  새 댓글은 `likeCount: 0`, `likedByMe: false`로 시작한다.
- 요청자가 차단한 회원이 작성한 댓글은 결과에서 제외한다. 차단은 단방향이므로 차단된 회원의
  조회 결과에서는 차단자의 댓글이 계속 보인다.
- 모임에서 탈퇴했지만 계정은 유지 중인 작성자의 댓글도 닉네임과 내용을 변경하지 않고 일반
  댓글과 동일하게 반환한다.
- 존재하지 않는 모임은 `400` (`CLUB_NOT_FOUND`), 모임 미소속 회원은 `403`
  (`NOT_CLUB_MEMBER`), 존재하지 않는 문장은 `400` (`SENTENCE_NOT_FOUND`), 문장은 존재하지만
  모임 도서에 속하지 않으면 `400` (`SENTENCE_NOT_IN_CLUB_BOOK`)을 반환한다.
- 모임 도서가 삭제된 경우 보존된 댓글을 반환하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

#### 문장의 댓글 목록 (deprecated)
`GET /api/clubs/{clubId}/sentences/{sentenceId}/comments`

기존 앱 호환 경로다. 구버전 `POST` 댓글 상세와 같은 회원 댓글 응답을 반환하고, 보이는 회원 댓글을 읽음 처리한다.

#### 댓글 작성
`POST /api/v2/clubs/{clubId}/sentences/{sentenceId}/comments`

`POST /api/clubs/{clubId}/sentences/{sentenceId}/comments`는 구버전 호환 API다(deprecated). 일반 댓글을 작성하고 기존 댓글 필드로 응답한다.

v2 요청 예시
```json
{ "content": "이 문장에서 멈칫했어요." }
```
- `content`는 1~1000자다.
- `questionTargetAiParticipantId`를 추가하면 해당 모임에 참여 중인 AI에게 질문한다. 생략하거나 `null`이면 일반 댓글이다.
  예를 들어 `{"content":"이 문장은 어떻게 이해하면 될까요?","questionTargetAiParticipantId":12}`로 요청한다.

응답 `201`은 같은 버전의 댓글 목록 원소와 동일한 형태이며 `mine=true`다. AI 질문이면 질문 저장과 답변 접수가 끝났다는 의미다.
AI 질문 작성 응답의 `aiReplyStatus`는 `PENDING`이며 `commentId`로 답변을 기다릴 수 있다.

- 작성자의 조회 상태는 생성 즉시 `VIEWED`다. 다른 회원에게는 `NEW`로 시작한다.
- 모임 도서가 삭제된 경우 댓글을 저장하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

### 모임 AI 참여·답변

모든 도서의 모임에서 공통 페르소나를 초대할 수 있다. 초대·추방과 목록 조회는 모임 구성원이
사용한다. AI 참여 관리·답변 조회의 업무 오류는 HTTP 400과 응답 본문의 `code`로 구분한다.

#### AI 초대와 조회

`GET /api/clubs/{clubId}/ai-personas/invitable`은 이 모임에 참여 중인 AI를 제외한 공통 페르소나를 반환한다.

응답 `200` 예시

```json
[
  {
    "personaId": 3,
    "name": "소크라테스",
    "profileImageUrl": "https://images.example/yeobaek/profiles/ai-personas/550e8400-e29b-41d4-a716-446655440000"
  }
]
```

`POST /api/clubs/{clubId}/ai-participants`에 초대할 공통 페르소나 ID를 보낸다. 예를 들어 `{"personaId":3}`을 보낸다.
추방했던 페르소나를 다시 초대하면 이전과 같은 `aiParticipantId`로 복원되며, 그 AI가 남긴 댓글과 받은 질문도 이어진다.
자동 댓글은 추방 전에 단 구간에 다시 달리지 않는다. 추방 때문에 달리지 못했거나, 생성에 실패했거나, 추방하며 지운 자동 댓글의 구간에는 다시 달릴 수 있다.
이미 참여 중이면 `400 AI_ALREADY_PARTICIPATING`을 반환한다. 여러 회원이 같은 페르소나를 동시에 초대하면
늦은 요청은 성공하거나 같은 오류를 받으며, 어느 경우에도 그 페르소나의 참여자는 하나다.

응답 `201` 예시

```json
{
  "aiParticipantId": 12,
  "personaId": 3,
  "name": "소크라테스",
  "profileImageUrl": "https://images.example/yeobaek/profiles/ai-personas/550e8400-e29b-41d4-a716-446655440000"
}
```

`GET /api/clubs/{clubId}/ai-participants`는 모임에 참여 중인 AI를 위 객체의 배열로 반환한다(`200`).
질문 작성에는 모임에 참여 중인 AI의 `aiParticipantId`를 사용한다. 두 조회 API 모두
결과가 없으면 `[]`를 반환한다. 존재하지 않는 페르소나는 `400 AI_PERSONA_NOT_FOUND`,
대상 모임에 참여 중이지 않은 AI는 `400 AI_PARTICIPANT_NOT_FOUND`로 구분한다.

#### AI 추방

`DELETE /api/clubs/{clubId}/ai-participants/{aiParticipantId}?deleteComments={boolean}`

`deleteComments`는 필수다. `true`이면 AI가 작성한 기존 댓글을 삭제하고, `false`이면 보존한다.
추방한 AI는 모임 참여자 목록에서 빠지고 새 질문의 대상으로 지정할 수 없다. 사용자가 남긴 질문은 보존하고 대기·처리 중이거나 실패한 답변·자동 댓글 생성을 취소한다. 성공 응답은 본문 없는 `204`다.

#### 질문하고 답변 받기

`GET /api/clubs/{clubId}/comments/{questionCommentId}/ai-reply`

`questionCommentId`는 AI에게 질문한 댓글의 ID다. 해당 질문을 볼 수 있는 모임 회원은
최대 12초 동안 답변을 기다릴 수 있다.

연동 예시

1. 초대 응답이나 모임의 AI 참여자 목록에서 `aiParticipantId`를 확인한다.
2. v2 문장 댓글 작성 요청에 이 값을 `questionTargetAiParticipantId`로 넣는다.
3. 질문 작성 응답이나 v2 댓글 상세에서 `aiReplyStatus: "PENDING"`인 질문의 `commentId`로 위 API를 호출한다.

- `200`이면 AI 답변 댓글을 반환하고 해당 회원의 읽음 상태에 반영한다. 응답 형식은 v2 댓글 상세
  목록의 원소와 같다. AI 답변은 질문과 같은 문장에 게시된다.
- 본문 없는 `204`는 대기 시간 안에 답변이 준비되지 않았다는 뜻이다.
  계속 기다리려면 같은 `questionCommentId`로 다시 요청할 수 있다.
- `400 AI_REPLY_JOB_NOT_FOUND`이면 볼 수 있는 질문에 연결된 답변 작업이 없다.
- `400 AI_REPLY_FAILED`이면 답변 생성에 실패했다. 사용자 질문은 그대로 남는다.
  외부 AI의 일시적인 오류는 서버가 다시 시도하며, 그동안에는 `204`로 응답한다.
  첫 시도부터 약 4시간 안에 답변을 만들지 못하면 이 코드로 응답한다. 나중에 답변이 달릴 수 있다.
- `400 AI_REPLY_REJECTED`이면 외부 AI가 질문을 정책 위반으로 거절했다. 사용자 질문은 그대로 남는다.
  서버는 다시 시도하지 않는다. 다만 처리가 멈춰 같은 질문을 두 번 생성한 경우 다른 처리가 성공하면
  답변이 게시될 수 있다.
- `400 AI_REPLY_CANCELLED`이면 질문 삭제·AI 추방으로 생성이 취소됐거나 답변이 삭제됐다.
  질문이 삭제됐으면 답변 게시 여부와 관계없이 질문 작성자와 다른 모임 회원 모두에게 이 코드로 응답한다.
- 질문을 삭제해도 이미 게시된 AI 답변 댓글은 삭제하지 않고 문장에 남긴다.

이미 끝난 작업은 대기하지 않고 응답한다. 답변 조회 응답과 v2 댓글 목록에 있는 같은 답변은 동일한 `commentId`를 갖는다.
두 응답을 같은 화면에 표시하는 경우 이 ID를 기준으로 댓글을 중복 표시하지 않을 수 있다.

### 모임 알림

#### 기기별 모임 알림 설정

`GET /api/clubs/{clubId}/notifications/preferences?fid={FID}`

현재 회원이 등록한 기기의 해당 모임 알림 설정을 조회하고 `200`을 반환해요.

```json
{ "enabled": true }
```

모임별 알림 설정의 기본값은 ON이에요.

`PATCH /api/clubs/{clubId}/notifications/preferences?fid={FID}`

```json
{ "enabled": false }
```

- `enabled`는 필수예요. 누락·null은 `400 INVALID_REQUEST`로 거부해요.
- 변경 성공 시 `204 No Content`와 빈 본문을 반환해요.
- 회원·FID에 맞는 등록이 없으면 `400 NOTIFICATION_REGISTRATION_NOT_FOUND`를 반환해요.
- FID 누락·형식 오류는 `400 INVALID_REQUEST`로 거부해요.
- 해당 회원이 참여 중인 모임만 조회·변경할 수 있어요. 참여 중이 아니거나 모임이 없으면
  `403 NOT_CLUB_MEMBER`를 반환해요.
- OFF는 해당 기기에서 해당 모임의 `CLUB_JOIN`·`CLUB_COMMENT`를 모두 제외해요.
  다른 기기·다른 모임·공개방 댓글 알림에는 영향을 주지 않아요.
- 실제 발송에는 전체 설정, 해당 유형 설정, 해당 모임 설정이 모두 ON이어야 해요.
- 같은 회원·FID의 재등록과 모임 탈퇴 후 재가입은 저장된 모임 설정을 유지해요.
  기기의 [알림 등록](#알림-등록) 또는 모임이 삭제되면 관련 설정도 삭제해요. 새 알림 등록의 기본값은 ON이에요.
- 최초 발송과 각 재시도 직전에 모임 설정과 참여 상태를 확인해요.
  조회 이후 설정 변경이나 이미 FCM에 접수된 메시지의 취소는 보장하지 않아요.

#### 모임 입장 푸시 데이터

가입 트랜잭션 커밋 후 비동기로 발송해요. 입장자 본인·탈퇴자·입장자를 차단한 수신자는 제외하고,
전체 설정·`clubJoin`·해당 모임 설정이 모두 ON인 기기를 선택해요.

```json
{ "type": "CLUB_JOIN", "clubId": "5", "memberId": "7" }
```

`memberId`는 입장한 회원 ID예요. 알림 클릭 시 모임 화면으로 이동하는 처리는 앱에서 연결해야 해요.
알림 실패나 실행기 포화로 가입을 롤백하지 않아요. 실패·재시도는 기존 알림 정책을 재사용하며,
입장 시각부터 30분이 지나면 종료하고 최초 발송 외 최대 5회, 접수 불명확은 최대 1회 추가 시도해요.

저장 구조와 신규 유형 추가 절차는 [알림 설정 구현 설명](../backend/docs/알림_설정.md)을 참고해요.

## 4. 공개방

### 공개방 공통 규칙과 데이터

#### 공개방 범위와 공통 규칙

- 이용 가능한 책마다 공개방을 하나 제공한다. 공개방에는 모임 이름·참여 코드·가입/탈퇴 상태가 없다.
  생성·삭제·가입/탈퇴 API는 제공하지 않는다.
- `X-Member-Id`로 식별한 회원이 모임 가입 없이 이용한다. 비회원 접근은 허용하지 않는다.
- 공개방의 진도·댓글·댓글 확인 상태는 같은 책의 다른 모임과 분리한다.
  방문 기록은 읽기·댓글 기능을 사용할 수 있는 권한의 조건이 아니다.
- 리뷰는 제공하지 않는다.
- `publicRoomId`는 책·모임 ID와 별개의 식별자다. 클라이언트는 ID를 서로 변환하거나 값이 같다고
  가정하지 않는다. 신규 계약의 ID는 양의 64비트 정수이며, 순서·내부 저장 구조를 의미하지 않는다.
- 전체 공개방과 방문한 공개방은 모두 **전체 반환**하며 페이지네이션 필드·파라미터를 제공하지 않는다.
- 인원수·누적 방문 회원 수 필드는 응답에 포함하지 않는다.
- 독서·댓글의 공통 계약은 [정밀 이어 읽기 위치](#정밀-이어-읽기-위치-구현-예정)와 [댓글 공통 규칙](#댓글-공통-규칙)을 따른다.
- 공개방 목록·상세·본문과 통합 최근 읽기 조회는 방문·진도·댓글 확인 상태를 변경하지 않는다.

#### 공개방 응답 데이터

표의 필드는 모두 존재한다. `null` 허용을 명시한 필드만 `null`일 수 있다.

| 구조 | 필드 | 타입·의미 |
|---|---|---|
| 도서 요약 | `bookId` | 도서 ID |
| 도서 요약 | `title` | 문자열, 제목 |
| 도서 요약 | `authors` | 문자열 배열, 작가명 |
| 도서 요약 | `coverImageUrl` | 문자열 또는 `null`; 없으면 클라이언트 기본 표지 사용 |
| 도서 요약 | `passageCount` | 정수, 전체 문단 수 |
| 도서 요약 | `status` | `ACTIVE`일 때만 읽기 허용 |
| 진도 | `lastReadPassageSequence` | 정수, 최근 열람 문단의 도서 전체 순서 |
| 진도 | `lastReadSentenceId` | 문장 ID. 기존 기록·v1 저장 요청은 저장 문단의 첫 문장 ID로 보완 |
| 진도 | `lastReadCharacterOffset` | 0부터 시작하는 UTF-16 코드 단위 offset. 기존 기록·v1 저장 요청은 `0`으로 보완 |
| 진도 | `progressRate` | 0~100 정수. `lastReadPassageSequence / passageCount * 100` 반올림 |
| 진도 | `lastReadAt` | 마지막 진도 저장 시각 |
| 공개방 요약 | `publicRoomId` | 공개방 ID |
| 공개방 요약 | `book` | 도서 요약 |
| 공개방 요약 | `myProgress` | 진도. 저장한 적이 없으면 `null` |

`myProgress=null`이면 첫 문단부터 시작한다. 저장 위치의 복원은 [정밀 이어 읽기 위치](#정밀-이어-읽기-위치-구현-예정)를 따른다.

#### 공개방의 삭제 도서와 오류

| 영역 | 도서 삭제 후 동작 |
|---|---|
| 전체·방문 공개방 목록 | 해당 공개방을 숨김 |
| 이미 아는 ID로 공개방 정보 조회 | 식별 정보·저장 진도와 `book.status=DELETED` 반환 |
| 통합 최근 읽기 | 가장 최근이면 기록과 `DELETED` 유지, 다른 책으로 대체하지 않음 |
| 방문 기록 | `400 BOOK_NOT_AVAILABLE`, 방문 시각 갱신 없음 |
| 목차·본문·진도·댓글 조회/작성/수정/삭제/신고·좋아요 | `400 BOOK_NOT_AVAILABLE` |

도서 삭제만으로 기존 댓글·진도·방문 기록·좋아요를 지우지는 않는다. 삭제 도서에서 읽기·댓글 기능을
다시 제공하는 계약은 이번 범위에 포함하지 않는다.

| 조건 | HTTP | `code` |
|---|---|---|
| 회원 헤더 누락·형식 오류, 입력 필드·쿼리·경로 ID 형식 오류 | 400 | `INVALID_REQUEST` |
| 존재하지 않는 요청 회원 | 400 | `MEMBER_NOT_FOUND` |
| 존재하지 않는 공개방 | 400 | `PUBLIC_ROOM_NOT_FOUND` |
| 삭제 도서에서 위 표의 읽기·변경 동작 시도 | 400 | `BOOK_NOT_AVAILABLE` |
| 진도 요청의 문단이 없거나 다른 책 소속 | 400 | `PASSAGE_NOT_FOUND` |
| 진도 요청에 값이 있는 문장 ID가 존재하지 않음 | 400 | `SENTENCE_NOT_FOUND` |
| 진도 v2 필드 누락·`null`, 문장이 요청 문단 소속이 아님, 필드 타입·범위·문자 경계 오류 | 400 | `INVALID_REQUEST` |
| 댓글 발견 요청의 현재 문단이 없거나 다른 책 소속 | 400 | `INVALID_REQUEST` |
| 댓글 상세·작성 요청의 문장이 없거나 다른 책 소속 | 400 | `SENTENCE_NOT_FOUND` |
| 없는 댓글 또는 신고·좋아요 요청자에게 보이지 않는 댓글 | 400 | `COMMENT_NOT_FOUND` |
| 본인 댓글 신고 | 400 | `CANNOT_REPORT_OWN_COMMENT` |
| 타인 댓글 수정·삭제 | 403 | `NOT_COMMENT_OWNER` |

공개방 경로에는 `NOT_CLUB_MEMBER`를 적용하지 않는다. 여러 오류 조건을 동시에 만족할 때
코드의 우선순위는 별도 보장하지 않는다.

### 공개방 목록·상세

#### 공개방 목록과 검색

`GET /api/public-rooms?keyword={검색어}&sort=MOST_VISITED`

| 쿼리 | 필수 | 계약 |
|---|---|---|
| `keyword` | 아니오 | 도서 제목 **또는** 작가 이름에 부분 일치하는 공개방만 반환. 미지정·빈 문자열·공백만 있으면 전체 목록 |
| `sort` | 아니오 | 생략하면 서비스 기본 정렬. 현재 명시적으로 지원하는 값은 `MOST_VISITED` |

- 현재 기본 정렬과 `MOST_VISITED`는 **중복을 제외한 누적 방문 회원 수 내림차순**이다.
  한 회원의 같은 방 재방문은 순위 계산에 사용하는 회원 수를 늘리지 않는다.
- 생략한 `sort`의 기본 기준은 서비스 정책에 따라 향후 바뀔 수 있다. 명시한 `MOST_VISITED`의
  의미를 주간 독서순이나 주간 댓글순으로 바꾸지는 않는다.
- 향후 정렬은 별도 `sort` 값으로 추가한다. 최근 7일 독서순·댓글순의 값 이름과 집계 정책은
  아직 지원 계약에 포함하지 않는다. 정렬이 추가되어도 같은 목록 경로와 응답 구조를 사용한다.
- 빈 문자열 또는 지원하지 않는 `sort`는 `400 INVALID_REQUEST`다. 무시하거나 기본값으로 대체하지 않는다.
- 작가가 여러 명이면 한 명의 이름에만 일치해도 포함하며, 공개방 하나는 결과에 한 번만 반환한다.
- 방문한 공개방도 포함하며, 삭제 도서의 공개방은 제외한다.
- 같은 누적 방문 회원 수 사이의 상대 순서는 보장하지 않는다. 클라이언트는 자체 재정렬하지 않고
  서버가 반환한 배열 순서를 표시한다.

응답 `200`:

```json
{
  "publicRooms": [
    {
      "publicRoomId": 12,
      "book": {
        "bookId": 1,
        "title": "운수 좋은 날",
        "authors": ["현진건"],
        "coverImageUrl": null,
        "passageCount": 312,
        "status": "ACTIVE"
      },
      "myProgress": null
    }
  ]
}
```

결과가 없으면 `publicRooms: []`다.

#### 공개방 상세

`GET /api/public-rooms/{publicRoomId}`

응답 `200`은 공개방 요약에 `lastVisitedAt`을 추가한 객체다.

```json
{
  "publicRoomId": 12,
  "book": {
    "bookId": 1,
    "title": "운수 좋은 날",
    "authors": ["현진건"],
    "coverImageUrl": null,
    "passageCount": 312,
    "status": "ACTIVE"
  },
  "myProgress": null,
  "lastVisitedAt": null
}
```

- 방문 기록이 없으면 `lastVisitedAt=null`이다. 방문 여부와 관계없이 조회할 수 있다.
- 목차는 `book.bookId`로 기존 `GET /api/books/{bookId}`를 호출해 얻는다.
- 삭제된 책도 이미 알고 있는 공개방 ID로 조회하면 식별 정보·저장 진도와 `book.status=DELETED`를
  반환한다. 이 조회는 읽기 허용을 뜻하지 않는다.

### 공개방 방문

#### 공개방 방문 기록

`POST /api/public-rooms/{publicRoomId}/visits`

요청 본문은 없다. 응답 `204 No Content`.

- 클라이언트는 공개방 독서 화면에 진입하면 즉시 호출한다. 목록 카드·진입 확인창을 보는 것만으로
  호출하지 않는다.
- 성공하면 최초 방문은 방문 목록에 추가하고, 재방문은 `lastVisitedAt`을 이번 방문 시각으로 갱신한다.
- 재요청·동시 최초 요청으로 방문 목록 항목이나 누적 방문 회원 수가 중복 증가하지 않는다.
  다만 성공한 호출마다 방문 시각이 갱신되므로 전체 응답 상태가 불변인 멱등 요청으로 취급하지 않는다.
- 이미 성공한 요청의 방문 기록은 응답 유실만으로 취소되지 않는다.
- 방문은 진도·`lastReadAt`·댓글 확인 상태를 변경하지 않는다. 방문만 한 공개방은 통합 최근 읽기의 후보가 아니다.
- 방문 기록은 이후 본문 조회가 실패해도 유지된다.
- 삭제 도서에는 `400 BOOK_NOT_AVAILABLE`을 반환하며 방문 시각을 갱신하지 않는다.

### 공개방 본문·진도

#### 공개방 본문 범위 조회

`GET /api/public-rooms/{publicRoomId}/passages?from={sequence}&to={sequence}`

`from`, `to`는 필수 정수다. `1 <= from <= to`, `to - from + 1 <= 100`을 만족해야 하며,
위반하면 `400 INVALID_REQUEST`다. 양 끝을 포함하는 범위에서 존재하는 문단을 순서대로 반환한다.
마지막 문단을 넘는 구간은 제외하고, 해당 범위에 문단이 없으면 `passages: []`다.

응답 `200`의 구조는 [모임 본문 범위 조회](#모임-본문-범위-조회)와 같다.
`commentCount`는 **이 공개방에서 요청 회원에게 보이는 댓글 수**다.

`resumePosition`은 요청 회원의 **이 공개방** 마지막 저장 위치다.
저장 기록이 없으면 `null`이다. 범위 밖 위치 반환과 최초 복원 규칙은 [모임 본문 범위 조회](#모임-본문-범위-조회)을 따른다.

#### 공개방 진도 갱신 v2 (구현 예정)

`PUT /api/v2/public-rooms/{publicRoomId}/progress`

요청:

```json
{ "passageId": 1042, "sentenceId": 5012, "characterOffset": 7 }
```

응답 `200`:

```json
{
  "lastReadPassageSequence": 42,
  "lastReadSentenceId": 5012,
  "lastReadCharacterOffset": 7,
  "progressRate": 13,
  "lastReadAt": "2026-09-23T14:35:00"
}
```

- 요청 검증·저장 위치·덮어쓰기·복원 규칙은 [정밀 이어 읽기 위치](#정밀-이어-읽기-위치-구현-예정)를 따른다.
- 성공하면 이 공개방의 내 진도와 `lastReadAt`만 갱신하고 통합 최근 읽기 선정에 반영한다.
  모임 진도·방문 시각·댓글 확인 상태는 변경하지 않는다.
- `passageId` 누락·형식 오류는 `400 INVALID_REQUEST`, 없거나 이 책에 속하지 않는 문단은
  `400 PASSAGE_NOT_FOUND`다.

#### 공개방 진도 갱신 v1 (구버전 호환)

`PUT /api/public-rooms/{publicRoomId}/progress`

요청은 `{ "passageId": 1042 }`이며, 응답은 기존의 `lastReadPassageSequence`, `progressRate`,
`lastReadAt`만 포함한다. 서버가 요청 문단의 첫 문장 ID와 offset `0`으로 보정해 저장한다.
v1 요청·응답 및 보정 규칙은 [모임 진도 갱신 v1](#모임-진도-갱신-v1-구버전-호환)과 같고, 권한·문단 소속·도서 이용 가능 여부와
갱신 대상은 이 공개방의 규칙을 따른다. 최신 클라이언트는 v2를 사용한다.

### 공개방 댓글

#### 공개방 댓글 조회와 작성

모든 집계·목록·직접 확인은 해당 공개방의 댓글 중 요청 회원에게 보이는 댓글만 대상으로 한다.
진도 경계는 저장 진도가 아니라 요청의 `currentPassageId`다. 이 파라미터는 진도와 방문 시각을 변경하지 않는다.
아래 API 모두 없는 공개방에는 `400 PUBLIC_ROOM_NOT_FOUND`, 삭제 도서에는
`400 BOOK_NOT_AVAILABLE`을 반환한다.

| 기능과 경로 | 요청 | 성공 응답 및 [댓글 공통 규칙](#댓글-공통-규칙) |
|---|---|---|
| `GET /api/public-rooms/{publicRoomId}/comments/new-count` | 필수 쿼리 `currentPassageId` | `200 {"newCommentCount": 3}`. 현재 문단까지의 보이는 `NEW` 댓글 수. 상태 변경 없음 |
| `GET /api/public-rooms/{publicRoomId}/commented-sentences` (deprecated) | 필수 쿼리 `currentPassageId` | `200 {"commentedSentences": [...]}`. [댓글 문장 목록 전체 조회](#댓글-문장-목록-전체-조회-deprecated)의 모든 필드·정렬·가림·전체 반환 규칙 유지 |
| `GET /api/v2/public-rooms/{publicRoomId}/commented-sentences` | 필수 쿼리 `currentPassageId`, `filter=ALL\|NEW` | [댓글 문장 목록 조회 v2](#댓글-문장-목록-조회-v2)의 요청·응답·동작을 그대로 적용 |
| `POST /api/public-rooms/{publicRoomId}/sentences/{sentenceId}/comment-detail-views` | 본문 없음 | `200 {"comments": [...]}`. 작성일 오름차순의 댓글 객체와 직접 확인 처리 |
| `POST /api/public-rooms/{publicRoomId}/sentences/{sentenceId}/comments` | `{"content": "이 문장에서 멈칫했어요."}`. `content` 1~1000자 | `201`, 생성한 댓글 객체 하나. 작성자에게 즉시 `VIEWED` |

댓글 객체는 아래와 같다. `updatedAt`만 `null`을 허용한다. 조회·작성·수정 응답의
`likeCount`·`likedByMe`와 좋아요 정책은 [댓글 좋아요](#댓글-좋아요)를 따른다.

```json
{
  "commentId": 7,
  "memberId": 2,
  "nickname": "지수",
  "content": "이 문장에서 멈칫했어요.",
  "createdAt": "2026-09-23T14:30:00",
  "updatedAt": null,
  "mine": false,
  "likeCount": 3,
  "likedByMe": true
}
```

- 댓글 문장 항목·구버전 호환 목록의 정렬·가림은 [댓글 문장 목록 전체 조회](#댓글-문장-목록-전체-조회-deprecated),
  v2의 정렬·조회 범위는 [댓글 문장 목록 조회 v2](#댓글-문장-목록-조회-v2)를 따른다.
- 댓글 확인 상태와 상세 조회의 성공·실패·응답 유실 처리는 [문장의 댓글 상세 조회](#문장의-댓글-상세-조회--직접-확인)와 같다.
- 목록에 댓글이 없으면 해당 배열은 빈 배열이다. 모든 작성자를 차단했거나 목록 조회 후 댓글이
  삭제된 경우에도 문장 상세는 `200 {"comments": []}`를 반환할 수 있다.
- `currentPassageId` 누락·형식 오류·없거나 다른 책의 문단이면 `400 INVALID_REQUEST`다.
  경로의 `sentenceId`가 없거나 다른 책 소속이면 `400 SENTENCE_NOT_FOUND`다.
- 공개방에는 구버전 호환용 `GET .../sentences/{sentenceId}/comments`를 새로 추가하지 않는다.

## 5. 댓글

### 댓글 수정
`PUT /api/comments/{commentId}`

요청:
```json
{ "content": "수정된 내용" }
```

`content`는 1~1000자다. 응답 `200`은 댓글 목록의 원소와 동일 형태다.

- 본인 댓글만 수정할 수 있다. 타인 댓글은 `403 NOT_COMMENT_OWNER`, 없는 댓글은 `400 COMMENT_NOT_FOUND`다.
- 모임 댓글은 현재 참여자만 수정할 수 있으며, 탈퇴·미가입 상태는 `403 NOT_CLUB_MEMBER`다.
  공개방 댓글은 유효한 회원이 본인 댓글을 수정할 수 있으며 모임 소속·방문 기록을 요구하지 않는다.
- 수정은 어떤 회원의 조회 상태도 변경하지 않으며 `createdAt`도 유지한다.
- 댓글이 연결된 도서가 삭제된 경우 기존 내용을 변경하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.

### 댓글 삭제
`DELETE /api/comments/{commentId}`

응답 `204`. 하드 삭제 (PRD 3.5).

- 본인 댓글만 삭제할 수 있다. 타인 댓글은 `403 NOT_COMMENT_OWNER`, 없는 댓글은 `400 COMMENT_NOT_FOUND`다.
- 모임 댓글은 현재 참여자만 삭제할 수 있으며, 탈퇴·미가입 상태는 `403 NOT_CLUB_MEMBER`다.
  공개방 댓글은 유효한 회원이 본인 댓글을 삭제할 수 있으며 모임 소속·방문 기록을 요구하지 않는다.
- 댓글이 연결된 도서가 삭제된 경우 댓글을 제거하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.
- 삭제된 도서의 댓글 데이터와 모임·도서·문단·문장 연결은 보존한다. 이를 다시 보여주는 API와
  탐색 방식은 후속 기능에서 결정한다.

### 댓글 좋아요

요청 본문은 없다.

| 동작 | API | 성공 응답 |
|---|---|---|
| 추가 | `PUT /api/comments/{commentId}/likes` | `200`, 처리 후 좋아요 수와 내 좋아요 여부 |
| 취소 | `DELETE /api/comments/{commentId}/likes` | `200`, 처리 후 좋아요 수와 내 좋아요 여부 |

응답 예시 (추가):
```json
{ "likeCount": 3, "likedByMe": true }
```

- 본인 댓글에도 좋아요를 누를 수 있으며 회원당 댓글 하나에 최대 1개다. 댓글 작성 시 자동으로
  추가하지 않는다. 화면에서 다시 누르면 취소하며, API는 추가·취소를 구분한다.
- 이미 추가된 좋아요의 추가 요청과 이미 취소된 좋아요의 취소 요청도 권한·유효성을 검사한 뒤
  `200`과 현재 값을 반환한다 (멱등). 중복·동시 추가 요청으로 좋아요 수가 중복 증가하지 않는다.
  추가 응답의 `likedByMe`는 `true`, 취소 응답은 `false`다.
- 모임 댓글은 현재 참여자만 추가·취소할 수 있다. 공개방 댓글은 방문 기록 없이도 가능하다.
- 차단은 기존 단방향 규칙을 따른다. 요청자가 차단한 작성자의 댓글에는 추가·취소할 수 없고,
  차단 해제 후 다시 가능하다. 기존 좋아요는 유지하며 개수에도 포함한다.
- 모임 탈퇴 시 좋아요는 유지하고 개수에도 포함하되 추가·취소는 막는다. 재가입하면 다시 변경할 수 있다.
- 댓글 수정 시 좋아요는 유지한다. 회원 계정 삭제 시 그 회원이 누른 좋아요를 삭제하고 개수에서
  제외하며, 댓글 삭제 시 연결된 좋아요도 모두 삭제한다. 도서 삭제 시에는 보존하되 추가·취소를 막는다.
- 좋아요는 댓글의 읽음 상태·새 댓글 수·기존 작성일순 정렬에 영향을 주지 않는다.
  누른 사람 목록, 좋아요 알림, 좋아요순 정렬은 제공하지 않는다.
- 내 변경은 성공 응답으로 화면에 반영한다. 다른 사람의 변경은 댓글 재조회 시 반영하며
  실시간 갱신은 제공하지 않는다.

| 오류 조건 | 응답 |
|---|---|
| 없거나 요청자가 차단해서 보이지 않는 댓글 | `400 COMMENT_NOT_FOUND` |
| 모임 미가입·탈퇴 상태 | `403 NOT_CLUB_MEMBER` |
| 삭제된 도서의 댓글 | `400 BOOK_NOT_AVAILABLE` |

### 댓글 신고
`POST /api/comments/{commentId}/reports`

요청 본문은 없다. 응답 `204 No Content`.

- 신고는 `(신고자, commentId)` 기준으로 한 건만 접수한다. 같은 회원이 같은 댓글을 다시
  신고해도 새 신고를 만들지 않고 `204`를 반환한다 (멱등).
- 본인이 작성한 댓글을 신고하면 `400` (`CANNOT_REPORT_OWN_COMMENT`)을 반환한다.
- 존재하지 않는 댓글이면 `400` (`COMMENT_NOT_FOUND`)을 반환한다.
- 모임 댓글의 신고자는 해당 모임의 현재 참여자여야 한다. 모임 비참여자는 `403`
  (`NOT_CLUB_MEMBER`)을 반환한다.
- 공개방 댓글 신고는 모임 소속·방문 기록을 요구하지 않는다.
- 댓글이 연결된 도서가 삭제된 경우 신고를 접수하지 않고 `400` (`BOOK_NOT_AVAILABLE`)을 반환한다.
- 요청자가 차단한 회원의 댓글은 보이지 않는 댓글로 취급해 신고를 접수하지 않고 `400`
  (`COMMENT_NOT_FOUND`)을 반환한다.
- 신고 접수 자체는 댓글 노출을 변경하지 않는다. 신고 상태 조회, 처리 결과 알림, 신고 취소 API는
  제공하지 않는다.
- 신고는 별도 `comment_reports` 테이블에 저장하며 `(reporter_id, comment_id)`를 unique로 둔다.
  신고자 계정이나 대상 댓글이 삭제되면 관련 신고도 DB cascade로 함께 하드 삭제한다.
- 클라이언트는 신고 성공 후 “이 사용자를 차단할까요?”를 제안할 수 있다. 사용자가 차단을
  선택하면 별도의 사용자 차단 API를 호출한다.

## 6. 알림

### 알림 등록

`POST /api/notifications/registrations`

요청은 `{ "fid": "기기의 FID" }`이며, `200`과 빈 본문을 반환해요.
최초 등록 시 전체 설정과 세 유형의 설정을 모두 ON으로 생성해요.
동일한 회원·FID의 재등록은 같은 등록 정보와 기존 설정을 유지해요.

### 알림 설정 조회

`GET /api/notifications/preferences?fid={FID}`

현재 회원에게 등록된 기기의 알림 설정을 조회해요. 응답은 `200`이에요.

```json
{
  "enabled": true,
  "clubJoin": true,
  "clubComment": false,
  "publicRoomComment": true
}
```

`enabled`는 전체 알림 설정이에요. 나머지 필드는 각 유형의 저장된 설정이며,
전체 OFF 상태에서도 유형별 값을 그대로 반환해요.

### 알림 설정 부분 변경

`PATCH /api/notifications/preferences?fid={FID}`

```json
{ "enabled": false, "clubComment": false }
```

- 바꿀 항목만 전달해요. 생략하거나 null인 항목은 기존 값을 유지해요.
- 전체 OFF는 개별 설정을 바꾸지 않으며, 전체 ON으로 돌아오면 기존 개별 설정을 적용해요.
- 변경 성공 시 `204 No Content`를 반환해요.
- 회원·FID에 맞는 등록이 없으면 `400 NOTIFICATION_REGISTRATION_NOT_FOUND`를 반환해요.
- FID 누락이나 형식 오류는 `400 INVALID_REQUEST`를 반환해요.
- 같은 회원의 다른 기기와 OS 알림 권한에는 영향을 주지 않아요.
- 설정은 최초 발송 대상 선정과 각 재시도 직전에 확인해요. 재시도 조회에서 전체 또는 해당 유형이 OFF이면 발송하지 않고 종료해요. 조회 후 설정이 바뀌거나 이미 FCM에 접수된 메시지까지 취소하는 것은 보장하지 않아요.
- `clubJoin`은 모임 최초 가입·재가입 시 구성원에게 보내는 알림에 적용해요. 이미 가입 중인 상태로 조회된 입장 요청에는 발송하지 않아요. 동시 재가입 요청에 대한 알림 중복 방지는 보장하지 않아요.

## 7. 관리자

모든 `/api/admin/**` API는 `X-Admin-Token: {고정 토큰}` 헤더가 필수다. 앱은 사용하지 않는다.
토큰 누락·불일치는 `401` (`UNAUTHORIZED`). 서버에 토큰이 설정되지 않은 경우에도 전부 `401`이다 (기동은 정상).

### 관리자 통계

#### 관리자 통계: 모임 목록과 댓글 수
`GET /api/admin/dashboard/clubs`

응답 `200` — 모임 ID 오름차순, 전체 조회:
```json
{
  "clubs": [
    { "clubId": 1, "name": "여백 모임", "bookId": 3, "bookTitle": "운수 좋은 날",
      "bookStatus": "ACTIVE", "memberCount": 2, "commentCount": 5 }
  ]
}
```

- 참여자가 0명인 모임과 삭제된 도서의 모임도 포함한다. `bookStatus`는 `ACTIVE` 또는 `DELETED`다.
- `memberCount`는 현재 `JOINED` 상태인 참여자 수다.
- `commentCount`는 현재 저장된 전체 댓글 수다. 모임 탈퇴자의 댓글도 포함하고 개인 차단 여부는
  적용하지 않는다. 삭제된 댓글은 집계하지 않으며, 댓글 본문이나 모임 참여 코드는 제공하지 않는다.
- 모임이 없으면 `{ "clubs": [] }`다.

#### 관리자 통계: 책별 모임 수
`GET /api/admin/dashboard/books`

응답 `200` — 모임 수 내림차순, 동률이면 책 ID 오름차순, 전체 조회:
```json
{
  "books": [
    { "bookId": 3, "title": "운수 좋은 날", "status": "ACTIVE", "clubCount": 4 },
    { "bookId": 7, "title": "보관 도서", "status": "DELETED", "clubCount": 0 }
  ]
}
```

- 책 ID별로 집계하며 제목이 같아도 합치지 않는다. 삭제된 도서와 모임이 0개인 도서도 포함한다.
- 도서가 없으면 `{ "books": [] }`다.

#### 관리자 통계: 회원별 참여 수·평균·분포
`GET /api/admin/dashboard/members`

응답 `200` — 회원 목록은 참여 모임 수 내림차순, 동률이면 회원 ID 오름차순, 전체 조회:
```json
{
  "members": [
    { "memberId": 1, "nickname": "여백", "clubCount": 2 },
    { "memberId": 2, "nickname": "독자", "clubCount": 0 }
  ],
  "averageClubCount": 1.00,
  "distribution": [
    { "clubCount": 0, "memberCount": 1 },
    { "clubCount": 2, "memberCount": 1 }
  ]
}
```

- 참여 모임은 `JOINED` 상태만 집계하며 삭제된 도서의 모임도 포함한다.
- 평균·분포는 참여 수가 0인 회원을 포함한 현재 전체 회원 기준이다. 삭제된 계정은 포함하지 않는다.
- `averageClubCount`는 총 참여 수 / 전체 회원 수를 소수 둘째 자리까지 반올림한 숫자다.
- `distribution`은 모임 수 오름차순이며 해당 회원이 없는 구간은 생략한다.
- 회원이 없으면 `{ "members": [], "averageClubCount": 0.00, "distribution": [] }`다.

#### 관리자 통계: AI 제공자 차단 현황
`GET /api/admin/dashboard/ai-providers`

응답 `200` — 제공자는 `OPENAI`, `ANTHROPIC`, `GEMINI` 순서, 달은 이번 달을 포함한 최근 12개월을 오래된 달부터:
```json
{
  "providers": [
    { "provider": "OPENAI", "blocked": true, "openedAt": "2026-12-20T09:30:15.123456",
      "cause": "SERVER_ERROR", "nextProbeAt": "2026-12-20T09:31:15.123456" },
    { "provider": "ANTHROPIC", "blocked": false, "openedAt": null, "cause": null, "nextProbeAt": null }
  ],
  "months": [
    { "month": "2026-12", "elapsedMillis": 1677600000,
      "providers": [
        { "provider": "OPENAI", "openingCount": 2, "blockedMillis": 3723000, "availability": 0.997780 }
      ],
      "concurrent": [
        { "minimumBlockedProviders": 1, "blockedMillis": 3723000, "ratio": 0.002220 },
        { "minimumBlockedProviders": 2, "blockedMillis": 0, "ratio": 0.000000 },
        { "minimumBlockedProviders": 3, "blockedMillis": 0, "ratio": 0.000000 }
      ] }
  ]
}
```

- `providers`는 모든 제공자의 현재 상태다. 실패 기록이 없는 제공자는 `blocked: false`이고 나머지 필드는 `null`이다.
  막힌 제공자는 막힌 시각, 원인, 다음 회복 확인 시각을 준다.
- 시각은 서버 시간대의 날짜·시각이며, 달은 그 시간대의 달력 기준이다.
- `elapsedMillis`는 그 달의 경과 시간이다. 이번 달은 조회 시각까지다.
- `openingCount`는 그 달에 조금이라도 걸친 차단 수다. 여러 달에 걸친 차단은 걸친 달마다 센다.
- `blockedMillis`는 그 달 안의 차단 시간만 더한다. 아직 막혀 있는 차단은 조회 시각까지로 계산한다.
  같은 제공자의 겹친 차단은 한 번만 센다.
- `availability`는 `1 - blockedMillis / elapsedMillis`를 소수 여섯째 자리로 내림한 값이다. 차단이 있으면 1이 되지 않는다.
- `concurrent`는 k = 1부터 제공자 수까지, k곳 이상 동시에 막힌 누적 시간이다. 마지막 원소는 모두 막힌 시간이다.
  `ratio`는 `blockedMillis / elapsedMillis`를 소수 여섯째 자리로 올림한 값이다. 차단이 있으면 0이 되지 않는다.
- API 키가 없는 제공자는 막힌 것으로 기록되지 않는다. 동시 차단 수는 막힌 것으로 기록된 제공자 수다.

#### 관리자 통계: AI 제공자 월별 차단 이력
`GET /api/admin/dashboard/ai-providers/months/{month}`

- `month`는 `yyyy-MM` 형식이다. 형식이 맞지 않으면 `400 INVALID_REQUEST`를 반환한다.

응답 `200`:
```json
{
  "month": "2026-12",
  "openings": [
    { "provider": "GEMINI", "cause": "SLOW_RESPONSE", "openedAt": "2026-12-03T01:02:03",
      "closedAt": null, "durationMillis": 500 }
  ],
  "concurrent": [
    { "minimumBlockedProviders": 1, "segmentCount": 1, "longestMillis": 500,
      "longestStartedAt": "2026-12-03T01:02:03" },
    { "minimumBlockedProviders": 2, "segmentCount": 0, "longestMillis": null, "longestStartedAt": null }
  ]
}
```

- `openings`는 그 달에 걸친 차단을 시작 시각 최근순으로 준다. `closedAt`이 `null`이면 아직 막혀 있고,
  `durationMillis`는 조회 시각까지의 전체 지속 시간이다.
- `concurrent`는 k별로 그 달 안에서 k곳 이상 동시에 막힌 구간 수와 가장 긴 구간의 길이·시작 시각이다.
  달 경계에 걸친 구간은 그 달 안의 부분만 본다. 구간이 없으면 `longestMillis`와 `longestStartedAt`은 `null`이다.
- 한 곳이 풀리는 순간 다른 곳이 막히면 1곳 이상 차단은 끊기지 않은 한 구간이다.
- 차단이 없거나 아직 오지 않은 달이면 `openings`는 빈 배열이고 `concurrent`의 구간 수는 모두 0이다.
- 세 통계 API는 서로 독립된 조회다. 공통 시점의 스냅샷을 보장하지 않는다. 검색·페이징·기간 입력은 없다.

### 관리자 도서 관리

#### 표지 업로드 URL 발급
`POST /api/admin/book-covers/upload-url`

요청:
```json
{ "contentType": "image/png", "contentLength": 245760, "lowContentLength": 18432 }
```

- 허용 형식: JPEG(`image/jpeg`), PNG(`image/png`), WebP(`image/webp`)
- `contentType`, `contentLength`: 원본 MIME과 바이트 크기.
- `lowContentLength`: 브라우저에서 생성한 300×450 JPEG(품질 0.8)의 바이트 크기. 필수다.
- 원본·압축본 모두 1바이트 이상 5 MiB 이하로 제한한다.
- 서버는 UUID 하나로 아래 세 객체의 서명 URL을 발급한다. 모든 파일명에는 확장자가 없다.
  - `${IMAGE_S3_PREFIX}/book-covers/original/{uuid}`: 원본 바이트와 MIME을 유지한다.
  - `${IMAGE_S3_PREFIX}/book-covers/low/{uuid}`: JPEG 압축본이다.
  - `${IMAGE_S3_PREFIX}/book-covers/{uuid}`: 구버전용이며 `low`와 같은 JPEG 바이트다.
- 기본 prefix는 `yeobaek`이다. 새 버킷에서는 개발에 `yeobaek/dev`, 운영에 `yeobaek/prod`를 사용한다.

응답 `200`:
```json
{
  "coverImageKey": "550e8400-e29b-41d4-a716-446655440000",
  "original": {
    "uploadUrl": "https://<bucket>.s3.<region>.amazonaws.com/yeobaek/book-covers/original/550e8400-e29b-41d4-a716-446655440000?X-Amz-...",
    "expiresAt": "2026-10-08T12:10:00Z",
    "requiredHeaders": { "Content-Type": "image/png", "Cache-Control": "public,max-age=31536000,immutable" }
  },
  "low": {
    "uploadUrl": "https://<bucket>.s3.<region>.amazonaws.com/yeobaek/book-covers/low/550e8400-e29b-41d4-a716-446655440000?X-Amz-...",
    "expiresAt": "2026-10-08T12:10:00Z",
    "requiredHeaders": { "Content-Type": "image/jpeg", "Cache-Control": "public,max-age=31536000,immutable" }
  },
  "legacy": {
    "uploadUrl": "https://<bucket>.s3.<region>.amazonaws.com/yeobaek/book-covers/550e8400-e29b-41d4-a716-446655440000?X-Amz-...",
    "expiresAt": "2026-10-08T12:10:00Z",
    "requiredHeaders": { "Content-Type": "image/jpeg", "Cache-Control": "public,max-age=31536000,immutable" }
  }
}
```

- Presigned PUT URL의 수명은 10분이다.
- 관리자는 객체마다 `requiredHeaders`를 그대로 넣어 이미지 바이트를 `PUT uploadUrl`로 전송한다.
- 세 업로드가 모두 성공한 뒤에만 `coverImageKey` UUID로 도서 생성·표지 교체 API를 호출한다.
- 압축·서명 발급·S3 업로드가 실패하면 도서 생성·표지 교체 API를 호출하지 않는다.
  이미 올라간 객체는 기존 정책대로 삭제하지 않는다.
- 도서 등록과 표지 교체에서 `coverImageKey`는 소문자 UUID만 허용한다. 전체 S3 경로와 URL은 거절한다.
- `coverImageUrl`은 `${publicBaseUrl}/${prefix}/book-covers/{uuid}`를 반환한다.
  이 경로의 JPEG는 `low/{uuid}`와 같은 이미지다.
- URL 발급 API와 관리자 화면에서 형식·크기를 검사한다. 현재 S3 자체의 엄격한 최대 크기 제한은
  적용하지 않는다.

#### 도서 업로드 (인제스트 규격 JSON — 문장 단위 계약)
`POST /api/admin/books`

요청:
```json
{
  "title": "운수 좋은 날",
  "publisher": "자체 제작",
  "publishedYear": 1924,
  "coverImageKey": "550e8400-e29b-41d4-a716-446655440000",
  "description": null,
  "genres": ["비극", "사실주의"],
  "hashtags": ["엇갈린하루", "가족"],
  "authors": [
    { "name": "현진건", "isni": "0000 0001 2345 964X" },
    { "authorId": 12 }
  ],
  "chapters": [
    {
      "title": "1장",
      "passages": [
        {
          "sentences": [
            { "content": "새침하게 흐린 품이 눈이 올 듯하더니... " },
            { "content": "비가 오고 얼다가 만 날씨에..." }
          ]
        }
      ]
    }
  ]
}
```

필드 규칙:
- `genres`: 선택 문자열 배열. 생략·`null`·`[]`는 장르 없음으로 처리한다. 장르명은 자유 입력이며 여러 개를 지정할 수 있다.
  장르당 Unicode 코드 포인트 기준 최대 255자이며, 길이 초과 또는 null 원소는 `400` (`INVALID_REQUEST`)으로 거절한다.
- `hashtags`: 선택 문자열 배열. 생략·`null`·빈 배열은 태그 없음으로 처리한다. 최대 5개이며 각 문구는
  Unicode 코드 포인트 기준 최대 10자다. 개수·길이 초과 또는 null 원소는 `400` (`INVALID_REQUEST`)으로 거절한다.
  태그는 `#` 없는 문구를 보낸다. 서버는 문구와 중복을 보정하지 않는다. 장르·해시태그의 반환 순서는 보장하지 않는다.
- 장르·해시태그 원소는 JSON 문자열이어야 하며, 숫자·불리언·객체·배열은 문자열로 변환하지 않고 `400` (`INVALID_REQUEST`)으로 거절한다.
- `description`: 선택 문자열. 생략·`null`은 소개 없음으로 처리한다. 빈 문자열이나 공백만 있는 값은
  `400` (`INVALID_REQUEST`)으로 거부한다. 유효한 소개는 앞뒤 공백만 제거하고 내부 개행을 보존한다.
- `title`: 필수, 1~100자 (공백만 불가)
- `publisher`: 선택(null 허용), 최대 100자
- `publishedYear`: 선택(null 허용), 정수 (범위 제한 없음)
- `coverImageKey`: 선택(null 허용). 표지 업로드 URL 발급 API가 반환한 소문자 UUID를 전달한다.
- `authors`: **최소 1명.** 각 원소는 두 형태 중 하나
  - `{ "name", "isni"? }` — `name` 필수 1~100자. `isni`는 선택: 공백·하이픈 제거 후 16자리(끝자리 `X` 허용) 형식 검증(체크섬 검증 없음). ISNI가 기존 작가와 일치하면 재사용하되 유효한 이름이 다르면 `400` (`AUTHOR_NAME_MISMATCH`). 이름 누락·공백·길이 초과 등 VO 검증 실패는 기존 ISNI 여부와 무관하게 서비스 호출 전에 `400` (`INVALID_REQUEST`)로 거부한다. 일치하는 작가가 없으면 신규 생성. ISNI 없이 이름만 주면 항상 신규 생성
  - `{ "authorId" }` — 기존 작가 참조 (관리자가 작가 조회로 확인 후 기재). 미존재 시 `400` (`AUTHOR_NOT_FOUND`)
  - 같은 작가가 한 업로드에 중복 기재되면(같은 ISNI·같은 `authorId`·상호 동일 인물) `400` (`DUPLICATE_AUTHOR`)
  - 작자를 알 수 없는 저작물은 이름 `"작자 미상"`으로 등록한다 (인제스트 가이드 규칙)
- `chapters`: **최소 1개.** `title` 필수 1~100자. 각 장의 `passages`도 **최소 1개**
- `passages[].sentences`: **최소 1개.** 문단 원문만 받던 기존 형식은 지원하지 않는다.
- 문단당 문장 수에는 별도 최대 개수 제한을 두지 않는다.
- `passages[].sentences[].content`: 필수 (공백만 불가), 저장 한도 65,535바이트(TEXT) — 초과 시 `400`.
  원문의 공백과 개행을 포함해 입력 그대로 저장하며 서버는 앞뒤 공백을 제거하지 않는다. 같은 문단의
  문장들을 배열 순서로 연결하면 원래 문단 원문이 복원되어야 한다. 이미지는 데모 범위에서 제외한다
  (규격에 필드 없음)

서버 처리:
- 문단 순서(`passage.sequence`)는 **배열 등장 순서**로 서버가 책 전체 기준 1..N을 부여한다. 문장 순서(`sentence.sequence`)는 각 문단의 배열 등장 순서로 1..N을 부여한다. 두 순서 모두 dense 보장은 구성상 성립한다. 목차 순서도 등장 순서로 1..M
- `passageCount`와 본문 글자 수는 서버가 자동 산출한다. 요청에 계산값을 넣어도 이를 신뢰하지 않는다.
  글자 수로 환산한 쪽수는 도서 상세 응답에서 제공한다.
- 제목·출판사·출판연도·작가 구성이 모두 동일한 **활성 도서**가 있으면 `400` (`DUPLICATE_BOOK`)
- 동일한 서지 정보의 삭제된 도서만 있으면 새 도서 ID로 업로드할 수 있다. 기존 모임·댓글은
  삭제된 이전 도서에 계속 연결된다.
- 업로드는 단일 트랜잭션 — 실패 시 아무것도 저장되지 않는다

응답 `201`:
```json
{
  "bookId": 3,
  "title": "운수 좋은 날",
  "coverImageUrl": "https://<public-base-url>/yeobaek/book-covers/550e8400-e29b-41d4-a716-446655440000",
  "passageCount": 30
}
```

표지 키를 생략하거나 `null`로 보내면 `coverImageUrl`도 `null`이다.

#### 업로드된 도서 목록 조회
`GET /api/admin/books`

응답 `200` — 도서 ID 오름차순, 페이징·최대 건수 제한 없음:
```json
{
  "books": [
    {
      "bookId": 3,
      "title": "운수 좋은 날",
      "authors": [
        { "authorId": 12, "name": "현진건", "isni": "000000012345964X" }
      ],
      "publisher": "자체 제작",
      "publishedYear": 1924,
      "passageCount": 30,
      "coverImageUrl": null,
      "status": "ACTIVE",
      "description": null,
      "genres": [],
      "hashtags": []
    }
  ]
}
```

- 업로드된 도서를 한 권당 한 항목으로 반환한다. 공저자는 같은 도서의 `authors`에 함께 반환한다.
- 삭제된 도서도 포함하며 `status`는 `ACTIVE` 또는 `DELETED`다.
- `publisher`, `publishedYear`, `coverImageUrl`, 작가의 `isni`는 없으면 `null`이다.
- 도서가 없으면 `{ "books": [] }`를 반환한다.
- 미업로드 도서 관리, 보유 목록과의 자동 대조, 별도 CSV 다운로드 API는 제공하지 않는다.

- `description`은 현재 책 소개이며 없으면 `null`이다. 삭제 도서의 소개도 조회할 수 있지만 수정할 수 없다.
- `genres`와 `hashtags`는 없으면 `[]`이다. 삭제 도서는 메타데이터를 조회할 수 있지만 수정할 수 없다.

#### 도서 장르·해시태그 교체 및 비우기
`PUT /api/admin/books/{bookId}/genres`

```json
{ "genres": ["비극", "사실주의"] }
```

`PUT /api/admin/books/{bookId}/hashtags`

```json
{ "hashtags": ["첫사랑", "파국예감"] }
```

- 성공 응답은 `204 No Content`다. 장르와 해시태그는 서로 독립적으로 수정한다.
- 각 API는 해당 목록 전체를 교체한다. 다른 메타데이터는 바뀌지 않는다.
- `{"genres": null}` 또는 `{"genres": []}`를 보내면 이 책에 등록된 장르를 모두 삭제한다.
- `{"hashtags": null}` 또는 `{"hashtags": []}`를 보내면 이 책에 등록된 해시태그를 모두 삭제한다.
- 삭제 후 조회 응답은 `[]`이다. 별도 DELETE API는 없다.
- 수정 요청에는 해당 필드가 있어야 한다. `{}`처럼 필드를 생략한 요청은 `400` (`INVALID_REQUEST`)이다.
- 장르는 장르당 최대 255자, 해시태그는 최대 5개·문구당 최대 10자로 업로드와 동일하게 제한한다.
  글자 수는 Unicode 코드 포인트 기준이며, 초과 요청은 저장 전에 `400` (`INVALID_REQUEST`)으로 거절한다.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`). 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`).

#### 도서 소개 교체
`PUT /api/admin/books/{bookId}/description`

요청:
```json
{ "description": "책의 핵심 내용과 흥미로운 갈등을 소개하는 문장." }
```

- 성공 응답은 `204 No Content`다.
- `description`은 필수 문자열이다. 필드 누락·`null`·빈 문자열·공백만 있는 값은 `400` (`INVALID_REQUEST`)으로 거부한다.
- 유효한 소개는 앞뒤 공백만 제거하고 내부 개행을 보존한다.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`). 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`).
- 소개만 변경한다. 동일 요청은 같은 상태로 처리한다.

#### 도서 소개 제거
`DELETE /api/admin/books/{bookId}/description`

- 요청 본문은 없다.
- 소개만 `null`로 비우며 성공 응답은 `204 No Content`다. 이미 소개가 없어도 성공한다.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`). 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`).

#### 도서 표지 교체
`PUT /api/admin/books/{bookId}/cover`

요청:
```json
{ "coverImageKey": "7b2a5027-65f5-4db8-b3b0-231e4663c90f" }
```

- 먼저 표지 업로드 URL 발급 API와 S3 PUT 세 건을 모두 성공시킨 뒤 UUID를 전달한다.
- 성공 응답: `204 No Content`.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`). 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`).
- 교체된 이전 S3 객체는 즉시 삭제하지 않는다. 고아 객체 정리는 후속 작업이다.

#### 도서 표지 제거
`DELETE /api/admin/books/{bookId}/cover`

- DB의 표지 키를 `null`로 바꾸며 S3 객체는 즉시 삭제하지 않는다.
- 성공 응답: `204 No Content`.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`). 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`).

#### 도서 삭제
`DELETE /api/admin/books/{bookId}`

- 도서 행의 삭제 상태만 변경하는 소프트 삭제다. 목차·문단·문장·작가 연결·모임·진도·댓글과
  각 관계는 제거하지 않는다.
- 성공 응답: `204 No Content`.
- 존재하지 않는 도서: `400` (`BOOK_NOT_FOUND`).
- 이미 삭제된 도서: `400` (`BOOK_NOT_AVAILABLE`). 중복 삭제를 성공으로 간주하지 않는다.
- 삭제 복구 API는 제공하지 않는다.

### 관리자 AI 페르소나 관리

기존 관리자 인증 `X-Admin-Token`을 사용한다.

- `GET /api/admin/ai-personas`는 전체 페르소나를 배열로 반환한다.
- `DELETE /api/admin/ai-personas/{personaId}`는 모임에 초대된 적 없는 페르소나를 영구 삭제하고 빈 `204`를 반환한다.
  추방된 경우를 포함해 모임 참여 기록이 있으면 `400 AI_PERSONA_IN_USE`, 대상이 없으면 `400 AI_PERSONA_NOT_FOUND`다.
  프로필 이미지 객체는 유지한다. 목록 조회 이후 초대된 경우에도 삭제 시점에 조건을 다시 검사한다.
- `POST /api/admin/ai-personas`는 페르소나를 추가하고 `201`을 반환한다.
- `PATCH /api/admin/ai-personas/{personaId}`는 지정한 필드만 수정하고 `200`을 반환한다.
  생략하거나 `null`인 필드는 유지한다.

추가 요청 예시

```json
{
  "name": "소크라테스",
  "profileImageKey": "550e8400-e29b-41d4-a716-446655440000",
  "instructions": "질문을 통해 함께 생각하도록 돕는다."
}
```

`name`은 공백뿐인 값이 아닌 1~100자다. `profileImageKey`와 `instructions`도 추가 시 필수다.
목록·추가·수정 응답은 `personaId`, `name`, `profileImageKey`, `profileImageUrl`, `instructions`,
`deletable`, `deletionBlockedReason`을 포함한다.
`deletable`은 초대 이력이 없으면 `true`이며 이때 `deletionBlockedReason`은 `null`이다.
초대 이력이 있으면 `false`와 “모임에 초대된 적 있는 페르소나는 삭제할 수 없습니다.”를 반환한다.
관리자 화면은 삭제 불가 버튼을 비활성화하고 사유를 표시한다.

관리자 페이지에서 파일을 선택하면 업로드 후 페르소나 저장까지 처리한다. API로 직접 연동할 때는
`POST /api/admin/ai-persona-images/upload-url`에 `{"contentType":"image/png","contentLength":12345}`를 보낸다.

응답은 `profileImageKey`, `uploadUrl`, `expiresAt`, `requiredHeaders`를 포함한다. `requiredHeaders`와
파일 바이트로 `uploadUrl`에 PUT한다. 업로드가 성공하면 URL과 함께 발급받은 `profileImageKey`를 페르소나 저장에 사용한다.
JPEG·PNG·WebP의 1바이트 이상 5 MiB 이하 파일을 허용하고 URL은 10분간 유효하다.
`profileImageKey`는 소문자 UUID다. 전체 S3 경로나 URL은 등록·교체할 수 없다.
`profileImageUrl`은 `{publicBaseUrl}/{storagePrefix}/profiles/ai-personas/{UUID}` 형태다. 관리자 페이지는 업로드가 실패하면 저장 요청을 보내지 않는다.

### 관리자 AI 생성 작업 대응

재시도와 서버 중단 복구로도 끝나지 않아 실패(`FAILED`)로 남은 AI 답변·자동 댓글 작업을 관리자가 해결한다.
`FAILED`는 관리자 대응을 기다리는 상태이며, 정책 거절(`REJECTED`)과 취소(`CANCELLED`)는 대상이 아니다.
세부 실패 원인은 DB에 없으므로 로그에서 작업 ID로 찾는다.

- `GET /api/admin/ai-jobs/failed`는 `FAILED` 작업을 종류별로 ID 순으로 반환한다.
- `GET /api/admin/ai-reply-jobs/{jobId}`, `GET /api/admin/ai-auto-comment-jobs/{jobId}`는 상태와 관계없이 작업 값과
  워커가 AI 서비스에 보내는 요청(`generationRequest`)을 반환한다. 요청은 조회 시점의 데이터로 만든다.
  어느 AI 도구에나 넣을 수 있도록 특정 제공자의 요청 본문 대신 지시문(`instructions`), 입력(`input`),
  출력 형식(`outputFormat`)으로 나눠 준다.
  질문이 삭제됐거나 AI가 추방돼 생성할 대상이 없으면 `generationRequest`는 `null`이고 `cancelReason`
  (`question_deleted`, `ai_expelled`)을 준다. 이 조회는 작업 상태를 바꾸지 않는다.
- `POST …/{jobId}/retry`는 `FAILED` 작업만 대기 상태(`PENDING`)로 되돌리고 `204`를 반환한다.
  재시도 기한(4시간)은 재처리한 시각부터 다시 세고, 서버 중단 복구 횟수도 처음부터 다시 적용받는다.
- `POST …/{jobId}/response`는 `FAILED` 작업에만 받는다. 다른 AI 서비스가 같은 요청에 돌려준 응답 원문을
  워커와 같은 규칙으로 검증해 AI 댓글로 게시하고 작업을 완료한다.
  - 답변은 응답 원문 전체를 댓글 내용으로 쓴다. 앞뒤 공백은 지운다.
  - 자동 댓글은 `{"sentenceNumber": 2, "content": "..."}` JSON이어야 한다. 문장 번호는 입력에 붙인 번호이며,
    내용은 300자 이내다.
  - 게시하려는 순간 질문이 삭제됐거나 AI가 추방됐으면 게시하지 않고 작업을 취소한다.
- `FAILED`가 아닌 작업의 재처리·제출은 `400 AI_JOB_NOT_FAILED`, 댓글로 쓸 수 없는 응답 원문은 `400 AI_RESPONSE_INVALID`,
  없는 작업은 `400 AI_REPLY_JOB_NOT_FOUND` 또는 `400 AI_AUTO_COMMENT_JOB_NOT_FOUND`다.

작업 값

| 필드 | 설명 |
|---|---|
| `jobId`, `status` | 작업 ID와 상태 |
| `clubId`, `questionCommentId`, `aiParticipantId`, `replyCommentId` | (답변) 모임, 질문, AI 참여자, 게시한 답변. 답변이 없으면 `replyCommentId`는 `null` |
| `aiParticipantId`, `fromPassageSequence`, `toPassageSequence`, `commentId` | (자동 댓글) AI 참여자, 대상 문단 범위, 게시한 댓글. 댓글이 없으면 `commentId`는 `null` |
| `firstAttemptedAt` | 재시도 기한을 세기 시작한 시각. 첫 시도 시각이며, 재처리하면 재처리한 시각. 시도하지 않았으면 `null` |
| `consecutiveFailures`, `recoveries`, `claimCount` | 연속 실패 수, 서버 중단 복구 횟수, 선점 횟수 |
| `recoveryLimitReached` | 처리 중 서버가 멈춰 복구 상한에 이른 작업. 원인을 고치지 않고 재처리하면 서버를 다시 멈출 수 있다 |

응답 제출 요청과 응답 예시

```json
{ "responseText": "{\"sentenceNumber\":2,\"content\":\"이 장면에서 여러분은 누구 편에 서고 싶나요?\"}" }
```

```json
{ "jobStatus": "SUCCEEDED", "commentId": 31, "cancelReason": null }
```

`jobStatus`는 게시했으면 `SUCCEEDED`, 질문 삭제·AI 추방으로 취소했으면 `CANCELLED`다.

### 관리자 작가 조회

#### 작가 목록 조회 (업로드 전 기존 작가 확인용)
`GET /api/admin/authors`

응답 `200` — 등록순, 페이징 없음:
```json
{
  "authors": [
    {
      "authorId": 12,
      "name": "현진건",
      "isni": "000000012345964X",
      "books": [ { "bookId": 3, "title": "운수 좋은 날", "coverImageUrl": null, "status": "ACTIVE" } ]
    }
  ]
}
```
- `isni`: 정규화(공백·하이픈 제거)되어 저장된 값. 없으면 `null`.
- 삭제된 도서도 작가의 `books`에 남으며 `status: "DELETED"`로 구분한다.

### 관리자 화면

#### 관리자 페이지
`GET /admin` — 표지 파일 직접 업로드 + 소개 편집/비우기 + JSON의 소개를 사용하는 도서 인제스트 폼 + 책 목록 조회·CSV 저장·표지 교체·제거·도서 삭제 + AI 페르소나 관리 + 실패한 AI 생성 작업 재처리·응답 제출 UI (HTML, Thymeleaf). 페이지 접근 자체는 토큰이 불필요하며, 페이지 안에서 호출하는 관리자 API에 토큰을 입력해 사용한다.

- 책 목록은 한 권당 한 행이며 제목·작가명/ID·ISNI·출판사·출판연도·문단 수·상태와 표지를 표시한다.
- CSV는 화면에 조회된 목록으로 브라우저에서 생성한다. 다운로드 시 서버에 다시 조회하지 않는다.
- CSV 열은 `bookId,title,authorNames,authorIds,publisher,publishedYear,passageCount,status` 순서다.
  공저자 이름과 ID는 각각 같은 순서로 ` | `로 연결하며, 없는 출판 정보는 빈 셀로 저장한다.
- 파일명은 `book-upload-status.csv`다. UTF-8 BOM과 CRLF 행 구분을 사용하고, 텍스트 셀의
  쉼표·따옴표·줄바꿈을 이스케이프한다. 수식으로 해석될 수 있는 텍스트에는 작은따옴표를 앞에 붙인다.
  숫자 필드는 숫자로 보존한다. 조회 결과가 없으면 헤더만 저장한다.
- 조회 전·재조회 중·조회 실패 시에는 CSV 저장을 비활성화한다. 토큰 변경과 도서 변경 시 이전
  조회 결과를 무효화하고, 늦게 도착한 이전 조회 응답은 표시하지 않는다.

- 활성 작품에는 삭제 버튼을 표시한다.
- 표지가 있는 작품에는 표지 교체·제거를, 없는 작품에는 표지 추가를 제공한다.
- 삭제 전 도서명이 포함된 확인 창을 한 번 표시한다.
- 삭제된 작품은 “삭제됨” 상태를 표시하고 삭제 버튼을 비활성화한다.

#### 관리자 통계 페이지
`GET /admin/dashboard`

- 별도 통계 페이지를 반환하고 기존 `/admin`과 이동 링크를 제공한다.
- HTML 페이지는 토큰 없이 열리지만 데이터는 기존 `X-Admin-Token` 인증을 거친 관리자 통계 API에서만 조회한다.
- 전체 새로고침은 모임·도서·회원·AI 제공자 차단 현황 API를 각각 호출하며, 영역별 새로고침은 해당 API만 호출한다.
- AI 제공자 영역에서 달을 고르면 월별 차단 이력 API를 호출한다.
- 조회 중·실패한 영역의 이전 결과는 숨긴다. 실패해도 성공한 다른 영역의 결과는 유지한다.
- 각 영역은 완료 시각을 표시한다. 빈 데이터는 오류와 구분해 표시하며, 토큰 변경 시 기존 결과를 지운다.
- 입력 토큰은 페이지 메모리에서만 사용하고 브라우저 저장소에 보관하지 않는다.

## 8. 엔드포인트 전체 목록

### 회원 API 목록

#### 계정 관리 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| POST | `/api/members` | [회원 생성](#회원-생성) |
| PUT | `/api/members/me/nickname` | [닉네임 변경](#닉네임-변경) |
| GET | `/api/members/me/survey-requirement` | [설문 필요 여부 조회](#설문-필요-여부-조회) |
| DELETE | `/api/members/me` | [계정 삭제](#계정-삭제) |

#### 사용자 차단 관리 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/members/me/blocks` | [차단 목록](#차단-목록) |
| PUT | `/api/members/me/blocks/{memberId}` | [사용자 차단](#사용자-차단) |
| DELETE | `/api/members/me/blocks/{memberId}` | [사용자 차단 해제](#사용자-차단-해제) |

#### 최근 이용 기록 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/members/me/recent-reading` | [홈 통합 최근 읽기](#통합-최근-읽기-홈) |
| GET | `/api/members/me/public-rooms` | [방문한 공개방 목록](#방문한-공개방-목록) |

### 도서 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/books` | [도서 목록 · 검색 (keyword)](#도서-목록--검색-모임-생성-시-선택용) |
| GET | `/api/books/{bookId}` | [도서 상세 + 목차](#도서-상세--목차) |

### 모임 API 목록

#### 모임 생성·참여·탈퇴 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| POST | `/api/clubs` | [모임 생성](#모임-생성) |
| POST | `/api/clubs/join` | [참여 코드로 참여](#참여-코드로-모임-참여) |
| DELETE | `/api/clubs/{clubId}/members/me` | [모임 탈퇴](#모임-탈퇴) |

#### 모임 목록·상세 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/clubs` | [내 모임 목록](#내-모임-목록) |
| GET | `/api/clubs/{clubId}` | [모임 상세 (회원만, deprecated)](#모임-상세) |
| GET | `/api/v2/clubs/{clubId}` | [모임 상세 (AI 참여자 포함)](#모임-상세) |

#### 모임 본문·진도 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/clubs/{clubId}/passages` | [모임 본문 범위 (회원 댓글 집계, deprecated)](#모임-본문-범위-조회) |
| GET | `/api/v2/clubs/{clubId}/passages` | [모임 본문 범위 (AI 답변 집계 포함)](#모임-본문-범위-조회) |
| PUT | `/api/v2/clubs/{clubId}/progress` | [정밀 진도 갱신 v2 (구현 예정)](#모임-진도-갱신-v2-구현-예정) |
| PUT | `/api/clubs/{clubId}/progress` | [진도 갱신 v1 (구버전 호환·첫 문장 보정)](#모임-진도-갱신-v1-구버전-호환) |

#### 모임 댓글 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/clubs/{clubId}/comments/new-count` | [새 회원 댓글 개수 (deprecated)](#탑바-새-댓글-개수) |
| GET | `/api/v2/clubs/{clubId}/comments/new-count` | [새 댓글 개수 (AI 답변 포함)](#탑바-새-댓글-개수) |
| GET | `/api/clubs/{clubId}/commented-sentences` | [댓글 문장 목록 전체 조회 (deprecated 호환)](#댓글-문장-목록-전체-조회-deprecated) |
| GET | `/api/v2/clubs/{clubId}/commented-sentences` | [회원 댓글 문장 목록 (deprecated)](#댓글-문장-목록-조회-v2) |
| GET | `/api/v3/clubs/{clubId}/commented-sentences` | [댓글 문장 목록 (AI 답변 포함)](#댓글-문장-목록-조회-v2) |
| POST | `/api/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views` | [회원 댓글 상세 조회·직접 확인 (deprecated)](#문장의-댓글-상세-조회--직접-확인) |
| POST | `/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views` | [댓글 상세 조회·직접 확인 (AI 답변 포함)](#문장의-댓글-상세-조회--직접-확인) |
| GET | `/api/clubs/{clubId}/sentences/{sentenceId}/comments` | [회원 댓글 상세 조회·직접 확인 (deprecated)](#문장의-댓글-목록-deprecated) |
| POST | `/api/clubs/{clubId}/sentences/{sentenceId}/comments` | [일반 댓글 작성 (deprecated)](#댓글-작성) |
| POST | `/api/v2/clubs/{clubId}/sentences/{sentenceId}/comments` | [일반 댓글 또는 AI 질문 작성](#댓글-작성) |

#### 모임 AI 참여·답변 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/clubs/{clubId}/ai-personas/invitable` | [초대 가능한 AI 페르소나](#ai-초대와-조회) |
| GET | `/api/clubs/{clubId}/ai-participants` | [모임의 AI 참여자 목록](#ai-초대와-조회) |
| POST | `/api/clubs/{clubId}/ai-participants` | [AI 초대](#ai-초대와-조회) |
| DELETE | `/api/clubs/{clubId}/ai-participants/{aiParticipantId}` | [AI 추방 (deleteComments)](#ai-추방) |
| GET | `/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply` | [AI 답변 롱 폴링](#질문하고-답변-받기) |

#### 모임 알림 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/clubs/{clubId}/notifications/preferences` | [기기별 모임 알림 설정 조회 (fid)](#기기별-모임-알림-설정) |
| PATCH | `/api/clubs/{clubId}/notifications/preferences` | [기기별 모임 알림 설정 변경 (fid)](#기기별-모임-알림-설정) |

### 공개방 API 목록

#### 공개방 목록·상세 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/public-rooms` | [공개방 목록·검색 (keyword, sort)](#공개방-목록과-검색) |
| GET | `/api/public-rooms/{publicRoomId}` | [공개방 상세](#공개방-상세) |

#### 공개방 방문 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| POST | `/api/public-rooms/{publicRoomId}/visits` | [공개방 방문 기록](#공개방-방문-기록) |

#### 공개방 본문·진도 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/public-rooms/{publicRoomId}/passages` | [공개방 본문 범위 조회 (from, to)](#공개방-본문-범위-조회) |
| PUT | `/api/v2/public-rooms/{publicRoomId}/progress` | [정밀 진도 저장 v2 (구현 예정)](#공개방-진도-갱신-v2-구현-예정) |
| PUT | `/api/public-rooms/{publicRoomId}/progress` | [진도 저장 v1 (구버전 호환·첫 문장 보정)](#공개방-진도-갱신-v1-구버전-호환) |

#### 공개방 댓글 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/public-rooms/{publicRoomId}/comments/new-count` | [공개방 새 댓글 수 (currentPassageId)](#공개방-댓글-조회와-작성) |
| GET | `/api/public-rooms/{publicRoomId}/commented-sentences` | [공개방 댓글 문장 목록 (deprecated)](#공개방-댓글-조회와-작성) |
| GET | `/api/v2/public-rooms/{publicRoomId}/commented-sentences` | [공개방 댓글 문장 목록 v2 (currentPassageId, filter)](#공개방-댓글-조회와-작성) |
| POST | `/api/public-rooms/{publicRoomId}/sentences/{sentenceId}/comment-detail-views` | [공개방 댓글 상세 조회·직접 확인](#공개방-댓글-조회와-작성) |
| POST | `/api/public-rooms/{publicRoomId}/sentences/{sentenceId}/comments` | [공개방 댓글 작성](#공개방-댓글-조회와-작성) |

### 댓글 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| PUT | `/api/comments/{commentId}` | [댓글 수정](#댓글-수정) |
| DELETE | `/api/comments/{commentId}` | [댓글 삭제](#댓글-삭제) |
| PUT | `/api/comments/{commentId}/likes` | [댓글 좋아요 추가](#댓글-좋아요) |
| DELETE | `/api/comments/{commentId}/likes` | [댓글 좋아요 취소](#댓글-좋아요) |
| POST | `/api/comments/{commentId}/reports` | [댓글 신고](#댓글-신고) |

### 알림 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| POST | `/api/notifications/registrations` | [알림 등록](#알림-등록) |
| GET | `/api/notifications/preferences` | [기기별 알림 설정 조회 (fid)](#알림-설정-조회) |
| PATCH | `/api/notifications/preferences` | [기기별 알림 설정 부분 변경 (fid)](#알림-설정-부분-변경) |

### 관리자 API 목록

#### 관리자 통계 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/admin/dashboard/clubs` | [(관리자) 모임 목록·댓글 수](#관리자-통계-모임-목록과-댓글-수) |
| GET | `/api/admin/dashboard/books` | [(관리자) 책별 모임 수](#관리자-통계-책별-모임-수) |
| GET | `/api/admin/dashboard/members` | [(관리자) 회원별 참여 수·평균·분포](#관리자-통계-회원별-참여-수평균분포) |
| GET | `/api/admin/dashboard/ai-providers` | [(관리자) AI 제공자 차단 현황](#관리자-통계-ai-제공자-차단-현황) |
| GET | `/api/admin/dashboard/ai-providers/months/{month}` | [(관리자) AI 제공자 월별 차단 이력](#관리자-통계-ai-제공자-월별-차단-이력) |

#### 관리자 도서 관리 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| POST | `/api/admin/book-covers/upload-url` | [(관리자) S3 표지 업로드 URL 발급](#표지-업로드-url-발급) |
| POST | `/api/admin/books` | [(관리자) 도서 업로드](#도서-업로드-인제스트-규격-json--문장-단위-계약) |
| GET | `/api/admin/books` | [(관리자) 업로드된 전체 도서 목록 조회](#업로드된-도서-목록-조회) |
| PUT | `/api/admin/books/{bookId}/genres` | [(관리자) 장르 목록 전체 교체·빈 값 저장으로 제거](#도서-장르해시태그-교체-및-비우기) |
| PUT | `/api/admin/books/{bookId}/hashtags` | [(관리자) 해시태그 목록 전체 교체·빈 값 저장으로 제거](#도서-장르해시태그-교체-및-비우기) |
| PUT | `/api/admin/books/{bookId}/description` | [(관리자) 도서 소개 교체](#도서-소개-교체) |
| DELETE | `/api/admin/books/{bookId}/description` | [(관리자) 도서 소개 제거](#도서-소개-제거) |
| PUT | `/api/admin/books/{bookId}/cover` | [(관리자) 기존 도서 표지 교체](#도서-표지-교체) |
| DELETE | `/api/admin/books/{bookId}/cover` | [(관리자) 기존 도서 표지 제거](#도서-표지-제거) |
| DELETE | `/api/admin/books/{bookId}` | [(관리자) 도서 소프트 삭제](#도서-삭제) |

#### 관리자 AI 페르소나 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/admin/ai-personas` | [페르소나 목록](#관리자-ai-페르소나-관리) |
| POST | `/api/admin/ai-personas` | [페르소나 추가](#관리자-ai-페르소나-관리) |
| PATCH | `/api/admin/ai-personas/{personaId}` | [페르소나 수정](#관리자-ai-페르소나-관리) |
| DELETE | `/api/admin/ai-personas/{personaId}` | [페르소나 삭제](#관리자-ai-페르소나-관리) |
| POST | `/api/admin/ai-persona-images/upload-url` | [프로필 이미지 업로드 URL 발급](#관리자-ai-페르소나-관리) |

#### 관리자 AI 생성 작업 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/admin/ai-jobs/failed` | [실패한 AI 생성 작업 목록](#관리자-ai-생성-작업-대응) |
| GET | `/api/admin/ai-reply-jobs/{jobId}` | [AI 답변 작업 상세·요청 본문](#관리자-ai-생성-작업-대응) |
| POST | `/api/admin/ai-reply-jobs/{jobId}/retry` | [AI 답변 작업 재처리](#관리자-ai-생성-작업-대응) |
| POST | `/api/admin/ai-reply-jobs/{jobId}/response` | [AI 답변 응답 원문 제출](#관리자-ai-생성-작업-대응) |
| GET | `/api/admin/ai-auto-comment-jobs/{jobId}` | [AI 자동 댓글 작업 상세·요청 본문](#관리자-ai-생성-작업-대응) |
| POST | `/api/admin/ai-auto-comment-jobs/{jobId}/retry` | [AI 자동 댓글 작업 재처리](#관리자-ai-생성-작업-대응) |
| POST | `/api/admin/ai-auto-comment-jobs/{jobId}/response` | [AI 자동 댓글 응답 원문 제출](#관리자-ai-생성-작업-대응) |

#### 관리자 작가 조회 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/api/admin/authors` | [(관리자) 작가 목록 조회](#작가-목록-조회-업로드-전-기존-작가-확인용) |

#### 관리자 화면 API 목록

| 메서드 | 경로 | 설명·명세 |
|---|---|---|
| GET | `/admin` | [(관리자) 관리자 페이지 (HTML)](#관리자-페이지) |
| GET | `/admin/dashboard` | [(관리자) 통계 대시보드 (HTML)](#관리자-통계-페이지) |
