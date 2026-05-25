# STEP 1 — Stockage d'images avec S3

**Durée estimée** : 60 minutes
**Services AWS** : S3
**Prérequis** : avoir terminé le [STEP 0](./STEP-0-bootstrap.md)

## Objectifs pédagogiques

À la fin de ce STEP, vous saurez :

- Créer un bucket S3 dans la console AWS et via la CLI
- Configurer les Block Public Access et le versioning
- Élargir une policy IAM existante pour ajouter des permissions S3
- Uploader un fichier depuis un controller Spring (`MultipartFile`)
- Générer une **presigned URL** pour upload direct frontend → S3
- Comprendre la différence entre `S3Client` et `S3Presigner`

---

## 1. Créer le bucket S3 (console AWS)

Un bucket S3 est un conteneur d'objets, identifié par un nom **globalement unique** sur tout AWS. Si quelqu'un d'autre dans le monde a déjà pris `images`, vous ne pouvez plus l'utiliser. C'est pour ça qu'on suffixe systématiquement.

### 1.1. Choisir un suffixe unique

Inventez un suffixe : vos initiales + 4 chiffres aléatoires. Exemple : `ml-7421`.

📝 Notez ce suffixe quelque part — vous l'utiliserez tout au long de la formation.

### 1.2. Créer le bucket en console

🖱 Dans la console AWS :

1. Vérifiez que la région en haut à droite est bien **Europe (Paris) eu-west-3**
2. Ouvrez le service **S3** (cherchez "S3" dans la barre de recherche)
3. Cliquez **Create bucket**
4. Remplissez :
   - **Bucket name** : `utopios-shop-images-<votre-suffixe>` (ex : `utopios-shop-images-ml-7421`)
   - **AWS Region** : Europe (Paris) eu-west-3
   - **Object Ownership** : laissez "ACLs disabled" (recommandé)
5. **Block Public Access settings for this bucket** :
   - ✅ **Block all public access** — laissez activé
   - Cochez la case de confirmation "I acknowledge..."
