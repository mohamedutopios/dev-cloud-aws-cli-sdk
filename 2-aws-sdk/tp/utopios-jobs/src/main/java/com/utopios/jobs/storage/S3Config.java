package com.utopios.jobs.storage;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
public class S3Config {

    @Bean
    public S3Client s3Client(Region region, DefaultCredentialsProvider credentials) {
        return S3Client.builder()
                .region(region)
                .credentialsProvider(credentials)
                .build();
    }

    @Bean
    public S3Presigner s3Presigner(Region region, DefaultCredentialsProvider credentials) {
        return S3Presigner.builder()
                .region(region)
                .credentialsProvider(credentials)
                .build();
    }
}
