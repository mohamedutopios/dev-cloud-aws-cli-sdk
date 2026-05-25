# STEP 2 — Catalogue produits avec DynamoDB

**Durée estimée** : 60 minutes
**Services AWS** : DynamoDB
**Prérequis** : avoir terminé le [STEP 1](./STEP-1-s3.md)

## Objectifs pédagogiques

À la fin de ce STEP, vous saurez :

- Créer une table DynamoDB avec une partition key
- Créer un Global Secondary Index (GSI)
- Choisir entre On-Demand et Provisioned capacity
- Utiliser le **DynamoDB Enhanced Client** pour mapper des POJO Java
- Implémenter CRUD complet (Create, Read, Update, Delete) sur DynamoDB
- Faire une mise à jour conditionnelle (verrouillage optimiste)

---

## 1. Comprendre le modèle DynamoDB

Avant de cliquer, il faut comprendre la modélisation. Notre objet `Product` aura :

| Attribut | Type | Rôle |
| --- | --- | --- |
| `id` | String | Identifiant unique (UUID) — **partition key** |
| `category` | String | Catégorie ("shoes", "electronics"...) — **clé du GSI** |
| `name`, `description` | String | Attributs |
| `price` | Number | Prix |
| `stock` | Number | Quantité disponible |
| `imageKey` | String | Clé S3 vers l'image (lien avec STEP 1) |
| `createdAt` | String | ISO 8601 |
| `version` | Number | Pour le verrouillage optimiste |

**Patterns d'accès** prévus :
1. **GetById** — récupérer un produit par son `id` → utilise la PK directement
2. **FindByCategory** — lister tous les produits d'une catégorie → utilise le GSI

⚠ **Pas d'index sur `name`** — DynamoDB n'est pas fait pour la recherche texte. Pour ça, vous brancheriez OpenSearch ou Algolia.

---

## 2. Créer la table DynamoDB (console)

### 2.1. Création

🖱 Dans la console AWS :

