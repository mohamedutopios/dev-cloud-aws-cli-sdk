# AWS CLI — Démos et TPs guidés

Compagnon du support `aws-cli-intro.html`. Six TPs progressifs, ~1h au total, à dérouler en autonomie ou en classe.

## Prérequis

- AWS CLI v2 installée (`aws --version` retourne `2.x.y`)
- Un compte AWS avec credentials valides
- Un terminal Bash/Zsh (Linux/macOS) ou PowerShell/Git Bash (Windows)
- `jq` installé (recommandé) : `brew install jq` ou `apt install jq`

## Conventions

- 💻 = commande à taper
- ✅ = sortie attendue / critère de réussite
- ⚠ = piège possible
- 💡 = explication / astuce

Toutes les commandes utilisent la région **`eu-west-3`** (Paris). Adaptez si nécessaire.

---

## TP 1 — Installation et premier appel (10 min)

**Objectif** : valider que la CLI est correctement installée et configurée.

### 1.1. Vérifier la version

💻
```bash
aws --version
```

✅ Doit afficher quelque chose comme :
```
aws-cli/2.15.20 Python/3.11.8 Linux/6.5.0 source/x86_64.ubuntu.22
```

⚠ Si vous voyez `aws-cli/1.x` : c'est l'ancienne version. Désinstallez-la et installez la v2.

### 1.2. Configurer un profil de formation

Plutôt que de polluer le profil `[default]`, créez un profil dédié.

💻
```bash
aws configure --profile formation
```

Renseignez :
- AWS Access Key ID : `<la vôtre>`
- AWS Secret Access Key : `<la vôtre>`
- Default region name : `eu-west-3`
- Default output format : `json`

### 1.3. Inspecter les fichiers générés

💻
```bash
cat ~/.aws/credentials
cat ~/.aws/config
```

✅ Vous devez voir le profil `[formation]` (et éventuellement `[default]` si vous en aviez un).

### 1.4. Premier appel : qui suis-je ?

💻
```bash
aws sts get-caller-identity --profile formation
```

✅ Sortie JSON avec `UserId`, `Account` (12 chiffres) et `Arn`.

### 1.5. Exporter le profil pour le reste du TP

💻
```bash
export AWS_PROFILE=formation
aws sts get-caller-identity
```

💡 Plus besoin de `--profile formation` à chaque commande tant que la variable est exportée.

---

## TP 2 — Formats de sortie et JMESPath (10 min)

**Objectif** : maîtriser les 4 formats de sortie et l'extraction par `--query`.

### 2.1. Comparer les formats

💻
```bash
aws sts get-caller-identity --output json
aws sts get-caller-identity --output yaml
aws sts get-caller-identity --output table
aws sts get-caller-identity --output text
```

✅ Le même contenu, présenté de 4 façons différentes. Notez que `text` aligne les champs avec des tabulations.

### 2.2. Extraire un seul champ avec `--query`

💻
```bash
aws sts get-caller-identity --query 'Account'
aws sts get-caller-identity --query 'Account' --output text
```

✅ La première commande renvoie `"123456789012"` (avec guillemets JSON), la seconde renvoie `123456789012` (sans guillemets — parfait pour scripter).

### 2.3. Stocker dans une variable

💻
```bash
ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
echo "Mon compte : $ACCOUNT_ID"
```

✅ Variable utilisable dans la suite du TP.

### 2.4. Extraction multi-champs

💻
```bash
aws sts get-caller-identity --query '[Account, UserId, Arn]'
aws sts get-caller-identity --query '{compte: Account, identifiant: UserId}'
```

✅ La première forme renvoie un tableau, la seconde un objet renommé. **Pratique pour transformer la sortie.**

### 2.5. Lister les régions

💻
```bash
aws ec2 describe-regions --query 'Regions[].RegionName' --output text
```

✅ Une trentaine de codes de régions séparés par des tabulations.

💻 Variante : ne garder que les régions européennes :
```bash
aws ec2 describe-regions \
    --query 'Regions[?starts_with(RegionName, `eu-`)].RegionName' \
    --output text
```

✅ Quelque chose comme : `eu-central-1   eu-north-1   eu-south-1   eu-west-1   eu-west-2   eu-west-3` (la liste évolue selon les régions disponibles).

---

## TP 3 — S3 : créer, uploader, lister, nettoyer (15 min)

**Objectif** : maîtriser le cycle de vie complet d'un bucket S3 en CLI.

### 3.1. Créer un bucket avec suffixe unique

💻
```bash
SUFFIX=$(date +%s)
BUCKET="cli-formation-$SUFFIX"

aws s3api create-bucket \
    --bucket "$BUCKET" \
    --region eu-west-3 \
    --create-bucket-configuration LocationConstraint=eu-west-3
```

