# STEP 5 — Lambda thumbnailer

**Durée estimée** : 60 minutes
**Services AWS** : Lambda, IAM
**Prérequis** : avoir terminé le [STEP 4](./STEP-4-sns.md)

## Objectifs pédagogiques

À la fin de ce STEP, vous saurez :

- Créer un rôle IAM pour Lambda (assume role policy)
- Écrire et packager une fonction Python avec ses dépendances
- Déployer une Lambda manuellement (zip + upload)
- Invoquer une Lambda depuis Spring Boot (sync et async)
- Distinguer `RequestResponse`, `Event` et `DryRun`
- Tester et débugger via CloudWatch Logs

À la fin du STEP, on couvrira aussi le **nettoyage complet** des ressources AWS.

---

## 1. Le cas d'usage

Quand un produit reçoit une image (via S3 au STEP 1), on veut générer automatiquement un **thumbnail** 200×200 pour l'affichage en miniature dans le catalogue.

Architecture :

```
1. POST /api/products/{id}/image          (STEP 1)
2. → image uploadée dans S3 utopios-shop-images-...
3. → Spring stocke imageKey dans DynamoDB (STEP 2)
4. POST /api/products/{id}/thumbnail      (STEP 5 — NOUVEAU)
5. → Spring invoque la Lambda utopios-thumbnailer
6. → Lambda lit l'image originale, génère le thumbnail, l'écrit dans utopios-shop-thumbs-...
7. → Spring stocke thumbnailKey dans DynamoDB
```

💡 **Pourquoi une Lambda et pas du code Java ?** Pour deux raisons : (1) le traitement d'image est ponctuel et court (parfait pour Lambda), et (2) ça illustre comment Spring peut déléguer des micro-tâches à des fonctions sans devenir un monolithe.

---

## 2. Créer le second bucket S3

🖱
1. Console S3 → **Create bucket**
2. **Name** : `utopios-shop-thumbs-<votre-suffixe>` (même suffixe qu'au STEP 1)
3. Région **eu-west-3**
4. Versioning : **Enabled**
5. Block Public Access : **Tout coché** (par défaut)
6. **Create bucket**

💻
```bash
THUMBS_BUCKET="utopios-shop-thumbs-<votre-suffixe>"

aws s3api create-bucket \
    --bucket "$THUMBS_BUCKET" \
    --region eu-west-3 \
    --create-bucket-configuration LocationConstraint=eu-west-3

aws s3api put-bucket-versioning \
    --bucket "$THUMBS_BUCKET" \
    --versioning-configuration Status=Enabled
```

⚠ La policy IAM créée au STEP 1 utilisait le pattern `arn:aws:s3:::utopios-shop-images-*`. Comme on a maintenant un nouveau bucket `utopios-shop-thumbs-...`, il faut **élargir** la policy. On va le faire en même temps que les autres permissions Lambda à l'étape 5.

---

## 3. Créer le rôle IAM pour la Lambda

⚠ **C'est différent de votre user IAM.** Une Lambda assume un rôle dédié au moment de son exécution. Ce rôle a sa propre policy.

### 3.1. Créer le rôle (console IAM)

🖱
1. **IAM → Roles → Create role**
2. **Trusted entity type** : AWS service
3. **Use case** : sélectionnez **Lambda** dans la liste
4. **Next**
5. **Permissions policies** : cochez :
   - **AWSLambdaBasicExecutionRole** (pour écrire dans CloudWatch Logs)
6. **Next**
7. **Role name** : `utopios-lambda-role`
8. **Create role**

### 3.2. Ajouter les permissions S3

Le rôle peut maintenant écrire des logs, mais ne peut pas accéder à S3. On ajoute une policy inline.

🖱
1. Ouvrez le rôle `utopios-lambda-role`
2. Onglet **Permissions → Add permissions → Create inline policy**
3. Onglet **JSON**, collez :

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "ReadOriginalImages",
      "Effect": "Allow",
      "Action": ["s3:GetObject"],
      "Resource": "arn:aws:s3:::utopios-shop-images-*/*"
    },
    {
      "Sid": "WriteThumbnails",
      "Effect": "Allow",
      "Action": ["s3:PutObject"],
      "Resource": "arn:aws:s3:::utopios-shop-thumbs-*/*"
    }
  ]
}
```

4. **Next**, name : `utopios-lambda-s3-access`, **Create policy**

💡 **Principle of least privilege** : la Lambda peut LIRE les originaux et ÉCRIRE les thumbnails, mais pas l'inverse. Si elle est compromise, l'impact est limité.

### 3.3. Équivalent CLI

💻
```bash
# Trust policy (qui peut assumer ce rôle)
cat > trust.json <<'EOF'
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Principal": { "Service": "lambda.amazonaws.com" },
    "Action": "sts:AssumeRole"
  }]
}
EOF

