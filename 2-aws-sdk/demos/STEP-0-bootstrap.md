# STEP 0 — Bootstrap : projet Spring Boot + vérification IAM

**Durée estimée** : 45 minutes
**Services AWS** : STS (Security Token Service)

## Objectifs pédagogiques

À la fin de ce STEP, vous saurez :

- Créer un projet Spring Boot depuis IntelliJ IDEA
- Configurer le BOM AWS SDK v2 dans le `pom.xml`
- Configurer la chaîne de credentials AWS
- Déclarer votre premier client AWS comme bean Spring
- Vérifier votre identité IAM via un appel STS

À ce stade, on ne crée encore **aucune ressource AWS** — on valide juste que l'application est capable de parler à AWS avec les bons credentials.

---

## 1. Créer le projet Spring Boot dans IntelliJ

### 1.1. Nouveau projet

🖱 Dans IntelliJ IDEA :

1. **File → New → Project**
2. Dans la liste de gauche, sélectionnez **Spring Boot** (ou **Spring Initializr** selon la version)
3. Remplissez les champs :
   - **Name** : `utopios-shop`
   - **Location** : choisissez un dossier de travail
   - **Language** : Java
   - **Type** : Maven
   - **Group** : `com.utopios`
   - **Artifact** : `utopios-shop`
   - **Package name** : `com.utopios.shop`
   - **JDK** : 21
   - **Java** : 21
   - **Packaging** : Jar
4. Cliquez **Next**

### 1.2. Sélection des dépendances Spring

Dans l'écran suivant, choisissez :

- **Spring Boot version** : la dernière 3.3.x stable
- **Dependencies** (cochez) :
  - **Web** → Spring Web
  - **Ops** → Spring Boot Actuator
  - **I/O** → Validation
  - **Developer Tools** → Lombok (optionnel mais pratique)

Cliquez **Create**. IntelliJ télécharge les dépendances et ouvre le projet.

💡 **Pourquoi Actuator ?** Il expose des endpoints `/actuator/health` qui seront utiles pour valider que l'app démarre correctement.

### 1.3. Vérifier la structure

Une fois le projet créé, vous devriez voir cette arborescence :

```
utopios-shop/
├── pom.xml
└── src/
    └── main/
        ├── java/com/utopios/shop/
        │   └── UtopiosShopApplication.java
        └── resources/
            ├── application.properties
            └── ...
```

🖱 Renommez `application.properties` en `application.yml` (clic droit → Refactor → Rename). YAML est plus lisible pour la configuration que nous allons ajouter.

---

## 2. Ajouter le BOM AWS SDK v2

### 2.1. Modifier le `pom.xml`

📝 Ouvrez `pom.xml`. Ajoutez **avant** la balise `<dependencies>` un bloc `<dependencyManagement>` :

```xml
<properties>
    <java.version>21</java.version>
    <aws.sdk.version>2.28.16</aws.sdk.version>
</properties>

<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>software.amazon.awssdk</groupId>
            <artifactId>bom</artifactId>
            <version>${aws.sdk.version}</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

💡 **Pourquoi un BOM ?** Le SDK AWS publie un Bill-of-Materials qui aligne toutes les versions de tous les modules (S3, DynamoDB, SQS…). Sans ça, vous risquez d'avoir `s3` en 2.28.x mais `dynamodb` en 2.20.x, ce qui pose des problèmes de compatibilité subtils.

### 2.2. Ajouter la dépendance STS

📝 Dans le bloc `<dependencies>` existant, ajoutez :

```xml
<!-- STEP 0 : STS pour identifier l'appelant -->
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>sts</artifactId>
</dependency>
```

⚠ **Notez l'absence de `<version>`** : c'est le BOM qui la fournit. C'est exactement le bénéfice du `dependencyManagement`.

### 2.3. Recharger Maven

🖱 Dans IntelliJ, ouvrez la sidebar Maven (icône à droite ou **View → Tool Windows → Maven**) et cliquez sur l'icône **Reload** (les deux flèches circulaires). IntelliJ télécharge les nouveaux jars.

💻 En ligne de commande équivalente :

```bash
cd utopios-shop
mvn clean compile
```

Si tout passe, vous voyez `BUILD SUCCESS`.

---

## 3. Configurer les credentials AWS

L'application doit savoir avec quelles credentials parler à AWS. Trois options par ordre de préférence :

### Option A : Variables d'environnement (recommandée en dev)

💻 Dans votre terminal :

```bash
export AWS_REGION=eu-west-3
export AWS_ACCESS_KEY_ID=<votre-access-key>
export AWS_SECRET_ACCESS_KEY=<votre-secret-key>
```

⚠ Ces variables sont actives uniquement dans le terminal courant. Pour les rendre permanentes, ajoutez ces lignes à votre `~/.bashrc` ou `~/.zshrc`.

### Option B : Profil AWS CLI (alternative)

Si vous avez déjà fait `aws configure`, vos credentials sont dans `~/.aws/credentials`. Le SDK les trouvera automatiquement.

### Option C : IntelliJ Run Configuration

🖱 Pour passer les variables uniquement quand vous lancez l'app depuis IntelliJ :

1. Cliquez sur la flèche à côté du bouton vert "Run" en haut
2. **Edit Configurations…**
3. Onglet **Environment variables** → ajoutez :
   - `AWS_REGION=eu-west-3`
   - `AWS_ACCESS_KEY_ID=…`
   - `AWS_SECRET_ACCESS_KEY=…`

💡 **Pourquoi pas dans `application.yml` ?** Parce que vous risqueriez de commiter accidentellement vos clés sur Git. La règle absolue : **aucun secret AWS dans le code source, jamais**.

### Vérification CLI

Avant d'aller plus loin, validez en CLI que vos credentials marchent :

💻
```bash
aws sts get-caller-identity
```

Vous devez voir :

```json
{
    "UserId": "AIDA...",
    "Account": "123456789012",
    "Arn": "arn:aws:iam::123456789012:user/votre-user"
}
```

⚠ Si vous voyez `An error occurred (InvalidClientTokenId)`, vos clés sont mauvaises. Reprenez `aws configure`.

---

## 4. Écrire la configuration Spring

### 4.1. Le fichier `application.yml`

📝 Remplacez le contenu de `src/main/resources/application.yml` par :

```yaml
server:
  port: 8080

