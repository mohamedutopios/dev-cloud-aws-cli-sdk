package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.shop.event.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;

import java.util.Map;

/**
 * Bus d'événements basé sur SNS (fan-out).
 *
 * Un publish() distribue le message à toutes les subscriptions du topic :
 * - utopios-billing-queue (paiement)
 * - autres queues à ajouter selon les besoins
 *
 * Les message attributes permettent à SNS de filtrer côté serveur
 * (filter policy par pays par exemple).
 */
@Service
public class OrderEventBus {

    private static final Logger log = LoggerFactory.getLogger(OrderEventBus.class);

    private final SnsClient sns;
    private final ObjectMapper mapper;
    private final String topicArn;

    public OrderEventBus(
            SnsClient sns,
            ObjectMapper mapper,
            @Value("${app.aws.sns.orders-topic-arn}") String topicArn) {
        this.sns = sns;
        this.mapper = mapper;
        this.topicArn = topicArn;
    }

    public void publishOrderCreated(OrderCreatedEvent event) {
        if (topicArn == null || topicArn.isBlank()) {
            log.warn("SNS topic non configuré — skip");
            return;
        }

        try {
            PublishRequest request = PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(mapper.writeValueAsString(event))
                    .subject("order.created")
                    .messageAttributes(Map.of(
                            "eventType", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue("OrderCreated")
                                    .build(),
                            "country", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue(event.country())
                                    .build(),
                            "totalAmount", MessageAttributeValue.builder()
                                    .dataType("Number")
                                    .stringValue(event.total().toPlainString())
                                    .build()
                    ))
                    .build();

            PublishResponse response = sns.publish(request);
            log.info("Événement publié sur SNS, messageId={}", response.messageId());

        } catch (Exception e) {
            log.error("Échec publication SNS", e);
            throw new IllegalStateException("Cannot publish event to SNS", e);
        }
    }
}
