# 리더 이벤트와 집계 기준

현재 `reader_ui_version=2`, `reader_defaults_version=2`이며 기본 글꼴은 `gowun_dodum`이다. 새 상세 이벤트에는 `event_schema_version=1`을 보낸다. 기본값이나 화면 동작을 다시 바꾸면 해당 버전도 올린다.

## 식별자와 공통 속성

| 속성 | 범위 / 의미 |
| --- | --- |
| `event_id` | 발행 건마다 생성하는 UUID. 수집 재전송 중복 제거에 사용 |
| `reader_visit_id` | 리더 경로를 연 한 번의 방문. 백그라운드와 파일 선택기를 다녀와도 유지 |
| `reading_session_id` | 기존 포그라운드 독서 세션. 백그라운드 복귀 시 새 값. Android 화면 회전은 유지 |
| `settings_session_id` | 설정을 열고 닫을 때까지. 하위 글꼴 화면, 파일 선택기, 백그라운드, 화면 회전 동안 유지 |
| `page_visit_id` | 실제 표시한 설정 페이지 방문. 재구성과 같은 페이지 복귀에서는 재발행하지 않음 |
| `operation_id` | 슬라이더 제스처, 파일 선택, 검증, 추가, 삭제의 개별 작업 |
| `settings_change_id` | 실제 설정 변경과 적용 결과 연결 |
| `navigation_id` | 챕터 선택과 실제 이동 결과 연결 |

`book_id`(조회 이후), `reading_space`, `group_id` 또는 `public_room_id`, `platform`, `device_type`, `orientation`을 보낸다. 기기 정보가 화면에서 아직 확인되지 않은 초기 이벤트에는 `unknown`이 들어갈 수 있다. 기존 앱 공통 버전 속성도 그대로 사용한다.

설정 스냅샷은 `reader_font`, `reader_font_source`, `font_size`, `line_spacing_percent`, `paragraph_spacing`, `horizontal_margin`, `reader_theme`다. 출처는 `system/provided/custom`이다.

추가 글꼴의 `reader_font`는 `custom`으로 통일하고 앱 저장소에 생성한 UUID를 `reader_custom_font_id`에 보낸다. 파일명, 경로, 글꼴 내용 해시, 파일 바이트, 예외 원문은 보내지 않는다. 글꼴을 구분해야 하는 이벤트에는 `previous_`, `selected_`, `deleted_`, `quote_` 접두사를 붙인 글꼴 속성을 사용한다.

`default_font_key`, `is_default_font`, `font_selection_origin`으로 기본값 사용과 직접 선택을 구분한다. 선택 경위는 `default/user/reset/migration/fallback/unknown`이다. 이전 버전에서 저장한 유효한 선택의 경위는 추측하지 않고 `unknown`으로 둔다. 기본 글꼴을 다시 직접 눌러도 경위는 `user`가 된다.

## 기존 이벤트 보강

기존 이름을 유지해 이전 대시보드와 연결한다.

| 이벤트 | 추가 내용 |
| --- | --- |
| `reader_loaded` | 방문·세션 식별자, 설정과 기본값 경위. 데이터 로딩 성공이며 본문 노출 증거는 아님 |
| `reader_closed` | 아래 독서 시간·행동 누적값 |
| `text_setting_opened` | 설정 세션 식별자와 진입 설정 |
| `text_setting_closed` | `close_reason`, `visible_duration_ms`, 전체 경과 `duration_ms`, `had_changes`, `net_changed_fields`, `last_page` |
| `reader_settings_changed` | 실제 값이 달라질 때만 발행. 변경 전 `from_*`, 현재 값, `changed_fields`, `trigger`, `settings_change_id`. 자동 복구는 `trigger=font_fallback`과 `fallback_reason` |
| `font_size_changed` | 기존 크기 변경 이벤트 유지. 전체 설정 변경 건수와 합산하지 않음 |
| `table_of_contents_opened/closed` | 챕터 수·현재 챕터, 종료 사유, 포그라운드 체류 시간 |
| `chapter_selected` | 출발·도착 챕터, 같은 챕터 여부, 목적 문단, `navigation_id` |
| `comment_sheet_contents_shown`, `comment_panel_contents_shown` | 실제 인용문 글꼴, `quote_font_size=15`, `quote_line_height=24`, `quote_font_weight=regular`. 본문 글자 크기와 별개 |

