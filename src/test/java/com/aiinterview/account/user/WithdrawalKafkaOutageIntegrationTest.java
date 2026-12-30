package com.aiinterview.account.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aiinterview.account.global.kafka.KafkaAckSender;
import com.aiinterview.account.support.KafkaTestRecords;
import com.aiinterview.account.support.TestUsers;
import com.aiinterview.account.support.TestUsers.TestUser;
import com.aiinterview.account.support.WithdrawalPipelineTest;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

/** Kafka가 멈춘 동안 탈퇴해도 소식이 사라지지 않는지 실제 브로커를 멈춰 확인한다 (설계 문서 3-3의 2-4). */
@WithdrawalPipelineTest
class WithdrawalKafkaOutageIntegrationTest {

    @Autowired
    KafkaContainer kafka;

    @Autowired
    KafkaAdmin kafkaAdmin;

    @Autowired
    KafkaAckSender sender;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void Kafka가_멈춘_동안_탈퇴해도_성공하고_복구되면_소식을_보낸다() throws Exception {
        // 소식이 한 번 나갔으면 토픽 선언이 끝난 것이다. 선언 전에 멈추면 발행을 시도하지 않는다.
        withdraw(TestUsers.signupAndLogin(mockMvc, jsonMapper, jdbcTemplate));
        TestUser leaver = TestUsers.signupAndLogin(mockMvc, jsonMapper, jdbcTemplate);
        Set<String> messages = new HashSet<>();
        // 앞 테스트가 남긴 소식이 있으면 그것부터 보내다 멈춰 이 회원의 소식은 시도하지 않는다.
        await().atMost(Duration.ofSeconds(10))
                .until(() ->
                        jdbcTemplate.queryForObject("SELECT COUNT(*) = 0 FROM user_withdrawn_outbox", Boolean.class));

        DockerClientFactory.instance()
                .client()
                .pauseContainerCmd(kafka.getContainerId())
                .exec();
        try {
            withdraw(leaver);
            assertThat(count("users", "idx", leaver.id())).isZero();

            // 새로 가입하고 로그인할 수 있다.
            TestUsers.signupAndLogin(mockMvc, jsonMapper, jdbcTemplate);

            // 다시 보내도 eventId를 포함한 본문이 같다.
            verify(sender, timeout(30_000).atLeast(2)).send(argThat(record -> {
                if (record == null || !leaver.id().toString().equals(record.key())) {
                    return false;
                }
                messages.add(record.value());
                return true;
            }));
            assertThat(messages).hasSize(1);
            assertThat(count("user_withdrawn_outbox", "user_idx", leaver.id())).isEqualTo(1);
        } finally {
            DockerClientFactory.instance()
                    .client()
                    .unpauseContainerCmd(kafka.getContainerId())
                    .exec();
        }

        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(count("user_withdrawn_outbox", "user_idx", leaver.id()))
                        .isZero());
        // 멈춘 동안 버퍼에 남은 메시지가 늦게 나가면 중복될 수 있다. 받는 쪽은 eventId로 견딘다.
        assertThat(KafkaTestRecords.receive(kafkaAdmin, "user.withdrawn", String.valueOf(leaver.id()), 1))
                .isNotEmpty()
                .allSatisfy(record -> assertThat(messages).containsExactly(record.value()));
    }

    private void withdraw(TestUser user) throws Exception {
        mockMvc.perform(post("/api/v1/users/me/withdrawal")
                        .header(HttpHeaders.AUTHORIZATION, user.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\": \"password123\"}"))
                .andExpect(status().isNoContent());
    }

    private int count(String table, String column, Long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, userId);
    }
}
