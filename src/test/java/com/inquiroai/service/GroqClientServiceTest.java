package com.inquiroai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inquiroai.config.InquiroProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class GroqClientServiceTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void sendsChatCompletionRequestAndParsesAnswer() throws Exception {
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        server = startServer(200, """
                {
                  "choices": [
                    {
                      "message": {
                        "role": "assistant",
                        "content": "  The six functions are Govern, Identify, Protect, Detect, Respond, and Recover.  "
                      }
                    }
                  ]
                }
                """, capturedAuth, capturedBody);

        GroqClientService client = createClient("gsk_test_secret", server.getAddress().getPort(), 10);
        String result = client.generate("List the functions.");

        assertThat(result).isEqualTo("The six functions are Govern, Identify, Protect, Detect, Respond, and Recover.");
        assertThat(capturedAuth.get()).isEqualTo("Bearer gsk_test_secret");
        assertThat(capturedBody.get()).contains("\"model\":\"openai/gpt-oss-120b\"");
        assertThat(capturedBody.get()).contains("List the functions.");
    }

    @Test
    void throwsBadRequestWhenApiKeyMissing() {
        GroqClientService client = createClient("", 8080, 10);
        assertThat(client.isConfigured()).isFalse();
        assertThatThrownBy(() -> client.generate("hello"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("GROQ_API_KEY");
    }

    @Test
    void parsesGroqErrorMessageOnNon2xxResponse() throws Exception {
        server = startServer(401, """
                {"error":{"message":"Invalid API Key"}}
                """, new AtomicReference<>(), new AtomicReference<>());

        GroqClientService client = createClient("bad_key", server.getAddress().getPort(), 10);

        assertThatThrownBy(() -> client.generate("hello"))
                .isInstanceOf(LlmUpstreamException.class)
                .hasMessageContaining("HTTP 401")
                .hasMessageContaining("Invalid API Key");
    }

    @Test
    void throwsOnEmptyAnswerFromGroq() throws Exception {
        server = startServer(200, """
                {"choices":[{"message":{"role":"assistant","content":"   "}}]}
                """, new AtomicReference<>(), new AtomicReference<>());

        GroqClientService client = createClient("gsk_key", server.getAddress().getPort(), 10);

        assertThatThrownBy(() -> client.generate("hello"))
                .isInstanceOf(LlmUpstreamException.class)
                .hasMessageContaining("empty answer");
    }

    private GroqClientService createClient(String apiKey, int port, int timeoutSeconds) {
        InquiroProperties properties = new InquiroProperties();
        properties.getGroq().setApiKey(apiKey);
        properties.getGroq().setModelId("openai/gpt-oss-120b");
        properties.getGroq().setBaseUrl("http://127.0.0.1:" + port + "/openai/v1");
        properties.getGroq().setTimeoutSeconds(timeoutSeconds);
        return new GroqClientService(properties, new ObjectMapper());
    }

    private HttpServer startServer(
            int status,
            String responseJson,
            AtomicReference<String> authHeader,
            AtomicReference<String> requestBody
    ) throws IOException {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/openai/v1/chat/completions", exchange -> {
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] responseBytes = responseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        httpServer.start();
        return httpServer;
    }
}
