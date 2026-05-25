package com.utopios.jobs.application;

import com.utopios.jobs.job.JobOffer;
import com.utopios.jobs.job.JobOfferService;
import com.utopios.jobs.notification.RecruiterNotifier;
import com.utopios.jobs.storage.AttachmentKind;
import com.utopios.jobs.storage.AttachmentStorage;
import com.utopios.jobs.web.BusinessRuleException;
import com.utopios.jobs.web.NotFoundException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Logique métier des candidatures.
 *
 * Lors d'un dépôt :
 *  1. L'offre doit exister et être OPEN
 *  2. Un id de candidature est généré
 *  3. Le CV (obligatoire) et la lettre (optionnelle) sont stockés
 *  4. La candidature est persistée
 *  5. Le recruteur est notifié de manière asynchrone (file)
 */
@Service
public class ApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ApplicationService.class);

    private static final Duration DOWNLOAD_URL_TTL = Duration.ofMinutes(15);

    private final JobOfferService jobs;
    private final JobApplicationStore store;
    private final AttachmentStorage attachments;
    private final RecruiterNotifier notifier;

    public ApplicationService(JobOfferService jobs,
                              JobApplicationStore store,
                              AttachmentStorage attachments,
                              RecruiterNotifier notifier) {
        this.jobs = jobs;
        this.store = store;
        this.attachments = attachments;
        this.notifier = notifier;
    }

    public JobApplication submit(String jobId, NewApplicationRequest request) throws IOException {
        JobOffer offer = jobs.getRequired(jobId);
        if (!"OPEN".equals(offer.getStatus())) {
            throw new BusinessRuleException("L'offre " + jobId + " n'accepte plus de candidatures");
        }

        if (request.cv() == null || request.cv().isEmpty()) {
            throw new IllegalArgumentException("Le CV est obligatoire");
        }
        if (request.candidateEmail() == null || request.candidateEmail().isBlank()) {
            throw new IllegalArgumentException("L'email du candidat est obligatoire");
        }
        if (request.candidateName() == null || request.candidateName().isBlank()) {
            throw new IllegalArgumentException("Le nom du candidat est obligatoire");
        }

        String applicationId = UUID.randomUUID().toString();
        String cvKey = attachments.store(applicationId, AttachmentKind.CV, request.cv());
        String coverLetterKey = null;
        if (request.coverLetter() != null && !request.coverLetter().isEmpty()) {
            coverLetterKey = attachments.store(applicationId, AttachmentKind.COVER_LETTER, request.coverLetter());
        }

        JobApplication application = new JobApplication();
        application.setId(applicationId);
        application.setJobId(jobId);
        application.setCandidateName(request.candidateName().trim());
        application.setCandidateEmail(request.candidateEmail().trim().toLowerCase());
        application.setCandidatePhone(request.candidatePhone());
        application.setCvKey(cvKey);
        application.setCoverLetterKey(coverLetterKey);
        application.setSubmittedAt(Instant.now());

        store.save(application);

        notifier.notifyNewApplication(offer, application);

        log.info("Candidature enregistrée [id={} job={} candidate={}]",
                applicationId, jobId, application.getCandidateEmail());

        return application;
    }

    public ApplicationView viewWithLinks(String id) {
        JobApplication application = store.findById(id)
                .orElseThrow(() -> new NotFoundException("Candidature " + id + " introuvable"));
        return toView(application);
    }

    public List<JobApplication> byJob(String jobId) {
        return store.findByJob(jobId);
    }

    public List<ApplicationView> byCandidateEmail(String email) {
        return store.findByCandidateEmail(email.toLowerCase()).stream()
                .map(this::toView)
                .toList();
    }

    private ApplicationView toView(JobApplication application) {
        String cvUrl = application.getCvKey() == null ? null :
                attachments.temporaryDownloadUrl(application.getCvKey(), DOWNLOAD_URL_TTL).toString();
        String coverUrl = application.getCoverLetterKey() == null ? null :
                attachments.temporaryDownloadUrl(application.getCoverLetterKey(), DOWNLOAD_URL_TTL).toString();

        return new ApplicationView(
                application.getId(),
                application.getJobId(),
                application.getCandidateName(),
                application.getCandidateEmail(),
                application.getCandidatePhone(),
                cvUrl,
                coverUrl,
                (int) DOWNLOAD_URL_TTL.toSeconds(),
                application.getSubmittedAt()
        );
    }
}
