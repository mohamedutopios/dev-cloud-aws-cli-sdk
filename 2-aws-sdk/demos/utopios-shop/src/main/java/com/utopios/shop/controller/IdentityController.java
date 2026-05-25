package com.utopios.shop.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.model.GetCallerIdentityResponse;

import java.util.Map;

/**
 * Endpoint de diagnostic IAM.
 * sts:GetCallerIdentity ne demande aucune permission spécifique,
 * c'est l'appel parfait pour vérifier la connectivité AWS.
 */
@RestController
@RequestMapping("/api")
public class IdentityController {

    private final StsClient sts;

    public IdentityController(StsClient sts) {
        this.sts = sts;
    }

    @GetMapping("/whoami")
    public Map<String, String> whoami() {
        GetCallerIdentityResponse id = sts.getCallerIdentity();
        return Map.of(
                "account", id.account(),
                "userId", id.userId(),
                "arn", id.arn()
        );
    }
}