# Création du rôle
aws iam create-role \
    --role-name utopios-lambda-role \
    --assume-role-policy-document file://trust.json

# Attachement de la policy basique Lambda
aws iam attach-role-policy \
    --role-name utopios-lambda-role \
    --policy-arn arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole

# Policy S3 inline
cat > s3-access.json <<'EOF'
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["s3:GetObject"],
      "Resource": "arn:aws:s3:::utopios-shop-images-*/*"
    },
    {
      "Effect": "Allow",
      "Action": ["s3:PutObject"],
      "Resource": "arn:aws:s3:::utopios-shop-thumbs-*/*"
    }
  ]
}
EOF

aws iam put-role-policy \
    --role-name utopios-lambda-role \
    --policy-name utopios-lambda-s3-access \
    --policy-document file://s3-access.json
```

📝 Récupérez l'ARN du rôle :

```bash
aws iam get-role --role-name utopios-lambda-role --query 'Role.Arn' --output text
# arn:aws:iam::123456789012:role/utopios-lambda-role
```

---

## 4. Écrire le code Lambda

On va utiliser **Python** plutôt que Java pour la Lambda elle-même : démarrage instantané (~150 ms vs ~2 s en Java froid), package zip plus léger (Pillow ~5 Mo vs ~50 Mo en Java), code plus court.

### 4.1. Créer le dossier de travail

💻 En dehors du projet Spring, créez un dossier dédié :

```bash
mkdir -p ~/utopios-lambda/thumbnailer
cd ~/utopios-lambda/thumbnailer
```

### 4.2. Écrire `lambda_function.py`

📝
```python
"""
Lambda thumbnailer
Reçoit : { "bucket": "...", "key": "...", "width": 200 }
Génère un thumbnail et l'uploade dans utopios-shop-thumbs-...
"""

import io
import logging
import os
import boto3
from PIL import Image

log = logging.getLogger()
log.setLevel(logging.INFO)

s3 = boto3.client("s3")
BUCKET_THUMBS = os.environ.get("BUCKET_THUMBS")


def handler(event, context):
    log.info("Event reçu : %s", event)

    bucket = event["bucket"]
    key = event["key"]
    width = int(event.get("width", 200))

    # 1. Télécharger l'original
    response = s3.get_object(Bucket=bucket, Key=key)
    original_bytes = response["Body"].read()

    # 2. Générer le thumbnail
    img = Image.open(io.BytesIO(original_bytes))
    ratio = width / img.width
    height = int(img.height * ratio)
    img.thumbnail((width, height))

    # 3. Sérialiser en bytes
    out_buffer = io.BytesIO()
    fmt = img.format if img.format in ("JPEG", "PNG") else "JPEG"
    img.save(out_buffer, format=fmt)
    out_buffer.seek(0)

    # 4. Uploader le thumbnail
    thumb_key = key.replace("/", "/thumb_")
    s3.put_object(
        Bucket=BUCKET_THUMBS,
        Key=thumb_key,
        Body=out_buffer.getvalue(),
        ContentType=response.get("ContentType", "image/jpeg"),
        Metadata={"source-bucket": bucket, "source-key": key},
    )

    log.info("Thumbnail créé : s3://%s/%s", BUCKET_THUMBS, thumb_key)

    return {
        "thumbnailKey": thumb_key,
        "thumbnailBucket": BUCKET_THUMBS,
        "width": img.width,
        "height": img.height,
    }
