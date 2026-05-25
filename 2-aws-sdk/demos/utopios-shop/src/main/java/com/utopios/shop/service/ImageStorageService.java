package com.utopios.shop.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

import java.io.IOException;
import java.net.URL;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Stockage d'images produits dans S3.
 *
 * Deux patterns illustrés :
 * - uploadImage(...)        → upload via backend (le fichier transite par Spring)
 * - generateUploadUrl(...)  → presigned URL pour upload direct depuis le frontend
 */
@Service
public class ImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(ImageStorageService.class);

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    public ImageStorageService(
            S3Client s3,
            S3Presigner presigner,
            @Value("${app.aws.s3.bucket-images}") String bucket) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
    }

    /** Upload via le backend — le fichier passe par Spring puis va à S3. */
    public String uploadImage(String productId, MultipartFile file) throws IOException {
        String key = "products/" + productId + "/" + UUID.randomUUID() + "-" + file.getOriginalFilename();

        PutObjectResponse response = s3.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(file.getContentType())
                        .contentLength(file.getSize())
                        .metadata(Map.of(
                                "product-id", productId,
                                "uploaded-by", "utopios-shop"
                        ))
                        .build(),
                RequestBody.fromInputStream(file.getInputStream(), file.getSize())
        );

        log.info("Image uploadée pour produit={} key={} eTag={}",
                productId, key, response.eTag());

        return key;
    }

    /** Presigned URL — le frontend uploade directement à S3 sans passer par le backend. */
    public URL generateUploadUrl(String productId, String contentType) {
        String key = "products/" + productId + "/" + UUID.randomUUID();

        PutObjectRequest objectRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType(contentType)
                .build();

        PresignedPutObjectRequest presigned = presigner.presignPutObject(b -> b
                .signatureDuration(Duration.ofMinutes(10))
                .putObjectRequest(objectRequest));

        log.info("Presigned URL générée pour produit={} key={} expire dans 10 min",
                productId, key);

        return presigned.url();
    }
}
