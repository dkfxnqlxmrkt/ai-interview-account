package com.aiinterview.account.global.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 주기 작업(만료 토큰 정리, 탈퇴 소식 발행)을 켠다. {@code app.scheduling.enabled=false}면 꺼진다.
 *
 * <p>통합 테스트는 끈다. 테스트가 토큰의 만료 시각을 과거로 바꾸는 도중에 주기 작업이 지우면 결과가 흔들리기 때문이다. 주기 작업의 로직은 서비스를
 * 직접 호출해 테스트한다. 각 기능의 주기 작업은 {@code SchedulingConfigurer}로 등록한다.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "app.scheduling.enabled", matchIfMissing = true)
@EnableScheduling
public class SchedulingConfig {}
