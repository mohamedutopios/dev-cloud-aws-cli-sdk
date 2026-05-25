package com.utopios.jobs.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.io.IOException;
import java.net.URL;
import java.time.Duration;

/**
 * Stockage des pièces jointes (CV, lettre de motivation) dans S3.
 *
 * Convention de clé : applications/{applicationId}/{kind}-{filename}
 * - kind ∈ { cv, cover-letter }
 *
 * Les fichiers ne sont jamais publics : le partage se fait via presigned URL GET
 * d'une durée limitée pour les recruteurs.
 */
@Component
public class AttachmentStorage {

    private static final Logger log = LoggerFactory.getLogger(AttachmentStorage.class);

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    public AttachmentStorage(
            S3Client s3,
            S3Presigner presigner,
            @Value("${storage.attachments-bucket}") String bucket) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
    }

    public String store(String applicationId, AttachmentKind kind, MultipartFile file) throws IOException {
        String safeName = sanitize(file.getOriginalFilename());
        String key = "applications/%s/%s-%s".formatted(applicationId, kind.slug(), safeName);

        s3.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(file.getContentType())
                        .contentLength(file.getSize())
                        .build(),
                RequestBody.fromInputStream(file.getInputStream(), file.getSize())
        );

        log.info("Pièce jointe stockée [application={} kind={} key={}]", applicationId, kind, key);
        return key;
    }

    /** Génère une URL temporaire de téléchargement (15 minutes par défaut). */
    public URL temporaryDownloadUrl(String key, Duration ttl) {
        PresignedGetObjectRequest presigned = presigner.presignGetObject(b -> b
                .signatureDuration(ttl)
                .getObjectRequest(GetObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .build()));
        return presigned.url();
    }

    private static String sanitize(String name) {
        if (name == null || name.isBlank()) {
            return "fichier";
        }
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
