package com.aiinterview.account.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.aiinterview.account.auth.application.AuthSchedulingConfig;
import com.aiinterview.account.auth.application.TokenService;
import com.aiinterview.account.global.config.SchedulingConfig;
import com.aiinterview.account.user.application.WithdrawalOutbox;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 통합 테스트는 스케줄링을 끄므로, 켜졌을 때 계정 쪽 주기 작업이 등록되는지 따로 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class AuthSchedulingConfigTest {

    final TokenService tokenService = mock(TokenService.class);
    final WithdrawalOutbox withdrawalOutbox = mock(WithdrawalOutbox.class);

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.class, AuthSchedulingConfig.class)
            .withBean(TokenService.class, () -> tokenService)
            .withBean(WithdrawalOutbox.class, () -> withdrawalOutbox);

    @Test
    void 발행을_끄면_만료_토큰만_정리하고_꺼져_있다고_로그를_남긴다(CapturedOutput output) {
        runner.withPropertyValues("app.withdrawal.publish-enabled=false").run(context -> {
            verify(tokenService, timeout(5000)).deleteExpired(any(LocalDateTime.class));
            // 발행 주기(1초)보다 오래 기다린다.
            verify(withdrawalOutbox, after(2500).never()).publishPending();
            assertThat(output).contains("Withdrawal publishing is disabled");
        });
    }

    @Test
    void 발행을_켜면_탈퇴_소식을_주기적으로_보내고_만료_토큰도_정리한다() {
        runner.withPropertyValues("app.withdrawal.publish-enabled=true").run(context -> {
            verify(withdrawalOutbox, timeout(5000).atLeast(2)).publishPending();
            verify(tokenService, timeout(5000)).deleteExpired(any(LocalDateTime.class));
        });
    }

    @Test
    void 스케줄링을_끄면_등록하지_않는다() {
        runner.withPropertyValues("app.scheduling.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(AuthSchedulingConfig.class));
    }
}
