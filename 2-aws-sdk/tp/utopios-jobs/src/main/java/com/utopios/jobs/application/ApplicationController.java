package com.utopios.jobs.application;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
public class ApplicationController {

    private final ApplicationService service;

    public ApplicationController(ApplicationService service) {
        this.service = service;
    }

    @PostMapping(path = "/api/jobs/{jobId}/applications", consumes = "multipart/form-data")
    public Map<String, Object> submit(
            @PathVariable String jobId,
            @RequestParam String candidateName,
            @RequestParam String candidateEmail,
            @RequestParam(required = false) String candidatePhone,
            @RequestParam MultipartFile cv,
            @RequestParam(required = false) MultipartFile coverLetter) throws IOException {

        NewApplicationRequest request = new NewApplicationRequest(
                candidateName, candidateEmail, candidatePhone, cv, coverLetter
        );
        JobApplication created = service.submit(jobId, request);

        return Map.of(
                "applicationId", created.getId(),
                "jobId", jobId,
                "status", "RECEIVED",
                "submittedAt", created.getSubmittedAt().toString()
        );
    }

    @GetMapping("/api/applications/{id}")
    public ApplicationView get(@PathVariable String id) {
        return service.viewWithLinks(id);
    }

    @GetMapping("/api/applications")
    public List<ApplicationView> byCandidate(@RequestParam String email) {
        return service.byCandidateEmail(email);
    }
}
