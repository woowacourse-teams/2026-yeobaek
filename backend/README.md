# 여백 백엔드

온라인 교환독서 플랫폼 "여백"의 백엔드 서버입니다. (Java 21 / Spring Boot / MySQL)

> 팀에 새로 합류한 개발자는 [온보딩 문서](docs/온보딩_프로젝트_개발_방법.md)부터 읽어야 합니다.

## 디렉터리 구성

| 경로 | 용도 |
|---|---|
| `src/main/`, `src/test/` | 애플리케이션 코드·리소스와 테스트 |
| `infra/local/` | 로컬 Compose 설정 |
| `infra/prod/` | 운영 이미지, Compose, S3 인프라 설정 |
| `config/` | PMD·SpotBugs 정적 분석 설정 |
| `gradle/` | Gradle Wrapper와 동시 실행 잠금 도구·검증 |
| `docs/` | 온보딩·배포 문서, ADR, 개발 지침과 템플릿 |

루트에는 Gradle 빌드 파일과 Wrapper 진입점, README·에이전트 지침, Git 설정을 둡니다.
`build/`, `.gradle/`, IDE 설정은 Git에서 제외되는 생성물입니다.
로컬 Compose 설정은 [`infra/local/docker-compose.local.yml`](infra/local/docker-compose.local.yml),
운영 설정은 `infra/prod/`에 있습니다. 아래 명령은 `backend/`에서 실행합니다.

Docker 이미지는 `backend/`를 빌드 컨텍스트로 유지합니다.

```bash
./gradlew bootJar
docker build -f infra/prod/Dockerfile -t yeobaek-backend .
```

## 로컬 실행

로컬에서는 `local` 프로필을 지정합니다. 프로필을 생략하면 [공통 설정](src/main/resources/application.properties)이
DB와 S3 환경변수를 사용합니다. [로컬 설정](src/main/resources/application-local.properties)은 로컬 DB 접속 정보와
관리자 토큰, S3 설정의 기본값을 제공합니다. 셸에 `ADMIN_TOKEN`이나 `IMAGE_*`가 설정되어 있으면 해당 값이 우선합니다.

Android/API 연동용 서버와 MySQL은 Docker로 실행합니다.

```bash
docker compose --project-name yeobaek-local -f infra/local/docker-compose.local.yml --profile api up -d
```

백엔드 코드를 개발할 때는 JDK 21과 Docker를 준비하고 DB만 실행한 뒤 Wrapper로 서버를 시작합니다.
이미 API 컨테이너가 실행 중이면 먼저 중지해 호스트 서버와 포트가 충돌하지 않게 합니다.

```bash
docker compose --project-name yeobaek-local -f infra/local/docker-compose.local.yml stop app
docker compose --project-name yeobaek-local -f infra/local/docker-compose.local.yml up -d --wait mysql
./gradlew bootRun --args='--spring.profiles.active=local'
```

작업 후 로컬 컨테이너를 종료합니다.

```bash
docker compose --project-name yeobaek-local -f infra/local/docker-compose.local.yml down
```

다른 clone·worktree를 동시에 실행하면 각각 다른 `--project-name`과 호스트 포트를 사용합니다.
Windows에서는 `./gradlew`를 `.\gradlew.bat`으로 바꿉니다.

## 빌드와 테스트

```bash
./gradlew build
```

`build`는 컴파일, 전체 테스트, PMD, SpotBugs를 수행합니다. 테스트는 Testcontainers가 MySQL 8.4를 직접 실행하므로 Docker가 실행 중이어야 하며, 별도의 Compose DB 준비는 필요하지 않습니다.

```bash
./gradlew test
./gradlew check
./gradlew test --tests '클래스명'
```

Windows에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용합니다.

### Gradle wrapper 동시 실행 보호

이 저장소의 `gradlew`와 `gradlew.bat`은 같은 worktree에서 Gradle을 동시에 실행하지 않도록
생성된 wrapper 스크립트에 `gradle/WorktreeGradleLock.java` 호출을 추가한 버전입니다. Gradle
wrapper를 재생성할 때 이 연결을 보존해야 합니다. 잠금 동작은 중첩 Gradle 빌드를 시작하지 않는
다음 독립 검증으로 확인합니다.

```shell
java gradle/WorktreeGradleLockVerification.java
```

## CI 이미지 흐름

