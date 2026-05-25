package com.utopios.shop.repository;

import com.utopios.shop.domain.Product;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

import java.util.List;
import java.util.Optional;

/**
 * Accès DynamoDB via l'Enhanced Client.
 *
 * TableSchema.fromBean(...) introspecte la classe Product via réflexion
 * et construit le mapping. Coûteux → fait une seule fois dans le constructeur.
 */
@Repository
public class ProductRepository {

    private final DynamoDbTable<Product> table;

    public ProductRepository(DynamoDbEnhancedClient enhanced,
                             @Value("${app.aws.dynamodb.table-products}") String tableName) {
        this.table = enhanced.table(tableName, TableSchema.fromBean(Product.class));
    }

    public void save(Product product) {
        table.putItem(product);
    }

    public Optional<Product> findById(String id) {
        return Optional.ofNullable(
                table.getItem(Key.builder().partitionValue(id).build())
        );
    }

    public void delete(String id) {
        table.deleteItem(Key.builder().partitionValue(id).build());
    }

    public List<Product> findByCategory(String category) {
        return table.index("byCategory")
                .query(QueryConditional.keyEqualTo(
                        Key.builder().partitionValue(category).build()))
                .stream()
                .flatMap(page -> page.items().stream())
                .toList();
    }
}