spring:
  application:
    name: utopios-shop

app:
  aws:
    region: ${AWS_REGION:eu-west-3}

management:
  endpoints:
    web:
      exposure:
        include: health,info
  endpoint:
    health:
      show-details: always

logging:
  level:
    com.utopios.shop: DEBUG
    software.amazon.awssdk: INFO
```

💡 La syntaxe `${AWS_REGION:eu-west-3}` signifie : "utilise la variable d'env `AWS_REGION`, sinon `eu-west-3` par défaut". C'est ce qui rend l'app portable.

### 4.2. La classe de configuration AWS

📝 Créez le package `com.utopios.shop.config` (clic droit sur `com.utopios.shop` → **New → Package**), puis dedans la classe `AwsConfig.java` :

```java
package com.utopios.shop.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sts.StsClient;

/**
 * Configuration centrale des clients AWS SDK v2.
 * Chaque service AWS aura son @Bean ici.
 */
@Configuration
public class AwsConfig {

    @Value("${app.aws.region}")
    private String region;

    @Bean
    public StsClient stsClient() {
        return StsClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
    }
}
```

**Décortiquons cette classe :**

- `@Configuration` indique à Spring que cette classe déclare des beans
- `@Value("${app.aws.region}")` injecte la valeur définie dans `application.yml`
- `@Bean` sur la méthode = "le résultat est un singleton géré par Spring"
- `DefaultCredentialsProvider.create()` = "cherche les credentials dans l'ordre standard (variables d'env, puis profil, puis IAM role)"

💡 **Pourquoi un seul `StsClient` pour toute l'app ?** Parce que les clients SDK sont **thread-safe** et coûteux à créer (handshake TLS, pool de connexions interne). On en crée un, on l'injecte partout.

---

## 5. Écrire le controller d'identité

### 5.1. Le controller `IdentityController`

📝 Créez le package `com.utopios.shop.controller`, puis dedans la classe `IdentityController.java` :

```java
package com.utopios.shop.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.model.GetCallerIdentityResponse;

import java.util.Map;

/**
 * Endpoint de diagnostic IAM.
 * Permet de vérifier que l'application parle bien à AWS
 * avec les bons credentials avant d'utiliser d'autres services.
 */
@RestController
@RequestMapping("/api")
public class IdentityController {

    private final StsClient sts;

    public IdentityController(StsClient sts) {
        this.sts = sts;
    }

