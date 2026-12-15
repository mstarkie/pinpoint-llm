package com.pinpoint.llm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PinpointLlmApplication {
    public static void main(String[] args) {
        SpringApplication.run(PinpointLlmApplication.class, args);
    }
}
