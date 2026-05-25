package com.utopios.jobs.job;

import com.utopios.jobs.application.ApplicationService;
import com.utopios.jobs.application.JobApplication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/jobs")
public class JobOfferController {

    private final JobOfferService jobs;
    private final ApplicationService applications;

    public JobOfferController(JobOfferService jobs, ApplicationService applications) {
        this.jobs = jobs;
        this.applications = applications;
    }

    @PostMapping
    public JobOffer create(@RequestBody Map<String, Object> body) {
        return jobs.create(body);
    }

    @GetMapping("/{id}")
    public JobOffer get(@PathVariable String id) {
        return jobs.getRequired(id);
    }

    @GetMapping
    public List<JobOffer> byCity(@RequestParam String city) {
        return jobs.byCity(city);
    }

    @GetMapping("/{id}/applications")
    public List<JobApplication> applicationsOfJob(@PathVariable String id) {
        jobs.getRequired(id);
        return applications.byJob(id);
    }
}
