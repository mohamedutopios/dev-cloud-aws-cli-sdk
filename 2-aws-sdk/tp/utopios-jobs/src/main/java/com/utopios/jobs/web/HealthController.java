package com.utopios.jobs.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.model.GetCallerIdentityResponse;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {

    private final StsClient sts;

    public HealthController(StsClient sts) {
        this.sts = sts;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        GetCallerIdentityResponse identity = sts.getCallerIdentity();
        return Map.of(
                "status", "UP",
                "aws", Map.of(
                        "account", identity.account(),
                        "userArn", identity.arn()
                )
        );
    }
}
