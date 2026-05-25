# STEP 4 — Fan-out d'événements avec SNS

**Durée estimée** : 45 minutes
**Services AWS** : SNS, SQS
**Prérequis** : avoir terminé le [STEP 3](./STEP-3-sqs.md)

## Objectifs pédagogiques

À la fin de ce STEP, vous saurez :

- Créer un topic SNS et l'abonner à plusieurs queues SQS
- Configurer la policy SQS pour qu'elle accepte les messages de SNS
- Comprendre la différence "SQS direct" vs "SNS → SQS"
- Utiliser une **filter policy** pour router conditionnellement
- Publier un événement avec attributs typés

---

## 1. Comprendre le pattern fan-out

Au STEP 3, on avait :

```
Controller → SQS orders → Consumer
```

Maintenant on veut **plusieurs** consumers indépendants pour le même événement :

```
                            ┌── SQS billing-queue  → service paiement
Controller → SNS Topic ─────┼── SQS analytics-queue → BI / data warehouse
                            └── SQS email-queue    → notifications client
```

Chaque queue reçoit sa **propre copie** du message. Si l'un des consumers crash, les autres continuent. Si on en ajoute un nouveau (notifications mobiles par exemple), aucun code à changer côté Controller.

**Vs SQS direct** :
- SQS direct = 1 producteur ↔ 1 type de consommateur (concurrents sur la même queue)
- SNS = 1 producteur ↔ N consommateurs indépendants

---

## 2. Créer le topic SNS

### 2.1. Console

🖱
1. Ouvrez le service **Simple Notification Service (SNS)**
2. Région **eu-west-3**
3. Menu gauche → **Topics → Create topic**
4. **Type** : **Standard** (FIFO existe aussi mais on n'en a pas besoin)
5. **Name** : `utopios-orders-created`
6. **Display name** : (optionnel) `Utopios Orders Events`
7. Les autres options : laissez les valeurs par défaut
8. **Create topic**

📝 Notez l'**ARN** affiché : `arn:aws:sns:eu-west-3:<account-id>:utopios-orders-created`.

### 2.2. CLI

💻
```bash
TOPIC_ARN=$(aws sns create-topic \
    --name utopios-orders-created \
    --query 'TopicArn' --output text)

echo "Topic ARN : $TOPIC_ARN"
```

---

## 3. Créer la queue d'abonnement billing

Au STEP 3, on avait la queue `utopios-orders` qu'on lisait depuis l'application Spring elle-même. Maintenant on va en créer une **autre**, dédiée à un service hypothétique de paiement (qu'on simule).

🖱
1. SQS → **Create queue**
2. **Standard**
3. **Name** : `utopios-billing-queue`
4. **Visibility timeout** : 60s, **Receive wait time** : 20s (idem STEP 3)
5. **Dead-letter queue** : laissez désactivé pour cette démo (en prod : toujours en mettre une)
6. **Create queue**

📝 Notez son **ARN** : `arn:aws:sqs:eu-west-3:<account-id>:utopios-billing-queue`.

💻 Équivalent CLI :

```bash
BILLING_URL=$(aws sqs create-queue \
    --queue-name utopios-billing-queue \
    --attributes "VisibilityTimeout=60,ReceiveMessageWaitTimeSeconds=20" \
    --query 'QueueUrl' --output text)

BILLING_ARN=$(aws sqs get-queue-attributes \
    --queue-url $BILLING_URL \
    --attribute-names QueueArn \
    --query 'Attributes.QueueArn' --output text)
```

---

## 4. Autoriser SNS à écrire dans SQS

⚠ **Point souvent oublié** : par défaut, SQS refuse les messages qui ne viennent pas du propriétaire de la queue. Il faut donc explicitement autoriser le topic SNS.

### 4.1. Via la console SQS

🖱
1. Ouvrez la queue `utopios-billing-queue`
2. Onglet **Access policy**
3. **Edit** → remplacez le contenu par :

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "AllowSNSPublish",
      "Effect": "Allow",
      "Principal": { "Service": "sns.amazonaws.com" },
      "Action": "sqs:SendMessage",
      "Resource": "arn:aws:sqs:eu-west-3:<votre-account-id>:utopios-billing-queue",
      "Condition": {
        "ArnEquals": {
          "aws:SourceArn": "arn:aws:sns:eu-west-3:<votre-account-id>:utopios-orders-created"
        }
      }
    }
  ]
}
```

⚠ Remplacez bien `<votre-account-id>` par votre ID de compte (les 12 chiffres). Si vous ne le connaissez pas : `aws sts get-caller-identity --query Account --output text`.

4. **Save**

**Décortiquons** :
- `Principal: Service: sns.amazonaws.com` — c'est SNS qui parle
- `Action: sqs:SendMessage` — uniquement publier, pas lire
- `Condition: aws:SourceArn` — uniquement depuis NOTRE topic (sécurité : sans ça, n'importe quel topic SNS dans n'importe quel compte pourrait nous spammer)

### 4.2. Via la CLI

💻
```bash
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

