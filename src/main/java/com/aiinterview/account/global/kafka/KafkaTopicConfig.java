package com.aiinterview.account.global.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/**
 * {@code user.withdrawn}을 선언한다 (설계 문서 3-3의 1장). 나머지 토픽({@code .retry}·{@code .dlq} 포함)은 backend가 선언한다.
 *
 * <p>브로커 자동 생성에 의존하지 않는다. 애플리케이션이 뜰 때 {@link KafkaAdmin}이 토픽이 없으면 만들고, 있으면 여기에 적은 설정만
 * 맞춘다({@code spring.kafka.admin.modify-topic-configs}). 파티션이 설정값보다 적으면 늘린다(줄이지는 않는다). 이 토픽은 이
 * 서비스만 선언한다.
 *
 * <p>기동할 때 Kafka가 없어 실패하면 {@code WithdrawalOutbox}의 주기 발행이 성공할 때까지 다시 선언한다.
 */
@Configuration(proxyBeanMethods = false)
public class KafkaTopicConfig {

    /** 보관 기간은 무제한이다. 메시지가 사라지면 탈퇴한 회원의 면접 기록이 남는다. */
    @Bean
    NewTopic userWithdrawnTopic(KafkaTopicProperties properties) {
        return TopicBuilder.name(KafkaTopics.USER_WITHDRAWN)
                .partitions(properties.partitions())
                .replicas(properties.replicas())
                .config(TopicConfig.RETENTION_MS_CONFIG, "-1")
                .build();
    }
}
