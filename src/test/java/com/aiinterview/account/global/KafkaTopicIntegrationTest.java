package com.aiinterview.account.global;

import static org.assertj.core.api.Assertions.assertThat;

import com.aiinterview.account.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.common.config.ConfigResource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaAdmin;

/** 애플리케이션이 뜰 때 {@code user.withdrawn}만 backend 선언과 같은 값(파티션 3, 복제 1, 보관 기간 무제한)으로 만들어지는지 확인한다 (설계 문서 3-3의 1장). */
@IntegrationTest
class KafkaTopicIntegrationTest {

    private static final String TOPIC = "user.withdrawn";
    private static final ConfigResource RESOURCE = new ConfigResource(ConfigResource.Type.TOPIC, TOPIC);

    @Autowired
    KafkaAdmin kafkaAdmin;

    @Test
    void user_withdrawn만_파티션_3개_복제_1로_만든다() throws Exception {
        try (Admin admin = Admin.create(kafkaAdmin.getConfigurationProperties())) {
            assertThat(admin.listTopics().names().get()).containsExactly(TOPIC);
            assertThat(retention(admin)).isEqualTo("-1");
        }
        assertThat(kafkaAdmin.describeTopics(TOPIC).get(TOPIC).partitions())
                .hasSize(3)
                .allSatisfy(partition -> assertThat(partition.replicas()).hasSize(1));
    }

    @Test
    void 이미_있는_토픽도_보관_기간을_무제한으로_바꾼다() throws Exception {
        try (Admin admin = Admin.create(kafkaAdmin.getConfigurationProperties())) {
            AlterConfigOp change =
                    new AlterConfigOp(new ConfigEntry("retention.ms", "3600000"), AlterConfigOp.OpType.SET);
            admin.incrementalAlterConfigs(Map.of(RESOURCE, List.of(change)))
                    .all()
                    .get();
            assertThat(retention(admin)).isEqualTo("3600000");

            // 애플리케이션이 뜰 때 하는 일과 같다.
            kafkaAdmin.initialize();

            assertThat(retention(admin)).isEqualTo("-1");
        }
    }

    private static String retention(Admin admin) throws Exception {
        return admin.describeConfigs(List.of(RESOURCE))
                .all()
                .get()
                .get(RESOURCE)
                .get("retention.ms")
                .value();
    }
}