✅ Renvoie `{"Location": "http://cli-formation-...amazonaws.com/"}`.

⚠ **Pourquoi `--create-bucket-configuration` ?** Toutes les régions sauf `us-east-1` exigent cette option pour la création d'un bucket via API.

### 3.2. Vérifier dans la liste

💻
```bash
aws s3 ls
aws s3 ls | grep "$BUCKET"
```

✅ Votre bucket apparaît avec sa date de création.

### 3.3. Activer le versioning

💻
```bash
aws s3api put-bucket-versioning \
    --bucket "$BUCKET" \
    --versioning-configuration Status=Enabled

aws s3api get-bucket-versioning --bucket "$BUCKET"
```

✅ La seconde commande retourne `{"Status": "Enabled"}`.

### 3.4. Uploader des fichiers

💻
```bash
echo "Contenu test 1" > /tmp/test1.txt
echo "Contenu test 2" > /tmp/test2.txt

# Upload simple
aws s3 cp /tmp/test1.txt "s3://$BUCKET/dossier/test1.txt"

# Upload récursif avec sync
mkdir -p /tmp/cli-sync
echo "Fichier A" > /tmp/cli-sync/a.txt
echo "Fichier B" > /tmp/cli-sync/b.txt
aws s3 sync /tmp/cli-sync "s3://$BUCKET/synchro/"
```

✅ Trois fichiers uploadés. La commande `sync` est idempotente : relancez-la, rien ne se passera.

### 3.5. Lister le contenu

💻
```bash
# Listing simple
aws s3 ls "s3://$BUCKET" --recursive

# Avec taille humaine et total
aws s3 ls "s3://$BUCKET" --recursive --human-readable --summarize
```

✅ Vous voyez vos 3 fichiers, leurs tailles, et un récapitulatif en bas.

### 3.6. Télécharger un objet

💻
```bash
aws s3 cp "s3://$BUCKET/dossier/test1.txt" /tmp/downloaded.txt
cat /tmp/downloaded.txt
```

✅ Affiche `Contenu test 1`.

### 3.7. Compter les objets via `--query`

💻
```bash
aws s3api list-objects-v2 \
    --bucket "$BUCKET" \
    --query 'length(Contents[])'
```

✅ Retourne `3`.

### 3.8. Nettoyage

💻
```bash
# Vider le bucket
aws s3 rm "s3://$BUCKET" --recursive

# Supprimer les versions (à cause du versioning activé)
aws s3api delete-objects --bucket "$BUCKET" --delete "$(
    aws s3api list-object-versions \
        --bucket "$BUCKET" \
        --query '{Objects: Versions[].{Key:Key,VersionId:VersionId}}' \
        --output json
)" 2>/dev/null || true

# Supprimer le bucket
aws s3api delete-bucket --bucket "$BUCKET"
```

✅ Bucket disparu de `aws s3 ls`.

💡 **Astuce** : sans versioning, un simple `aws s3 rb "s3://$BUCKET" --force` suffit. Avec versioning, il faut supprimer les versions d'abord — d'où la commande plus complexe.

---

## TP 4 — Filtres et `--query` avancés (10 min)

**Objectif** : exploiter pleinement JMESPath pour extraire des informations précises.

### 4.1. Lister les régions activées sur votre compte

💻
```bash
aws ec2 describe-regions --query 'Regions[].[RegionName, OptInStatus]' --output table
```

✅ Tableau avec deux colonnes.

### 4.2. Compter les éléments

💻
```bash
aws ec2 describe-regions --query 'length(Regions[])'
```

✅ Retourne un nombre (typiquement entre 17 et 35 selon les régions actives).

### 4.3. Trier

💻
```bash
aws ec2 describe-regions \
    --query 'sort_by(Regions, &RegionName)[].RegionName' \
    --output text
```

✅ Liste alphabétique des régions.

### 4.4. Filtrer par condition

💻
```bash
# Régions américaines uniquement
aws ec2 describe-regions \
    --query 'Regions[?starts_with(RegionName, `us-`)].RegionName'

# Régions qui contiennent "1"
aws ec2 describe-regions \
    --query 'Regions[?contains(RegionName, `1`)].RegionName'
```

### 4.5. Chaînage avec `jq` pour transformation complexe

💻
```bash
aws ec2 describe-regions --output json | jq '.Regions | length'
aws ec2 describe-regions --output json | jq '.Regions[] | select(.RegionName | startswith("eu")) | .RegionName'
```

💡 **Quand préférer `jq` à `--query` ?** Pour des transformations complexes (group_by, agrégations), `jq` est plus expressif. Pour des extractions simples, `--query` évite une dépendance externe.

