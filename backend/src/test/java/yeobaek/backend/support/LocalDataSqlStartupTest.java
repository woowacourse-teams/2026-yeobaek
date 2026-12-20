package yeobaek.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import yeobaek.backend.support.storage.S3StorageProperties;

class LocalDataSqlStartupTest {

    private static final String DEFAULT_PROFILE = "default";

    private static final String MAIN_CONFIG_LOCATION = Path.of(
            "src", "main", "resources", "application.properties")
            .toAbsolutePath()
            .toUri()
            .toString();

    @Test
    @DisplayName("local 프로파일은 시드를 한 번만 적용하고 앱을 재기동해도 데이터를 보존한다")
    void localProfileSeedsDataOnceAndPreservesDataOnRestart() {
        try (MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")) {
            mysql.start();

            try (ConfigurableApplicationContext localContext = startApplication(mysql, "local")) {
                verifyLocalContext(localContext);
            }

            try (ConfigurableApplicationContext restartedContext = startApplication(mysql, "local")) {
                JdbcTemplate jdbcTemplate = restartedContext.getBean(JdbcTemplate.class);
                assertThat(jdbcTemplate.queryForObject("select count(*) from books", Integer.class)).isEqualTo(1);
                assertThat(jdbcTemplate.queryForObject("select count(*) from members", Integer.class)).isEqualTo(5);
                assertThat(jdbcTemplate.queryForObject(
                        "select id from members where nickname = '다음 회원'", Long.class)).isEqualTo(5L);
            }
        }
    }

