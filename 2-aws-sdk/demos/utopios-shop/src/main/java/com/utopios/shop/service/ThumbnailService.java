package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvocationType;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;
import software.amazon.awssdk.services.lambda.model.InvokeResponse;

import java.util.Map;

/**
 * Invocation de la Lambda thumbnailer.
 *
 * Deux modes :
 * - generateSync(...)   → REQUEST_RESPONSE, on attend le résultat
 * - triggerAsync(...)   → EVENT, fire-and-forget, 2 retries automatiques
 *
 * Piège classique : une exception Python dans la Lambda ne lève PAS
 * d'exception côté Java. Il faut tester response.functionError() explicitement.
 */
@Service
public class ThumbnailService {

    private static final Logger log = LoggerFactory.getLogger(ThumbnailService.class);

    private final LambdaClient lambda;
    private final ObjectMapper mapper;
    private final String functionName;

    public ThumbnailService(
            LambdaClient lambda,
            ObjectMapper mapper,
            @Value("${app.aws.lambda.thumbnailer-name}") String functionName) {
        this.lambda = lambda;
        this.mapper = mapper;
        this.functionName = functionName;
    }

    /** Invocation synchrone — on attend le résultat. */
    public String generateSync(String bucket, String key, int width) throws Exception {
        String payload = mapper.writeValueAsString(Map.of(
                "bucket", bucket,
                "key", key,
                "width", width
        ));

        InvokeResponse response = lambda.invoke(InvokeRequest.builder()
                .functionName(functionName)
                .invocationType(InvocationType.REQUEST_RESPONSE)
                .payload(SdkBytes.fromUtf8String(payload))
                .build());

        if (response.functionError() != null) {
            String err = response.payload().asUtf8String();
            log.error("Lambda en erreur : {}", err);
            throw new IllegalStateException("Lambda failed: " + err);
        }

        Map<?, ?> result = mapper.readValue(
                response.payload().asUtf8String(),
                Map.class
        );

        String thumbKey = (String) result.get("thumbnailKey");
        log.info("Thumbnail généré : {}", thumbKey);
        return thumbKey;
    }

    /** Invocation asynchrone — fire-and-forget. */
    public void triggerAsync(String bucket, String key, int width) throws Exception {
        String payload = mapper.writeValueAsString(Map.of(
                "bucket", bucket,
                "key", key,
                "width", width
        ));

        lambda.invoke(InvokeRequest.builder()
                .functionName(functionName)
                .invocationType(InvocationType.EVENT)
                .payload(SdkBytes.fromUtf8String(payload))
                .build());

        log.info("Génération déclenchée en arrière-plan pour {}", key);
    }
}
