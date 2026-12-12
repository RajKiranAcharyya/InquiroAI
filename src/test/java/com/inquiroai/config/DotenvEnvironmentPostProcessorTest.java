package com.inquiroai.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DotenvEnvironmentPostProcessorTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesQuotesCommentsExportsAndSkipsBlankValues() throws Exception {
        Path envFile = tempDir.resolve(".env");
        Files.writeString(envFile, """
                # Comment line
                GROQ_API_KEY="gsk_test_123"
                export GROQ_MODEL_ID='openai/gpt-oss-120b'
                EMPTY_KEY=
                PLAIN_KEY=hello_world
                """);

        Map<String, Object> parsed = DotenvEnvironmentPostProcessor.parseDotenv(envFile);

        assertThat(parsed)
                .containsEntry("GROQ_API_KEY", "gsk_test_123")
                .containsEntry("GROQ_MODEL_ID", "openai/gpt-oss-120b")
                .containsEntry("PLAIN_KEY", "hello_world")
                .doesNotContainKey("EMPTY_KEY");
    }
}
