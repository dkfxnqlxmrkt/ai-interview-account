package com.aiinterview.account.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * {@code local} 프로필의 {@code spring.config.import: optional:file:../ai-interview-infra/.env[.properties]}와 같은
 * 방식으로 .env 파일을 읽는지 확인한다. 실제 infra .env 대신 가짜 값만 든 임시 파일을 쓴다.
 */
class InfraEnvImportTest {

    @TempDir
    Path tempDir;

    @Test
    void env_파일의_키를_플레이스홀더로_읽는다() throws IOException {
        StandardEnvironment environment = environmentImporting(writeEnvFile(), Map.of());

        ConfigDataEnvironmentPostProcessor.applyTo(environment);

        assertThat(environment.resolvePlaceholders("${JWT_PRIVATE_KEY}")).isEqualTo("fake+private/key==");
        assertThat(environment.resolvePlaceholders("${DB_USER:ai_interview_account}"))
                .isEqualTo("fake_user");
        assertThat(environment.resolvePlaceholders("${DB_NAME:ai_interview_account}"))
                .isEqualTo("ai_interview_account");
    }

    @Test
    void 같은_키의_환경변수가_있으면_환경변수가_우선한다() throws IOException {
        StandardEnvironment environment = environmentImporting(writeEnvFile(), Map.of("JWT_PRIVATE_KEY", "from-env"));

        ConfigDataEnvironmentPostProcessor.applyTo(environment);

        assertThat(environment.getProperty("JWT_PRIVATE_KEY")).isEqualTo("from-env");
        assertThat(environment.getProperty("DB_USER")).isEqualTo("fake_user");
    }

    @Test
    void env_파일이_없으면_무시한다() {
        StandardEnvironment environment = environmentImporting(tempDir.resolve("missing.env"), Map.of());

        ConfigDataEnvironmentPostProcessor.applyTo(environment);

        assertThat(environment.containsProperty("JWT_PRIVATE_KEY")).isFalse();
    }

    @Test
    void test_프로필은_infra_env를_가져오지_않는다() {
        StandardEnvironment environment = new StandardEnvironment();

        ConfigDataEnvironmentPostProcessor.applyTo(environment, null, null, List.of("test"));

        assertThat(environment.getPropertySources().stream().map(PropertySource::getName))
                .anyMatch(name -> name.contains("application-test.yml"))
                .noneMatch(name -> name.contains("ai-interview-infra"));
    }

    /** {@code local} 프로필은 backend와 같은 .env를 읽는다. 실제 .env를 읽지 않도록 설정 파일의 값만 가짜 키로 풀어 본다. */
    @Test
    void local_프로필은_전용_DB에_붙고_JWT_키는_env의_값을_쓴다() throws IOException {
        assertThat(localProperty("spring.datasource.password", Map.of("DB_PASSWORD", "shared")))
                .isEqualTo("shared");
        assertThat(localProperty(
                        "spring.datasource.password", Map.of("DB_PASSWORD", "shared", "ACCOUNT_DB_PASSWORD", "own")))
                .isEqualTo("own");
        assertThat(localProperty("spring.datasource.url", Map.of("DB_NAME", "ai_interview", "DB_USER", "ai_interview")))
                .endsWith("/ai_interview_account");

        Map<String, Object> jwtKeys = Map.of("JWT_PRIVATE_KEY", "private", "JWT_ADDITIONAL_PUBLIC_KEYS", "public");
        assertThat(localProperty("app.auth.jwt.private-key", jwtKeys)).isEqualTo("private");
        assertThat(localProperty("app.auth.jwt.additional-public-keys", jwtKeys))
                .isEqualTo("public");
    }

    private static String localProperty(String name, Map<String, Object> envFile) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        // 실행하는 컴퓨터의 환경변수에 영향받지 않게 한다.
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addLast(new MapPropertySource("env", envFile));
        for (String file : List.of("application-local.yml", "application.yml")) {
            new YamlPropertySourceLoader()
                    .load(file, new ClassPathResource(file))
                    .forEach(environment.getPropertySources()::addLast);
        }
        return environment.getProperty(name);
    }

    private Path writeEnvFile() throws IOException {
        Path envFile = tempDir.resolve(".env");
        Files.writeString(envFile, """
                # 가짜 값
                DB_USER=fake_user
                JWT_PRIVATE_KEY=fake+private/key==
                """);
        return envFile;
    }

    /** 실제 OS 환경변수 대신 {@code systemEnv}를 환경변수로 쓰는 Environment를 만든다. */
    private StandardEnvironment environmentImporting(Path envFile, Map<String, Object> systemEnv) {
        StandardEnvironment environment = new StandardEnvironment();
        environment
                .getPropertySources()
                .replace(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, systemEnv));
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "test",
                        Map.of(
                                // application.yml을 읽지 않고 import만 확인한다.
                                "spring.config.name",
                                "infra-env-import-test",
                                "spring.config.import",
                                "optional:file:" + envFile + "[.properties]")));
        return environment;
    }
}