자동 글꼴 복구 사유는 사용 중인 글꼴 삭제 시 `deleted_current_font`, 저장된 글꼴의 부재가 확인되면 `missing_font`, 손상이나 용량 초과, 네이티브 파싱 실패가 확인되면 `invalid_font`이다. 일시적이거나 원인을 확정하지 못한 읽기 오류는 선택값을 저장하지 않고 임시 기본 글꼴로 표시하며 재시도를 제공한다.

`reader_font`는 저장된 선택이다. 현재 화면에 표시하는 글꼴은 `displayed_font_key`, `displayed_font_source`, 추가 글꼴일 때 `displayed_custom_font_id`로 별도 기록한다. 일시적 읽기 오류 상태는 `font_read_failed=true`이며 기본 글꼴로 표시하더라도 `font_selection_origin`과 저장된 선택은 유지한다. 인용문 글꼴 속성도 실제 표시 글꼴을 따른다.

## 새 상세 이벤트

### 본문과 독서 시간

| 이벤트 | 발행 시점 / 주요 속성 |
| --- | --- |
| `reader_contents_shown` | 초기 위치와 글꼴·텍스트 레이아웃이 준비되고 본문이 가려지지 않은 프레임 이후 세션당 1회. `loading_duration_ms`, `show_trigger=initial_load/foreground_resume`, `had_loading_delay` |
| `reader_loading_delayed` | 최초 본문 레이아웃이 포그라운드 5초 안에 준비되지 않으면 방문당 1회. `phase`, `elapsed_ms`, `data_state`, `font_ready`, `layout_ready`. 빈 책이나 이미 레이아웃된 본문 위에 설정을 연 경우는 제외 |
| `reader_load_failed` | 실제 데이터 로딩 실패. `phase`, `error_code`, `elapsed_ms`. 지연과 실패는 별개 |
| `reader_engagement_checkpoint` | 본문 노출 후 포그라운드 시간 30초 간격. `checkpoint_sequence`, 누적 독서 시간, `passages_read`, `passages_seeked`, `comments_written` |

`loading_duration_ms`는 최초 본문 노출까지의 포그라운드 경과 시간이다. 설정을 먼저 열었다면 설정 체류도 포함될 수 있으므로 순수 네트워크 지연으로 해석하지 않는다. 복귀 노출의 로딩 시간은 0이다.

### 설정과 글꼴

| 이벤트 | 발행 시점 / 주요 속성 |
| --- | --- |
| `reader_settings_page_viewed` | 페이지가 표시된 프레임 이후. `page`, `page_visit_id`, `previous_page` |
| `reader_settings_page_left` | 다른 페이지로 이동하거나 설정 종료. `visible_duration_ms`, `exit_reason` |
| `reader_setting_adjustment_started` | 슬라이더 제스처 시작. `setting_key`, `from_value`, `interaction_type=slider`, `operation_id` |
| `reader_setting_adjustment_finished` | 제스처 완료·중단 또는 설정 종료. `to_value`, `changed`, 경과 `duration_ms`, `preview_change_count`. 값이 같아도 행동은 기록 |
| `reader_settings_reset_clicked` | 초기화 버튼을 누를 때마다. `was_already_default`, `changed_fields` |
| `reader_settings_apply_result` | 변경한 설정이 실제 텍스트 레이아웃에 적용되고 위치 복원이 끝났을 때. `result=applied/failed/superseded/cancelled`, `apply_duration_ms`, `position_restore_result`, `target_*`, 필요 시 `error_code` |
| `reader_font_option_clicked` | 글꼴 항목을 누를 때마다. `previous_*`, `selected_*`, `is_same_selection` |
| `reader_font_file_picker_opened/closed` | 선택기 호출별 1쌍. `entry_point`, `operation_id`, 닫힘의 `result=selected/cancelled/failed`, 전체 경과 `duration_ms` |
| `reader_font_validation_result` | 선택 파일별 검증 결과. `parent_operation_id`로 선택기 연결, `file_type=ttf/otf/other`, `file_size_bucket`, `result`, 성공 시 `is_duplicate`, 실패 시 `error_code` |
| `reader_font_preview_action` | 미리보기의 `action=add_and_use/use_existing/choose_another_file/back/close/system_dismiss`, `validation_operation_id` |
| `reader_font_import_result` | 추가·기존 글꼴 사용 확인 이후 저장 결과. `result`, `duration_ms`, `created_new_entry`, `selected_after_import`, `validation_operation_id`, `selected_*` |
| `reader_font_delete_requested` | 관리 화면에서 삭제 확인을 요청. `operation_id`, `deleted_*`, `is_current_font` |
| `reader_font_delete_cancelled` | 확인 취소·뒤로가기·닫기. `delete_request_id`, `reason` |
| `reader_font_delete_result` | 삭제 처리의 실제 결과. `delete_request_id`, `result`, `duration_ms`, `is_current_font`, 성공 시 `fallback_applied`, `remaining_font_count` |