    @GetMapping("/whoami")
    public Map<String, String> whoami() {
        GetCallerIdentityResponse id = sts.getCallerIdentity();
        return Map.of(
                "account", id.account(),
                "userId", id.userId(),
                "arn", id.arn()
        );
    }
}
```

**Points à comprendre :**

- `@RestController` = ce controller renvoie du JSON directement (pas de template HTML)
- `@RequestMapping("/api")` = tous les endpoints sont préfixés par `/api`
- L'injection se fait par **constructeur** (recommandé depuis Spring 4.3, plus de `@Autowired` nécessaire)
- `sts.getCallerIdentity()` appelle l'API STS et renvoie un objet typé `GetCallerIdentityResponse`

💡 STS, c'est le service "qui parle à AWS en ce moment ?". L'appel `GetCallerIdentity` est le seul appel AWS qui ne nécessite **aucune permission IAM** — il fonctionne toujours, donc parfait pour tester la connectivité.

---

## 6. Démarrer et tester

### 6.1. Démarrer l'application

🖱 Dans IntelliJ, ouvrez `UtopiosShopApplication.java` et cliquez sur la flèche verte à côté de la méthode `main`. **Run 'UtopiosShopApplication'**.

💻 Équivalent en ligne de commande :

```bash
mvn spring-boot:run
```

Dans les logs, cherchez :

```
Started UtopiosShopApplication in 2.345 seconds
Tomcat started on port 8080
```

### 6.2. Vérifier l'endpoint santé

💻 Dans un autre terminal :

```bash
curl http://localhost:8080/actuator/health
```

Réponse attendue :

```json
{"status":"UP"}
```

### 6.3. Vérifier l'identité IAM

💻
```bash
curl http://localhost:8080/api/whoami
```

Réponse attendue :

```json
{
  "account": "123456789012",
  "userId": "AIDA...",
  "arn": "arn:aws:iam::123456789012:user/votre-user"
}
```

🎉 **Si vous voyez ça, votre application parle correctement à AWS.** Vous avez la base sur laquelle on va construire tous les autres STEPs.

---

## 7. Préparer la policy IAM pour la suite

À chaque STEP, votre IAM user aura besoin de plus de permissions. Plutôt que d'attacher `AdministratorAccess` (mauvaise pratique), on va construire une policy précise au fur et à mesure.

### 7.1. Créer la policy de base (console)

🖱 Dans la console AWS :

1. **IAM → Policies → Create policy**
2. Onglet **JSON**, collez :

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "IdentifyCaller",
      "Effect": "Allow",
      "Action": [
        "sts:GetCallerIdentity"
      ],
      "Resource": "*"
    }
  ]
}
```

3. **Next** → nom : `utopios-shop-policy`, description : `Policy pour la formation UtopiosShop`
4. **Create policy**

### 7.2. Attacher la policy à votre user (console)

🖱
1. **IAM → Users → <votre-user>**
2. Onglet **Permissions → Add permissions → Attach policies directly**
3. Cherchez `utopios-shop-policy`, cochez-la
4. **Next → Add permissions**

### 7.3. Équivalent CLI

💻
```bash
# Sauvegarder la policy dans un fichier
cat > policy.json <<'EOF'
{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "IdentifyCaller",
    "Effect": "Allow",
    "Action": ["sts:GetCallerIdentity"],
    "Resource": "*"
  }]
}
EOF

# Créer la policy
aws iam create-policy \
    --policy-name utopios-shop-policy \
    --policy-document file://policy.json

# Récupérer l'ARN dans la sortie de la commande précédente, puis :
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
aws iam attach-user-policy \
    --user-name <votre-user> \
    --policy-arn arn:aws:iam::$ACCOUNT_ID:policy/utopios-shop-policy
```

💡 **Pourquoi on fait ça maintenant ?** Parce qu'à chaque STEP, on va ajouter des permissions à cette même policy. Vous comprendrez concrètement quelles permissions chaque service AWS nécessite.

---

## 8. Erreurs fréquentes

### "Unable to load credentials from any of the providers"

**Cause** : Le SDK ne trouve aucun credential.

**Solution** :
- Vérifiez `aws sts get-caller-identity` dans le même terminal d'où vous lancez l'app
- Si vous lancez depuis IntelliJ, vérifiez les Environment variables dans la Run Configuration
- En dernier recours, redémarrez IntelliJ pour qu'il prenne en compte les variables d'env du shell

### "Region is missing"

**Cause** : `AWS_REGION` n'est pas définie et le SDK ne sait pas dans quelle région appeler.

**Solution** :
```bash
export AWS_REGION=eu-west-3
```

### "The security token included in the request is invalid"

**Cause** : Vos credentials ont expiré ou sont incorrectes.

**Solution** : Régénérez vos access keys dans IAM Console, refaites `aws configure`.

### Port 8080 déjà utilisé

**Cause** : Une autre application tourne sur 8080.

**Solution** : Modifiez `server.port: 8081` dans `application.yml`, ou tuez le processus existant :
```bash
lsof -ti:8080 | xargs kill -9
```

---

## Récapitulatif

À ce stade, vous avez :

- ✅ Un projet Spring Boot fonctionnel avec le BOM AWS SDK v2
- ✅ Une chaîne de credentials AWS qui marche
- ✅ Un bean `StsClient` injectable dans Spring
- ✅ Un endpoint `/api/whoami` qui prouve la connectivité
- ✅ Une policy IAM minimale à laquelle on ajoutera des permissions

**Vos fichiers** :

```
utopios-shop/
├── pom.xml                                                ← BOM AWS + sts
└── src/main/
    ├── java/com/utopios/shop/
    │   ├── UtopiosShopApplication.java                    ← généré par IntelliJ
    │   ├── config/AwsConfig.java                          ← 1 bean (StsClient)
    │   └── controller/IdentityController.java             ← endpoint /api/whoami
    └── resources/application.yml                           ← config Spring
```

**Vos ressources AWS** :

- Une policy `utopios-shop-policy` attachée à votre user (1 permission : `sts:GetCallerIdentity`)

---

**Prêt pour la suite ?** → [STEP 1 — Stockage d'images avec S3](./STEP-1-s3.md)
