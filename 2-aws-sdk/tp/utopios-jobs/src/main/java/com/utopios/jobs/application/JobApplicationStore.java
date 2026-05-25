package com.utopios.jobs.application;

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
public class JobApplicationStore {

    private final DynamoDbTable<JobApplication> table;

    public JobApplicationStore(DynamoDbEnhancedClient enhanced,
                               @Value("${dynamodb.applications-table}") String tableName) {
        this.table = enhanced.table(tableName, TableSchema.fromBean(JobApplication.class));
    }

    public void save(JobApplication application) {
        table.putItem(application);
    }

    public Optional<JobApplication> findById(String id) {
        return Optional.ofNullable(
                table.getItem(Key.builder().partitionValue(id).build())
        );
    }

    public List<JobApplication> findByJob(String jobId) {
        return queryIndex("byJob", jobId);
    }

    public List<JobApplication> findByCandidateEmail(String email) {
        return queryIndex("byCandidateEmail", email);
    }

    private List<JobApplication> queryIndex(String indexName, String partitionValue) {
        return table.index(indexName)
                .query(QueryConditional.keyEqualTo(
                        Key.builder().partitionValue(partitionValue).build()))
                .stream()
                .flatMap(page -> page.items().stream())
                .toList();
    }
}
