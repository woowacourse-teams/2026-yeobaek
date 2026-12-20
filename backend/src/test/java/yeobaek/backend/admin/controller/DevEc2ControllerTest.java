package yeobaek.backend.admin.controller;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import yeobaek.backend.admin.service.DevEc2Service;
import yeobaek.backend.support.ControllerTest;

@ActiveProfiles("prod")
@WebMvcTest(controllers = {DevEc2Controller.class, AdminPageController.class},
        properties = {"dev.ec2.control.enabled=true", "admin.token=test-admin"})
class DevEc2ControllerTest extends ControllerTest {

    private static final String URL = "/api/admin/dev-ec2";
    private static final String TOKEN = "test-admin";

    @MockitoBean
    private DevEc2Service service;

    @Test
    @DisplayName("활성화한 운영 관리자 페이지에서 제어 버튼을 제공한다")
    void showControls() throws Exception {
        mockMvc.perform(get("/admin"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"dev-ec2-refresh\"")))
                .andExpect(content().string(containsString("src=\"/admin-dev-ec2.js\"")));
    }

    @Test
    @DisplayName("관리자 토큰 없이 개발 EC2를 중지할 수 없다")
    void requiresToken() throws Exception {
        mockMvc.perform(post(URL + "/stop")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL + "/start").header("X-Admin-Token", "invalid")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("관리자가 실행 상태를 조회한다")
    void statusLookup() throws Exception {
        given(service.status()).willReturn(InstanceStateName.RUNNING);

        mockMvc.perform(get(URL).header("X-Admin-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.state").value("running"));
        verify(service, times(1)).status();
    }

    @Test
    @DisplayName("시작 요청을 접수하면 시작 중 상태를 반환한다")
    void start() throws Exception {
        given(service.start()).willReturn(Optional.of(InstanceStateName.PENDING));

        mockMvc.perform(post(URL + "/start").header("X-Admin-Token", TOKEN))
                .andExpect(status().isAccepted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.state").value("pending"));
        verify(service, times(1)).start();
    }

    @Test
    @DisplayName("중지 요청을 접수하면 중지 중 상태를 반환한다")
    void stop() throws Exception {
        given(service.stop()).willReturn(Optional.of(InstanceStateName.STOPPING));

        mockMvc.perform(post(URL + "/stop").header("X-Admin-Token", TOKEN))
                .andExpect(status().isAccepted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.state").value("stopping"));
        verify(service, times(1)).stop();
    }

    @Test
    @DisplayName("현재 상태에서 중지할 수 없으면 충돌을 응답한다")
    void conflict() throws Exception {
        given(service.stop()).willReturn(Optional.empty());

        mockMvc.perform(post(URL + "/stop").header("X-Admin-Token", TOKEN))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("DEV_EC2_STATE_CONFLICT"))
                .andExpect(jsonPath("$.message").value("개발 EC2 상태를 다시 확인해 주세요."));
        verify(service, times(1)).stop();
    }

    @Test
    @DisplayName("AWS 오류의 내부 정보는 응답에 노출하지 않는다")
    void upstreamError() throws Exception {
        var failure = SdkClientException.create("private details");
        given(service.status()).willThrow(failure);

        mockMvc.perform(get(URL).header("X-Admin-Token", TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("DEV_EC2_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("AWS 요청 결과를 확인할 수 없습니다. 상태를 다시 조회해 주세요."))
                .andExpect(result -> assertSame(failure, result.getResolvedException(), "SDK 예외가 그대로 전달되어야 한다"));
        verify(service, times(1)).status();
    }
}
