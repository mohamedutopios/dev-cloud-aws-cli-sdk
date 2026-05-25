# UtopiosShop — projet final

Projet Spring Boot connecté à AWS (S3, DynamoDB, SQS, SNS, Lambda) construit étape par étape lors de la formation Utopios AWS SDK v2 + Spring Boot.

Ce code correspond à l'état final, après les 6 STEPs du [guide pas-à-pas](../utopios-shop-guide/README.md).

## Stack technique

- Java 21
- Spring Boot 3.3.5
- AWS SDK v2 (BOM 2.28.16)
- Maven 3.9+

## Lancer le projet

### 1. Avoir suivi les STEPs 0 à 5

Le code suppose que les ressources AWS suivantes existent dans la région `eu-west-3` :

- Bucket S3 `utopios-shop-images-<suffixe>` (STEP 1)
- Bucket S3 `utopios-shop-thumbs-<suffixe>` (STEP 5)
- Table DynamoDB `utopios-products` avec GSI `byCategory` (STEP 2)
- Queues SQS `utopios-orders` + `utopios-orders-dlq` (STEP 3)
- Topic SNS `utopios-orders-created` (STEP 4)
- Lambda `utopios-thumbnailer` (STEP 5)
- IAM user avec la policy `utopios-shop-policy` couvrant tous les services

### 2. Variables d'environnement

```bash
# Credentials AWS
export AWS_REGION=eu-west-3
export AWS_ACCESS_KEY_ID=<votre-access-key>
export AWS_SECRET_ACCESS_KEY=<votre-secret>

# Ressources créées pendant la formation
export APP_S3_BUCKET_IMAGES=utopios-shop-images-<votre-suffixe>
export APP_DDB_PRODUCTS=utopios-products
export APP_SQS_ORDERS_URL=https://sqs.eu-west-3.amazonaws.com/<account-id>/utopios-orders
export APP_SNS_ORDERS_TOPIC=arn:aws:sns:eu-west-3:<account-id>:utopios-orders-created
export APP_LAMBDA_THUMB=utopios-thumbnailer
```

### 3. Build et run

```bash
mvn clean package
mvn spring-boot:run
```

Ou via IntelliJ : Run `UtopiosShopApplication`.

## Endpoints

| Méthode | URL | STEP | Description |
| --- | --- | --- | --- |
| GET | `/actuator/health` | — | Santé Spring |
| GET | `/api/whoami` | 0 | Identité IAM via STS |
| POST | `/api/products` | 2 | Créer un produit |
| GET | `/api/products/{id}` | 2 | Récupérer par ID |
| GET | `/api/products?category=...` | 2 | Lister par catégorie (GSI) |
| DELETE | `/api/products/{id}` | 2 | Supprimer |
| POST | `/api/products/{id}/image` | 1 | Upload image via backend |
| GET | `/api/products/{id}/image/upload-url` | 1 | Presigned URL |
| POST | `/api/products/{id}/thumbnail` | 5 | Générer thumbnail (Lambda) |
| POST | `/api/orders` | 3+4 | Créer commande → SQS + SNS |

## Tests rapides

```bash
# Identité IAM
curl http://localhost:8080/api/whoami

# Créer un produit
curl -X POST http://localhost:8080/api/products \
    -H "Content-Type: application/json" \
    -d '{"name":"Sneakers","category":"shoes","price":89.90,"stock":42}'

# Uploader une image (réutiliser l'ID retourné)
curl -X POST http://localhost:8080/api/products/<id>/image -F "file=@test.jpg"

# Générer le thumbnail
curl -X POST "http://localhost:8080/api/products/<id>/thumbnail?width=200"

# Créer une commande
curl -X POST http://localhost:8080/api/orders \
    -H "Content-Type: application/json" \
    -d '{
        "customerId":"c1",
        "customerEmail":"alice@test.fr",
        "country":"FR",
        "lines":[{"productId":"<id>","quantity":2,"unitPrice":89.90}]
    }'
```

## Structure du code

```
src/main/java/com/utopios/shop/
├── UtopiosShopApplication.java        # Main + @EnableScheduling
├── config/
│   └── AwsConfig.java                 # 8 beans AWS (STEPs 0–5)
├── domain/
│   └── Product.java                   # Entité DynamoDB
├── event/
│   └── OrderCreatedEvent.java         # DTO record pour SQS/SNS
├── repository/
│   └── ProductRepository.java         # DynamoDB Enhanced Client
├── service/
│   ├── ImageStorageService.java       # S3 (STEP 1)
│   ├── OrderQueuePublisher.java       # SQS publisher (STEP 3)
│   ├── OrderQueueConsumer.java        # SQS consumer (STEP 3)
│   ├── OrderEventBus.java             # SNS fan-out (STEP 4)
│   └── ThumbnailService.java          # Lambda invocation (STEP 5)
└── controller/
    ├── IdentityController.java        # /api/whoami (STEP 0)
    ├── ProductController.java         # /api/products/* (STEPs 1, 2, 5)
    └── OrderController.java           # /api/orders (STEPs 3, 4)

lambda/thumbnailer/
├── lambda_function.py                 # Code Lambda Python
└── requirements.txt                   # Pillow
```

## Nettoyage AWS

À la fin de la formation, suivez la section "Nettoyage des ressources AWS" du [STEP 5](../utopios-shop-guide/STEP-5-lambda.md#12-nettoyage-des-ressources-aws).
