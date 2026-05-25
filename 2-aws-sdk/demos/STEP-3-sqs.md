# STEP 3 — File de commandes asynchrones avec SQS

**Durée estimée** : 60 minutes
**Services AWS** : SQS
**Prérequis** : avoir terminé le [STEP 2](./STEP-2-dynamodb.md)

## Objectifs pédagogiques

À la fin de ce STEP, vous saurez :

- Créer une queue SQS standard et sa Dead Letter Queue (DLQ)
- Configurer la redrive policy
- Publier des messages JSON dans une queue
- Consommer une queue en long-polling avec `@Scheduled`
- Gérer l'idempotence et la suppression explicite (acquittement)
- Tester le comportement DLQ en simulant des échecs

---

## 1. Comprendre l'architecture cible

```
┌──────────────┐        ┌──────────────┐        ┌──────────────┐
│              │ POST   │              │  poll  │              │
│  Controller  │ ─────► │  SQS Queue   │ ─────► │   Consumer   │
│  (POST /api/ │        │   orders     │        │   Scheduled  │
│   orders)    │        │              │        │              │
└──────────────┘        └──────┬───────┘        └──────────────┘
                                │ après 5 échecs
                                ▼
                        ┌──────────────┐
                        │     DLQ      │
                        │  orders-dlq  │
                        └──────────────┘
```

**Cas d'usage métier** : un client passe commande via REST. La commande doit être :
- enregistrée immédiatement (réponse HTTP rapide)
- traitée plus tard de manière fiable (paiement, expédition, etc.)

C'est exactement le pattern que SQS résout : **découpler le temps de réponse HTTP du temps de traitement**.

---

## 2. Créer la DLQ d'abord (console AWS)

⚠ **Pourquoi la DLQ d'abord ?** Parce que la queue principale référence la DLQ dans sa redrive policy. On crée donc la queue cible avant la queue source.

### 2.1. Création de la DLQ

🖱 Dans la console AWS :

1. Ouvrez le service **Simple Queue Service (SQS)**
2. Région **Europe (Paris) eu-west-3**
3. **Create queue**
4. Remplissez :
   - **Type** : Standard
   - **Name** : `utopios-orders-dlq`
5. Section **Configuration** :
   - **Visibility timeout** : 30 seconds (peu importe pour une DLQ)
   - **Message retention period** : **14 days** (max — on veut garder les messages empoisonnés pour analyse)
   - **Delivery delay** : 0 seconds
   - **Receive message wait time** : 0 seconds
