package com.utopios.jobs.application;

import org.springframework.web.multipart.MultipartFile;

/**
 * Données reçues lors d'un dépôt de candidature (multipart/form-data).
 */
public record NewApplicationRequest(
        String candidateName,
        String candidateEmail,
        String candidatePhone,
        MultipartFile cv,
        MultipartFile coverLetter
) {
}
