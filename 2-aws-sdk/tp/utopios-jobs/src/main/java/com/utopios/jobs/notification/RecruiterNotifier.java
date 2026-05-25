package com.utopios.jobs.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.jobs.application.JobApplication;
import com.utopios.jobs.job.JobOffer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

import java.util.Map;

/**
 * Publie un message sur la file SQS de notifications recruteur.
 *
 * Si la file n'est pas configurée (env vide), on log un warning et
 * on continue sans publier — utile en environnement de dev local.
 */
@Component
public class RecruiterNotifier {

    private static final Logger log = LoggerFactory.getLogger(RecruiterNotifier.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final String queueUrl;

    public RecruiterNotifier(SqsClient sqs,
                             ObjectMapper mapper,
                             @Value("${notifications.queue-url}") String queueUrl) {
        this.sqs = sqs;
        this.mapper = mapper;
        this.queueUrl = queueUrl;
    }

    public void notifyNewApplication(JobOffer offer, JobApplication application) {
        if (queueUrl == null || queueUrl.isBlank()) {
            log.warn("Queue SQS non configurée — notification non envoyée [application={}]",
                    application.getId());
            return;
        }

        RecruiterNotification payload = new RecruiterNotification(
                application.getId(),
                offer.getId(),
                offer.getTitle(),
                offer.getCompany(),
                offer.getRecruiterEmail(),
                application.getCandidateName(),
                application.getCandidateEmail(),
                application.getCvKey(),
                application.getCoverLetterKey(),
                application.getSubmittedAt()
        );

        try {
            SendMessageResponse response = sqs.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageBody(mapper.writeValueAsString(payload))
                    .messageAttributes(Map.of(
                            "eventType", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue("ApplicationReceived")
                                    .build(),
                            "recruiterEmail", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue(offer.getRecruiterEmail())
                                    .build()
                    ))
                    .build());

            log.info("Notification publiée [application={} messageId={}]",
                    application.getId(), response.messageId());

        } catch (Exception e) {
            log.error("Échec publication notification [application={}]", application.getId(), e);
            throw new IllegalStateException("Cannot publish notification", e);
        }
    }
}