POLICY=$(cat <<EOF
{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "AllowSNSPublish",
    "Effect": "Allow",
    "Principal": { "Service": "sns.amazonaws.com" },
    "Action": "sqs:SendMessage",
    "Resource": "$BILLING_ARN",
    "Condition": { "ArnEquals": { "aws:SourceArn": "$TOPIC_ARN" } }
  }]
}
EOF
)

aws sqs set-queue-attributes \
    --queue-url $BILLING_URL \
    --attributes "Policy=$POLICY"
```

---

## 5. Créer la subscription SNS → SQS

### 5.1. Via la console SNS

🖱
1. Ouvrez le topic `utopios-orders-created`
2. Onglet **Subscriptions → Create subscription**
3. **Protocol** : **Amazon SQS**
4. **Endpoint** : sélectionnez `utopios-billing-queue` dans la liste déroulante
5. **Enable raw message delivery** : ⚠ **NE COCHEZ PAS POUR L'INSTANT**
   - Si vous le cochez : le body SQS = le body SNS exact (texte brut)
   - Si vous laissez décoché : le body SQS = un JSON SNS qui enveloppe votre message dans un champ `Message`
   - Pour la formation, on garde le mode "enveloppé" pour qu'on voie ce que SNS ajoute
6. **Create subscription**

💻 Équivalent CLI :

```bash
aws sns subscribe \
    --topic-arn $TOPIC_ARN \
    --protocol sqs \
    --notification-endpoint $BILLING_ARN
```

---

## 6. Étendre la policy IAM

🖱 Dans `utopios-shop-policy`, ajoutez le statement SNS :

```json
{
  "Sid": "SNS",
  "Effect": "Allow",
  "Action": [
    "sns:Publish",
    "sns:GetTopicAttributes"
  ],
  "Resource": "arn:aws:sns:*:*:utopios-*"
}
```

---

## 7. Ajouter SNS au projet Spring

### 7.1. Dépendance Maven

📝 Dans `pom.xml` :

```xml
<!-- STEP 4 : SNS -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>sns</artifactId>
</dependency>
```

🖱 Reload Maven.

### 7.2. Configuration

📝 Dans `application.yml` :

```yaml
app:
  aws:
    # ...
    sns:
      orders-topic-arn: ${APP_SNS_ORDERS_TOPIC:}
```

💻
```bash
export APP_SNS_ORDERS_TOPIC="arn:aws:sns:eu-west-3:<account-id>:utopios-orders-created"
```

### 7.3. Bean SNS

📝 Dans `AwsConfig.java` :

```java
import software.amazon.awssdk.services.sns.SnsClient;

@Bean
public SnsClient snsClient() {
    return SnsClient.builder()
            .region(Region.of(region))
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();
}
```

---

## 8. Le bus d'événements SNS

📝 Créez `OrderEventBus.java` dans `com.utopios.shop.service` :

```java
package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.shop.event.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;

import java.util.Map;

@Service
public class OrderEventBus {

    private static final Logger log = LoggerFactory.getLogger(OrderEventBus.class);

    private final SnsClient sns;
    private final ObjectMapper mapper;
    private final String topicArn;

    public OrderEventBus(
            SnsClient sns,
            ObjectMapper mapper,
            @Value("${app.aws.sns.orders-topic-arn}") String topicArn) {
        this.sns = sns;
        this.mapper = mapper;
        this.topicArn = topicArn;
    }