```

**Points pédagogiques** :

- **`boto3` est déjà disponible** dans le runtime Lambda Python, pas besoin de le packager
- **`Pillow` doit être packagé** (pas dans le runtime de base)
- `os.environ` récupère les variables d'env configurées sur la Lambda (on les paramétrera à l'étape 4.4)
- `event` est le JSON qu'on passe en payload depuis Spring
- Le retour devient le `payload` de réponse côté appelant

### 4.3. Packager avec Pillow

💻
```bash
# Toujours dans ~/utopios-lambda/thumbnailer

# Installer Pillow dans un dossier local
pip install Pillow -t .

# Créer le zip qui contient tout (lambda_function.py + Pillow et ses deps)
zip -r function.zip . -x "*.git*"

ls -lh function.zip
# function.zip devrait faire ~5-7 Mo
```

⚠ **Attention au runtime** : Pillow contient des binaires C compilés. Si vous packagez depuis macOS ou Windows, ils ne marchent pas sous Linux (où Lambda tourne). Deux solutions :

**Option simple** : utiliser une **AWS Lambda Layer publique** pour Pillow :

```bash
# Layer ARN pour Pillow en eu-west-3 (consultez la doc pour votre région)
# Exemple via Klayers : https://github.com/keithrozario/Klayers
```

**Option recommandée pour la formation** : packager dans Docker pour cibler le bon runtime :

```bash
docker run --rm -v $(pwd):/var/task public.ecr.aws/sam/build-python3.12:latest \
    pip install Pillow -t .
zip -r function.zip lambda_function.py PIL pillow*.dist-info
```

💡 Si vous êtes sur Linux x86_64, le `pip install -t .` direct fonctionne en général.

---

## 5. Déployer la Lambda (console)

### 5.1. Création

🖱
1. Console AWS → service **Lambda**
2. Région **eu-west-3**
3. **Create function**
4. Choisissez **Author from scratch**
5. **Basic information** :
   - **Function name** : `utopios-thumbnailer`
   - **Runtime** : **Python 3.12**
   - **Architecture** : `x86_64`
6. **Permissions** :
   - **Change default execution role**
   - **Use an existing role**
   - Sélectionnez `utopios-lambda-role`
7. **Create function**

### 5.2. Uploader le code

🖱 Sur la page de la fonction nouvellement créée :

1. Onglet **Code**
2. Cliquez sur **Upload from → .zip file**
3. Sélectionnez votre `function.zip`
4. **Save**

⏳ Attendez la barre de progression. Le code apparaît dans l'éditeur.

### 5.3. Configurer le handler et les paramètres

🖱 Onglet **Code** → **Edit** dans la section **Runtime settings** :

1. **Handler** : `lambda_function.handler`
   - C'est le format `<nom_du_fichier_sans_py>.<nom_de_la_fonction>`
2. **Save**

🖱 Onglet **Configuration → General configuration → Edit** :

1. **Memory** : `512 MB`
   - Pillow a besoin de mémoire pour les grosses images
   - Plus de mémoire = plus de CPU proportionnel
2. **Timeout** : `30 seconds`
3. **Save**

### 5.4. Configurer les variables d'environnement

🖱 Onglet **Configuration → Environment variables → Edit → Add** :

1. **Key** : `BUCKET_THUMBS`
2. **Value** : `utopios-shop-thumbs-<votre-suffixe>`
3. **Save**

### 5.5. Équivalent CLI complet

💻
```bash
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

aws lambda create-function \
    --function-name utopios-thumbnailer \
    --runtime python3.12 \
    --role arn:aws:iam::$ACCOUNT_ID:role/utopios-lambda-role \
    --handler lambda_function.handler \
    --zip-file fileb://function.zip \
    --timeout 30 \
    --memory-size 512 \
    --environment "Variables={BUCKET_THUMBS=$THUMBS_BUCKET}" \
    --region eu-west-3