- `develop`에 서버 코드·빌드·정적 분석 설정 변경을 push하면 `backend-dev`가 테스트와 정적 분석 후 `linux/amd64`, `linux/arm64` 이미지를 Docker Hub의 `:develop`, `:<commit-sha>` 태그로 push합니다. `ec2-dev` 러너는 해당 커밋 이미지를 `dev` 프로필로 배포합니다. 개발 서버에 `~/yeobaek-dev/docker-compose.yml`과 `.env`를 먼저 준비해야 합니다.
- `main`에 서버 빌드·실행 관련 변경을 push하면 `backend-prod`가 운영 서버에 `prod` 프로필로 배포합니다.
- 테스트만 변경한 PR은 `backend-pr-ci`에서 검증하며 개발·운영 자동 배포를 실행하지 않습니다. 수동 배포는 각각 `develop`, `main` 브랜치에서만 실행합니다.
- Android/API 개발자는 `:develop` 이미지를 로컬 Compose에서 사용합니다.

필요한 GitHub Actions secrets는 `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`입니다.

## 로컬 설정

`local` 프로파일로 시작하면 Flyway가 공통 스키마와 `src/main/resources/db/local/`의 시드를 한 번 적용합니다.
`V1.1`은 기본 독서 데이터, `V3.1`은 FCM 테스트용 회원 3·4번과 댓글을 추가합니다. 도서·본문, 회원, 모임, 진도와 댓글이 준비되며 재시작해도 기존 데이터를 보존합니다.

기본 SQL 초기화는 모든 프로파일에서 비활성화합니다. `local`만 Flyway의 `db/local` 경로를 추가하며, 기본·`dev`·`prod`에서는 로컬 시드를 실행하지 않습니다.

