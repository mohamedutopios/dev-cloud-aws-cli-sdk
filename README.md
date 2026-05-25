# Formation AWS — CLI & SDK Java

Dépôt de formation Utopios couvrant deux thèmes complémentaires : l'utilisation de l'**AWS CLI** depuis le terminal, puis l'intégration du **SDK Java AWS v2** dans une application Spring Boot.

---

## Rappel — ce qu'on a déjà vu dans le parcours

Cette formation s'inscrit dans la suite directe des modules précédents. **Avant d'aborder l'AWS CLI et le SDK**, les apprenants doivent maîtriser les notions suivantes :

### Fondamentaux Cloud & Conteneurs
- **Applications Cloud Native** — 12-factor app, services stateless, configuration externalisée, observabilité, scalabilité horizontale
- **Kubernetes (K8s)** — pods, deployments, services, ingress, ConfigMaps, secrets, orchestration de conteneurs

### Découverte d'AWS
- **IAM** — users, groups, roles, policies, principe du moindre privilège, ARN, trust policies vs permission policies
- **Réseau AWS** — VPC, subnets publics/privés, Internet Gateway, NAT Gateway, Security Groups (SG), Network ACLs (NACL), routing tables
- **Compute AWS** — panorama des options :
  - **EC2** — instances virtuelles, AMI, types d'instances, key pairs
  - **ECS** — orchestrateur de conteneurs AWS, tasks, services, clusters
  - **ECR** (Amazon Container Registry) — registre privé d'images Docker
  - **EKS** — Kubernetes managé sur AWS
  - **Elastic Beanstalk** — plateforme PaaS pour déployer rapidement des applications

---

## Pré-requis

- Java 21, Maven 3.9+
- Un IDE (IntelliJ IDEA recommandé)
- AWS CLI v2 installée (`aws --version` retourne `2.x.y`)
- Un compte AWS avec un user IAM et ses access keys (ou un sandbox de formation Utopios)
- Région de travail : **`eu-west-3`** (Paris) pour toute la formation
- `jq` recommandé pour le scripting

---

## Parcours pédagogique

### Module 1 — AWS CLI · 1h30

> **À voir en premier — c'est un pré-requis utile pour le module SDK.** L'AWS CLI permet de créer et inspecter rapidement les ressources AWS depuis le terminal. Pendant le module SDK, on créera des buckets S3, tables DynamoDB et queues SQS en CLI **avant** d'écrire le code Java qui les utilise. Maîtriser la CLI au début, c'est gagner du temps tout au long du module 2.

| Étape | Durée | Support |
|---|---|---|
| Slides — intro AWS CLI | 1h | [`1-aws-cli/aws-cli-intro.html`](./1-aws-cli/aws-cli-intro.html) |
| TPs guidés (6 ateliers) | 30 min minimum | [`1-aws-cli/aws-cli-tps.md`](./1-aws-cli/aws-cli-tps.md) |

**Couvre** : installation multi-environnement (macOS / Linux / Windows / Docker / CloudShell / CI/CD), configuration des profils, anatomie d'une commande, formats de sortie, JMESPath, IAM/S3/EC2/DynamoDB de base, scripting bash, bonnes pratiques de sécurité.

**À la fin du module** : les apprenants savent configurer un profil, exécuter des commandes sur plusieurs services, extraire des informations précises avec `--query`, intégrer des appels AWS dans des scripts bash.

---

### Module 2 — AWS SDK v2 + Spring Boot · 3h

> **À voir en second.** Reprend les services connus du module 1 mais en les intégrant dans du code Java.

| Étape | Durée | Support |
|---|---|---|
| Slides — SDK v2 + Spring | 2h | [`2-aws-sdk/support/aws-sdk-spring.html`](./2-aws-sdk/support/aws-sdk-spring.html) |
| Support complémentaire en ligne | référence | [`2-aws-sdk/support/support-en-ligne.md`](./2-aws-sdk/support/support-en-ligne.md) |
| Démo guidée UtopiosShop | 1h (extraits en direct, suite en autonomie) | [`2-aws-sdk/demos/`](./2-aws-sdk/demos/) |

