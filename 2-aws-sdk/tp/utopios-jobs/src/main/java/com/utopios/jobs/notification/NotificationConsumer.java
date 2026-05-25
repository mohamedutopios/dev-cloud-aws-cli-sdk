package com.utopios.jobs.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Consumer SQS qui simule l'envoi d'email au recruteur.
 *
 * En production, on remplacerait le log par un appel à SES ou
 * un service tiers (Mailgun, SendGrid). Le pattern reste le même :
 *  - long polling 20 secondes
 *  - traitement
 *  - delete uniquement si succès
 *  - exception → message redélivré, finit en DLQ après plusieurs échecs
 */
@Component
public class NotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationConsumer.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final String queueUrl;

    public NotificationConsumer(SqsClient sqs,
                                ObjectMapper mapper,
                                @Value("${notifications.queue-url}") String queueUrl) {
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
                .build());

        if (response.messages().isEmpty()) {
            return;
        }

        log.info("Reçu {} notification(s) à traiter", response.messages().size());

        for (Message message : response.messages()) {
            try {
                sendEmail(message);
                sqs.deleteMessage(DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build());
            } catch (Exception e) {
                log.error("Échec traitement notification [messageId={}] — sera redélivré",
                        message.messageId(), e);
            }
        }
    }

    private void sendEmail(Message message) throws Exception {
        RecruiterNotification notif = mapper.readValue(message.body(), RecruiterNotification.class);

        // Simulation : en production on appellerait SES/Mailgun/SendGrid ici.
        log.info("""
                ╔═════════════════════════════════════════════════════════════════
                ║ [EMAIL SIMULÉ → {}]
                ║ Sujet : Nouvelle candidature pour {} chez {}
                ║
                ║ Bonjour,
                ║
                ║ {} ({}) vient de candidater sur votre offre.
                ║
                ║ Candidature ID : {}
                ║ Soumise le     : {}
                ╚═════════════════════════════════════════════════════════════════""",
                notif.recruiterEmail(),
                notif.jobTitle(),
                notif.company(),
                notif.candidateName(),
                notif.candidateEmail(),
                notif.applicationId(),
                notif.submittedAt()
        );
    }
}
