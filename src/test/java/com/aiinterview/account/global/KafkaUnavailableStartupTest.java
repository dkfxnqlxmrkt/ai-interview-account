package com.aiinterview.account.global;

import com.aiinterview.account.support.JwtTestKeys;
import com.aiinterview.account.support.TestUsers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/** Kafka가 없고 주소도 풀리지 않아도 앱이 뜨고 로그인이 되는지 확인한다. 발행을 켠 상태로 본다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(JwtTestKeys.class)
@TestPropertySource(
        properties = {
            "KAFKA_BOOTSTRAP_SERVERS=kafka.invalid:9092",
            "WITHDRAWAL_PUBLISH_ENABLED=true",
            "app.scheduling.enabled=true"
        })
class KafkaUnavailableStartupTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresOnly {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
        }
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void 가입하고_로그인할_수_있다() throws Exception {
        TestUsers.signupAndLogin(mockMvc, jsonMapper, jdbcTemplate);
    }
}
