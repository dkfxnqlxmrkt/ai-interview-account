package com.aiinterview.account.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aiinterview.account.support.Contracts;
import com.aiinterview.account.support.IntegrationTest;
import com.aiinterview.account.support.KafkaTestRecords;
import com.aiinterview.account.support.TestUsers;
import com.aiinterview.account.support.TestUsers.TestUser;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** 발행 스위치({@code WITHDRAWAL_PUBLISH_ENABLED})를 끄면 주기 작업이 돌아도 탈퇴 소식이 Kafka로 나가지 않는지 확인한다. */
@IntegrationTest
@TestPropertySource(properties = {"app.scheduling.enabled=true", "WITHDRAWAL_PUBLISH_ENABLED=false"})
class WithdrawalPublishDisabledIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    KafkaAdmin kafkaAdmin;

    @Test
    void 탈퇴는_되고_소식은_아웃박스에만_남는다() throws Exception {
        TestUser leaver = TestUsers.signupAndLogin(mockMvc, jsonMapper, jdbcTemplate);

        mockMvc.perform(post("/api/v1/users/me/withdrawal")
                        .header(HttpHeaders.AUTHORIZATION, leaver.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\": \"password123\"}"))
                .andExpect(status().isNoContent());

        // 발행 주기(1초)가 여러 번 지날 때까지 기다린다.
        Thread.sleep(Duration.ofSeconds(3));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE idx = ?", Integer.class, leaver.id()))
                .isZero();
        String message = jdbcTemplate.queryForObject(
                "SELECT message FROM user_withdrawn_outbox WHERE user_idx = ?", String.class, leaver.id());
        Contracts.assertValid(Contracts.USER_WITHDRAWN, message);
        assertThat(KafkaTestRecords.receive(kafkaAdmin, "user.withdrawn", String.valueOf(leaver.id()), 0))
                .isEmpty();
    }
}
