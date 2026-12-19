package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import yeobaek.backend.support.IntegrationTest;

class AiGenerationShutdownOrderTest extends IntegrationTest {

    @Autowired
    private ConfigurableListableBeanFactory beanFactory;

    /**
     * 목적: 서버를 정상 종료할 때 진행 중인 AI 생성이 결과를 저장하지 못하고 멈춘 작업으로 남지 않게 한다.
     * 방법: 생성을 실행하는 디스패처가 DB 연결에 의존하는 빈으로 기록됐는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 생성 중단 복구.
     */
    @Test
    @DisplayName("서버를 종료할 때 진행 중인 AI 생성이 끝날 때까지 DB를 닫지 않는다")
    void closesDatabaseAfterRunningGeneration() {
        // Spring은 빈을 닫을 때 그 빈에 의존하는 빈을 먼저 닫는다.
        // 디스패처는 닫힐 때 진행 중인 생성을 기다리므로, DB에 의존하는 빈으로 기록되면 생성이 끝난 뒤에 DB가 닫힌다.
        assertThat(dependentsOf("dataSource")).containsAll(List.of("aiReplyDispatcher", "aiAutoCommentDispatcher"));
    }

    private Set<String> dependentsOf(String beanName) {
        Set<String> dependents = new HashSet<>();
        var pending = new ArrayDeque<>(List.of(beanName));
        while (!pending.isEmpty()) {
            for (String dependent : beanFactory.getDependentBeans(pending.poll())) {
                if (dependents.add(dependent)) {
                    pending.add(dependent);
                }
            }
        }
        return dependents;
    }
}
