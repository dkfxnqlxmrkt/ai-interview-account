package com.aiinterview.account.auth.application;

import com.aiinterview.account.global.trace.TraceIdFilter;
import com.aiinterview.account.user.application.WithdrawalOutbox;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * 계정 쪽 주기 작업. 스케줄링이 꺼지면 등록하지 않는다.
 *
 * <ul>
 *   <li>만료된 Refresh Token 정리: 시작할 때와 그 뒤 하루마다 (설계 문서 3-2의 1-1)
 *   <li>탈퇴 소식 발행({@link WithdrawalOutbox}): 1초마다 (설계 문서 3-3의 2-4). {@code app.withdrawal.publish-enabled}가
 *       true일 때만 등록한다
 * </ul>
 *
 * <p>여러 인스턴스에서 겹쳐 실행돼도 정리는 DELETE라 무해하고 발행은 중복을 허용하므로 분산 락을 두지 않는다.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "app.scheduling.enabled", matchIfMissing = true)
@Slf4j
public class AuthSchedulingConfig implements SchedulingConfigurer {

    private static final Duration CLEANUP_INTERVAL = Duration.ofDays(1);
    private static final Duration OUTBOX_INTERVAL = Duration.ofSeconds(1);

    private final TokenService tokenService;
    private final WithdrawalOutbox withdrawalOutbox;
    private final boolean publishEnabled;

    public AuthSchedulingConfig(
            TokenService tokenService,
            WithdrawalOutbox withdrawalOutbox,
            @Value("${app.withdrawal.publish-enabled:false}") boolean publishEnabled) {
        this.tokenService = tokenService;
        this.withdrawalOutbox = withdrawalOutbox;
        this.publishEnabled = publishEnabled;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar taskRegistrar) {
        taskRegistrar.addFixedDelayTask(this::deleteExpiredRefreshTokens, CLEANUP_INTERVAL);
        if (publishEnabled) {
            log.info("Withdrawal publishing is enabled.");
            taskRegistrar.addFixedDelayTask(withdrawalOutbox::publishPending, OUTBOX_INTERVAL);
        } else {
            log.warn("Withdrawal publishing is disabled (WITHDRAWAL_PUBLISH_ENABLED=false)."
                    + " user.withdrawn events stay in user_withdrawn_outbox.");
        }
    }

    private void deleteExpiredRefreshTokens() {
        // shortcut: 다중 인스턴스면 중복 실행됨(DELETE라 결과는 같음), MSA(AIS-70) 때 전체 스케줄러에 분산 락 적용
        MDC.put(TraceIdFilter.MDC_KEY, TraceIdFilter.newTraceId());
        try {
            tokenService.deleteExpired(LocalDateTime.now());
        } finally {
            MDC.remove(TraceIdFilter.MDC_KEY);
        }
    }
}
