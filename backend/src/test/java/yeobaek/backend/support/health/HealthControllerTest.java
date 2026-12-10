package yeobaek.backend.support.health;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.support.ControllerTest;

@WebMvcTest(value = HealthController.class,
        properties = "deployment.commit-sha=9728d096b540d8ad13d856e91c44795b21ab4113")
class HealthControllerTest extends ControllerTest {

    @MockitoBean
    private HealthCheckService healthCheckService;

    @Test
    @DisplayName("인증 헤더 없이 서버와 데이터베이스가 정상이면 커밋 SHA 헤더와 빈 200 응답을 반환한다")
    void healthCheckSucceedsWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("Deployed-Commit-SHA", "9728d096b540d8ad13d856e91c44795b21ab4113"))
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("데이터베이스 접근에 실패하면 내부 오류 정보를 노출하지 않고 빈 503 응답을 반환한다")
    void healthCheckReturnsServiceUnavailableWhenDatabaseAccessFails() throws Exception {
        willThrow(new DataAccessResourceFailureException(
                "jdbc:mysql://database.internal:3306/yeobaek connection refused"))
                .given(healthCheckService).checkDatabase();

        mockMvc.perform(get("/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("지원하지 않는 HTTP 메서드는 405와 허용된 메서드를 반환한다")
    void rejectUnsupportedMethod() throws Exception {
        mockMvc.perform(post("/health"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("GET")))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("예기치 않은 오류는 500과 공통 서버 오류 코드를 반환한다")
    void reportUnexpectedServiceException() throws Exception {
        var serviceException = new IllegalStateException("unexpected health check failure");
        willThrow(serviceException).given(healthCheckService).checkDatabase();

        mockMvc.perform(get("/health"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
    }
}