    public void publishOrderCreated(OrderCreatedEvent event) {
        if (topicArn == null || topicArn.isBlank()) {
            log.warn("SNS topic non configuré — skip");
            return;
        }

        try {
            PublishRequest request = PublishRequest.builder()
                    .topicArn(topicArn)
                    .message(mapper.writeValueAsString(event))
                    .subject("order.created")
                    .messageAttributes(Map.of(
                            "eventType", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue("OrderCreated")
                                    .build(),
                            "country", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue(event.country())
                                    .build(),
                            "totalAmount", MessageAttributeValue.builder()
                                    .dataType("Number")
                                    .stringValue(event.total().toPlainString())
                                    .build()
                    ))
                    .build();

            PublishResponse response = sns.publish(request);
            log.info("Événement publié sur SNS, messageId={}", response.messageId());

        } catch (Exception e) {
            log.error("Échec publication SNS", e);
            throw new IllegalStateException("Cannot publish event to SNS", e);
        }
    }
}
```

**Points à noter par rapport à SQS** :

| Aspect | SQS | SNS |
| --- | --- | --- |
| Méthode | `sendMessage` | `publish` |
| Cible | `queueUrl` | `topicArn` |
| Corps | `messageBody` | `message` |
| Attributs | `messageAttributes` | `messageAttributes` (même format) |

Et SNS ajoute :
- `subject` — un sujet humain-lisible (utile pour les abonnés email)
- Plus de types d'attributs, notamment `Number` (au lieu de juste `String`/`Binary` en SQS)

---

## 9. Modifier `OrderController` pour publier sur les deux

📝 Modifiez `OrderController.java` :

```java
package com.utopios.shop.controller;

import com.utopios.shop.event.OrderCreatedEvent;
import com.utopios.shop.service.OrderEventBus;
import com.utopios.shop.service.OrderQueuePublisher;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderQueuePublisher queuePublisher;
    private final OrderEventBus eventBus;

    public OrderController(OrderQueuePublisher queuePublisher, OrderEventBus eventBus) {
        this.queuePublisher = queuePublisher;
        this.eventBus = eventBus;
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> linesRaw = (List<Map<String, Object>>) body.get("lines");

        List<OrderCreatedEvent.OrderLine> lines = linesRaw.stream()
                .map(l -> new OrderCreatedEvent.OrderLine(
                        (String) l.get("productId"),
                        (Integer) l.get("quantity"),
                        new BigDecimal(l.get("unitPrice").toString())
                ))
                .toList();

        BigDecimal total = lines.stream()
                .map(l -> l.unitPrice().multiply(BigDecimal.valueOf(l.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        OrderCreatedEvent event = new OrderCreatedEvent(
                UUID.randomUUID().toString(),
                (String) body.get("customerId"),
                (String) body.get("customerEmail"),
                (String) body.getOrDefault("country", "FR"),
                lines,
                total,
                Instant.now()
        );

        // STEP 3 : publication directe SQS (traitement principal)
        queuePublisher.publish(event);

        // STEP 4 : publication SNS (fan-out vers d'autres services)
        eventBus.publishOrderCreated(event);

        return Map.of(
                "orderId", event.orderId(),
                "total", event.total(),
                "status", "accepted"
        );
    }
}
```

💡 **Pourquoi publier sur les deux ?** En production, on choisirait l'un OU l'autre — soit tout passe par SNS (et `utopios-orders` est abonnée comme les autres), soit la queue principale reste directe et seuls les "autres" services passent par SNS. Ici on garde les deux pour bien voir la différence pédagogiquement.

---

## 10. Tester

### 10.1. Redémarrer

🖱 Stop + Run. Vous devriez voir le bean `SnsClient` créé sans erreur.

### 10.2. Créer une commande

💻
```bash
curl -X POST http://localhost:8080/api/orders \
    -H "Content-Type: application/json" \
    -d '{
        "customerId": "c42",
        "customerEmail": "alice@test.fr",
        "country": "FR",
        "lines": [{"productId": "PROD-001", "quantity": 1, "unitPrice": 89.90}]
    }'
```

### 10.3. Observer les flux

**Dans les logs Spring** :

```
INFO ... OrderQueuePublisher : Commande f3a... publiée sur SQS
INFO ... OrderEventBus       : Événement publié sur SNS
INFO ... OrderQueueConsumer  : Reçu 1 message(s) de SQS
INFO ... OrderQueueConsumer  : Traitement commande f3a...
```

**Dans la console SQS** : ouvrez `utopios-billing-queue` → **Send and receive messages → Poll for messages**.

Vous voyez le message arriver. Son body est **enveloppé par SNS** :

```json
{
  "Type" : "Notification",
  "MessageId" : "...",
  "TopicArn" : "arn:aws:sns:eu-west-3:...:utopios-orders-created",
  "Subject" : "order.created",
  "Message" : "{\"orderId\":\"f3a...\",\"customerId\":\"c42\",...}",
  "Timestamp" : "2026-05-25T...",
  "MessageAttributes" : {
    "eventType" : { "Type" : "String", "Value" : "OrderCreated" },
    "country" : { "Type" : "String", "Value" : "FR" },
    "totalAmount" : { "Type" : "Number", "Value" : "89.90" }
  }
}
```

⚠ Le **body réel** est dans le champ `Message` (chaîne JSON encodée). Pour le traiter, le consumer doit faire un double-`readValue` :

```java
JsonNode envelope = mapper.readTree(message.body());
OrderCreatedEvent event = mapper.readValue(envelope.get("Message").asText(), OrderCreatedEvent.class);
```

💡 C'est exactement pour ça que SNS propose le mode **raw message delivery** : il enlève cette enveloppe et le body SQS = le body SNS direct. C'est pratique pour des consumers qui ne connaissent rien à SNS. **À activer en production** dans la plupart des cas.

🎉 Le message a fait : Controller → SNS → SQS → visible dans la console.

---

## 11. Bonus : ajouter une filter policy

Cas réel : la queue `utopios-billing-queue` ne doit recevoir que les commandes des pays européens (FR, DE, BE…), pas celles d'autres pays.

### 11.1. Modifier la subscription en console

🖱
1. SNS → Topics → `utopios-orders-created`
2. Cliquez sur la subscription qui pointe vers `utopios-billing-queue`
3. **Edit**
4. Section **Subscription filter policy** :
   - **Filter scope** : `Message attributes`
   - **Filter policy** : collez :

```json
{
  "country": ["FR", "DE", "BE", "IT", "ES", "NL", "LU"]
}
```

5. **Save**

### 11.2. Tester

💻 Envoyez une commande avec `country: "US"` :

```bash
curl -X POST http://localhost:8080/api/orders \
    -H "Content-Type: application/json" \
    -d '{
        "customerId": "c1",
        "customerEmail": "bob@test.us",
        "country": "US",
        "lines": [{"productId":"PROD-001","quantity":1,"unitPrice":100}]
    }'