페이지 값은 `settings/font_list/font_preview/font_manage/font_delete_confirm/font_error`다. 페이지 체류는 백그라운드와 외부 파일 선택기 시간을 제외한다. 전체 설정 `duration_ms`와 파일 선택기 `duration_ms`는 대기 시간을 포함하는 경과 시간이다. 운영체제에서 구분하지 못하는 바깥 터치·시스템 뒤로가기는 `system_dismiss`로 기록한다.

파일 크기는 `under_1mb/1_to_5mb/5_to_20mb/over_20mb`만 보낸다. 네이티브 파일 읽기 단계에서 거절한 경우 `phase=native_read`, 모르는 메타데이터는 `unknown`이며 별도 검증 소요 시간은 생략한다. 이 경우 선택기는 `failed`로 종료하며 가져오기 결과를 발행하지 않는다. 선택 취소에는 검증·가져오기 결과를 만들지 않는다.

적용 결과의 `target_*`는 변경 당시 목표 설정이다. `settings_session_id`, `started_reading_session_id`, `started_page_visit_id`도 가능한 경우 보존하므로 설정을 닫거나 세션이 바뀐 뒤 결과가 도착해도 연결할 수 있다. 현재 이벤트의 공통 스냅샷과 목표 설정을 구분해야 한다. 새 변경이 오면 앞선 적용은 `superseded`, 포그라운드 5초 동안 완료되지 않으면 `failed/render_timeout`, 리더 종료는 `cancelled/reader_exit`다. `clamped`는 스크롤 경계 때문에 요청 위치에 정확히 도달하지 못한 경우다. 위치 복원은 실제 상태에 따라 `preserved/clamped/cancelled/not_required/superseded/failed`다.

### 상하단바와 챕터

| 이벤트 | 발행 시점 / 주요 속성 |
| --- | --- |
| `reader_bars_toggled` | 사용자가 상태를 실제 바꿀 때. `from_visible`, `to_visible`, `trigger=blank_tap/accessibility`, `tap_region`, `comment_panel_visible`, 방향 |
| `reader_bars_hidden_period_ended` | 다시 표시·백그라운드·외부 UI·리더 종료 시. 해당 구간 `hidden_duration_ms`, `end_reason` |
| `reader_chapter_navigation_result` | 실제 목적 문단 도달 시 `success`. 목적지 부재는 `failed`, 다른 탐색은 `superseded`, 리더 종료는 `cancelled`. `navigation_id`, 목적지, 포그라운드 `duration_ms` |
| `reader_chapter_title_shown` | 제목 영역 50% 이상이 500ms 동안 보일 때, 세션·챕터당 1회. 설정·목차·댓글 모달·외부 UI가 가리면 제외. `chapter_id`, `chapter_sequence` |

여백 터치 위치는 실제로 구분 가능한 `left_margin/right_margin/body_blank`다. `body_blank`를 문단 사이 터치라고 단정하지 않는다. 접근성 동작의 위치는 `unknown`이다. 밑줄 문장 터치가 소비한 이벤트에는 바 토글 이벤트를 발행하지 않는다.

## 독서 지표 집계

종료 이벤트와 체크포인트의 값은 모두 **해당 `reading_session_id` 안에서 누적**이다.