**Couvre** : qu'est-ce qu'un SDK, positionnement SDK/CLI/API/Console, BOM AWS, chaîne de credentials, beans Spring, gestion d'erreurs, paginators, et un tour complet de S3 (PutObject, presigned URLs), DynamoDB (Enhanced Client, GSI, transactions), SQS (publisher/consumer, DLQ), SNS (fan-out, filter policies), Lambda (invocation sync/async).

**Projet démo fil rouge** : `UtopiosShop` — une plateforme e-commerce qui utilise les 5 services. Le code complet est dans [`2-aws-sdk/demos/utopios-shop/`](./2-aws-sdk/demos/utopios-shop/), construit pas-à-pas via les STEP-*.md du même dossier.

**À la fin du module** : les apprenants ont vu construire de A à Z une application Spring Boot qui parle aux 5 principaux services AWS via le SDK v2.

---

### TP — UtopiosJobs · ~4h en autonomie

> **À faire après les deux modules.** Mise en pratique sur un sujet différent.

| Étape | Support |
|---|---|
| Énoncé du TP | [`2-aws-sdk/tp/tp-utopios-jobs.md`](./2-aws-sdk/tp/tp-utopios-jobs.md) |
| Corrigé (à ne pas distribuer immédiatement) | [`2-aws-sdk/tp/utopios-jobs/`](./2-aws-sdk/tp/utopios-jobs/) |

**Sujet** : `UtopiosJobs` — plateforme de candidatures emploi (offres, dépôt de CV, notification asynchrone du recruteur).