---

## TP 5 — Scripting d'audit IAM (10 min)

**Objectif** : produire un mini-script d'audit qui liste les users IAM et leurs policies.

### 5.1. Lister les utilisateurs

💻
```bash
aws iam list-users --query 'Users[].UserName' --output text
```

✅ Liste de vos utilisateurs IAM (au moins celui que vous utilisez actuellement).

### 5.2. Pour chaque user, lister ses policies

💻
```bash
for USER in $(aws iam list-users --query 'Users[].UserName' --output text); do
    echo "=== Utilisateur : $USER ==="
    echo "  Policies managées :"
    aws iam list-attached-user-policies --user-name "$USER" \
        --query 'AttachedPolicies[].PolicyName' --output text | \
        tr '\t' '\n' | sed 's/^/    - /'
    echo ""
done
```

✅ Affichage structuré, lisible.

### 5.3. Détecter les access keys anciennes

💻
```bash
for USER in $(aws iam list-users --query 'Users[].UserName' --output text); do
    aws iam list-access-keys --user-name "$USER" \
        --query "AccessKeyMetadata[].[UserName, AccessKeyId, CreateDate]" \
        --output text
done
```

✅ Une ligne par access key avec date de création.

💡 **En production**, on transforme ce script pour détecter les clés > 90 jours et générer une alerte. Bonne pratique de rotation.

### 5.4. Sauvegarder en CSV

💻
```bash
{
  echo "User,AccessKeyId,CreateDate,Status"
  for USER in $(aws iam list-users --query 'Users[].UserName' --output text); do
    aws iam list-access-keys --user-name "$USER" \
        --query "AccessKeyMetadata[].[UserName,AccessKeyId,CreateDate,Status]" \
        --output text | tr '\t' ','
  done
} > /tmp/iam-audit.csv

cat /tmp/iam-audit.csv
```

✅ Fichier CSV exploitable dans Excel ou un script d'analyse.

---

## TP 6 — Détection d'erreurs et débogage (10 min)

**Objectif** : savoir diagnostiquer les erreurs les plus courantes.

### 6.1. Erreur de credentials

💻 Tentez avec un mauvais profil :
```bash
aws sts get-caller-identity --profile nexiste-pas
```

✅ Erreur claire : `The config profile (nexiste-pas) could not be found`.

### 6.2. Erreur de région

💻
```bash
aws s3api create-bucket --bucket test-region-erronee-$(date +%s)
```

⚠ Sans `--region` explicite et sans région par défaut, AWS rejette ou crée dans `us-east-1`.

💻 Vérifiez la région active :
```bash
aws configure get region
```

✅ Retourne `eu-west-3` si tout est correct.

### 6.3. Accès refusé (AccessDenied)

💻 Tentez une opération sans permissions (admin requis) :
```bash
aws organizations list-accounts
```

✅ Si vous n'êtes pas dans une AWS Organizations, vous obtenez `AccessDeniedException` ou `AWSOrganizationsNotInUseException`. **Lecture du message d'erreur** : c'est toujours la meilleure source de débogage.

### 6.4. Activer le mode debug

💻
```bash
aws sts get-caller-identity --debug 2>&1 | head -50
```

✅ Trace complète : signature des requêtes, URL appelée, réponse HTTP brute. **Verbeux mais essentiel** quand une commande échoue mystérieusement.

### 6.5. Dry-run sur EC2

💻
```bash
aws ec2 stop-instances --instance-ids i-fake --dry-run
```

✅ Erreur attendue : `Request would have succeeded, but DryRun flag is set`. Cela permet de **valider la syntaxe et les permissions sans effet de bord** — précieux pour tester un script.

---

## Récapitulatif

Vous avez maintenant les briques essentielles :

| Bloc | Compétence acquise |
| --- | --- |
| TP 1 | Configuration de profils + `sts:GetCallerIdentity` |
| TP 2 | Formats de sortie + extraction `--query` simple |
| TP 3 | Cycle de vie S3 complet (création → upload → suppression) |
| TP 4 | JMESPath avancé (filtres, tri, transformations) |
| TP 5 | Scripting Bash pour audit multi-ressources |
| TP 6 | Débogage et résolution d'erreurs courantes |

## Pour aller plus loin

- **Documentation officielle** : `docs.aws.amazon.com/cli`
- **JMESPath tutorial** : `jmespath.org/tutorial.html`
- **AWS CLI Builder Cards** (cheat sheets thématiques) : `aws.amazon.com/cli`
- **awscli-plugin-endpoint** pour LocalStack en local
- **AWS CloudShell** : un shell pré-configuré directement dans la console AWS, utile pour des tests rapides sans installation