```

Dans la console SQS, vous voyez :
- `utopios-orders` (queue STEP 3, sans filter) : 1 message
- `utopios-billing-queue` (avec filter "EU") : **0 message** — il a été filtré par SNS

Renvoyez avec `country: "FR"` : les deux queues reçoivent.

💡 **Le filtrage se fait côté SNS, avant l'envoi**. Vous n'êtes pas facturé pour les messages filtrés (gain net). C'est la grande force par rapport à un filtre côté consumer.

---

## 12. Erreurs fréquentes

### Les messages arrivent dans SNS mais pas dans SQS

**Cause** : access policy SQS manquante (section 4 oubliée).

**Diagnostic** : dans la console SQS, onglet **Access policy** doit contenir l'autorisation pour SNS.

### "AuthorizationError" sur Publish

**Cause** : policy IAM oublie `sns:Publish`.

### Le filtre ne marche pas

**Cause** : les attributs n'ont pas été passés au `publish()`. Le filtre matche sur `MessageAttributes`, pas sur le body JSON.

**Solution** : vérifier que `messageAttributes(...)` est bien rempli dans `OrderEventBus`.

### Le body est entouré d'`"Type":"Notification"...`

C'est normal. C'est l'enveloppe SNS. Soit activez `raw message delivery` côté subscription, soit désérialisez en deux temps comme montré au 10.3.

---

## Récapitulatif

À ce stade :

- ✅ Topic SNS `utopios-orders-created`
- ✅ Queue `utopios-billing-queue` abonnée au topic
- ✅ Access policy SQS autorisant SNS
- ✅ Policy IAM étendue à SNS
- ✅ Bean `SnsClient` + service `OrderEventBus`
- ✅ Filter policy testée (filtrage par pays)

**Nouveaux fichiers** :

```
utopios-shop/
└── src/main/java/com/utopios/shop/
    ├── config/AwsConfig.java                     ← + bean SnsClient
    ├── service/OrderEventBus.java                ← NOUVEAU
    └── controller/OrderController.java           ← + appel eventBus
```

**Nouvelles ressources AWS** :

- Topic SNS `utopios-orders-created`
- Queue SQS `utopios-billing-queue` (abonnée au topic, filter policy EU)

---

**Prêt pour la dernière étape ?** → [STEP 5 — Lambda thumbnailer](./STEP-5-lambda.md)
