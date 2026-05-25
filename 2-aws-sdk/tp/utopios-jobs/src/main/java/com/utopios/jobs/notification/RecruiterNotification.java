package com.utopios.jobs.notification;

import java.time.Instant;

/**
 * Payload du message envoyé sur la file de notifications recruteur.
 */
public record RecruiterNotification(
        String applicationId,
        String jobId,
        String jobTitle,
        String company,
        String recruiterEmail,
        String candidateName,
        String candidateEmail,
        String cvKey,
        String coverLetterKey,
        Instant submittedAt
) {
}
