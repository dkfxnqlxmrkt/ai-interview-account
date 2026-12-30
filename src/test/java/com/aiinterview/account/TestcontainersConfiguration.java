package com.aiinterview.account;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 테스트용 PostgreSQL(pgvector)·Kafka 컨테이너 설정.
 *
 * <p>로컬 개발 환경(ai-interview-infra)과 같은 이미지를 사용하며, {@link ServiceConnection}으로
 * datasource·Kafka 접속 정보가 자동 주입된다. 테스트 클래스에서 {@code @Import(TestcontainersConfiguration.class)}로
 * 사용한다.
 *
 * <p>Kafka가 없어도 앱은 뜨지만, 토픽 선언이 시간 초과로 끝날 때까지 기동이 늦어진다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    private static final DockerImageName PGVECTOR_IMAGE =
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres");

    private static final DockerImageName KAFKA_IMAGE = DockerImageName.parse("apache/kafka:3.8.0");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(PGVECTOR_IMAGE);
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafkaContainer() {
        return new KafkaContainer(KAFKA_IMAGE);
    }
}
