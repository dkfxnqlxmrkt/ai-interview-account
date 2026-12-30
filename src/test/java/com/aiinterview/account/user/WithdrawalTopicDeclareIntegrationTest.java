package com.aiinterview.account.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aiinterview.account.global.kafka.KafkaAckSender;
import com.aiinterview.account.support.IntegrationTest;
import com.aiinterview.account.support.KafkaTestRecords;
import com.aiinterview.account.user.application.WithdrawalOutbox;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 기동할 때 Kafka가 없어 토픽 선언에 실패해도, 선언에 성공한 뒤에 쌓인 탈퇴 소식을 보내는지 확인한다. 주기 작업 대신 직접 부른다. */
@IntegrationTest
class WithdrawalTopicDeclareIntegrationTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    KafkaAdmin kafkaAdmin;

    @Autowired
    KafkaAckSender kafkaAckSender;

    @Test
    void 선언에_실패하는_동안_보내지_않고_성공하면_보내며_다시_선언하지_않는다() {
        KafkaAdmin flakyAdmin = mock(KafkaAdmin.class);
        when(flakyAdmin.initialize())
                .thenThrow(new IllegalStateException("Could not configure topics"))
                .thenAnswer(invocation -> kafkaAdmin.initialize());
        KafkaAckSender sender = spy(kafkaAckSender);
        WithdrawalOutbox outbox = new WithdrawalOutbox(jdbcTemplate, jsonMapper, sender, flakyAdmin);
        // 다른 테스트의 회원과 겹치지 않는 번호
        long userId = ThreadLocalRandom.current().nextLong(1L << 40, 1L << 50);
        transactionTemplate.executeWithoutResult(tx -> outbox.save(userId));

        outbox.publishPending();
        outbox.publishPending();

        // 실패한 직후에는 주기마다 다시 선언하지 않는다.
        verify(flakyAdmin, times(1)).initialize();
        verify(sender, never()).send(any());
        assertThat(pending(userId)).isEqualTo(1);

        await().atMost(Duration.ofSeconds(20))
                .pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    outbox.publishPending();
                    assertThat(pending(userId)).isZero();
                });
        outbox.publishPending();

        verify(flakyAdmin, times(2)).initialize();
        assertThat(KafkaTestRecords.receive(kafkaAdmin, "user.withdrawn", String.valueOf(userId), 1))
                .hasSize(1);
    }

    private int pending(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_withdrawn_outbox WHERE user_idx = ?", Integer.class, userId);
    }
}
