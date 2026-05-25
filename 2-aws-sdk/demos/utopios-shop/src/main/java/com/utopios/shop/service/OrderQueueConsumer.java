package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.shop.event.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

/**
 * Consumer SQS en long polling.
 *
 * Le cycle :
 * 1. receiveMessage avec waitTimeSeconds=20 → attente jusqu'à 20s côté AWS
 * 2. Pour chaque message reçu : traitement métier
 * 3. Si succès : deleteMessage (acquittement)
 * 4. Si échec : pas de delete → SQS redélivrera après visibilityTimeout
 * 5. Après 5 échecs (redrive policy) : passage en DLQ
 */
@Component
public class OrderQueueConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderQueueConsumer.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final String queueUrl;

    public OrderQueueConsumer(
            SqsClient sqs,
            ObjectMapper mapper,
            @Value("${app.aws.sqs.orders-queue-url}") String queueUrl) {
        this.sqs = sqs;
        this.mapper = mapper;
        this.queueUrl = queueUrl;
    }

    @Scheduled(fixedDelay = 1000)
    public void poll() {
        if (queueUrl == null || queueUrl.isBlank()) {
            return;
        }

        ReceiveMessageResponse response = sqs.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(10)
                .waitTimeSeconds(20)
                .visibilityTimeout(60)
                .messageAttributeNames("All")
                .build());

        if (response.messages().isEmpty()) {
            return;
        }

        log.info("Reçu {} message(s) de SQS", response.messages().size());

        for (Message message : response.messages()) {
            try {
                handleOrder(message);

                sqs.deleteMessage(DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build());

            } catch (Exception e) {
                log.error("Erreur traitement {} — sera redélivré", message.messageId(), e);
            }
        }
    }

    private void handleOrder(Message message) throws Exception {
        OrderCreatedEvent event = mapper.readValue(message.body(), OrderCreatedEvent.class);

        log.info("Traitement commande {} client={} total={}",
                event.orderId(), event.customerEmail(), event.total());

        // En production : appel paiement, mise à jour stocks, envoi email, etc.
        // Pour la démo, on log juste.
    }
}
