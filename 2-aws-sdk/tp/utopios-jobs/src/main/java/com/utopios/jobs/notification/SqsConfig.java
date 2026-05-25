package com.utopios.jobs.notification;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration
public class SqsConfig {

    @Bean
    public SqsClient sqsClient(Region region, DefaultCredentialsProvider credentials) {
        return SqsClient.builder()
                .region(region)
                .credentialsProvider(credentials)
                .build();
    }
}