| 속성 | 의미 |
| --- | --- |
| `reader_foreground_seconds` | 세션 내 리더 포그라운드 시간. 외부 파일 선택기는 제외 |
| `reader_unobstructed_seconds` | 실제 본문 노출 이후, 유효한 본문 레이아웃이 있고 설정·목차·전체 댓글·댓글 모달·오류 안내가 가리지 않은 시간 |
| `settings_visible_seconds` | 설정·글꼴 화면이 보인 시간. 외부 파일 선택기 제외 |
| `comment_sheet_visible_seconds` | 모달 댓글 화면 시간. 가로 댓글 패널은 독서를 가리지 않으므로 별개 |
| `bars_hidden_seconds` | 본문이 준비된 상태에서 바를 숨긴 포그라운드 시간 |
| `settings_change_count`, `font_change_count` | 실제 설정·글꼴 변경 건수. 자동 복구도 포함되므로 의도적 선택 분석은 변경 이벤트의 `trigger`로 구분 |
| `bars_hide_count`, `bars_show_count` | 실제 숨김·표시 동작 횟수 |
| `used_custom_font` | 해당 세션에서 추가 글꼴로 실제 레이아웃된 본문이 있었는지 |

이 시간은 화면 상태를 이용한 근사치다. 사용자의 시선이나 집중 여부를 증명하지 않으며, 아무 입력이 없어도 본문이 보이면 시간이 쌓인다. `reader_foreground_seconds`는 기존 데이터 로딩 성공 시 시작하는 독서 세션 범위이며, 최초 API 대기 전체를 포함하는 방문 시간이 아니다.

1. `event_id`로 중복을 제거한다.
2. 세션별 `reader_closed`가 있으면 종료 누적값 하나를 사용한다. 종료가 없다면 가장 큰 `checkpoint_sequence`의 체크포인트 하나를 사용한다. 둘을 더하지 않는다.
3. 방문별 시간은 같은 `reader_visit_id`의 서로 다른 세션 최종값을 합산한다. 파일 선택기 복귀 세션을 새 방문으로 세지 않는다.
4. 강제 종료 시 마지막 체크포인트 이후 시간은 유실될 수 있다. 정상적인 체크포인트 간격은 포그라운드 30초지만 OS 중단·수집 실패가 있으면 보장할 수 없다. 체크포인트도 없는 짧은 중단 세션을 0초 독서로 단정하지 않는다.
5. 읽기 빈도는 `reader_contents_shown`의 사용자별 독서 일수 또는 방문 수로 본다. 한국 기준 독서 일수는 `Asia/Seoul` 날짜를 사용한다. `reader_loaded` 횟수는 복귀 세션과 로딩 성공만 포함해 빈도를 부풀릴 수 있다.
6. 한 번에 오래 읽는지는 방문별 `reader_unobstructed_seconds`의 중앙값·분포와 설정 체류 시간을 함께 본다. 스크롤 읽기량 `passages_read`와 탐색량 `passages_seeked`를 합치지 않는다.
7. `reader_ui_version`, `reader_defaults_version`, 앱 버전, 기기·방향으로 배포 전후를 나눈다. 설정을 바꾼 사람과 바꾸지 않은 사람의 차이만으로 맞춤 설정의 인과 효과를 단정할 수 없다. 함께 배포한 리더 개선의 효과를 분리하려면 같은 버전 안의 대조군이 필요하다.

## 검증 위치

- `shared/src/commonTest/kotlin/com/yeobaek/ReaderTelemetryTest.kt`: 시간 정지, 중복 제거, 적용 연결, 체크포인트, 글꼴 식별자.
- `shared/src/commonTest/kotlin/com/yeobaek/ReaderViewModelSettingsTest.kt`: 기존 이벤트와 새 식별자·선택 경위 연결, 복귀·종료 처리.
- `androidApp/src/androidTest/kotlin/com/yeobaek/ReaderTelemetryUiTest.kt`: 실제 Compose 레이아웃, 글꼴·슬라이더·챕터·바 이벤트, 파일 처리.
- `androidApp/src/androidTest/kotlin/com/yeobaek/ReaderFontImportTest.kt`: 실제 OS 파일 선택기 취소·선택 후 설정 세션과 작업 ID 유지.
