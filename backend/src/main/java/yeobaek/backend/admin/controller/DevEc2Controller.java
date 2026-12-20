package yeobaek.backend.admin.controller;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.ec2.model.InstanceStateName;
import yeobaek.backend.admin.service.DevEc2Service;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ErrorResponse;
import yeobaek.backend.support.ec2.DevEc2Enabled;

@Slf4j
@RestController
@RequestMapping("/api/admin/dev-ec2")
@RequiredArgsConstructor
@DevEc2Enabled
public class DevEc2Controller {

    private final DevEc2Service service;

    @GetMapping
    public ResponseEntity<Status> status() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Status(service.status().toString()));
    }

    @PostMapping("/start")
    public ResponseEntity<?> start() {
        return transition(service.start());
    }

    @PostMapping("/stop")
    public ResponseEntity<?> stop() {
        return transition(service.stop());
    }

    private ResponseEntity<?> transition(Optional<InstanceStateName> next) {
        if (next.isEmpty()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ErrorResponse.of(ErrorCode.DEV_EC2_STATE_CONFLICT, "개발 EC2 상태를 다시 확인해 주세요."));
        }
        return ResponseEntity.accepted().body(new Status(next.get().toString()));
    }

    @ExceptionHandler(SdkException.class)
    public ResponseEntity<ErrorResponse> handleAwsFailure(SdkException failure) {
        log.error("개발 EC2 요청이 실패했습니다.", failure);
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(ErrorResponse.of(ErrorCode.DEV_EC2_UNAVAILABLE, "AWS 요청 결과를 확인할 수 없습니다. 상태를 다시 조회해 주세요."));
    }

    public record Status(String state) {
    }
}