6. **Bucket Versioning** : choisissez **Enable** (permet de récupérer des versions précédentes en cas d'erreur)
7. **Default encryption** : laissez **SSE-S3 (AES-256)** (chiffrement automatique gratuit)
8. Laissez le reste par défaut
9. **Create bucket**

🎉 Votre bucket apparaît dans la liste.

### 1.3. Vérifier la création

🖱 Cliquez sur le nom du bucket. Vous voyez :
- Onglet **Objects** : vide pour l'instant
- Onglet **Properties** : versioning enabled, encryption SSE-S3
- Onglet **Permissions** : Block public access ON

### 1.4. Équivalent CLI

💻 La même chose en commandes (utile pour comprendre ce que fait la console) :

```bash
BUCKET="utopios-shop-images-<votre-suffixe>"

# Création
aws s3api create-bucket \
    --bucket "$BUCKET" \
    --region eu-west-3 \
    --create-bucket-configuration LocationConstraint=eu-west-3

# Versioning
aws s3api put-bucket-versioning \
    --bucket "$BUCKET" \
    --versioning-configuration Status=Enabled

# Block Public Access
aws s3api put-public-access-block \
    --bucket "$BUCKET" \
    --public-access-block-configuration \
      "BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true"
```

💡 La console fait exactement ces 3 appels API. Comprendre cette équivalence est essentiel : tout ce qui est faisable en console est faisable en CLI (et inversement).

### 1.5. Configurer CORS (pour les presigned URLs)

Pour que le navigateur autorise l'upload direct via presigned URL plus tard, le bucket doit accepter les requêtes cross-origin.

🖱 Dans la console :

1. Cliquez sur votre bucket
2. Onglet **Permissions**
3. Faites défiler jusqu'à **Cross-origin resource sharing (CORS)**
4. **Edit**, collez :

```json
[
  {
    "AllowedHeaders": ["*"],
    "AllowedMethods": ["PUT", "GET"],
    "AllowedOrigins": ["*"],
    "ExposeHeaders": ["ETag"],
    "MaxAgeSeconds": 3000
  }
]
```

5. **Save changes**

💻 Équivalent CLI :

```bash
cat > cors.json <<'EOF'
{
  "CORSRules": [{
    "AllowedHeaders": ["*"],
    "AllowedMethods": ["PUT", "GET"],
    "AllowedOrigins": ["*"],
    "ExposeHeaders": ["ETag"],
    "MaxAgeSeconds": 3000
  }]
}
EOF

aws s3api put-bucket-cors --bucket "$BUCKET" --cors-configuration file://cors.json
```

⚠ **En production**, `AllowedOrigins: ["*"]` est trop permissif. Vous remplaceriez par le domaine exact de votre frontend (`https://shop.utopios.fr` par exemple).

---

## 2. Étendre la policy IAM

Votre user a actuellement uniquement `sts:GetCallerIdentity`. Il faut ajouter les permissions S3.

### 2.1. Modifier la policy en console

🖱
1. **IAM → Policies**, cherchez `utopios-shop-policy`
2. Cliquez dessus, onglet **JSON**
3. **Edit**, remplacez le contenu par :

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "IdentifyCaller",
      "Effect": "Allow",
      "Action": ["sts:GetCallerIdentity"],
      "Resource": "*"
    },
    {
      "Sid": "S3Buckets",
      "Effect": "Allow",
      "Action": ["s3:ListBucket"],
      "Resource": "arn:aws:s3:::utopios-shop-images-*"
    },
    {
      "Sid": "S3Objects",
      "Effect": "Allow",
      "Action": [
        "s3:GetObject",
        "s3:PutObject",
        "s3:DeleteObject"
      ],
      "Resource": "arn:aws:s3:::utopios-shop-images-*/*"
    }
  ]
}
```

4. **Next → Save changes**

**Décortiquons :**

- Le `*` à la fin de `utopios-shop-images-*` permet à votre policy de couvrir tous les buckets dont le nom commence par ce préfixe (utile si vous créez plusieurs buckets plus tard).
- **Deux statements distincts** : `s3:ListBucket` agit sur le bucket lui-même (`arn:aws:s3:::bucket`), `s3:GetObject` agit sur les objets DANS le bucket (`arn:aws:s3:::bucket/*`). C'est une subtilité S3 importante.

### 2.2. Équivalent CLI

💻
```bash
# Sauvegarder la nouvelle policy
cat > policy-v2.json <<'EOF'
{ ... même contenu ... }
EOF

ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

# Créer une nouvelle version de la policy
aws iam create-policy-version \
    --policy-arn arn:aws:iam::$ACCOUNT_ID:policy/utopios-shop-policy \
    --policy-document file://policy-v2.json \
    --set-as-default
```

---

## 3. Ajouter S3 au projet Spring

### 3.1. Mettre à jour le `pom.xml`

📝 Ajoutez dans `<dependencies>` :

```xml
<!-- STEP 1 : S3 -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>s3</artifactId>
</dependency>
```

🖱 Rechargez Maven dans IntelliJ (icône Reload dans la sidebar Maven).

### 3.2. Mettre à jour `application.yml`

📝 Ajoutez sous `app.aws` :

```yaml
app:
  aws:
    region: ${AWS_REGION:eu-west-3}
    s3:
      bucket-images: ${APP_S3_BUCKET_IMAGES:utopios-shop-images-changez-moi}
```

💡 La variable `APP_S3_BUCKET_IMAGES` permettra d'exporter le nom du bucket sans modifier le code.

💻 Exportez-la dans votre terminal avant de redémarrer l'app :

```bash
export APP_S3_BUCKET_IMAGES="utopios-shop-images-<votre-suffixe>"
```

### 3.3. Activer les uploads multipart

📝 Ajoutez dans `application.yml` :

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 20MB
      max-request-size: 25MB
```

Sans ça, Spring rejette les uploads > 1 Mo par défaut.

---

## 4. Déclarer le bean `S3Client`

📝 Ouvrez `AwsConfig.java` et ajoutez :

```java
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Bean
public S3Client s3Client() {
    return S3Client.builder()
            .region(Region.of(region))
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();
}

@Bean
public S3Presigner s3Presigner() {
    return S3Presigner.builder()
            .region(Region.of(region))
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();
}
```

**Pourquoi deux beans différents ?**

- `S3Client` = pour les opérations normales (PUT, GET, DELETE…)
- `S3Presigner` = un client spécialisé qui ne fait QUE générer des URLs présignées, sans envoyer de vraie requête à AWS

C'est un point de design du SDK v2 souvent surprenant la première fois.

---

## 5. Écrire le service S3

📝 Créez le package `com.utopios.shop.service` puis dedans `ImageStorageService.java` :

```java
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
```

**Décortiquons les patterns clés :**

### 5.1. Construction de la clé S3

```java
String key = "products/" + productId + "/" + UUID.randomUUID() + "-" + file.getOriginalFilename();
```

- `products/<id>/...` : convention de "dossiers" (les `/` ne sont qu'un préfixe pour S3)
- `UUID` : évite les collisions si le même fichier est uploadé deux fois
- Le nom original est gardé pour le debug

### 5.2. `RequestBody.fromInputStream`

Le SDK v2 distingue le **corps** (`RequestBody`) des **métadonnées** (`PutObjectRequest`). On donne :
- Au `PutObjectRequest` : le bucket, la clé, le content-type, etc.
- Au `RequestBody` : les bytes du fichier

Trois façons de créer un `RequestBody` :
- `RequestBody.fromString("...")` — pour du texte
- `RequestBody.fromFile(path)` — pour un fichier sur disque
- `RequestBody.fromInputStream(stream, size)` — pour un flux (notre cas)

⚠ **Obligation de connaître la taille** pour `fromInputStream`. C'est pour ça qu'on appelle `file.getSize()`.

### 5.3. Les metadata personnalisées

```java
.metadata(Map.of("product-id", productId, "uploaded-by", "utopios-shop"))
```

S3 stocke ces paires clé/valeur avec l'objet, accessibles via les headers HTTP préfixés `x-amz-meta-`. Pratique pour tracer l'origine, l'utilisateur qui a uploadé, etc.

### 5.4. Le presigned URL — un calcul cryptographique local

```java
PresignedPutObjectRequest presigned = presigner.presignPutObject(...);
```

⚠ **Cette ligne ne fait AUCUN appel à AWS.** Le presigner calcule localement une URL contenant une signature cryptographique de vos credentials. AWS accepte l'URL temporairement parce que la signature prouve que vous avez les droits, sans avoir besoin d'interroger les serveurs AWS.

C'est pour ça que c'est très rapide et gratuit.

---

## 6. Écrire le controller

📝 Créez `ProductController.java` dans `com.utopios.shop.controller` :

```java
package com.utopios.shop.controller;

import com.utopios.shop.service.ImageStorageService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URL;
import java.util.Map;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ImageStorageService imageService;

    public ProductController(ImageStorageService imageService) {
        this.imageService = imageService;
    }

    /** Upload via backend */
    @PostMapping("/{id}/image")
    public Map<String, String> uploadImage(@PathVariable String id,
                                           @RequestParam MultipartFile file) throws IOException {
        String key = imageService.uploadImage(id, file);
        return Map.of("imageKey", key);
    }

    /** Demander une presigned URL pour upload direct */
    @GetMapping("/{id}/image/upload-url")
    public Map<String, String> getUploadUrl(@PathVariable String id,
                                            @RequestParam(defaultValue = "image/jpeg") String contentType) {
        URL url = imageService.generateUploadUrl(id, contentType);
        return Map.of(
                "uploadUrl", url.toString(),
                "expiresIn", "600"
        );
    }
}
```

💡 À ce stade, on n'a pas encore de stockage des produits (ce sera le STEP 2). Le `productId` est juste un identifiant qu'on passe librement.

---

## 7. Tester

### 7.1. Redémarrer l'application

🖱 Arrêtez l'app dans IntelliJ (carré rouge) puis relancez avec **Run**. Vérifiez dans les logs que les beans S3 sont créés sans erreur.

### 7.2. Tester l'upload backend

💻 Préparez une image de test (n'importe quelle JPG, par exemple `test.jpg` dans le dossier courant) :

```bash
# Si vous n'avez pas d'image, créez-en une avec ImageMagick :
convert -size 800x600 xc:lightblue test.jpg
# Ou téléchargez-en une rapidement :
curl -o test.jpg "https://picsum.photos/800/600"
```

```bash
curl -X POST http://localhost:8080/api/products/PROD-001/image \
    -F "file=@test.jpg"