```

---

## 6. Tester la Lambda directement (console)

Avant de l'invoquer depuis Spring, on valide qu'elle marche en isolation.

### 6.1. Préparer un fichier de test

Vous devriez avoir une image dans le bucket originals depuis le STEP 1. Vérifiez :

💻
```bash
aws s3 ls s3://utopios-shop-images-<suffixe>/products/ --recursive
```

📝 Notez la clé d'une image, exemple : `products/PROD-001/abc123-test.jpg`.

### 6.2. Tester depuis la console Lambda

🖱
1. Sur la page de la Lambda, onglet **Test**
2. **Create new event**
3. **Event name** : `test-thumbnailer`
4. **Event JSON** :

```json
{
  "bucket": "utopios-shop-images-<votre-suffixe>",
  "key": "products/PROD-001/abc123-test.jpg",
  "width": 200
}
```

5. **Save**
6. **Test**

Après quelques secondes, le panel **Execution results** s'affiche :

```json
{
  "thumbnailKey": "products/PROD-001/thumb_abc123-test.jpg",
  "thumbnailBucket": "utopios-shop-thumbs-...",
  "width": 200,
  "height": 150
}
```

🎉 La Lambda fonctionne. Vérifiez dans S3 :

💻
```bash
aws s3 ls s3://utopios-shop-thumbs-<suffixe>/products/PROD-001/
```

### 6.3. Tester via CLI

💻
```bash
cat > payload.json <<EOF
{
  "bucket": "utopios-shop-images-<suffixe>",
  "key": "products/PROD-001/abc123-test.jpg",
  "width": 200
}
EOF

aws lambda invoke \
    --function-name utopios-thumbnailer \
    --payload file://payload.json \
    --cli-binary-format raw-in-base64-out \
    response.json

cat response.json
```

### 6.4. Consulter les logs CloudWatch

🖱 Sur la page Lambda, onglet **Monitor → View CloudWatch logs**. Cliquez sur le dernier log stream. Vous voyez :

```
START RequestId: ... Version: $LATEST
[INFO] Event reçu : {'bucket': '...', 'key': '...', 'width': 200}
[INFO] Thumbnail créé : s3://utopios-shop-thumbs-.../products/...
END RequestId: ...
REPORT RequestId: ... Duration: 845.23 ms Billed Duration: 846 ms Memory Size: 512 MB Max Memory Used: 89 MB
```

💡 La **première invocation** prend ~1-2s (cold start), les suivantes ~200-500ms. Pour Java, ce serait 2-3s en cold start — d'où le choix de Python.

---

## 7. Invoquer la Lambda depuis Spring

### 7.1. Étendre la policy IAM

🖱 Dans `utopios-shop-policy`, ajoutez le statement Lambda **et** étendez la couverture S3 au bucket thumbs :

```json
{
  "Sid": "S3Buckets",
  "Effect": "Allow",
  "Action": ["s3:ListBucket"],
  "Resource": [
    "arn:aws:s3:::utopios-shop-images-*",
    "arn:aws:s3:::utopios-shop-thumbs-*"
  ]
},
{
  "Sid": "S3Objects",
  "Effect": "Allow",
  "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"],
  "Resource": [
    "arn:aws:s3:::utopios-shop-images-*/*",
    "arn:aws:s3:::utopios-shop-thumbs-*/*"
  ]
},
{
  "Sid": "Lambda",
  "Effect": "Allow",
  "Action": ["lambda:InvokeFunction"],
  "Resource": "arn:aws:lambda:*:*:function:utopios-*"
}
```

### 7.2. Dépendance Maven

📝 Dans `pom.xml` :

```xml
<!-- STEP 5 : Lambda -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>lambda</artifactId>
</dependency>
```

🖱 Reload Maven.

### 7.3. Configuration

📝 Dans `application.yml` :

```yaml
app:
  aws:
    # ...
    lambda:
      thumbnailer-name: ${APP_LAMBDA_THUMB:utopios-thumbnailer}
```

### 7.4. Bean Lambda

📝 Dans `AwsConfig.java` :

```java
import software.amazon.awssdk.services.lambda.LambdaClient;

