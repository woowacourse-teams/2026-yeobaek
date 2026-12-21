package yeobaek.backend.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import yeobaek.backend.BackendApplication;
import yeobaek.backend.support.FirebaseTestConfiguration;

@Testcontainers
class FlywayMigrationTest {

    // 동명 테스트 설정이 메인 설정을 가리므로 실제 앱 기동 설정 파일을 직접 지정해 검증한다.
    private static final String MAIN_CONFIG_LOCATION = Path.of(
            "src", "main", "resources", "application.properties").toAbsolutePath().toUri().toString();

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    private static final String FID = "c" + "a".repeat(21);

    @BeforeEach
    void resetTestDatabase() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .cleanDisabled(false).load().clean();
    }

    @Test
    @DisplayName("메인 설정은 ddl-auto=validate를 사용하며 앱 재기동 시 기존 데이터를 보존한다")
    void mainConfigurationUsesHibernateValidationAndPreservesDataOnRestart() {
        try (ConfigurableApplicationContext context = startApplicationUsingMainConfiguration()) {
            // Hibernate가 Flyway의 스키마를 재생성하거나 삭제하지 않도록 메인 설정을 검증한다.
            assertThat(context.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            assertThat(context.getBean(Flyway.class).validateWithResult().validationSuccessful).isTrue();
            jdbcTemplate.update("INSERT INTO members (nickname) VALUES (?)", "재기동 회원");
            jdbcTemplate.update("INSERT INTO notification_registrations (member_id, fid) "
                    + "SELECT id, ? FROM members WHERE nickname = ?", FID, "재기동 회원");
        }

        try (ConfigurableApplicationContext context = startApplicationUsingMainConfiguration()) {
            assertThat(context.getBean(JdbcTemplate.class).queryForList(
                    "SELECT CONCAT(m.nickname, ':', r.fid) FROM members m "
                            + "JOIN notification_registrations r ON r.member_id = m.id", String.class))
                    .containsExactly("재기동 회원:" + FID);
            assertThat(context.getBean(Flyway.class).migrate().migrationsExecuted).isZero();
        }
    }

    @Test
    @DisplayName("V2가 적용된 DB는 기존 데이터를 보존하면서 알림 등록과 설정을 추가한다")
    void upgradeExistingV2Database() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("2").load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO members (nickname) VALUES (?)", "기존 회원");

        Flyway flyway = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("3").load();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);

        try (ConfigurableApplicationContext context = startApplicationUsingMainConfiguration()) {
            assertThat(context.getBean(Flyway.class).validateWithResult().validationSuccessful).isTrue();
            assertThat(jdbc.queryForList("SELECT nickname FROM members", String.class)).containsExactly("기존 회원");
            assertThat(context.getBean(Flyway.class).migrate().migrationsExecuted).isZero();
        }
    }

    @Test
    @DisplayName("같은 회원·FID의 중복 등록은 DB 제약으로 거절한다")
    void rejectDuplicateMemberAndFid() {
        JdbcTemplate jdbc = migrateWithMember();
        jdbc.update("INSERT INTO notification_registrations (member_id, fid) VALUES (40, ?)", FID);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO notification_registrations (member_id, fid) VALUES (40, ?)", FID))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("FID만 같은 다른 회원의 등록은 별도로 저장한다")
    void allowSameFidAcrossMembers() {
        JdbcTemplate jdbc = migrateWithMember();
        jdbc.update("INSERT INTO members (id, nickname) VALUES (41, '다른회원')");
        jdbc.update("INSERT INTO notification_registrations (member_id, fid) VALUES (40, ?), (41, ?)", FID, FID);

        assertThat(jdbc.queryForList("SELECT id FROM notification_registrations WHERE fid = ?", Long.class, FID))
                .hasSize(2).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("FID의 대소문자가 다르면 서로 다른 등록 정보로 조회한다")
    void distinguishFidCase() {
        JdbcTemplate jdbc = migrateWithMember();
        String uppercaseFid = "cA" + "a".repeat(20);
        jdbc.update("INSERT INTO notification_registrations (member_id, fid) VALUES (40, ?), (40, ?)", FID, uppercaseFid);

        assertThat(jdbc.queryForList("SELECT fid FROM notification_registrations WHERE fid = ?", String.class, FID))
                .containsExactly(FID);
        assertThat(jdbc.queryForList(
                "SELECT fid FROM notification_registrations WHERE fid = ?", String.class, uppercaseFid))
                .containsExactly(uppercaseFid);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {99999L})
    @DisplayName("회원이 없거나 존재하지 않는 회원이면 알림 등록을 거절한다")
    void rejectRegistrationWithoutMember(Long memberId) {
        JdbcTemplate jdbc = migrateWithMember();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO notification_registrations (member_id, fid) VALUES (?, ?)", memberId, FID))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("FID가 null이면 알림 등록을 거절한다")
    void rejectNullFid() {
        JdbcTemplate jdbc = migrateWithMember();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO notification_registrations (member_id, fid) VALUES (40, NULL)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("회원 삭제는 모든 등록 정보와 연결된 설정을 함께 삭제한다")
    void cascadeMemberDeletion() {
        JdbcTemplate jdbc = migrateWithMember();
        jdbc.update("INSERT INTO notification_registrations (member_id, fid) VALUES (40, ?)", FID);
        jdbc.update("""
                INSERT INTO notification_preferences (registration_id, notification_type, enabled, updated_at)
                SELECT id, 'CLUB_COMMENT', TRUE, CURRENT_TIMESTAMP(6) FROM notification_registrations
                """);

        jdbc.update("DELETE FROM members WHERE id = 40");

        assertThat(jdbc.queryForList(
                "SELECT fid FROM notification_registrations WHERE member_id = 40", String.class))
                .isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_preferences", Long.class)).isZero();
    }

    @Test
    @DisplayName("V3의 중복 등록을 정리하고 기존 모든 기기에 세 유형을 ON으로 채운다")
    void upgradeV3WithDuplicateRegistrations() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("3").load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO members (id, nickname) VALUES (40, '기존회원'), (41, '다른회원')");
        jdbc.update("INSERT INTO notification_registrations (id, member_id, fid) "
                + "VALUES (1, 40, ?), (2, 40, ?), (3, 41, ?)", FID, FID, FID);

        migrateToVersion("6");
        assertThat(jdbc.queryForList("SELECT id FROM notification_registrations ORDER BY id", Long.class))
                .containsExactly(1L, 3L);
        assertThat(jdbc.queryForList("SELECT enabled FROM notification_registrations", Boolean.class))
                .containsExactly(true, true);
        assertThat(jdbc.queryForList("SELECT enabled FROM notification_preferences", Boolean.class))
                .hasSize(6).containsOnly(true);
        assertThat(jdbc.queryForList("SELECT DISTINCT notification_type FROM notification_preferences", String.class))
                .containsExactlyInAnyOrder("CLUB_JOIN", "CLUB_COMMENT", "PUBLIC_ROOM_COMMENT");
    }

    @Test
    @DisplayName("V6의 기존 회원을 보존하면서 V7의 닉네임 유일성 제약을 추가한다")
    void upgradeV6WithUniqueNicknames() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("6").load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO members (id, nickname) VALUES (40, 'Reader')");

        var result = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("7").load().migrate();

        assertThat(result.migrationsExecuted).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT nickname FROM members", String.class)).containsExactly("Reader");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO members (nickname) VALUES ('reader')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("기존 중복 닉네임이 있으면 V7 적용을 거절하고 회원 데이터를 보존한다")
    void rejectV7WithExistingDuplicateNicknames() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("6").load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO members (id, nickname) VALUES (40, 'Reader'), (41, 'reader')");
        Flyway flyway = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load();

        assertThatThrownBy(flyway::migrate).isInstanceOf(FlywayException.class);
        assertThat(jdbc.queryForList("SELECT nickname FROM members ORDER BY id", String.class))
                .containsExactly("Reader", "reader");
    }

    @Test
    @DisplayName("V9는 기존 알림 등록과 유형별 설정을 보존하고 모임별 설정을 미리 생성하지 않는다")
    void upgradeV8WithClubPreferences() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("8").load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO members (id, nickname) VALUES (40, '기존회원')");
        jdbc.update("INSERT INTO clubs (id, name, join_code) VALUES (20, '기존모임', 'CLUB01')");
        jdbc.update("INSERT INTO club_members (member_id, club_id) VALUES (40, 20)");
        jdbc.update("INSERT INTO notification_registrations (id, member_id, fid, enabled) VALUES (1, 40, ?, FALSE)", FID);
        jdbc.update("""
                INSERT INTO notification_preferences (registration_id, notification_type, enabled, updated_at)
                VALUES (1, 'CLUB_COMMENT', FALSE, CURRENT_TIMESTAMP(6))
                """);

        var result = Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("9").load().migrate();

        assertThat(result.migrationsExecuted).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_club_preferences", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT enabled FROM notification_registrations WHERE id = 1", Boolean.class))
                .isFalse();
        assertThat(jdbc.queryForObject("SELECT enabled FROM notification_preferences WHERE registration_id = 1",
                Boolean.class)).isFalse();
    }

    @Test
    @DisplayName("V8은 기존 도서를 보존하며 장르와 태그를 미입력 상태로 추가한다")
    void upgradeV6PreservesBooksWithoutBackfill() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("6").load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO books (id, title, passage_count, description) VALUES (1, ?, 3, ?)",
                "기존 책", "보존할 소개");

        migrateToVersion("8");
        assertThat(jdbc.queryForMap("SELECT title, passage_count, description FROM books WHERE id = 1"))
                .containsEntry("title", "기존 책")
                .containsEntry("passage_count", 3)
                .containsEntry("description", "보존할 소개");
        assertThat(List.of(jdbc.queryForObject("SELECT COUNT(*) FROM book_genres", Long.class),
                jdbc.queryForObject("SELECT COUNT(*) FROM book_hashtags", Long.class)))
                .containsOnly(0L);
    }

    @Test
    @DisplayName("V10 적용 뒤에도 기존 회원 댓글의 작성자와 내용은 유지된다")
    void upgradeV9PreservesMemberComments() {
        migrateToVersion("9");
        JdbcTemplate jdbc = jdbcTemplate();
        long memberId = 1L;
        long commentId = 1L;
        long sentenceId = insertSentence(jdbc);
        jdbc.update("INSERT INTO members (id, nickname) VALUES (?, '기존 독자')", memberId);
        jdbc.update("""
                INSERT INTO comments (id, writer_id, sentence_id, content, created_at)
                VALUES (?, ?, ?, '기존 댓글', CURRENT_TIMESTAMP(6))
                """, commentId, memberId, sentenceId);

        migrateToVersion("10");

        assertThat(jdbc.queryForMap("SELECT writer_id, ai_participant_id, content FROM comments WHERE id = ?",
                commentId))
                .containsEntry("writer_id", memberId)
                .containsEntry("ai_participant_id", null)
                .containsEntry("content", "기존 댓글");
    }

    @Test
    @DisplayName("V10은 회원과 AI 작성자가 모두 없는 댓글을 저장하지 않는다")
    void rejectsCommentWithoutEitherWriter() {
        migrateToVersion("10");
        JdbcTemplate jdbc = jdbcTemplate();
        long sentenceId = insertSentence(jdbc);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO comments (sentence_id, content, created_at)
                VALUES (?, '작성자 없음', CURRENT_TIMESTAMP(6))
                """, sentenceId))
                .hasMessageContaining("ck_comments_single_writer");
    }

    @Test
    @DisplayName("V12는 기존 AI 참여자를 보존하고, 같은 모임·페르소나의 참여자를 추방 여부와 관계없이 한 건만 허용한다")
    void upgradeV11WithOneAiParticipantPerPersona() {
        migrateToVersion("11");
        JdbcTemplate jdbc = insertAiParticipants(List.<Object[]>of(new Object[] {1L, 30L, false}));

        migrateToVersion("12");

        assertThat(jdbc.queryForObject("SELECT active FROM ai_participants WHERE id = 1", Boolean.class)).isFalse();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO ai_participants (club_id, persona_id, active) VALUES (20, 30, true)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("같은 모임·페르소나의 참여자 행이 여러 개면 V12 적용을 거절하고 기존 행과 제약을 보존한다")
    void rejectV12WithDuplicateAiParticipants() {
        migrateToVersion("11");
        JdbcTemplate jdbc = insertAiParticipants(List.of(new Object[] {1L, 30L, false}, new Object[] {2L, 30L, true}));
        Flyway flyway = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load();

        assertThatThrownBy(flyway::migrate).isInstanceOf(FlywayException.class);
        assertThat(jdbc.queryForList("SELECT id FROM ai_participants ORDER BY id", Long.class)).containsExactly(1L, 2L);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'ai_participants'"
                        + " AND column_name = 'active_guard'", Long.class)).isOne();
    }

    private JdbcTemplate insertAiParticipants(List<Object[]> participants) {
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO clubs (id, name, join_code) VALUES (20, '기존모임', 'CLUB01')");
        jdbc.update("""
                INSERT INTO ai_personas (id, name, profile_image_key, instructions)
                VALUES (30, '독서 친구', 'ai-personas/image', '함께 생각한다')
                """);
        jdbc.batchUpdate("INSERT INTO ai_participants (id, club_id, persona_id, active) VALUES (?, 20, ?, ?)",
                participants);
        return jdbc;
    }

    private void migrateToVersion(String version) {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target(version).load().migrate();
    }

    private long insertSentence(JdbcTemplate jdbc) {
        long bookId = 1L;
        long chapterId = 1L;
        long passageId = 1L;
        long sentenceId = 1L;
        jdbc.update("INSERT INTO books (id, title, passage_count) VALUES (?, '기존 책', 1)", bookId);
        jdbc.update("INSERT INTO chapters (id, book_id, title, sequence) VALUES (?, ?, '목차', 1)", chapterId, bookId);
        jdbc.update("INSERT INTO passages (id, chapter_id, sequence) VALUES (?, ?, 1)", passageId, chapterId);
        jdbc.update("INSERT INTO sentences (id, passage_id, sequence, content) VALUES (?, ?, 1, '기존 문장')",
                sentenceId, passageId);
        return sentenceId;
    }

    private JdbcTemplate migrateWithMember() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        JdbcTemplate jdbc = jdbcTemplate();
        jdbc.update("INSERT INTO members (id, nickname) VALUES (40, '등록 회원')");
        return jdbc;
    }

    private JdbcTemplate jdbcTemplate() {
        return new JdbcTemplate(new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
    }

    private ConfigurableApplicationContext startApplicationUsingMainConfiguration() {
        SpringApplication application = new SpringApplication(BackendApplication.class, FirebaseTestConfiguration.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        return application.run(
                "--spring.config.location=" + MAIN_CONFIG_LOCATION,
                "--spring.datasource.url=" + MYSQL.getJdbcUrl(),
                "--spring.datasource.username=" + MYSQL.getUsername(),
                "--spring.datasource.password=" + MYSQL.getPassword(),
                "--storage.s3.bucket=yeobaek-migration-test",
                "--storage.s3.region=ap-northeast-2",
                "--storage.s3.public-base-url=https://images.example.com",
                "--storage.s3.prefix=yeobaek/test",
                "--posthog.enabled=false",
                "--fcm.project-id=yeobaek-test",
                "--spring.main.banner-mode=off",
                "--logging.level.root=ERROR");
    }
}
