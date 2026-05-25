package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.shop.event.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

import java.util.Map;

/**
 * Publication des événements de commande sur SQS.
 *
 * - body  → payload JSON (jusqu'à 256 Ko)
 * - attributes → métadonnées typées, accessibles sans désérialiser le body
 */
@Service
public class OrderQueuePublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderQueuePublisher.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final String queueUrl;

    public OrderQueuePublisher(
            SqsClient sqs,
            ObjectMapper mapper,
            @Value("${app.aws.sqs.orders-queue-url}") String queueUrl) {
        this.sqs = sqs;
        this.mapper = mapper;
        this.queueUrl = queueUrl;
    }

    public void publish(OrderCreatedEvent event) {
        if (queueUrl == null || queueUrl.isBlank()) {
            log.warn("SQS queue non configurée — skip");
            return;
        }

        try {
            SendMessageResponse response = sqs.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageBody(mapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue("OrderCreated")
                                    .build(),
                            "country", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue(event.country())
                                    .build()
                    ))
                    .build());

            log.info("Commande {} publiée sur SQS, messageId={}",
                    event.orderId(), response.messageId());

        } catch (Exception e) {
            log.error("Échec publication SQS pour commande {}", event.orderId(), e);
            throw new IllegalStateException("Cannot publish order to SQS", e);
        }
    }
}
