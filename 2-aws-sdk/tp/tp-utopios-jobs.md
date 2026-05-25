# TP — UtopiosJobs : plateforme de candidatures emploi

**Durée estimée** : 4h
**Services AWS** : S3, DynamoDB, SQS
**Prérequis** : avoir suivi la formation AWS SDK v2 + Spring Boot (projet UtopiosShop)

---

## Contexte

Vous rejoignez l'équipe technique d'**UtopiosJobs**, une plateforme de mise en relation entre candidats et recruteurs. Le MVP doit permettre à un candidat de **déposer sa candidature** (CV + lettre de motivation) sur une offre d'emploi, et au système de **notifier le recruteur** de manière asynchrone.

L'équipe a déjà rédigé les User Stories. À vous de **concevoir et coder** la solution en utilisant AWS SDK v2 et Spring Boot.

---

## Périmètre fonctionnel

### US-01 — Catalogue d'offres d'emploi

> En tant que candidat, je veux **consulter les offres d'emploi disponibles**, filtrer par localisation, et voir le détail d'une offre.

Une offre d'emploi contient au minimum :
- un identifiant unique
- un titre du poste
- le nom de l'entreprise
- une localisation (ville)
- un type de contrat (CDI, CDD, Stage, Alternance, Freelance)
- une fourchette de salaire (min, max)
- une description du poste
- l'email du recruteur en charge
- une date de publication
- un statut (`OPEN`, `CLOSED`)

**Patterns d'accès attendus** :
- Récupérer une offre par son ID
- Lister toutes les offres d'une ville donnée

### US-02 — Dépôt de candidature

> En tant que candidat, je veux **déposer ma candidature** sur une offre, en uploadant mon CV (PDF) et ma lettre de motivation (PDF ou texte), avec mes coordonnées.

Lors du dépôt, le système doit :
- Vérifier que l'offre existe et est encore ouverte
- Stocker les fichiers (CV et lettre) de manière sécurisée
- Enregistrer une trace de la candidature (qui, quand, sur quelle offre, vers quels fichiers)
- Renvoyer immédiatement un accusé de réception au candidat avec un identifiant de candidature

**Contraintes** :
- Les fichiers ne doivent **pas être publiquement accessibles**
- Le CV est obligatoire, la lettre est optionnelle
- Si un candidat dépose deux candidatures sur la même offre, c'est autorisé (versions multiples)

### US-03 — Notification du recruteur

> En tant que recruteur, je veux être **notifié de manière asynchrone** quand un candidat dépose sa candidature, afin de ne pas bloquer l'expérience du candidat.

La notification doit être robuste : si le système d'envoi tombe momentanément, aucune notification ne doit être perdue. Une candidature qui échoue à plusieurs reprises doit être isolée pour analyse manuelle.

