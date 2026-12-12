package com.inquiroai;

import com.inquiroai.config.InquiroProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the InquiroAI Spring Boot application.
 */
@SpringBootApplication
@EnableConfigurationProperties(InquiroProperties.class)
public class InquiroAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(InquiroAiApplication.class, args);
    }
}