```

Réponse attendue :

```json
{"imageKey":"products/PROD-001/abc123-test.jpg"}
```

### 7.3. Vérifier dans S3

🖱 Dans la console S3, ouvrez votre bucket. Vous voyez le dossier `products/` apparaître. Naviguez : `products/ → PROD-001/ → abc123-test.jpg`.

💻 Ou en CLI :

```bash
aws s3 ls s3://utopios-shop-images-<votre-suffixe>/products/PROD-001/
```

### 7.4. Tester la presigned URL

💻 Demandez une URL :

```bash
curl "http://localhost:8080/api/products/PROD-002/image/upload-url?contentType=image/jpeg"
```

Réponse :

```json
{
  "uploadUrl": "https://utopios-shop-images-ml-7421.s3.eu-west-3.amazonaws.com/products/PROD-002/...?X-Amz-Algorithm=...",
  "expiresIn": "600"
}
```

💻 Maintenant uploadez **directement à S3** avec cette URL :

```bash
UPLOAD_URL="<l-url-ci-dessus>"
curl -X PUT "$UPLOAD_URL" \
    --data-binary "@test.jpg" \
    -H "Content-Type: image/jpeg"
```

Réponse : pas de body, juste un `HTTP 200` (vérifiable avec `-v` ou `-i` sur curl).

🎉 Cet upload n'est **jamais passé par votre backend Spring**. Vérifiez les logs : aucune trace dans Spring. C'est tout l'intérêt des presigned URLs.

---

## 8. Erreurs fréquentes

### "Access Denied" lors du PUT

**Cause probable** : votre user IAM n'a pas la permission `s3:PutObject` sur le bucket.

**Solution** :
1. Vérifiez que la policy de la section 2 est bien attachée
2. Vérifiez que le nom du bucket dans la policy contient bien `utopios-shop-images-*`
3. Forcez un reload : déconnectez/reconnectez la console AWS

### "The specified bucket does not exist"

**Cause** : le nom du bucket dans `APP_S3_BUCKET_IMAGES` ne correspond pas à un bucket réel.

**Solution** : vérifiez `aws s3 ls` et corrigez la variable d'env.

### "The request signature we calculated does not match"

**Cause** : votre system clock est désynchronisée. Cela arrive en VM ou avec WSL.

**Solution** : resynchronisez l'heure de votre machine.

### Pour les presigned URLs : "SignatureDoesNotMatch" à l'upload

**Cause** : le `Content-Type` envoyé par curl ne correspond pas à celui dans la presigned URL.

**Solution** : vérifiez que le header `-H "Content-Type: image/jpeg"` correspond exactement au `contentType` demandé.

---

## Récapitulatif

À ce stade :

- ✅ Un bucket S3 versionné avec Block Public Access
- ✅ CORS configuré pour les uploads frontend
- ✅ Policy IAM élargie à S3
- ✅ Beans `S3Client` et `S3Presigner` dans Spring
- ✅ Upload via backend opérationnel
- ✅ Presigned URL fonctionnelle

**Nouveaux fichiers** :

```
utopios-shop/
├── pom.xml                                                ← + dépendance s3
└── src/main/
    ├── java/com/utopios/shop/
    │   ├── config/AwsConfig.java                          ← + 2 beans S3
    │   ├── service/ImageStorageService.java               ← NOUVEAU
    │   └── controller/ProductController.java              ← NOUVEAU
    └── resources/application.yml                          ← + config S3 + multipart
```

**Nouvelles ressources AWS** :

- Bucket S3 `utopios-shop-images-<suffixe>` (versioning, Block Public Access, CORS)
- Policy `utopios-shop-policy` étendue (3 permissions S3)

---

**Prêt pour la suite ?** → [STEP 2 — Catalogue produits avec DynamoDB](./STEP-2-dynamodb.md)
