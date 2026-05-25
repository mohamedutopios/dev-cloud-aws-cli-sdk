package com.utopios.jobs.application;

import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;

import java.time.Instant;

/**
 * Candidature à une offre.
 *
 * Patterns d'accès :
 * - GetById             → PK "id"
 * - ListByJob           → GSI "byJob"
 * - ListByCandidate     → GSI "byCandidateEmail"
 */
@DynamoDbBean
public class JobApplication {

    private String id;
    private String jobId;
    private String candidateName;
    private String candidateEmail;
    private String candidatePhone;
    private String cvKey;
    private String coverLetterKey;
    private Instant submittedAt;

    public JobApplication() {
    }

    @DynamoDbPartitionKey
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    @DynamoDbSecondaryPartitionKey(indexNames = "byJob")
    public String getJobId() { return jobId; }
    public void setJobId(String jobId) { this.jobId = jobId; }

    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }

    @DynamoDbSecondaryPartitionKey(indexNames = "byCandidateEmail")
    public String getCandidateEmail() { return candidateEmail; }
    public void setCandidateEmail(String candidateEmail) { this.candidateEmail = candidateEmail; }

    public String getCandidatePhone() { return candidatePhone; }
    public void setCandidatePhone(String candidatePhone) { this.candidatePhone = candidatePhone; }

    public String getCvKey() { return cvKey; }
    public void setCvKey(String cvKey) { this.cvKey = cvKey; }

    public String getCoverLetterKey() { return coverLetterKey; }
    public void setCoverLetterKey(String coverLetterKey) { this.coverLetterKey = coverLetterKey; }

    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant submittedAt) { this.submittedAt = submittedAt; }
}
