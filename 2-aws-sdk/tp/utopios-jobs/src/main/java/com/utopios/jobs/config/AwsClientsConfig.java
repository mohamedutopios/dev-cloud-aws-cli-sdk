package com.utopios.jobs.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sts.StsClient;

/**
 * Configuration de base partagée par toutes les features.
 * Fournit la région AWS et le client STS pour le health-check.
 *
 * Les autres clients (S3, DynamoDB, SQS) sont déclarés dans leurs
 * features respectives — c'est un choix d'organisation qui colocalise
 * la config et l'usage de chaque service.
 */
@Configuration
public class AwsClientsConfig {

    @Bean
    public Region awsRegion(@Value("${aws.region}") String region) {
        return Region.of(region);
    }

    @Bean
    public DefaultCredentialsProvider credentialsProvider() {
        return DefaultCredentialsProvider.create();
    }

    @Bean
    public StsClient stsClient(Region region, DefaultCredentialsProvider credentials) {
        return StsClient.builder()
                .region(region)
                .credentialsProvider(credentials)
                .build();
    }
}
