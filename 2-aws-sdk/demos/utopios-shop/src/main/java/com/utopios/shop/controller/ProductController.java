package com.utopios.shop.controller;

import com.utopios.shop.domain.Product;
import com.utopios.shop.repository.ProductRepository;
import com.utopios.shop.service.ImageStorageService;
import com.utopios.shop.service.ThumbnailService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URL;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Endpoints produit :
 *   POST   /api/products                       → créer (STEP 2)
 *   GET    /api/products/{id}                  → lire par ID (STEP 2)
 *   GET    /api/products?category=...          → lister par catégorie via GSI (STEP 2)
 *   DELETE /api/products/{id}                  → supprimer (STEP 2)
 *   POST   /api/products/{id}/image            → upload via backend (STEP 1)
 *   GET    /api/products/{id}/image/upload-url → presigned URL (STEP 1)
 *   POST   /api/products/{id}/thumbnail        → générer thumbnail via Lambda (STEP 5)
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductRepository repository;
    private final ImageStorageService imageService;
    private final ThumbnailService thumbnailService;
    private final String imagesBucket;

    public ProductController(
            ProductRepository repository,
            ImageStorageService imageService,
            ThumbnailService thumbnailService,
            @Value("${app.aws.s3.bucket-images}") String imagesBucket) {
        this.repository = repository;
        this.imageService = imageService;
        this.thumbnailService = thumbnailService;
        this.imagesBucket = imagesBucket;
    }

    @PostMapping
    public Product create(@RequestBody Map<String, Object> body) {
        Product p = new Product();
        p.setId(UUID.randomUUID().toString());
        p.setName((String) body.get("name"));
        p.setCategory((String) body.get("category"));
        p.setDescription((String) body.get("description"));
        p.setPrice(new BigDecimal(body.get("price").toString()));
        p.setStock((Integer) body.get("stock"));
        p.setCreatedAt(Instant.now());
        p.setVersion(1L);
        repository.save(p);
        return p;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Product> get(@PathVariable String id) {
        return repository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping
    public List<Product> byCategory(@RequestParam String category) {
        return repository.findByCategory(category);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        repository.delete(id);
        return ResponseEntity.noContent().build();
    }

    // STEP 1 : S3

    @PostMapping("/{id}/image")
    public Map<String, String> uploadImage(@PathVariable String id,
                                           @RequestParam MultipartFile file) throws IOException {
        Product p = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Produit introuvable : " + id));

        String key = imageService.uploadImage(id, file);
        p.setImageKey(key);
        repository.save(p);
        return Map.of("imageKey", key);
    }

    @GetMapping("/{id}/image/upload-url")
    public Map<String, String> getUploadUrl(@PathVariable String id,
                                            @RequestParam(defaultValue = "image/jpeg") String contentType) {
        URL url = imageService.generateUploadUrl(id, contentType);
        return Map.of(
                "uploadUrl", url.toString(),
                "expiresIn", "600"
        );
    }

    // STEP 5 : Lambda

    @PostMapping("/{id}/thumbnail")
    public Map<String, String> generateThumbnail(
            @PathVariable String id,
            @RequestParam(defaultValue = "200") int width) throws Exception {

        Product p = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Produit introuvable : " + id));

        if (p.getImageKey() == null) {
            throw new IllegalStateException("Pas d'image — uploadez d'abord");
        }

        String thumbKey = thumbnailService.generateSync(imagesBucket, p.getImageKey(), width);

        p.setThumbnailKey(thumbKey);
        repository.save(p);

        return Map.of("thumbnailKey", thumbKey);
    }
}