    @Test
    @DisplayName("기본·dev·prod 프로파일은 로컬 시드를 제외하고 dev에서만 API 문서를 제공한다")
    void otherProfilesDoNotLoadLocalSeed() {
        for (String profile : List.of(DEFAULT_PROFILE, "dev", "prod")) {
            try (var context = loadProfileSettings(profile)) {
                var environment = context.getEnvironment();
                assertThat(environment.getProperty("spring.sql.init.mode")).isEqualTo("never");
                assertThat(environment.getProperty("spring.flyway.locations")).isEqualTo("classpath:db/migration");
                boolean documentsEnabled = "dev".equals(profile);
                assertThat(environment.getProperty("springdoc.api-docs.enabled", Boolean.class))
                        .isEqualTo(documentsEnabled);
                assertThat(environment.getProperty("springdoc.swagger-ui.enabled", Boolean.class))
                        .isEqualTo(documentsEnabled);
                List<String> expectedProfiles = DEFAULT_PROFILE.equals(profile) ? List.of() : List.of(profile);
                assertThat(environment.getActiveProfiles()).containsExactlyElementsOf(expectedProfiles);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {DEFAULT_PROFILE, "dev", "prod"})
    @DisplayName("기본·dev·prod는 환경변수에서 DB와 관리자 토큰, 이미지 저장소 설정을 읽는다")
    void nonLocalProfilesUseCommonSettings(String profile) {
        String url = "jdbc:mysql://mysql:3306/yeobaek_" + profile;
        try (var context = loadProfileSettings(profile,
                "--DB_URL=" + url, "--DB_USERNAME=app", "--DB_PASSWORD=test-password",
                "--ADMIN_TOKEN=test-token", "--IMAGE_S3_BUCKET=test-images",
                "--IMAGE_S3_REGION=ap-northeast-2", "--IMAGE_PUBLIC_BASE_URL=https://images.example.com",
                "--IMAGE_S3_PREFIX=yeobaek/" + profile)) {
            var settings = context.getEnvironment();
            assertThat(settings.getProperty("spring.datasource.url")).isEqualTo(url);
            assertThat(settings.getProperty("spring.datasource.username")).isEqualTo("app");
            assertThat(settings.getProperty("spring.datasource.password")).isEqualTo("test-password");
            assertThat(settings.getProperty("admin.token")).isEqualTo("test-token");
            assertThat(Binder.get(settings).bind("storage.s3", S3StorageProperties.class).get())
                    .isEqualTo(new S3StorageProperties("test-images", "ap-northeast-2",
                            "https://images.example.com", "yeobaek/" + profile));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"IMAGE_S3_BUCKET", "IMAGE_S3_REGION", "IMAGE_PUBLIC_BASE_URL", "IMAGE_S3_PREFIX"})
    @DisplayName("공통 설정은 이미지 저장소 환경변수가 하나라도 빠지면 바인딩을 거부한다")
    void rejectMissingImageStorageSetting(String missing) {
        List<String> variables = new ArrayList<>(List.of(
                "--IMAGE_S3_BUCKET=test-images", "--IMAGE_S3_REGION=ap-northeast-2",
                "--IMAGE_PUBLIC_BASE_URL=https://images.example.com", "--IMAGE_S3_PREFIX=yeobaek/test"));
        variables.removeIf(variable -> variable.startsWith("--" + missing + "="));
        try (var context = loadProfileSettings(DEFAULT_PROFILE, variables.toArray(String[]::new))) {
            var binder = Binder.get(context.getEnvironment());
            assertThatThrownBy(() -> binder.bind("storage.s3", S3StorageProperties.class))
                    .isInstanceOf(BindException.class)
                    .hasRootCauseInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("local은 서버 환경변수 없이 로컬 DB와 관리자 토큰, 이미지 저장소 기본값을 사용한다")
    void localProfileOverridesCommonSettings() {
        try (var context = loadProfileSettings("local")) {
            var settings = context.getEnvironment();
            assertThat(settings.getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:mysql://localhost:13306/yeobaek");
            assertThat(settings.getProperty("spring.datasource.username")).isEqualTo("root");
            assertThat(settings.getProperty("spring.datasource.password")).isEqualTo("yeobaek");
            assertThat(settings.getProperty("admin.token")).isEqualTo("local-admin-token");
            assertThat(Binder.get(settings).bind("storage.s3", S3StorageProperties.class).get())
                    .isEqualTo(new S3StorageProperties("yeobaek-local-book-covers", "ap-northeast-2",
                            "https://yeobaek-local-book-covers.s3.ap-northeast-2.amazonaws.com", "yeobaek"));
        }
    }

    private ConfigurableApplicationContext loadProfileSettings(String profile, String... overrides) {
        SpringApplication application = new SpringApplication(ProfileConfiguration.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        // 실행 환경의 DB·S3 설정이 누락된 값이나 로컬 기본값을 가리지 않도록 한다.
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        application.setEnvironment(environment);
        List<String> arguments = new ArrayList<>(List.of(
                "--spring.config.location=" + MAIN_CONFIG_LOCATION,
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR"));
        if (!DEFAULT_PROFILE.equals(profile)) {
            arguments.add("--spring.profiles.active=" + profile);
        }
        arguments.addAll(List.of(overrides));
        return application.run(arguments.toArray(String[]::new));
    }

    private void verifyLocalContext(ConfigurableApplicationContext context) {
        verifyLocalSeed(context.getBean(JdbcTemplate.class));
        verifySwaggerEnabled(context);
    }

    private ConfigurableApplicationContext startApplication(MySQLContainer<?> mysql, String profile) {
        SpringApplication application = new SpringApplication(
                yeobaek.backend.BackendApplication.class, FirebaseTestConfiguration.class);
        application.setWebApplicationType(WebApplicationType.NONE);

        List<String> arguments = new ArrayList<>(List.of(
                "--spring.config.location=" + MAIN_CONFIG_LOCATION,
                "--spring.datasource.url=" + mysql.getJdbcUrl(),
                "--spring.datasource.username=" + mysql.getUsername(),
                "--spring.datasource.password=" + mysql.getPassword(),
                "--storage.s3.bucket=yeobaek-seed-test",
                "--storage.s3.region=ap-northeast-2",
                "--storage.s3.public-base-url=https://example.com",
                "--posthog.enabled=false",
                "--fcm.project-id=yeobaek-test",
                "--spring.main.banner-mode=off",
                "--logging.level.root=ERROR"));
        if (!DEFAULT_PROFILE.equals(profile)) {
            arguments.add("--spring.profiles.active=" + profile);
        }
        return application.run(arguments.toArray(String[]::new));
    }

    private void verifyLocalSeed(JdbcTemplate jdbcTemplate) {
        assertThat(jdbcTemplate.queryForObject("select count(*) from books", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from authors", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from author_books", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from chapters", Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("select count(*) from passages", Integer.class)).isEqualTo(30);
        assertThat(jdbcTemplate.queryForObject("select count(*) from sentences", Integer.class)).isEqualTo(59);

        assertThat(jdbcTemplate.queryForList(
                "select `sequence` from passages order by `sequence`", Integer.class))
                .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 30).boxed().toList());
        assertThat(jdbcTemplate.queryForList(
                "select concat(id, ':', nickname) from members order by id", String.class))
                .containsExactly("1:민서", "2:지수", "3:회원3", "4:회원4");
        assertThat(jdbcTemplate.queryForObject(
                "select concat(id, ':', name, ':', join_code) from clubs", String.class))
                .isEqualTo("1:교환독서 1기:A3F9KQ");
        assertThat(jdbcTemplate.queryForList("""
                select concat(`sequence`, ':', content)
                from sentences
                where passage_id = 2
                order by `sequence`
                """, String.class))
                .containsExactly(
                        "1:(개발용 시드 문단 2) 실제 본문은 인제스트 파이프라인으로 투입된다. ",
                        "2:이 문단은 읽기 화면·진도·댓글 개발을 위한 자리 채움 텍스트다.");
        assertThat(jdbcTemplate.query("""
                select m.nickname, p.`sequence`, lr.last_read_at, cm.status
                from club_members cm
                join members m on m.id = cm.member_id
                join club_member_last_reads lr on lr.club_member_id = cm.id
                join passages p on p.id = lr.last_read_passage_id
                order by cm.id
                """, (row, rowNumber) -> tuple(row.getString("nickname"), row.getInt("sequence"),
                        row.getTimestamp("last_read_at").toLocalDateTime(), row.getString("status"))))
                .containsExactly(
                        tuple("민서", 10, LocalDateTime.of(2026, 8, 5, 14, 30), "JOINED"),
                        tuple("지수", 20, LocalDateTime.of(2026, 8, 5, 15, 0), "JOINED"),
                        tuple("회원3", 2, LocalDateTime.of(2026, 8, 5, 15, 0), "JOINED"),
                        tuple("회원4", 2, LocalDateTime.of(2026, 8, 5, 15, 0), "JOINED"));
        assertThat(jdbcTemplate.queryForList("""
                select concat(m.nickname, ':', c.content)
                from comments c
                join club_comments cc on cc.comment_id = c.id
                join members m on m.id = c.writer_id
                where c.sentence_id = 2
                order by c.id
                """, String.class))
                .containsExactly(
                        "민서:이 문장에서 멈칫했어요.",
                        "지수:저도 이 대목의 분위기가 오래 남았어요.",
                        "회원3:회원3도 같은 문장의 댓글 알림을 받을 준비가 됐어요.",
                        "회원4:회원4도 같은 문장의 댓글 알림을 받을 준비가 됐어요.");
        assertThat(jdbcTemplate.queryForList(
                "select created_at from comments order by id", LocalDateTime.class))
                .allSatisfy(createdAt -> assertThat(createdAt).isNotNull());

        jdbcTemplate.update("insert into members (nickname) values (?)", "다음 회원");
        assertThat(jdbcTemplate.queryForObject(
                "select id from members where nickname = '다음 회원'", Long.class)).isEqualTo(5L);
    }

    private void verifySwaggerEnabled(ConfigurableApplicationContext context) {
        assertThat(context.getEnvironment().getProperty("springdoc.api-docs.enabled", Boolean.class)).isTrue();
        assertThat(context.getEnvironment().getProperty("springdoc.swagger-ui.enabled", Boolean.class)).isTrue();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProfileConfiguration {
    }
}