6. **Encryption** : Amazon SQS key (SSE-SQS) — par défaut
7. **Access policy** : Basic (Only the queue owner can send/receive)
8. **Dead-letter queue** : laissez désactivé (une DLQ n'a pas sa propre DLQ)
9. **Create queue**

📝 Notez l'**URL** et l'**ARN** affichés en haut. Vous en aurez besoin :
- URL : `https://sqs.eu-west-3.amazonaws.com/<account-id>/utopios-orders-dlq`
- ARN : `arn:aws:sqs:eu-west-3:<account-id>:utopios-orders-dlq`

### 2.2. Création de la queue principale

🖱 Toujours dans SQS :

1. **Create queue**
2. **Type** : Standard
3. **Name** : `utopios-orders`
4. **Configuration** :
   - **Visibility timeout** : **60 seconds**
   - **Message retention period** : 4 days (par défaut)
   - **Delivery delay** : 0
   - **Receive message wait time** : **20 seconds** (active le long polling, indispensable)
5. **Dead-letter queue** : section très importante
   - Cochez **Enabled**
   - **Choose queue** : sélectionnez `utopios-orders-dlq` dans la liste
   - **Maximum receives** : `5`
6. **Create queue**

**Explication des paramètres** :

| Paramètre | Valeur | Pourquoi |
| --- | --- | --- |
| Visibility timeout | 60s | Doit être supérieur au temps de traitement le plus long |
| Receive wait time | 20s | Active le long polling (réduit les coûts API) |
| Maximum receives | 5 | Après 5 livraisons échouées, le message passe en DLQ |

⚠ **Visibility timeout trop court** = le message est re-livré pendant que vous le traitez encore → traitement en double. Trop long = lent à retenter en cas de crash du consumer. 60s est un bon compromis pour la formation.

### 2.3. Équivalent CLI

💻
```bash
# 1. Créer la DLQ
DLQ_URL=$(aws sqs create-queue \
    --queue-name utopios-orders-dlq \
    --attributes MessageRetentionPeriod=1209600 \
    --query 'QueueUrl' --output text)

echo "DLQ URL : $DLQ_URL"

# 2. Récupérer son ARN
DLQ_ARN=$(aws sqs get-queue-attributes \
    --queue-url $DLQ_URL \
    --attribute-names QueueArn \
    --query 'Attributes.QueueArn' --output text)

# 3. Créer la queue principale avec redrive policy
REDRIVE='{"deadLetterTargetArn":"'$DLQ_ARN'","maxReceiveCount":"5"}'

ORDERS_URL=$(aws sqs create-queue \
    --queue-name utopios-orders \
    --attributes "VisibilityTimeout=60,ReceiveMessageWaitTimeSeconds=20,RedrivePolicy=$REDRIVE" \
    --query 'QueueUrl' --output text)

echo "Orders URL : $ORDERS_URL"
```

---

## 3. Étendre la policy IAM

🖱 Ajoutez ce statement dans `utopios-shop-policy` :

```json
{
  "Sid": "SQS",
  "Effect": "Allow",
  "Action": [
    "sqs:SendMessage",
    "sqs:ReceiveMessage",
    "sqs:DeleteMessage",
    "sqs:GetQueueAttributes",
    "sqs:GetQueueUrl",
    "sqs:ChangeMessageVisibility"
  ],
  "Resource": "arn:aws:sqs:*:*:utopios-*"
}
```

**Explication des actions** :
- `SendMessage` — pour le publisher
- `ReceiveMessage` — pour le consumer (long polling)
- `DeleteMessage` — acquittement après traitement réussi
- `GetQueueAttributes`, `GetQueueUrl` — diagnostic, retrieve URL si seul le nom est connu
- `ChangeMessageVisibility` — utile si un traitement prend plus longtemps que prévu

---

## 4. Ajouter SQS au projet

### 4.1. Dépendance Maven

📝 Dans `pom.xml` :

```xml
<!-- STEP 3 : SQS -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>sqs</artifactId>
</dependency>
```

🖱 Reload Maven.

### 4.2. Configuration `application.yml`

📝
```yaml
app:
  aws:
    # ...
    sqs:
      orders-queue-url: ${APP_SQS_ORDERS_URL:}
```

💻 Exportez la variable (récupérée à l'étape 2.2) :

```bash
export APP_SQS_ORDERS_URL="https://sqs.eu-west-3.amazonaws.com/<votre-account-id>/utopios-orders"
```

### 4.3. Activer Scheduled

📝 Dans `UtopiosShopApplication.java`, ajoutez l'annotation `@EnableScheduling` :

```java
package com.utopios.shop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling   // ← AJOUT
public class UtopiosShopApplication {
    public static void main(String[] args) {
        SpringApplication.run(UtopiosShopApplication.class, args);
    }
}
```

Sans ça, l'annotation `@Scheduled` qu'on utilisera plus loin reste inerte.

### 4.4. Bean SQS

📝 Dans `AwsConfig.java`, ajoutez :

```java
import software.amazon.awssdk.services.sqs.SqsClient;

@Bean
public SqsClient sqsClient() {
    return SqsClient.builder()
            .region(Region.of(region))
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();
}
```

---

## 5. Créer le DTO d'événement

📝 Créez le package `com.utopios.shop.event` et dedans `OrderCreatedEvent.java` :

```java
package com.utopios.shop.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderCreatedEvent(
        String orderId,
        String customerId,
        String customerEmail,
        String country,
        List<OrderLine> lines,
        BigDecimal total,
        Instant createdAt
) {
    public record OrderLine(String productId, int quantity, BigDecimal unitPrice) {}
}
```

💡 Pourquoi un `record` ici (alors qu'on n'a pas pu en utiliser pour `Product`) ? Parce que c'est un **DTO immuable de messaging**, pas une entité DynamoDB. Jackson gère parfaitement les records depuis Spring Boot 3.x.

---

## 6. Le Publisher SQS

📝 Créez `OrderQueuePublisher.java` dans `com.utopios.shop.service` :

```java
package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.shop.event.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

import java.util.Map;

@Service
public class OrderQueuePublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderQueuePublisher.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final String queueUrl;

    public OrderQueuePublisher(
            SqsClient sqs,
            ObjectMapper mapper,
            @Value("${app.aws.sqs.orders-queue-url}") String queueUrl) {
        this.sqs = sqs;
        this.mapper = mapper;
        this.queueUrl = queueUrl;
    }

    public void publish(OrderCreatedEvent event) {
        if (queueUrl == null || queueUrl.isBlank()) {
            log.warn("SQS queue non configurée — skip");
            return;
        }

        try {
            SendMessageResponse response = sqs.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageBody(mapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventType", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue("OrderCreated")
                                    .build(),
                            "country", MessageAttributeValue.builder()
                                    .dataType("String")
                                    .stringValue(event.country())
                                    .build()
                    ))
                    .build());

            log.info("Commande {} publiée sur SQS, messageId={}",
                    event.orderId(), response.messageId());

        } catch (Exception e) {
            log.error("Échec publication SQS pour commande {}", event.orderId(), e);
            throw new IllegalStateException("Cannot publish order to SQS", e);
        }
    }
}
```

**Décortiquons.**

### 6.1. Le body et les attributes

```java
.messageBody(mapper.writeValueAsString(event))      // ← le contenu, du JSON
.messageAttributes(Map.of("eventType", ..., ...))   // ← métadonnées typées
```

- **Body** : payload JSON pour le consumer (max 256 Ko)
- **Attributes** : paires clé/valeur typées, accessibles **sans désérialiser le body**. Très utile pour filtrer côté SNS (STEP 4) ou router rapidement.

⚠ Attribut `dataType` doit être `"String"`, `"Number"`, ou `"Binary"`. Pas de booléen ni de date typés.

### 6.2. L'`ObjectMapper` Spring

Spring Boot fournit automatiquement un bean `ObjectMapper` (Jackson). Il sait sérialiser/désérialiser nos records, gère les `Instant` ISO 8601, etc. On l'injecte simplement.

### 6.3. Le mode défensif

Le test `if (queueUrl == null || queueUrl.isBlank())` permet à l'app de démarrer même si la variable d'env n'est pas définie. Pratique pour les premiers tests locaux.

---

## 7. Le Consumer SQS

📝 Créez `OrderQueueConsumer.java` :

```java
package com.utopios.shop.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.utopios.shop.event.OrderCreatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

@Component
public class OrderQueueConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderQueueConsumer.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final String queueUrl;

    public OrderQueueConsumer(
            SqsClient sqs,
            ObjectMapper mapper,
            @Value("${app.aws.sqs.orders-queue-url}") String queueUrl) {
        this.sqs = sqs;
        this.mapper = mapper;
        this.queueUrl = queueUrl;
    }

    @Scheduled(fixedDelay = 1000)
    public void poll() {
        if (queueUrl == null || queueUrl.isBlank()) {
            return;
        }

        ReceiveMessageResponse response = sqs.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(10)
                .waitTimeSeconds(20)
                .visibilityTimeout(60)
                .messageAttributeNames("All")
                .build());

        if (response.messages().isEmpty()) {
            return;
        }

        log.info("Reçu {} message(s) de SQS", response.messages().size());

        for (Message message : response.messages()) {
            try {
                handleOrder(message);

                sqs.deleteMessage(DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build());

            } catch (Exception e) {
                log.error("Erreur traitement {} — sera redélivré", message.messageId(), e);
            }
        }
    }

    private void handleOrder(Message message) throws Exception {
        OrderCreatedEvent event = mapper.readValue(message.body(), OrderCreatedEvent.class);

        log.info("Traitement commande {} client={} total={}",
                event.orderId(), event.customerEmail(), event.total());

        // En production : appel Stripe, mise à jour stocks, envoi email, etc.
        // Pour la démo, on log juste.
    }
}
```

**Le mécanisme à comprendre.**

### 7.1. Le polling

```java
@Scheduled(fixedDelay = 1000)
public void poll() {
```

`fixedDelay = 1000` : 1 seconde **après la fin** de l'exécution précédente. Avec le long polling à 20s, on est en pratique sur des cycles de 21 secondes max — très efficient.

⚠ Différent de `fixedRate` (intervalle entre les **débuts** d'exécutions, peut se chevaucher si une itération est lente).

### 7.2. Le long polling

```java
.waitTimeSeconds(20)
```

Au lieu de demander "y a-t-il un message ?" et de revenir aussitôt si non (= `short polling`, génère beaucoup d'appels API), on demande "y a-t-il un message dans les 20 prochaines secondes ?". AWS garde la connexion ouverte jusqu'à 20s ou jusqu'à l'arrivée d'un message.

**Avantages** :
- Diminue le nombre d'appels API (et donc les coûts)
- Diminue la latence perçue (le consumer reçoit dès qu'un message arrive)

### 7.3. Le receiptHandle

```java
sqs.deleteMessage(DeleteMessageRequest.builder()
        .queueUrl(queueUrl)
        .receiptHandle(message.receiptHandle())
        .build());
```

Pour supprimer un message, on n'utilise pas son `messageId` mais son `receiptHandle`. Ce dernier est un token unique généré à chaque `Receive`. Il prouve à SQS que c'est bien le consumer qui a reçu ce message qui veut le supprimer (pas un attaquant).

### 7.4. La gestion d'erreur

```java
} catch (Exception e) {
    log.error("Erreur traitement {} — sera redélivré", message.messageId(), e);
}
```

**On ne supprime pas le message en cas d'exception.** Conséquence : après le `visibilityTimeout` (60s), il redevient visible dans la queue, et un autre consumer (ou nous-mêmes) le retentera.

C'est ce qui rend SQS robuste : un crash du consumer ne perd jamais de messages.

---

## 8. Créer le controller `OrderController`

📝
```java
package com.utopios.shop.controller;

import com.utopios.shop.event.OrderCreatedEvent;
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

    public OrderController(OrderQueuePublisher queuePublisher) {
        this.queuePublisher = queuePublisher;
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

        queuePublisher.publish(event);

        return Map.of(
                "orderId", event.orderId(),
                "total", event.total(),
                "status", "accepted"
        );
    }
}
```

💡 `status: "accepted"` (et non `"completed"`) reflète la réalité : la commande est **acceptée pour traitement**, pas encore exécutée. C'est le pattern asynchrone classique.

---

## 9. Tester

### 9.1. Redémarrer

🖱 Stop + Run. Dans les logs, vous voyez le consumer démarrer son polling toutes les ~21s.

### 9.2. Créer une commande

💻
```bash
curl -X POST http://localhost:8080/api/orders \
    -H "Content-Type: application/json" \
    -d '{
        "customerId": "c1",
        "customerEmail": "alice@test.fr",
        "country": "FR",
        "lines": [
            {"productId": "PROD-001", "quantity": 2, "unitPrice": 89.90}
        ]
    }'
```

Réponse :

```json
{
  "orderId": "f3a4...",
  "total": 179.80,
  "status": "accepted"
}
```

### 9.3. Vérifier le cycle complet dans les logs

Dans les logs Spring, vous devriez voir séquentiellement :

```
INFO  ... OrderQueuePublisher : Commande f3a4... publiée sur SQS, messageId=...
INFO  ... OrderQueueConsumer  : Reçu 1 message(s) de SQS
INFO  ... OrderQueueConsumer  : Traitement commande f3a4... client=alice@test.fr total=179.80
```

🎉 Le message a fait l'aller-retour : publié, reçu, traité, supprimé.

### 9.4. Vérifier dans la console SQS

🖱 SQS Console → `utopios-orders` → Onglet **Monitoring** :
- **Number of messages sent** : 1
- **Number of messages received** : 1
- **Number of messages deleted** : 1

(Les graphes ont quelques minutes de latence.)

---

## 10. Tester la DLQ (bonus)

C'est le moment le plus pédagogique : voir SQS reréessayer puis abandonner.

### 10.1. Provoquer un échec

📝 Modifiez temporairement `handleOrder()` :

```java
private void handleOrder(Message message) throws Exception {
    OrderCreatedEvent event = mapper.readValue(message.body(), OrderCreatedEvent.class);

    if ("XX".equals(event.country())) {
        throw new RuntimeException("Simulation d'erreur métier");
    }

    log.info("Traitement commande {} ...", event.orderId());
}
```

🖱 Redémarrez l'app.

### 10.2. Envoyer une commande qui va échouer

💻
```bash
curl -X POST http://localhost:8080/api/orders \
    -H "Content-Type: application/json" \
    -d '{
        "customerId": "c1",
        "customerEmail": "alice@test.fr",
        "country": "XX",
        "lines": [{"productId": "PROD-001", "quantity": 1, "unitPrice": 50.00}]
    }'
```

### 10.3. Observer le comportement

Dans les logs Spring, vous allez voir l'erreur **se répéter** toutes les ~60-90 secondes (cycle de visibility timeout + retraitement) :

```
ERROR ... Erreur traitement ... — sera redélivré
ERROR ... Erreur traitement ... — sera redélivré
... (5 fois au total)
```

🖱 Pendant ce temps, dans la console SQS, regardez :
- **utopios-orders** : "Messages in flight" augmente pendant le visibility timeout, puis le message redevient visible
- Après 5 échecs (~5-7 minutes au total), le message disparaît de `utopios-orders`
- Et apparaît dans **utopios-orders-dlq** : "Messages available" passe à 1

### 10.4. Inspecter le message dans la DLQ

🖱 Cliquez sur `utopios-orders-dlq` → **Send and receive messages** → **Poll for messages**.

Vous voyez le message empoisonné avec son body original, le `ApproximateReceiveCount=5` dans les attributs système, et le `messageId` qui permet de tracer.

📝 N'oubliez pas de revenir au code original (sans le `throw`) après le test.

---

## 11. Erreurs fréquentes

### Le consumer ne reçoit jamais rien

**Diagnostic** :
```bash
aws sqs get-queue-attributes \
    --queue-url $APP_SQS_ORDERS_URL \
    --attribute-names All
```
Regardez `ApproximateNumberOfMessages`. S'il est à 0 mais que vous avez publié, vérifiez que vous publiez sur la bonne URL.

### "The address is not valid for this endpoint"

**Cause** : URL de queue mauvaise, souvent une faute de région.

**Solution** : copiez l'URL exacte depuis la console SQS.

### Le message va en DLQ alors que tout fonctionne

**Cause** typique : visibility timeout trop court (ex. 5s) avec un traitement qui prend 10s.

**Solution** : augmenter le visibility timeout. Comme règle : `visibility_timeout >= 3 × temps_traitement_moyen`.

### "AccessDenied" sur SendMessage

**Cause** : policy IAM oublie `sqs:SendMessage`.

**Solution** : revoir la section 3.

---

## Récapitulatif

À ce stade :

- ✅ Queue SQS `utopios-orders` + DLQ `utopios-orders-dlq`
- ✅ Redrive policy : 5 échecs → DLQ
- ✅ Policy IAM étendue à SQS
- ✅ Publisher (sérialise un événement en JSON, envoie sur SQS)
- ✅ Consumer (long polling, traitement, acquittement explicite)
- ✅ Test de la DLQ vérifié

**Nouveaux fichiers** :

```
utopios-shop/
└── src/main/java/com/utopios/shop/
    ├── UtopiosShopApplication.java               ← + @EnableScheduling
    ├── config/AwsConfig.java                     ← + bean SqsClient
    ├── event/OrderCreatedEvent.java              ← NOUVEAU (record)
    ├── service/
    │   ├── OrderQueuePublisher.java              ← NOUVEAU
    │   └── OrderQueueConsumer.java               ← NOUVEAU
    └── controller/OrderController.java           ← NOUVEAU
```

**Nouvelles ressources AWS** :

- Queue SQS `utopios-orders` (long polling 20s, visibility 60s, redrive vers DLQ après 5 échecs)
- Queue DLQ `utopios-orders-dlq` (rétention 14j)

---

**Prêt pour la suite ?** → [STEP 4 — Fan-out d'événements avec SNS](./STEP-4-sns.md)
