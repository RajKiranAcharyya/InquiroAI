package com.inquiroai.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;

/**
 * Loads non-empty key/value pairs from a local .env file if present, allowing OS
 * environment variables and command-line flags to override them.
 */
public class DotenvEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final String PROPERTY_SOURCE_NAME = "inquiro-dotenv";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Path dotenvPath = Path.of(".env");
        if (!Files.isRegularFile(dotenvPath)) {
            return;
        }

        Map<String, Object> parsed = parseDotenv(dotenvPath);
        if (parsed.isEmpty()) {
            return;
        }

        MutablePropertySources sources = environment.getPropertySources();
        MapPropertySource dotenvSource = new MapPropertySource(PROPERTY_SOURCE_NAME, parsed);
        if (sources.contains(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)) {
            sources.addAfter(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, dotenvSource);
        } else {
            sources.addLast(dotenvSource);
        }
    }

    static Map<String, Object> parseDotenv(Path path) {
        Map<String, Object> entries = new LinkedHashMap<>();
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("export ")) {
                    line = line.substring("export ".length()).trim();
                }
                int equalsIndex = line.indexOf('=');
                if (equalsIndex <= 0) {
                    continue;
                }
                String key = line.substring(0, equalsIndex).trim();
                String value = stripQuotes(line.substring(equalsIndex + 1).trim());
                // Skip empty assignments so defaults such as GROQ_MODEL_ID remain intact.
                if (!key.isEmpty() && !value.isEmpty()) {
                    entries.put(key, value);
                }
            }
        } catch (IOException ignored) {
            // Fall back to standard Spring property sources if .env cannot be read.
        }
        return entries;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