Le contenu de la notification (simulée, on n'envoie pas de vrai email dans ce TP) doit au moins inclure :
- l'offre concernée (titre, entreprise)
- le candidat (nom, email)
- les liens d'accès aux pièces jointes
- la date de candidature

### US-04 — Accès aux candidatures par le recruteur

> En tant que recruteur, je veux **consulter les candidatures reçues sur une offre** et accéder au CV/lettre de chaque candidat.

L'accès aux fichiers doit être **temporaire** : un lien partagé avec un recruteur ne doit pas rester valable indéfiniment.

### US-05 — Recherche par candidat

> En tant que recruteur, je veux **rechercher toutes les candidatures déposées par un candidat donné** (par son email) pour évaluer son parcours.

---

## Périmètre technique attendu

### Endpoints HTTP

À minima (vous pouvez en ajouter) :

| Méthode | URL | Description |
|---|---|---|
| `GET` | `/api/health` | Vérification de connectivité AWS (qui suis-je ?) |
| `POST` | `/api/jobs` | Créer une offre d'emploi |
| `GET` | `/api/jobs/{id}` | Récupérer une offre |
| `GET` | `/api/jobs?city=...` | Lister les offres d'une ville |
| `POST` | `/api/jobs/{id}/applications` | Déposer une candidature (multipart) |
| `GET` | `/api/jobs/{id}/applications` | Lister les candidatures d'une offre |
| `GET` | `/api/applications/{id}` | Détail d'une candidature avec liens fichiers temporaires |
| `GET` | `/api/applications?email=...` | Candidatures d'un candidat |

### Stack imposée

- **Java 21**
- **Spring Boot 3.3.x**
- **AWS SDK v2** (BOM, dépendances modulaires)
- **Maven**
- Région AWS : `eu-west-3`

### Ressources AWS à créer

À vous d'identifier précisément ce dont vous avez besoin, mais a minima :
- Du stockage objet pour les fichiers
- Une base de données rapide pour les offres et candidatures
- Un mécanisme de file d'attente pour les notifications

Toutes les ressources doivent être nommées avec le préfixe `utopios-jobs-` pour faciliter le nettoyage final.

### Sécurité IAM

Vous devez créer une **policy IAM dédiée** au projet, attachée à votre user de formation, qui couvre uniquement les permissions nécessaires sur les ressources créées (principe du moindre privilège — pas de `AdministratorAccess`).

### Robustesse

- Les credentials AWS ne doivent **jamais** apparaître dans le code source
- Les configurations sensibles (noms de ressources) doivent être paramétrables par variables d'environnement
- Un échec de traitement de notification ne doit pas perdre le message
- L'application doit logger proprement les opérations métier importantes

---

## Livrables attendus

À la fin du TP, vous devez fournir :

1. **Le code source Maven** structuré, avec un `README.md` qui explique comment lancer le projet
2. **Une commande de test** (curl ou httpie) pour chaque endpoint
3. **La liste des ressources AWS** créées avec leur configuration (région, paramètres clés)
4. **La policy IAM** utilisée (fichier JSON)
5. **Une démonstration fonctionnelle** : créer une offre, déposer 2 candidatures dessus, vérifier la notification dans la file, récupérer la liste des candidatures avec les liens temporaires

---

## Critères d'évaluation

| Critère | Pondération |
|---|---|
| **Fonctionnel** — toutes les User Stories sont couvertes et démontrées | 30% |
| **Architecture Spring** — séparation propre config / domain / repository / service / controller | 20% |
| **Maîtrise du SDK** — usage correct des builders, beans, injection, gestion d'erreurs | 20% |
| **Sécurité** — credentials hors du code, policy IAM minimale, fichiers non publics | 15% |
| **Robustesse** — gestion d'erreurs, DLQ pour les messages empoisonnés, logs utiles | 10% |
| **Qualité du code** — lisibilité, nommage, commentaires utiles (pas excessifs) | 5% |

---

## Points d'attention

⚠ **Avant de commencer** : prenez 15-20 minutes pour **dessiner sur papier** l'architecture cible (composants AWS, flux entre eux, modèle de données). Cette étape de conception vaut largement le temps qu'elle prend.

⚠ **Nettoyage** : à la fin du TP, **supprimez toutes les ressources AWS créées** pour éviter la facturation. Préparez un mémo de nettoyage en même temps que vous créez les ressources.

⚠ **Pas de copier-coller aveugle depuis UtopiosShop** : le contexte est différent, les contraintes ne sont pas les mêmes. Adaptez les patterns plutôt que de répliquer le code.

---

## Pour aller plus loin (optionnel)

Si vous terminez en avance :

- Ajoutez un endpoint qui permet de **fermer une offre** (`status: CLOSED`) et qui empêche les candidatures sur les offres fermées
- Implémentez un **soft-delete** des candidatures (champ `deleted: true`) plutôt qu'une vraie suppression
- Ajoutez de la **validation Bean Validation** sur les payloads d'entrée (email valide, salaire min < max, etc.)
- Écrivez un **consumer SQS distinct** qui simule l'envoi d'email (log structuré) et qui acquitte correctement les messages
- Ajoutez des **tags AWS** (`Project=utopios-jobs`, `Environment=formation`) sur chaque ressource créée

Bon courage !