@Bean
public LambdaClient lambdaClient() {
    return LambdaClient.builder()
            .region(Region.of(region))
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();
}
```

### 7.5. Service Spring d'invocation

📝 Créez `ThumbnailService.java` dans `com.utopios.shop.service` :

```java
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
```

**Décortiquons les deux modes.**

### `InvocationType.REQUEST_RESPONSE` (synchrone)

- Spring envoie la requête → AWS appelle la Lambda → Spring attend la réponse
- Le résultat (le `return` de la fonction Python) revient dans `response.payload()`
- Le timeout HTTP côté SDK est par défaut à 60s
- ⚠ Si la Lambda timeout (15 min max), Spring obtient une erreur

### `InvocationType.EVENT` (asynchrone)

- Spring envoie la requête → AWS la met en file interne → réponse immédiate
- AWS exécute la Lambda quand il peut, avec **2 retries automatiques** en cas d'erreur
- Pas de `response.payload()` exploitable
- ⚠ Si vous avez besoin du résultat, c'est `REQUEST_RESPONSE`. Pour des notifications par exemple, `EVENT` suffit.

### Le `SdkBytes`

```java
.payload(SdkBytes.fromUtf8String(payload))
```

Le payload Lambda est binaire (jusqu'à 6 Mo en sync, 256 Ko en async). `SdkBytes` est une abstraction du SDK v2 pour les bytes — équivalent d'un `byte[]` immuable.

### La gestion d'erreur

```java
if (response.functionError() != null) {
```

⚠ Subtilité : si la Lambda **lève une exception Python**, le SDK ne lève **pas** d'exception côté Java. Il faut tester `response.functionError()` explicitement.

C'est l'un des points les plus piégeurs de l'API Lambda. Sans cette vérification, vous pourriez croire que tout va bien alors que la Lambda a planté.

### 7.6. Mettre à jour `ProductController`

📝 Ajoutez l'endpoint thumbnail dans `ProductController.java` (et ajoutez l'injection de `ThumbnailService` et `@Value` du bucket) :

```java
// Injection au constructeur :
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

// Nouveau endpoint :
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

    // Ajouter un champ thumbnailKey à Product si pas fait
    // p.setThumbnailKey(thumbKey);
    // repository.save(p);

    return Map.of("thumbnailKey", thumbKey);
}
```

💡 Si vous voulez stocker le thumbnailKey dans le produit, ajoutez le champ à `Product.java` avec ses getters/setters (la table DynamoDB s'adapte automatiquement, c'est sans schéma).

---

## 8. Tester de bout en bout

### 8.1. Redémarrer

🖱 Stop + Run.

### 8.2. Créer un produit + uploader une image (rappel)

💻
```bash
PROD=$(curl -s -X POST http://localhost:8080/api/products \
    -H "Content-Type: application/json" \
    -d '{"name":"Sneakers","category":"shoes","price":120,"stock":5}')
PROD_ID=$(echo $PROD | jq -r .id)

curl -X POST http://localhost:8080/api/products/$PROD_ID/image \
    -F "file=@test.jpg"
