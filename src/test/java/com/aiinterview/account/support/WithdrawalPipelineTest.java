package com.aiinterview.account.support;

import com.aiinterview.account.global.kafka.KafkaAckSender;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 탈퇴 → 아웃박스 → Kafka까지 실제로 도는 통합 테스트. {@link IntegrationTest}에서 꺼 둔 주기 작업과, 기본으로 꺼져 있는 탈퇴 소식 발행을 켠다.
 *
 * <p>컨텍스트와 컨테이너가 {@link IntegrationTest}와 나뉘므로 다른 테스트에 영향을 주지 않는다. {@link KafkaAckSender}는 실제로 보내는 spy라
 * 발행 실패를 만들 수 있다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@IntegrationTest
@TestPropertySource(properties = {"app.scheduling.enabled=true", "WITHDRAWAL_PUBLISH_ENABLED=true"})
@MockitoSpyBean(types = KafkaAckSender.class)
public @interface WithdrawalPipelineTest {}
