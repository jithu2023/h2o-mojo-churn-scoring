package com.jithumon.churn;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ChurnScoringApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChurnScoringApplication.class, args);
    }
}
