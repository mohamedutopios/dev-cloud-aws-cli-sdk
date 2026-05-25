# UtopiosJobs — corrigé du TP

Plateforme de candidatures emploi : catalogue d'offres, dépôt de candidature (CV + lettre), notification asynchrone du recruteur.

Cette implémentation est **une** réponse possible au TP. D'autres organisations du code, d'autres conventions de clés DynamoDB, d'autres patterns SQS peuvent être tout aussi valides.

## Choix d'architecture

- **Package par feature** (`job/`, `application/`, `storage/`, `notification/`) plutôt que par couche technique. Chaque package contient sa config AWS, son ou ses stores, services, controllers.
- **Beans AWS éclatés** dans leur feature (S3 dans `storage/`, DynamoDB dans `job/` puisque les 2 features s'en partagent, SQS dans `notification/`). Seul STS et la `Region` sont centralisés dans `config/`.
- **Gestion d'erreurs centralisée** via `@RestControllerAdvice` et 2 exceptions métier (`NotFoundException`, `BusinessRuleException`).
- **Notifications via SQS uniquement** (pas de SNS — le TP ne le demande pas).
- **Pièces jointes privées** : aucun accès direct, partage uniquement via presigned URL 15 minutes.

## Ressources AWS à créer

| Service | Nom | Spécificités |
|---|---|---|
| S3 | `utopios-jobs-attachments-<suffixe>` | Versioning ON, Block Public Access ON |
| DynamoDB | `utopios-jobs-offers` | PK `id` (S) + GSI `byCity` (PK `city`) |
| DynamoDB | `utopios-jobs-applications` | PK `id` (S) + GSI `byJob` (PK `jobId`) + GSI `byCandidateEmail` (PK `candidateEmail`) |
| SQS | `utopios-jobs-notifications-dlq` | Rétention 14 jours |
| SQS | `utopios-jobs-notifications` | Visibility 60s, long polling 20s, redrive → DLQ après 5 échecs |

Toutes les ressources dans la région `eu-west-3`.

## Lancer le projet

### Prérequis
- Java 21, Maven 3.9+
- AWS CLI configurée avec un user ayant la policy `iam/utopios-jobs-policy.json` attachée

### Variables d'environnement

```bash
export AWS_REGION=eu-west-3
export UTOPIOS_JOBS_BUCKET=utopios-jobs-attachments-<votre-suffixe>
export UTOPIOS_JOBS_TABLE=utopios-jobs-offers
export UTOPIOS_JOBS_APPLICATIONS_TABLE=utopios-jobs-applications
export UTOPIOS_JOBS_QUEUE_URL=https://sqs.eu-west-3.amazonaws.com/<account-id>/utopios-jobs-notifications
```

### Build et run

```bash
mvn clean package
mvn spring-boot:run
```

## Endpoints

### Health check
```bash
curl http://localhost:8080/api/health
```

### Créer une offre
```bash
curl -X POST http://localhost:8080/api/jobs \
  -H "Content-Type: application/json" \
  -d '{
    "title": "Développeur Java Senior",
    "company": "Utopios",
    "city": "Lille",
    "contractType": "CDI",
    "salaryMin": 55000,
    "salaryMax": 70000,
    "description": "Rejoignez notre équipe Cloud Java",
    "recruiterEmail": "rh@utopios.com"
  }'
```

### Lister les offres d'une ville
```bash
curl "http://localhost:8080/api/jobs?city=Lille"
```

### Détail d'une offre
```bash
curl http://localhost:8080/api/jobs/<job-id>
```

### Déposer une candidature
```bash
curl -X POST "http://localhost:8080/api/jobs/<job-id>/applications" \
  -F "candidateName=Alice Dupont" \
  -F "candidateEmail=alice@example.com" \
  -F "candidatePhone=+33 6 12 34 56 78" \
  -F "cv=@/path/to/mon-cv.pdf" \
  -F "coverLetter=@/path/to/lettre.pdf"
```

### Détail d'une candidature (avec URLs temporaires)
```bash
curl http://localhost:8080/api/applications/<application-id>
```

Renvoie les URLs présignées valides 15 minutes pour télécharger CV et lettre.

### Lister les candidatures d'une offre
```bash
curl http://localhost:8080/api/jobs/<job-id>/applications
```

### Recherche par candidat
```bash
curl "http://localhost:8080/api/applications?email=alice@example.com"
```

## Structure du code

```
src/main/java/com/utopios/jobs/
├── UtopiosJobsApplication.java
├── config/
│   └── AwsClientsConfig.java          # Region, credentials, STS
├── web/
│   ├── HealthController.java
│   ├── ApiExceptionHandler.java       # @RestControllerAdvice
│   ├── NotFoundException.java
│   └── BusinessRuleException.java
├── job/
│   ├── DynamoDbConfig.java             # Beans DynamoDB partagés
│   ├── JobOffer.java                   # @DynamoDbBean
│   ├── JobOfferStore.java              # PK + GSI byCity
│   ├── JobOfferService.java            # Validation contractType, salaires
│   └── JobOfferController.java
├── application/
│   ├── JobApplication.java             # PK + GSI byJob + GSI byCandidateEmail
│   ├── JobApplicationStore.java
│   ├── NewApplicationRequest.java      # DTO entrant (multipart)
│   ├── ApplicationView.java            # DTO sortant avec URLs présignées
│   ├── ApplicationService.java         # Logique métier dépôt
│   └── ApplicationController.java
├── storage/
│   ├── S3Config.java                   # S3Client + S3Presigner
│   ├── AttachmentStorage.java          # store + temporaryDownloadUrl
│   └── AttachmentKind.java             # CV / COVER_LETTER
└── notification/
    ├── SqsConfig.java
    ├── RecruiterNotification.java      # Payload SQS
    ├── RecruiterNotifier.java          # Publisher
    └── NotificationConsumer.java       # @Scheduled long polling + simu email
```

## Flux complet d'une candidature

```
POST /api/jobs/{id}/applications
  ↓
ApplicationController.submit()
  ↓
ApplicationService.submit()
  ├─ JobOfferService.getRequired()        ← vérifie l'offre existe
  ├─ check status == OPEN                 ← sinon BusinessRuleException
  ├─ AttachmentStorage.store(CV)          → S3 putObject
  ├─ AttachmentStorage.store(LETTER)      → S3 putObject (si fournie)
  ├─ JobApplicationStore.save()           → DynamoDB putItem
  └─ RecruiterNotifier.notifyNewApplication()
      └─ SqsClient.sendMessage()          → SQS

(asynchrone, en parallèle)
NotificationConsumer.poll()               ← @Scheduled long polling
  ├─ receiveMessage (20s wait)
  ├─ sendEmail() simulé
  └─ deleteMessage si succès
```

## Différences notables avec UtopiosShop

| Aspect | UtopiosShop | UtopiosJobs |
|---|---|---|
| Organisation packages | Par couche (controller/, service/, repository/) | Par feature (job/, application/, storage/, notification/) |
| Beans AWS | Tous centralisés dans `AwsConfig` | Éclatés par feature |
| Gestion d'erreurs | try/catch dans controllers | `@RestControllerAdvice` global |
| Tables DynamoDB | 1 (Product) | 2 (Job + Application) |
| GSI | 1 (byCategory) | 3 (byCity, byJob, byCandidateEmail) |
| Pattern S3 | Upload + presigned PUT | Upload + presigned GET (download temporaire) |
| Services AWS utilisés | S3, DynamoDB, SQS, SNS, Lambda | S3, DynamoDB, SQS uniquement |

Les deux approches sont valides — c'est délibérément un autre style pour montrer qu'il n'y a pas une seule "bonne" architecture Spring Boot.

## Nettoyage AWS

```bash
# Vider et supprimer le bucket
aws s3 rm s3://utopios-jobs-attachments-<suffixe> --recursive
aws s3api delete-bucket --bucket utopios-jobs-attachments-<suffixe>

# Supprimer les tables
aws dynamodb delete-table --table-name utopios-jobs-offers
aws dynamodb delete-table --table-name utopios-jobs-applications

# Supprimer les queues
aws sqs delete-queue --queue-url <queue-url>
aws sqs delete-queue --queue-url <dlq-url>

# Détacher et supprimer la policy IAM
aws iam detach-user-policy --user-name <user> \
  --policy-arn arn:aws:iam::<account>:policy/utopios-jobs-policy
aws iam delete-policy --policy-arn arn:aws:iam::<account>:policy/utopios-jobs-policy
```