1. Ouvrez le service **DynamoDB**
2. Vérifiez la région **Europe (Paris) eu-west-3**
3. Cliquez **Create table**
4. Remplissez :
   - **Table name** : `utopios-products`
   - **Partition key** : `id` (type String)
   - **Sort key** : laissez vide (on n'en a pas besoin)
5. Section **Table settings** : choisissez **Customize settings** (pour voir toutes les options)
6. **Table class** : Standard (DynamoDB Standard-IA est pour données froides)
7. **Capacity mode** : **On-demand**
   - Plus simple en formation, pas besoin de prévoir la capacité
   - En production, **Provisioned** est ~7× moins cher si le trafic est stable
8. **Secondary indexes** : nous le ferons à l'étape suivante, ignorez pour l'instant
9. **Encryption** : laissez par défaut (AWS owned key, gratuit)
10. **Create table**

⏳ La création prend ~30 secondes. Le statut passe de "Creating" à "Active".

### 2.2. Créer le Global Secondary Index

🖱 Une fois la table créée :

1. Cliquez sur la table `utopios-products`
2. Onglet **Indexes**
3. **Create index**
4. Remplissez :
   - **Partition key** : `category` (type String)
   - **Sort key** : laissez vide
   - **Index name** : `byCategory`
   - **Attribute projections** : **All** (toutes les colonnes de la table seront copiées dans l'index)
5. **Create index**

⏳ La création du GSI prend 1-2 minutes (statut "Creating" → "Active").

💡 **Pourquoi "All" pour la projection ?** Les options sont :
- **Keys only** : seules les clés primaires sont copiées → léger mais oblige à un second appel pour récupérer le reste
- **Include** : on choisit des attributs spécifiques
- **All** : copie complète → plus cher en stockage mais une seule requête pour tout récupérer

Pour notre cas (peu d'attributs, lectures fréquentes), **All** est optimal.

### 2.3. Équivalent CLI

💻
```bash
aws dynamodb create-table \
    --table-name utopios-products \
    --attribute-definitions \
        AttributeName=id,AttributeType=S \
        AttributeName=category,AttributeType=S \
    --key-schema AttributeName=id,KeyType=HASH \
    --global-secondary-indexes \
        'IndexName=byCategory,
         KeySchema=[{AttributeName=category,KeyType=HASH}],
         Projection={ProjectionType=ALL}' \
    --billing-mode PAY_PER_REQUEST \
    --region eu-west-3

# Attendre que la table soit prête
aws dynamodb wait table-exists --table-name utopios-products
```

⚠ **Remarques importantes** :
- En CLI, on déclare uniquement les attributs **clés** (`id`, `category`). Les autres (`name`, `price`...) ne sont pas déclarés car DynamoDB est sans schéma.
- `BillingMode=PAY_PER_REQUEST` = On-demand. L'équivalent Provisioned serait `PROVISIONED` avec `--provisioned-throughput`.

---

## 3. Étendre la policy IAM

🖱 Reprenez `utopios-shop-policy` (IAM Console) et ajoutez un nouveau statement :

```json
{
  "Sid": "DynamoDB",
  "Effect": "Allow",
  "Action": [
    "dynamodb:GetItem",
    "dynamodb:PutItem",
    "dynamodb:UpdateItem",
    "dynamodb:DeleteItem",
    "dynamodb:Query",
    "dynamodb:Scan",
    "dynamodb:BatchGetItem",
    "dynamodb:BatchWriteItem"
  ],
  "Resource": [
    "arn:aws:dynamodb:*:*:table/utopios-products",
    "arn:aws:dynamodb:*:*:table/utopios-products/index/*"
  ]
}
```

**Notez les deux Resource ARN** :
- `table/utopios-products` — pour les opérations sur la table elle-même
- `table/utopios-products/index/*` — pour les opérations sur les GSI/LSI

⚠ Si vous oubliez le second, les `Query` sur le GSI `byCategory` échoueront en `AccessDenied`.

---

## 4. Ajouter DynamoDB au projet

### 4.1. Dépendance Maven

📝 Dans `pom.xml`, ajoutez :

```xml
<!-- STEP 2 : DynamoDB Enhanced Client -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>dynamodb-enhanced</artifactId>
</dependency>
```

⚠ **Notez** : c'est `dynamodb-enhanced`, pas juste `dynamodb`. L'artefact `enhanced` tire automatiquement le `dynamodb` de base, et ajoute le mapping POJO.

🖱 Reload Maven.

### 4.2. Configuration `application.yml`

📝 Ajoutez :

```yaml
app:
  aws:
    # ...
    dynamodb:
      table-products: ${APP_DDB_PRODUCTS:utopios-products}
```

### 4.3. Beans DynamoDB

📝 Dans `AwsConfig.java`, ajoutez les imports et les beans :

```java
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;

@Bean
public DynamoDbClient dynamoDbClient() {
    return DynamoDbClient.builder()
            .region(Region.of(region))
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();
}

@Bean
public DynamoDbEnhancedClient dynamoDbEnhancedClient(DynamoDbClient ddb) {
    return DynamoDbEnhancedClient.builder()
            .dynamoDbClient(ddb)
            .build();
}
```

**Pourquoi deux beans ?**
- `DynamoDbClient` = client bas-niveau, manipule des `Map<String, AttributeValue>`
- `DynamoDbEnhancedClient` = surcouche qui mappe sur des POJO Java. C'est lui qu'on utilisera.

L'Enhanced Client **a besoin** du client bas-niveau pour fonctionner — d'où l'injection de `ddb` en paramètre.

---

## 5. Créer l'entité `Product`

📝 Créez le package `com.utopios.shop.domain` et dedans `Product.java` :

```java
package com.utopios.shop.domain;

import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;

import java.math.BigDecimal;
import java.time.Instant;

@DynamoDbBean
public class Product {

    private String id;
    private String category;
    private String name;
    private String description;
    private BigDecimal price;
    private Integer stock;
    private String imageKey;
    private Instant createdAt;
    private Long version;

    public Product() {
    }

    @DynamoDbPartitionKey
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    @DynamoDbSecondaryPartitionKey(indexNames = "byCategory")
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }

    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }

    public String getImageKey() { return imageKey; }
    public void setImageKey(String imageKey) { this.imageKey = imageKey; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
```

**Trois règles obligatoires pour `@DynamoDbBean`** :

1. **Constructeur sans argument** (présent et public)
2. **Getters/setters publics standards** pour tous les champs persistés
3. **Annotations sur les getters** (pas sur les champs)

⚠ **Ne tentez pas de record Java** : `@DynamoDbBean` ne supporte que les classes POJO. C'est restrictif mais c'est comme ça.

**Annotations à connaître** :
- `@DynamoDbPartitionKey` — sur le getter de la PK
- `@DynamoDbSortKey` — sur le getter de la SK (pas utilisé ici)
- `@DynamoDbSecondaryPartitionKey(indexNames = "...")` — sur le getter de la clé d'un GSI
- `@DynamoDbAttribute("colonne")` — pour renommer un attribut (par défaut nom du getter sans "get")
- `@DynamoDbIgnore` — pour exclure un champ

---

## 6. Créer le repository

📝 Créez le package `com.utopios.shop.repository` et dedans `ProductRepository.java` :

```java
package com.utopios.shop.repository;

import com.utopios.shop.domain.Product;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

import java.util.List;
import java.util.Optional;

@Repository
public class ProductRepository {

    private final DynamoDbTable<Product> table;

    public ProductRepository(DynamoDbEnhancedClient enhanced,
                             @Value("${app.aws.dynamodb.table-products}") String tableName) {
        this.table = enhanced.table(tableName, TableSchema.fromBean(Product.class));
    }

    public void save(Product product) {
        table.putItem(product);
    }

    public Optional<Product> findById(String id) {
        return Optional.ofNullable(
                table.getItem(Key.builder().partitionValue(id).build())
        );
    }

    public void delete(String id) {
        table.deleteItem(Key.builder().partitionValue(id).build());
    }

    public List<Product> findByCategory(String category) {
        return table.index("byCategory")
                .query(QueryConditional.keyEqualTo(
                        Key.builder().partitionValue(category).build()))
                .stream()
                .flatMap(page -> page.items().stream())
                .toList();
    }
}
```

**Décortiquons les patterns clés.**

### 6.1. Construction de la `DynamoDbTable<Product>`

```java
this.table = enhanced.table(tableName, TableSchema.fromBean(Product.class));
```

C'est l'équivalent du `EntityManager` d'Hibernate, mais typé. `TableSchema.fromBean(Product.class)` introspecte la classe via réflexion et construit un mapping. **Coûteux à la création — c'est pour ça qu'on le fait dans le constructeur, une seule fois.**

### 6.2. `Key.builder()` — la clé d'accès

```java
table.getItem(Key.builder().partitionValue(id).build())
```

Une `Key` représente la coordonnée d'un item dans la table : `partitionValue` pour la PK, `sortValue` pour la SK si elle existe.

### 6.3. Query sur un GSI

```java
table.index("byCategory")
    .query(QueryConditional.keyEqualTo(
        Key.builder().partitionValue(category).build()))
    .stream()
    .flatMap(page -> page.items().stream())
    .toList();
```

- `table.index("byCategory")` — pointe vers le GSI nommé `byCategory`
- `QueryConditional.keyEqualTo` — condition d'égalité sur la PK du GSI
- `.stream()` retourne un stream de **pages**. Chaque page contient plusieurs items.
- `flatMap` aplatit pour obtenir un stream d'items.

⚠ **DynamoDB pagine systématiquement** les listings. Le SDK Enhanced cache cette complexité avec son stream paginé.

---

## 7. Mettre à jour le controller

📝 Modifiez `ProductController.java` pour ajouter le CRUD complet :

```java
package com.utopios.shop.controller;

import com.utopios.shop.domain.Product;
import com.utopios.shop.repository.ProductRepository;
import com.utopios.shop.service.ImageStorageService;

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

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductRepository repository;
    private final ImageStorageService imageService;

    public ProductController(ProductRepository repository, ImageStorageService imageService) {
        this.repository = repository;
        this.imageService = imageService;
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

    // Endpoints S3 du STEP 1 (gardés)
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
        return Map.of("uploadUrl", url.toString(), "expiresIn", "600");
    }
}
```

💡 Notez que `uploadImage` vérifie maintenant l'existence du produit avant d'uploader. C'est la combinaison STEP 1 + STEP 2 : on persiste l'`imageKey` dans DynamoDB après l'upload S3.

---

## 8. Tester

### 8.1. Redémarrer l'app

🖱 Stop puis Run.

### 8.2. Créer un produit

💻
```bash
curl -X POST http://localhost:8080/api/products \
    -H "Content-Type: application/json" \
    -d '{
        "name": "Sneakers Utopios Edition",
        "category": "shoes",
        "description": "Édition limitée formation 2026",
        "price": 89.90,
        "stock": 42
    }'
```

Réponse :

```json
{
  "id": "f3a4b...",
  "category": "shoes",
  "name": "Sneakers Utopios Edition",
  ...
}
```

📝 Notez l'`id` retourné, vous en aurez besoin.

### 8.3. Vérifier dans la console DynamoDB

🖱 **DynamoDB → Tables → utopios-products → Explore table items**

Vous voyez votre produit listé. Cliquez dessus pour voir tous les attributs.

💻 Ou en CLI :

```bash
aws dynamodb scan --table-name utopios-products
```

### 8.4. Récupérer par ID

💻
```bash
PROD_ID="<l-id-renvoye>"
curl http://localhost:8080/api/products/$PROD_ID
```

### 8.5. Tester le GSI

💻 Créez 2-3 produits dans la catégorie "shoes", puis :

```bash
curl "http://localhost:8080/api/products?category=shoes"
```

Vous récupérez la liste. ✅

### 8.6. Lier une image (STEP 1 + STEP 2)

💻
```bash
curl -X POST http://localhost:8080/api/products/$PROD_ID/image \
    -F "file=@test.jpg"
```

Maintenant si vous regettez le produit :

```bash
curl http://localhost:8080/api/products/$PROD_ID
```

L'`imageKey` est rempli. STEP 1 et STEP 2 sont désormais liés.

---

## 9. Erreurs fréquentes

### "ResourceNotFoundException: Requested resource not found"

**Cause** : la table n'existe pas dans la région configurée.

**Solution** : vérifier `aws dynamodb list-tables --region eu-west-3`.

### "ValidationException: One or more parameter values are not valid"

**Cause** la plus courante : vous passez `null` pour un champ qui est partition key. Une PK ne peut **jamais** être null.

**Solution** : vérifier que `setId(...)` est bien appelé avant `repository.save(p)`.

### "AccessDeniedException" sur le GSI

**Cause** : la policy IAM n'inclut pas `table/utopios-products/index/*` dans Resource.

**Solution** : reprendre la section 3.

### "DynamoDbException: Schema not found for class Product"

**Cause** : `@DynamoDbBean` manque sur la classe, ou le constructeur sans arg est privé.

**Solution** : vérifier l'annotation et la visibilité.

### Le produit est créé mais `category` est null dans DynamoDB

**Cause** : faute d'orthographe dans le JSON ou le getter.

**Solution** : vérifier que le nom de champ JSON correspond au nom du getter (sans "get", lowerCamelCase).

---

## Récapitulatif

À ce stade :

- ✅ Table DynamoDB `utopios-products` avec GSI `byCategory`
- ✅ Policy IAM étendue à DynamoDB
- ✅ Entité `Product` annotée avec l'Enhanced Client
- ✅ CRUD complet via `ProductRepository`
- ✅ Lien S3 + DynamoDB (l'imageKey est stocké dans le produit)

**Nouveaux fichiers** :

```
utopios-shop/
└── src/main/java/com/utopios/shop/
    ├── config/AwsConfig.java                     ← + 2 beans DynamoDB
    ├── domain/Product.java                       ← NOUVEAU
    ├── repository/ProductRepository.java         ← NOUVEAU
    └── controller/ProductController.java         ← + endpoints CRUD
```

**Nouvelles ressources AWS** :

- Table DynamoDB `utopios-products` (PK = id) avec GSI `byCategory`

---

**Prêt pour la suite ?** → [STEP 3 — File de commandes avec SQS](./STEP-3-sqs.md)
