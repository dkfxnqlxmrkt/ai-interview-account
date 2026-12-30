package com.aiinterview.account.user.application;

import com.aiinterview.account.global.kafka.EventEnvelope;
import com.aiinterview.account.global.kafka.KafkaAckSender;
import com.aiinterview.account.global.kafka.KafkaTopics;
import com.aiinterview.account.global.trace.TraceIdFilter;
import com.aiinterview.account.user.domain.UserWithdrawnEvent;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 탈퇴 소식({@code user.withdrawn})의 아웃박스 (설계 문서 2-1의 5-5, 3-3의 2-4). 이 소식이 빠지면 탈퇴한 회원의 면접 기록이 남으므로, 커밋
 * 후 바로 발행하지 않고 회원 삭제와 함께 저장한 뒤 확인받을 때까지 보낸다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawalOutbox {

    static final String USER_WITHDRAWN = "USER_WITHDRAWN";

    /** 시도할 때마다 AdminClient를 새로 만들고 로그를 남기므로 발행 주기(1초)마다 하지 않는다. */
    private static final Duration DECLARE_RETRY_INTERVAL = Duration.ofSeconds(10);

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final KafkaAckSender sender;
    private final KafkaAdmin kafkaAdmin;

    private boolean topicDeclared;
    private long lastDeclareFailure;

    private record Pending(long idx, String eventId, String traceId, String userIdx, String message) {}

    /** 회원을 지우는 트랜잭션 안에서 부른다. 롤백되면 소식도 남지 않는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Long userId) {
        EventEnvelope<UserWithdrawnEvent> envelope = EventEnvelope.now(USER_WITHDRAWN, new UserWithdrawnEvent(userId));
        jdbcTemplate.update(
                "INSERT INTO user_withdrawn_outbox (event_id, trace_id, user_idx, message) VALUES (?, ?, ?, ?)",
                UUID.fromString(envelope.eventId()),
                envelope.traceId(),
                userId,
                jsonMapper.writeValueAsString(envelope));
    }

    /**
     * 저장된 소식을 보내고, 브로커가 확인한 것만 지운다. 하나라도 실패하면 멈추고 나머지는 다음 주기에 보낸다. 브로커가 멈췄을 때 행마다 기다리지 않기 위해서다.
     *
     * <p>토픽 선언에 성공하기 전에는 보내지 않는다. 없는 토픽에 보내면 계속 실패하거나, 브로커가 보관 기간이 7일인 토픽을 자동으로 만들 수 있다.
     *
     * <p>{@code app.withdrawal.publish-enabled}가 켜져 있을 때만 주기 작업이 부른다.
     *
     * <p>Pod가 잠깐 둘이면 같은 소식이 두 번 나갈 수 있다. 받는 쪽은 중복을 견딘다.
     */
    public void publishPending() {
        if (!topicDeclared && !declareTopic()) {
            return;
        }
        List<Pending> pending = jdbcTemplate.query(
                "SELECT idx, event_id, trace_id, user_idx, message FROM user_withdrawn_outbox ORDER BY idx",
                new DataClassRowMapper<>(Pending.class));
        for (Pending event : pending) {
            try (var ignored = MDC.putCloseable(TraceIdFilter.MDC_KEY, event.traceId())) {
                if (!publish(event)) {
                    return;
                }
            }
        }
    }

    /** 기동할 때의 선언은 결과를 알 수 없고 실패해도 다시 하지 않으므로, 성공할 때까지 여기서 다시 선언한다. */
    private boolean declareTopic() {
        if (lastDeclareFailure != 0 && System.nanoTime() - lastDeclareFailure < DECLARE_RETRY_INTERVAL.toNanos()) {
            return false;
        }
        String cause = "not initialized";
        try {
            topicDeclared = kafkaAdmin.initialize();
        } catch (RuntimeException e) {
            cause = String.valueOf(e.getCause());
        }
        if (!topicDeclared) {
            lastDeclareFailure = System.nanoTime();
            log.warn("Topic declaration failed, will retry. topic={}, cause={}", KafkaTopics.USER_WITHDRAWN, cause);
        }
        return topicDeclared;
    }

    private boolean publish(Pending event) {
        try {
            sender.send(KafkaAckSender.record(
                    KafkaTopics.USER_WITHDRAWN, event.userIdx(), event.message(), event.traceId(), event.eventId()));
        } catch (RuntimeException e) {
            log.warn(
                    "Outbox publish failed, will retry. topic={}, key={}, eventId={}, cause={}",
                    KafkaTopics.USER_WITHDRAWN,
                    event.userIdx(),
                    event.eventId(),
                    e.toString());
            return false;
        }
        jdbcTemplate.update("DELETE FROM user_withdrawn_outbox WHERE idx = ?", event.idx());
        return true;
    }
}