**Périmètre** : S3 + DynamoDB + SQS uniquement (sous-ensemble plus court qu'UtopiosShop).

**Différences avec la démo** : organisation du code (par feature plutôt que par couche), gestion d'erreurs centralisée, presigned URL en GET (téléchargement temporaire) plutôt qu'en PUT (upload direct).

L'énoncé dit toujours **ce qu'il faut faire**, jamais **comment**. Aux apprenants de concevoir leur architecture, de créer leurs ressources, de structurer leur code.

---

## Plan de séance recommandé

### Demi-journée

| Horaire | Activité |
|---|---|
| H+0h00 → H+1h30 | Module 1 — Slides AWS CLI + premiers TPs en autonomie |
| H+1h30 → H+1h45 | Pause |
| H+1h45 → H+4h45 | Module 2 — Slides SDK + démo UtopiosShop |
| H+4h45 → H+5h00 | Présentation du TP UtopiosJobs |
| **À la maison** | TP UtopiosJobs en autonomie (~4h) |

### Journée complète

Étendre le TP UtopiosJobs en présentiel l'après-midi, avec correction collective en fin de journée.

---

## Arborescence du dépôt

```
utopios-aws-formation/
├── README.md                              ← vous êtes ici
│
├── 1-aws-cli/                             ← MODULE 1 (1h30)
│   ├── aws-cli-intro.html                 ← 21 slides, charte Utopios bleu
│   └── aws-cli-tps.md                     ← 6 TPs guidés (installation → débogage)
│
└── 2-aws-sdk/                             ← MODULE 2 (3h)
    │
    ├── support/                           ← supports de cours
    │   ├── aws-sdk-spring.html            ← 50 slides : SDK v2 + Spring + 5 services
    │   └── support-en-ligne.md            ← référence complémentaire
    │
    ├── demos/                             ← démo UtopiosShop (guide + code)
    │   ├── README.md                      ← introduction au guide
    │   ├── STEP-0-bootstrap.md            ← projet Spring + STS
    │   ├── STEP-1-s3.md                   ← bucket, upload, presigned URLs
    │   ├── STEP-2-dynamodb.md             ← table + GSI + Enhanced Client
    │   ├── STEP-3-sqs.md                  ← queue + DLQ + long polling
    │   ├── STEP-4-sns.md                  ← topic + fan-out + filter policy
    │   ├── STEP-5-lambda.md               ← Lambda Python + invocation Java + nettoyage
    │   │
    │   └── utopios-shop/                  ← code complet de la démo
    │       ├── pom.xml                    ← BOM AWS, 5 modules SDK
    │       ├── README.md
    │       ├── src/main/java/com/utopios/shop/
    │       │   ├── UtopiosShopApplication.java
    │       │   ├── config/AwsConfig.java  ← 8 beans AWS centralisés
    │       │   ├── domain/Product.java    ← @DynamoDbBean
    │       │   ├── event/OrderCreatedEvent.java
    │       │   ├── repository/ProductRepository.java
    │       │   ├── service/               ← 5 services (S3, SQS pub/sub, SNS, Lambda)
    │       │   └── controller/            ← 3 controllers
    │       ├── src/main/resources/application.yml
    │       └── lambda/thumbnailer/        ← Python + Pillow
    │
    └── tp/                                ← TP UtopiosJobs
        ├── tp-utopios-jobs.md             ← QUOI faire, jamais COMMENT
        │
        └── utopios-jobs/                  ← projet corrigé Spring Boot
            ├── pom.xml
            ├── README.md
            ├── iam/utopios-jobs-policy.json
            └── src/main/java/com/utopios/jobs/
                ├── UtopiosJobsApplication.java
                ├── config/                ← organisation par feature
                ├── web/                     (différente de la démo,
                ├── job/                     volontairement)
                ├── application/
                ├── storage/
                └── notification/
```

---

## Conventions transverses

- **Région AWS** : `eu-west-3` (Paris) partout
- **Préfixe de nommage** des ressources : `utopios-shop-*` pour la démo, `utopios-jobs-*` pour le TP
- **Credentials AWS** : variables d'environnement ou profil CLI, **jamais en dur** dans le code
- **Policies IAM** : moindre privilège, scopées aux préfixes du module concerné
- **Stack Java** : Java 21, Spring Boot 3.3.5, AWS SDK v2 (BOM 2.28.16), Maven

---

## Comment utiliser ce dépôt

### Côté formateur

1. Cloner le dépôt sur le poste de présentation
2. Ouvrir [`1-aws-cli/aws-cli-intro.html`](./1-aws-cli/aws-cli-intro.html) dans un navigateur (plein écran F11)
3. Naviguer avec les boutons en bas ou les flèches clavier
4. Pour la démo, ouvrir les STEP-*.md de [`2-aws-sdk/demos/`](./2-aws-sdk/demos/) dans IntelliJ + un terminal AWS CLI
5. Donner aux apprenants l'énoncé du TP, **garder le projet corrigé pour soi**

### Côté apprenant

1. Suivre les slides CLI puis faire les TPs en autonomie
2. Suivre les slides SDK + la démo UtopiosShop en direct
3. Reprendre les STEP-*.md après la séance pour rejouer les manips
4. Lire l'énoncé du TP UtopiosJobs et **concevoir avant de coder**
5. Demander le corrigé au formateur uniquement après une vraie tentative

---

## Nettoyage AWS

Toutes les ressources créées pendant la formation **doivent être supprimées** en fin de session pour éviter la facturation continue. Les procédures de nettoyage sont incluses :

- Module 2 / démo : section "Nettoyage" du [STEP 5](./2-aws-sdk/demos/STEP-5-lambda.md)
- TP : section "Nettoyage AWS" du [README du corrigé](./2-aws-sdk/tp/utopios-jobs/README.md)

---

## Licence et droits

Support de formation propriétaire Utopios / MA-IT Consulting. Distribution réservée aux apprenants des sessions Utopios.
