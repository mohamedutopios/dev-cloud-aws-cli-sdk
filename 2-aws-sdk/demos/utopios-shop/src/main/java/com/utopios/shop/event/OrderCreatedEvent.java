package com.utopios.shop.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * DTO immuable d'événement métier.
 * Sérialisé en JSON par Jackson pour SQS et SNS.
 */
public record OrderCreatedEvent(
        String orderId,
        String customerId,
        String customerEmail,
        String country,
        List<OrderLine> lines,
        BigDecimal total,
        Instant createdAt
) {
    public record OrderLine(String productId, int quantity, BigDecimal unitPrice) {}
}
