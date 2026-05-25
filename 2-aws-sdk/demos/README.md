# UtopiosShop — guide pas-à-pas

Construction progressive d'une application Spring Boot connectée à AWS, étape par étape, **sans aucun script d'automatisation**. À la fin, vous aurez créé manuellement toute l'infrastructure AWS et compris ce que chaque ressource fait dans l'architecture.

## Prérequis

Avant de commencer, assurez-vous d'avoir :

| Outil | Version minimale | Vérification |
| --- | --- | --- |
| Java JDK | 21 | `java -version` |
| Maven | 3.9+ | `mvn -version` |
| IntelliJ IDEA | Community 2024+ | (téléchargeable gratuitement) |
| AWS CLI v2 | 2.15+ | `aws --version` |
| curl | n'importe laquelle | `curl --version` |
| jq | 1.6+ (recommandé) | `jq --version` |

**Compte AWS** : un compte avec accès console et un IAM user pour la formation. Si vous travaillez en environnement de formation Utopios, vos identifiants vous ont été fournis. Sinon, créez un user IAM avec la policy `AdministratorAccess` (acceptable pour formation uniquement — jamais en production).

## Région AWS

Toute la formation utilise la région **`eu-west-3`** (Paris). Vérifiez en haut à droite de la console AWS que la région sélectionnée est bien Paris avant chaque manipulation. Si vous êtes dans une autre région, les ressources créées ne seront pas visibles ailleurs.

## Configuration AWS CLI

Une seule fois, avant tout :

```bash
aws configure
```

Renseignez :
- **AWS Access Key ID** : votre access key
- **AWS Secret Access Key** : votre secret
- **Default region name** : `eu-west-3`
- **Default output format** : `json`

Vérification :

```bash
aws sts get-caller-identity
```

Doit renvoyer un JSON avec votre `Account`, `UserId` et `Arn`. Si vous voyez une erreur, votre CLI n'est pas configurée correctement.

## Plan des étapes

| STEP | Sujet | Durée | Services AWS |
| --- | --- | --- | --- |
| [0](./STEP-0-bootstrap.md) | Création du projet Spring Boot + vérification IAM via STS | ~45 min | STS |
| [1](./STEP-1-s3.md) | Stockage des images produits (upload backend, presigned URL) | ~60 min | S3 |
| [2](./STEP-2-dynamodb.md) | Catalogue produits avec DynamoDB Enhanced Client | ~60 min | DynamoDB |
| [3](./STEP-3-sqs.md) | File de commandes asynchrones avec SQS | ~60 min | SQS |
| [4](./STEP-4-sns.md) | Fan-out d'événements avec SNS | ~45 min | SNS |
| [5](./STEP-5-lambda.md) | Génération de thumbnails par Lambda | ~60 min | Lambda |

Chaque STEP suit la même structure :

1. **Objectifs pédagogiques** — ce que vous aurez compris à la fin
2. **Création des ressources AWS** — d'abord en console, puis l'équivalent CLI
3. **Code Spring Boot** — fichier par fichier, avec explication
4. **Test fonctionnel** — comment vérifier que ça marche
5. **Erreurs fréquentes** — ce qui rate en général et comment débugger

## Architecture cible

À la fin de la formation, votre application aura cette architecture :

```
                            ┌─────────────────┐
                            │   UtopiosShop   │
                            │   Spring Boot   │
                            └────────┬────────┘
                                     │ AWS SDK v2
        ┌────────────┬───────────────┼───────────────┬────────────┐
        ▼            ▼               ▼               ▼            ▼
    ┌──────┐    ┌─────────┐     ┌────────┐     ┌────────┐    ┌────────┐
    │  S3  │    │DynamoDB │     │  SQS   │     │  SNS   │    │ Lambda │
    └──────┘    └─────────┘     └────────┘     └────────┘    └────────┘
    images       products         orders        events       thumbnailer
```

## Conventions

Dans ce guide :
- 🖱 = action dans la console AWS
- 💻 = commande à taper dans un terminal
- 📝 = fichier à créer ou modifier
- ⚠ = piège à éviter
- 💡 = astuce ou point de compréhension

Les valeurs entre `<crochets>` sont à remplacer par vos propres valeurs (par exemple `<votre-suffixe>` ou `<account-id>`).

## Nettoyage en fin de formation

À la toute fin (après le STEP 5), reportez-vous à la section "Nettoyage" du dernier STEP. AWS facture en continu — ne laissez pas de ressources créées si vous ne comptez pas continuer à les utiliser.

---

**Prêt ?** → [Commencer par le STEP 0](./STEP-0-bootstrap.md)
