package com.utopios.jobs.application;

import java.time.Instant;

/**
 * Vue exposée par l'API pour une candidature, enrichie de liens
 * temporaires de téléchargement quand demandé.
 */
public record ApplicationView(
        String id,
        String jobId,
        String candidateName,
        String candidateEmail,
        String candidatePhone,
        String cvDownloadUrl,
        String coverLetterDownloadUrl,
        Integer downloadUrlTtlSeconds,
        Instant submittedAt
) {
}