```

### 8.3. Générer le thumbnail

💻
```bash
curl -X POST "http://localhost:8080/api/products/$PROD_ID/thumbnail?width=200"
```

Réponse :

```json
{"thumbnailKey":"products/<PROD_ID>/thumb_<uuid>"}
```

### 8.4. Observer le tout dans les logs

```
INFO ... ThumbnailService : Thumbnail généré : products/.../thumb_...
```

### 8.5. Vérifier dans S3

💻
```bash
aws s3 ls s3://utopios-shop-thumbs-<suffixe>/products/$PROD_ID/
```

Le thumbnail est bien là.

### 8.6. Vérifier dans CloudWatch Logs

🖱 Lambda → `utopios-thumbnailer` → **Monitor → View CloudWatch logs**. Vous voyez l'invocation déclenchée par Spring.

🎉 Tout est connecté : Spring → SDK → Lambda → Pillow → S3.

---

## 9. Erreurs fréquentes

### Lambda renvoie "Unable to import module 'lambda_function': No module named 'PIL'"

**Cause** : Pillow n'a pas été correctement packagé, ou les binaires ne sont pas Linux.

**Solution** : repackager dans un conteneur Linux (voir 4.3 option Docker).

### "AccessDeniedException" sur invokeFunction

**Cause** : policy IAM de votre user oublie `lambda:InvokeFunction`.

**Solution** : revoir la section 7.1.

### Lambda timeout en 30s

**Cause** : image très grande (>10 Mo) à traiter avec peu de RAM.

**Solution** : augmenter la mémoire à 1024 ou 2048 Mo, et le timeout à 60s. Plus de RAM = plus de CPU.

### "InvocationType=Event" — aucune erreur visible mais rien ne se passe

**Cause** : c'est normal, l'invocation est asynchrone. Les erreurs ne remontent pas. Vérifiez les CloudWatch Logs de la Lambda.

### Le `payload` est tronqué

**Cause** : le mode async limite à **256 Ko**. Si vous dépassez, l'invocation échoue silencieusement.

**Solution** : pour des payloads gros, passez par S3 (uploader, puis envoyer juste la clé).

---

## 10. Récapitulatif

À ce stade :

- ✅ Bucket S3 `utopios-shop-thumbs-*`
- ✅ Rôle IAM `utopios-lambda-role` avec policy S3 dédiée
- ✅ Lambda `utopios-thumbnailer` (Python + Pillow)
- ✅ Policy IAM user étendue à Lambda
- ✅ Service Spring `ThumbnailService` (sync + async)
- ✅ Endpoint `POST /api/products/{id}/thumbnail`

**Nouveaux fichiers** :

```
utopios-shop/                                     ← projet Spring
└── src/main/java/com/utopios/shop/
    ├── config/AwsConfig.java                     ← + bean LambdaClient
    ├── service/ThumbnailService.java             ← NOUVEAU
    └── controller/ProductController.java         ← + endpoint thumbnail

~/utopios-lambda/thumbnailer/                     ← code Lambda
├── lambda_function.py
├── function.zip
└── PIL/, pillow-X.X.X.dist-info/...
```

**Nouvelles ressources AWS** :

- Bucket S3 `utopios-shop-thumbs-<suffixe>`
- Rôle IAM `utopios-lambda-role`
- Lambda `utopios-thumbnailer` (Python 3.12, 512 Mo, 30s)

---

## 11. Architecture finale

À ce stade, vous avez construit cette architecture complète :

```
                          ┌────────────────────┐
                          │   UtopiosShop      │
                          │   Spring Boot      │
                          └─────────┬──────────┘
                                    │
        ┌──────┬──────────┬─────────┼──────────┬──────────┐
        │      │          │         │          │          │
        ▼      ▼          ▼         ▼          ▼          ▼
       STS    S3      DynamoDB    SQS        SNS       Lambda
                                  │           │
                                  │           ▼
                                  │     billing-queue
                                  ▼
                                Consumer Spring
                                (long polling)
```

Toutes les ressources créées :

- **IAM** : `utopios-shop-policy` (user) + `utopios-lambda-role`
- **S3** : `utopios-shop-images-*` + `utopios-shop-thumbs-*`
- **DynamoDB** : `utopios-products` + GSI `byCategory`
- **SQS** : `utopios-orders`, `utopios-orders-dlq`, `utopios-billing-queue`
- **SNS** : `utopios-orders-created` (avec subscription vers billing-queue)
- **Lambda** : `utopios-thumbnailer`

---

## 12. Nettoyage des ressources AWS

⚠ **À FAIRE EN FIN DE FORMATION.** AWS facture en continu — même un bucket S3 vide coûte quelques centimes, mais des Lambdas et tables DynamoDB peuvent monter rapidement si elles restent en place.

### 12.1. Ordre de suppression

Suivez cet ordre pour éviter les erreurs de dépendance :

1. **Lambda** (utilise IAM)
2. **SNS subscriptions** (puis topic)
3. **SQS queues**
4. **DynamoDB table**
5. **S3 buckets** (vider d'abord !)
6. **IAM roles + policies** (en dernier)

### 12.2. Suppression en console

🖱 **Lambda** :
- Lambda → `utopios-thumbnailer` → **Actions → Delete**

🖱 **SNS** :
- SNS → `utopios-orders-created` → **Delete**
- (les subscriptions sont supprimées automatiquement)

🖱 **SQS** :
- Sélectionnez chacune des 3 queues (`utopios-orders`, `utopios-orders-dlq`, `utopios-billing-queue`)
- **Delete**

🖱 **DynamoDB** :
- DynamoDB → Tables → `utopios-products` → **Delete table**
- ⚠ Tapez `confirm` pour valider

🖱 **S3** :
- Pour chaque bucket : ouvrir → **Empty** (cocher confirmation) → **Empty**
- Puis revenir à la liste : sélectionner le bucket → **Delete** (taper le nom pour confirmer)

🖱 **IAM** :
- Roles → `utopios-lambda-role` → **Delete role**
- Policies → `utopios-shop-policy` → **Delete**
- Users → votre user → **Detach** la policy si encore attachée

### 12.3. Suppression en CLI (rapide)

💻
```bash
# Lambda
aws lambda delete-function --function-name utopios-thumbnailer

