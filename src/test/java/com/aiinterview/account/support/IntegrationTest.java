package com.aiinterview.account.support;

import com.aiinterview.account.TestcontainersConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.restdocs.test.autoconfigure.AutoConfigureRestDocs;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * DB·Kafka(Testcontainers), MockMvc를 사용하는 통합 테스트용 메타 애노테이션.
 *
 * <p>설정이 같은 테스트 클래스끼리 Spring 컨텍스트와 컨테이너를 재사용한다.
 *
 * <p>MockMvc로 받은 응답은 {@link ApiResponseRecorder}가 모두 기록하고, {@code openApiTest}가 명세에 맞는지 검사한다.
 *
 * <p>요청에 {@link ApiDocs}를 붙이면 OpenAPI 명세에 들어간다. ({@code docs/openapi.md})
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureRestDocs
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, JwtTestKeys.class, ApiResponseRecorder.class})
public @interface IntegrationTest {}
