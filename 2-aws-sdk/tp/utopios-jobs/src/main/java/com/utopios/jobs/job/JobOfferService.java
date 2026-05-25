package com.utopios.jobs.job;

import com.utopios.jobs.web.NotFoundException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class JobOfferService {

    private static final List<String> VALID_CONTRACTS = List.of(
            "CDI", "CDD", "STAGE", "ALTERNANCE", "FREELANCE"
    );

    private final JobOfferStore store;

    public JobOfferService(JobOfferStore store) {
        this.store = store;
    }

    public JobOffer create(Map<String, Object> body) {
        String contract = ((String) body.getOrDefault("contractType", "")).toUpperCase();
        if (!VALID_CONTRACTS.contains(contract)) {
            throw new IllegalArgumentException("contractType invalide : " + contract);
        }

        BigDecimal min = parseAmount(body.get("salaryMin"));
        BigDecimal max = parseAmount(body.get("salaryMax"));
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new IllegalArgumentException("salaryMin doit être ≤ salaryMax");
        }

        JobOffer offer = new JobOffer();
        offer.setId(UUID.randomUUID().toString());
        offer.setTitle(required(body, "title"));
        offer.setCompany(required(body, "company"));
        offer.setCity(required(body, "city"));
        offer.setContractType(contract);
        offer.setSalaryMin(min);
        offer.setSalaryMax(max);
        offer.setDescription((String) body.get("description"));
        offer.setRecruiterEmail(required(body, "recruiterEmail"));
        offer.setPublishedAt(Instant.now());
        offer.setStatus("OPEN");

        store.save(offer);
        return offer;
    }

    public JobOffer getRequired(String id) {
        return store.findById(id)
                .orElseThrow(() -> new NotFoundException("Offre " + id + " introuvable"));
    }

    public List<JobOffer> byCity(String city) {
        return store.findByCity(city);
    }

    private static String required(Map<String, Object> body, String field) {
        Object value = body.get(field);
        if (value == null || value.toString().isBlank()) {
            throw new IllegalArgumentException("Champ obligatoire manquant : " + field);
        }
        return value.toString();
    }

    private static BigDecimal parseAmount(Object o) {
        if (o == null) return null;
        return new BigDecimal(o.toString());
    }
}