# SNS (delete-topic supprime les subscriptions)
aws sns delete-topic --topic-arn arn:aws:sns:eu-west-3:$ACCOUNT_ID:utopios-orders-created

# SQS
for q in utopios-orders utopios-orders-dlq utopios-billing-queue; do
    URL=$(aws sqs get-queue-url --queue-name $q --query QueueUrl --output text 2>/dev/null)
    [ -n "$URL" ] && aws sqs delete-queue --queue-url $URL
done

# DynamoDB
aws dynamodb delete-table --table-name utopios-products

# S3 (vider + supprimer)
for b in utopios-shop-images-<suffixe> utopios-shop-thumbs-<suffixe>; do
    aws s3 rm s3://$b --recursive
    aws s3api delete-bucket --bucket $b
done

# IAM
aws iam delete-role-policy --role-name utopios-lambda-role --policy-name utopios-lambda-s3-access
aws iam detach-role-policy --role-name utopios-lambda-role \
    --policy-arn arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole
aws iam delete-role --role-name utopios-lambda-role

# Détacher et supprimer la policy user
aws iam detach-user-policy --user-name <votre-user> \
    --policy-arn arn:aws:iam::$ACCOUNT_ID:policy/utopios-shop-policy
aws iam delete-policy --policy-arn arn:aws:iam::$ACCOUNT_ID:policy/utopios-shop-policy
```

### 12.4. Vérification

💻 Pour vérifier qu'il ne reste rien :

```bash
aws s3 ls | grep utopios
aws dynamodb list-tables --query 'TableNames' | grep utopios
aws sqs list-queues --query 'QueueUrls' | grep utopios
aws sns list-topics --query 'Topics[].TopicArn' | grep utopios
aws lambda list-functions --query 'Functions[].FunctionName' | grep utopios
aws iam list-roles --query 'Roles[].RoleName' | grep utopios
```

Tout doit retourner vide.

---

## Conclusion de la formation

Vous venez de construire **manuellement**, étape par étape, une application Spring Boot complète qui utilise cinq services AWS principaux via le SDK v2. Vous savez maintenant :

- ✅ Créer et configurer chaque ressource AWS en console **et** en CLI
- ✅ Configurer les policies IAM avec le moindre privilège
- ✅ Intégrer chaque service dans Spring via beans et services dédiés
- ✅ Gérer les patterns asynchrones (SQS, SNS, Lambda async)
- ✅ Débugger les erreurs courantes (IAM, timeouts, CORS…)
- ✅ Nettoyer proprement votre infrastructure

**Pour aller plus loin** :

- Spring Cloud AWS pour de l'auto-configuration plus poussée
- AWS CDK ou Terraform pour Infrastructure-as-Code (à la place de la console)
- API Gateway + Cognito pour exposer publiquement votre API
- CloudFront devant le bucket de thumbnails pour le CDN
- DynamoDB Streams + Lambda pour les patterns event-sourcing

Bonne continuation !

---

**Retour à l'accueil** → [README](./README.md)
