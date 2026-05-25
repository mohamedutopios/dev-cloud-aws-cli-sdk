package com.utopios.jobs.job;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

import java.util.List;
import java.util.Optional;

@Component
public class JobOfferStore {

    private final DynamoDbTable<JobOffer> table;

    public JobOfferStore(DynamoDbEnhancedClient enhanced,
                         @Value("${dynamodb.jobs-table}") String tableName) {
        this.table = enhanced.table(tableName, TableSchema.fromBean(JobOffer.class));
    }

    public void save(JobOffer offer) {
        table.putItem(offer);
    }

    public Optional<JobOffer> findById(String id) {
        return Optional.ofNullable(
                table.getItem(Key.builder().partitionValue(id).build())
        );
    }

    public List<JobOffer> findByCity(String city) {
        return table.index("byCity")
                .query(QueryConditional.keyEqualTo(
                        Key.builder().partitionValue(city).build()))
                .stream()
                .flatMap(page -> page.items().stream())
                .toList();
    }
}