스키마 변경은 `src/main/resources/db/migration`의 버전 SQL로, SQL로 표현하기 어려운 데이터 보충은 `src/main/java/db/migration`의 Java 마이그레이션으로 추가합니다. 적용한 마이그레이션은 수정하지 않습니다. 서버 실행과 기존 DB의 baseline·복구는 [배포 가이드의 스키마 변경 절](docs/배포_가이드.md#스키마-변경)를 따릅니다.
앱은 시작 시 Flyway 마이그레이션 후 Hibernate `validate`로 엔티티 매핑을 검증합니다.
통합 테스트도 같은 Flyway 마이그레이션으로 스키마를 만들고 데이터 정리 시 `flyway_schema_history`를 보존합니다.
Hibernate `create`/`create-drop`으로 스키마 생성을 우회하지 않습니다.

알림 등록 테이블은 `db/migration/V3__create_notification_registrations.sql`로 생성합니다.
앱 기동 시 Flyway가 미적용 버전을 순서대로 실행하며, 적용 결과는 기동 로그와
`flyway_schema_history`의 버전별 성공 이력에서 확인합니다.

설치별 알림 ON/OFF는 V6로 추가해요. 저장·조회 구조와 API, 신규 유형 추가 절차는
[알림 설정 설명](docs/알림_설정.md)을 참고해요.

DB·API 바인딩과 이미지의 기본값은 Compose 설정을 따릅니다.
실제 기기에서 접속하려면 `APP_BIND_ADDRESS`를 지정하고 호스트 주소를 사용합니다.
필요한 이미지 변경은 `BACKEND_IMAGE` 환경변수로 지정합니다. 운영 비밀번호·외부 API 키는
프로퍼티 파일에 커밋하지 않고 환경변수로 주입합니다.

### 실제 서버로 FCM 웹 푸시 확인

FCM 서버 설정은 `application.properties`의 `fcm.project-id=${FIREBASE_PROJECT_ID}`와
`FcmConfiguration`을 그대로 사용합니다. JDK 21, Python 3, Docker와 Firebase 서비스 계정 JSON을 준비합니다.
JSON은 저장소 밖에 보관하고 경로만 환경변수에 지정합니다.

| 환경변수 | 용도·입력할 값 |
|---|---|
| `FIREBASE_PROJECT_ID` | 서버와 웹이 함께 사용할 Firebase 프로젝트 ID |
| `GOOGLE_APPLICATION_CREDENTIALS` | 서버 인증용 서비스 계정 JSON의 절대 경로 |
| `FIREBASE_WEB_API_KEY` | 같은 프로젝트의 웹 앱 `apiKey` |
| `FIREBASE_WEB_APP_ID` | 웹 앱 `appId` |
| `FIREBASE_MESSAGING_SENDER_ID` | 웹 앱 `messagingSenderId` |
| `FIREBASE_WEB_VAPID_KEY` | Cloud Messaging의 Web Push 인증서 공개 키 |

앞의 두 값은 실제 서버에 필요하고, 나머지 네 값은 정적 테스트 웹에 필요합니다.
Firebase Console에서 Cloud Messaging API가 활성화되어 있어야 합니다.
현재 댓글·등록 테스트에는 S3·PostHog·관측 로그 내보내기용 환경변수가 필요하지 않습니다.
DB 접속은 기존 `application-local.properties`와 Compose 기본값을 사용합니다.

처음 한 번 아래 템플릿을 복사하고 빈 값을 직접 채웁니다. 실제 값 파일은 기존 `.gitignore`로 제외됩니다.

```bash
cp -n infra/local/.env.local.example infra/local/.env.local
# infra/local/.env.local을 열어 값을 입력
```

이후 아래 명령을 **같은 터미널에서** 실행합니다. 이미 여섯 값을 export했다면
`set -a`부터 `set +a`까지는 생략합니다. 다른 터미널에서 export한 값은 자동으로 공유되지 않습니다.

```bash
set -a
source infra/local/.env.local
set +a

docker compose --project-name yeobaek-local -f infra/local/docker-compose.local.yml stop app
docker compose --project-name yeobaek-local -f infra/local/docker-compose.local.yml up -d --wait mysql
python3 src/main/resources/static/fcm-test/configure.py
./gradlew bootRun --args='--spring.profiles.active=local'
```

정적 테스트 웹은 이 작업 환경의 `src/main/resources/static/fcm-test/`에 있으며 Git에서 제외됩니다.
`configure.py`는 export된 공개 웹 설정만 `firebase-config.js`로 생성합니다.
서비스 계정 JSON과 서버 인증 환경변수는 웹 파일에 넣지 않습니다.
웹 설정을 바꾸면 생성 명령을 다시 실행하고 서버를 재시작합니다.
이 웹 파일은 Git에 포함되지 않으므로 다른 clone에는 제공되지 않습니다.

서버 기동 후 [FCM 테스트 웹](http://localhost:8080/fcm-test/index.html)을 엽니다.
댓글 조회·작성과 FID 등록은 실제 서버의 `/api/...` Controller를 호출하며, 발송도 실제 FCM 설정을 사용합니다.
웹 등록은 Firebase의 [FID 등록 방식](https://firebase.google.com/docs/cloud-messaging/web/get-started)에 따라
`register()`와 `onRegistered()`를 사용해 얻은 FID를 실제 등록 API에 전달합니다.
터미널에서 서버 로그를 보고, 종료하려면 `Ctrl+C`를 누릅니다.

`local/data.sql`에 회원 1~4와 같은 클럽(1)·문장(2)의 댓글이 준비됩니다.
서로 다른 Chrome 일반 프로필에서 회원 2·3·4를 각각 선택해 알림을 허용하고 등록한 뒤,
회원 1로 문장 2에 댓글을 작성해 세 수신 브라우저를 확인합니다.
회원 1도 별도 프로필에서 등록하면 작성자 본인에게 알림이 오지 않는지 함께 확인할 수 있습니다.
같은 브라우저 프로필의 탭들은 FID를 공유하므로 여러 수신자 검증에는 별도 프로필을 사용합니다.
현재 등록 API는 기존 등록을 삭제하거나 다른 회원으로 이전하지 않으므로 프로필별 수신 회원을 고정합니다.
`local` 서버를 재시작하면 DB와 등록 내역도 재생성되므로 각 프로필에서 다시 등록합니다.

### 댓글 푸시의 화면 이동 데이터

댓글 푸시는 제목·본문의 `notification`과 함께 아래 `data`를 전달합니다. 모든 값은 문자열입니다.

| 필드 | 모임 댓글 | 공개방 댓글 |
|---|---|---|
| `type` | `CLUB_COMMENT` | `PUBLIC_ROOM_COMMENT` |
| 공간 ID | `clubId` | `publicRoomId` |
| `passageSequence` | 댓글 문장이 속한 문단의 순서 | 동일 |
| `sentenceId` | 댓글이 달린 문장 ID | 동일 |

`passageSequence`는 문단 ID나 문장 순서가 아닙니다. 댓글 저장 트랜잭션에서 읽은 값을
`comment.event`의 `ClubSentenceCommentCreatedEvent` 또는 `PublicRoomSentenceCommentCreatedEvent`에 복사합니다.
워커가 이 값으로 메시지를 만들며, 부분 실패와 호출 전체 실패로 생성된 재시도 작업도 같은 데이터를 보관합니다.
앱에서는 `type`과 해당 공간 ID로 화면을 고른 뒤 문단 순서·문장 ID로 댓글 위치를 연결합니다.

### PostHog 로컬 확인

PostHog는 기본적으로 비활성화되어 있습니다. US Cloud 프로젝트에서 사용자 API 행동 이벤트를 확인하려면 프로젝트 API 키를 환경변수로 주입해 개발 서버를 시작합니다. API 키는 저장소나 채팅에 남기지 않습니다.

```bash
export POSTHOG_ENABLED=true
export POSTHOG_API_KEY='<US Cloud project API key>'
export POSTHOG_HOST='https://us.i.posthog.com'
./gradlew bootRun --args='--spring.profiles.active=local'
```

Windows PowerShell에서는 같은 터미널에 환경변수를 설정한 뒤 실행합니다.

```powershell
$env:POSTHOG_ENABLED='true'
$env:POSTHOG_API_KEY='<US Cloud project API key>'
$env:POSTHOG_HOST='https://us.i.posthog.com'
.\gradlew.bat bootRun --args='--spring.profiles.active=local'
```

서버가 정상 기동하면 Spring의 조건부 설정과 PostHog SDK 초기화가 완료된 것입니다. 실제 US Cloud 수신은 애플리케이션에 테스트 전용 이벤트 코드를 남기지 않고 아래 일회성 요청으로 별도 확인합니다. `distinct_id`는 실제 회원 식별자가 아니며, `$process_person_profile=false`로 인물 프로필을 생성하지 않습니다.

```bash
curl --request POST 'https://us.i.posthog.com/batch' \
  --header 'Content-Type: application/json' \
  --data "{\"api_key\":\"${POSTHOG_API_KEY}\",\"batch\":[{\"event\":\"backend_local_smoke_test\",\"properties\":{\"distinct_id\":\"backend-local-smoke\",\"environment\":\"local\",\"\$process_person_profile\":false}}]}"
```

PostHog의 Activity에서 `backend_local_smoke_test`를 확인한 뒤 해당 테스트 이벤트를 분석에서 제외합니다. 이 요청은 SDK 연동 전에도 사용할 수 있는 수집 API 확인용이며, 아래 백엔드 사용자 API 이벤트와 구분합니다.

확인이 끝나면 현재 셸에서 값을 제거합니다.

```bash
unset POSTHOG_ENABLED POSTHOG_API_KEY POSTHOG_HOST
```

### PostHog 백엔드 사용자 API 이벤트

다음 이벤트는 서비스가 정상 반환한 사용자 API 호출에서 기록합니다. 관리자 API는 수집하지 않습니다.

| 이벤트 | API | 개별 속성 |
|---|---|---|
| `backend_member_create` | `POST /api/members` | 없음 |
| `backend_member_delete` | `DELETE /api/members/me` | 없음 |
| `backend_blocked_members_view` | `GET /api/members/me/blocks` | `blocked_member_count` |
| `backend_member_block` | `PUT /api/members/me/blocks/{memberId}` | 없음 |
| `backend_member_unblock` | `DELETE /api/members/me/blocks/{memberId}` | 없음 |
| `backend_books_view` | `GET /api/books` | `search_used`, `result_count` |
| `backend_book_view` | `GET /api/books/{bookId}` | `book_id`, `passage_count`, `chapter_count` |
| `backend_club_create` | `POST /api/clubs` | `club_id`, `book_id` |
| `backend_club_join` | `POST /api/clubs/join` | `club_id`, `book_id` |
| `backend_club_leave` | `DELETE /api/clubs/{clubId}/members/me` | `club_id` |
| `backend_clubs_view` | `GET /api/clubs` | `club_count` |
| `backend_club_view` | 모임 상세 v1 · v2 | `club_id`, `book_id`, `member_count`(회원 수), `has_progress`, `progress_rate`(진도가 있을 때), `book_status` |
| `backend_ai_personas_view` | `GET /api/clubs/{clubId}/ai-personas/invitable` | `club_id`, `result_count` |
| `backend_ai_participants_view` | `GET /api/clubs/{clubId}/ai-participants` | `club_id`, `result_count` |
| `backend_ai_participant_invite` | `POST /api/clubs/{clubId}/ai-participants` | `club_id`, `persona_id`, `ai_participant_id` |
| `backend_ai_participant_expel` | `DELETE /api/clubs/{clubId}/ai-participants/{aiParticipantId}` | `club_id`, `ai_participant_id`, `delete_comments` |
| `backend_ai_reply_view` | `GET /api/clubs/{clubId}/comments/{questionCommentId}/ai-reply`의 답변 반환 | `club_id`, `question_comment_id`, `reply_comment_id` |
| `backend_passages_view` | `GET /api/clubs/{clubId}/passages` | `club_id`, `from`, `to`, `passage_count` |
| `backend_progress_update` | `PUT /api/clubs/{clubId}/progress` | `club_id`, `passage_id`, `last_read_passage_sequence`, `progress_rate` |
| `backend_new_comment_count_view` | `GET /api/clubs/{clubId}/comments/new-count` | `club_id`, `current_passage_id`, `new_comment_count` |
| `backend_commented_sentences_view` | `GET /api/clubs/{clubId}/commented-sentences`, `GET /api/v2/clubs/{clubId}/commented-sentences` | `club_id`, `current_passage_id`, `commented_sentence_count` |
| `backend_comments_view` | 댓글 상세 조회 POST와 deprecated GET | `club_id`, `sentence_id`, `comment_count`, `api_variant` (`explicit_post` 또는 `deprecated_get`) |
| `backend_comment_create` | 모임 댓글 등록 v1 · v2 | `club_id`, `sentence_id`, `comment_id`, `is_ai_question`, `question_target_ai_participant_id`(AI 질문일 때) |
| `backend_comment_update` | `PUT /api/comments/{commentId}` | `comment_id` |
| `backend_comment_delete` | `DELETE /api/comments/{commentId}` | `comment_id` |
| `backend_comment_report` | `POST /api/comments/{commentId}/reports` | `comment_id` |

모든 이벤트에는 `source=backend`, 활성 Spring 프로파일인 `environment`, `event_schema_version=2`, `$process_person_profile=false`가 붙습니다. `outcome`, 오류 코드, HTTP 상태, 지연 시간은 전송하지 않습니다. 회원 식별에는 내부 숫자 ID를 문자열로 변환한 `distinct_id`만 사용합니다. 닉네임, 차단 대상 회원 ID, 모임 이름, 참여 코드, 검색어 원문, 책 제목, 문장·댓글 원문은 전송하지 않습니다.

AI 백그라운드 이벤트의 `distinct_id`는 `club:{club_id}`다. 자동 댓글 작업 생성과 댓글 게시가 커밋된 뒤 다음 이벤트를 전송한다.

| 이벤트 | 기록 시점 | 개별 속성 |
|---|---|---|
| `backend_ai_auto_comment_eligible` | 읽기 진도 갱신 또는 AI 초대로 자동 댓글 작업을 생성한 때 | `club_id`, `persona_id`, `ai_participant_id`, `auto_comment_job_id`, `from_passage_sequence`, `to_passage_sequence`, `trigger`(`reading_progress` 또는 `invitation`) |
| `backend_ai_comment_published` | AI 자동 댓글 또는 질문 답변이 게시된 때 | `club_id`, `sentence_id`, `comment_id`, `persona_id`, `ai_participant_id`, `comment_type`(`auto` 또는 `reply`), `auto_comment_job_id`(자동 댓글), `question_comment_id`(질문 답변) |

자동 댓글 작업은 본문 구간 단위로 생성된다. 게시 이벤트의 문장 ID와 작업 ID를 연결하면 게시까지 이어진 구간을 찾을 수 있다. Android의 `ai_comment_shown`은 `club_id`, `sentence_id`, `comment_id`로 게시 이벤트와 연결한다.

현재 운영 수집은 실제 사용자가 없는 기간의 내부 테스트 계정에만 허용합니다. 운영 서버의 `.env`에서 PostHog를 활성화하고 재기동한 뒤 대상 API를 호출하면 US Cloud 프로젝트의 Activity에서 위 이벤트를 확인할 수 있습니다. 실제 사용자 유입 전에는 `POSTHOG_ENABLED=false`로 되돌리거나 국외 이전 동의 기능을 먼저 구현해야 합니다. 회원 로그인 도입 시에는 프론트엔드와 백엔드가 같은 `distinct_id`를 사용하도록 식별 정책을 함께 정합니다.

## 관측 구성

- [Spring Boot와 Better Stack 관측 구성](docs/Better_Stack_연동.md)
- [서버 설정 변경과 롤백](docs/배포_가이드.md#서버-설정-변경)

## 더 알아보기

- [팀의 개발 방법](docs/온보딩_프로젝트_개발_방법.md)
- 에이전트/개발 지침: `AGENTS.md`, `docs/지침/`
