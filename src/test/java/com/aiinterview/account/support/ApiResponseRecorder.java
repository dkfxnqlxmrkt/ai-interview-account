package com.aiinterview.account.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * MockMvc로 받은 실제 응답을 모두 파일에 남긴다. 명세는 전체 테스트가 끝나야 나오므로 검사는 {@code OpenApiResponseTest}가 한다. 새 API의
 * 테스트에 따로 붙일 것은 없다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ApiResponseRecorder {

    /** 응답 하나. {@code path}는 실제로 부른 경로다. */
    public record ApiResponse(String method, String path, int status, String body) {}

    private static final String FILE = System.getProperty("api.responses.file");
    private static final JsonMapper JSON = JsonMapper.shared();

    @Bean
    MockMvcBuilderCustomizer recordApiResponses() {
        return builder -> builder.alwaysDo(ApiResponseRecorder::record);
    }

    private static synchronized void record(MvcResult result) throws IOException {
        if (FILE == null) {
            return;
        }
        ApiResponse response = new ApiResponse(
                result.getRequest().getMethod(),
                result.getRequest().getRequestURI(),
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString());
        Path file = Path.of(FILE);
        Files.createDirectories(file.getParent());
        Files.writeString(
                file, JSON.writeValueAsString(response) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
