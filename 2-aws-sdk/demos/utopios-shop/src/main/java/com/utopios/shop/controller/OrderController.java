package com.utopios.shop.controller;

import com.utopios.shop.event.OrderCreatedEvent;
import com.utopios.shop.service.OrderEventBus;
import com.utopios.shop.service.OrderQueuePublisher;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Endpoint de création de commande.
 *
 * Pattern asynchrone :
 * - Le client reçoit immédiatement un orderId + status="accepted"
 * - Le traitement réel est délégué à SQS (STEP 3) et SNS (STEP 4)
 *
 * En prod, on choisirait l'un OU l'autre. Ici on garde les deux
 * pour bien illustrer la différence pédagogiquement.
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderQueuePublisher queuePublisher;
    private final OrderEventBus eventBus;

    public OrderController(OrderQueuePublisher queuePublisher, OrderEventBus eventBus) {
        this.queuePublisher = queuePublisher;
        this.eventBus = eventBus;
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> linesRaw = (List<Map<String, Object>>) body.get("lines");

        List<OrderCreatedEvent.OrderLine> lines = linesRaw.stream()
                .map(l -> new OrderCreatedEvent.OrderLine(
                        (String) l.get("productId"),
                        (Integer) l.get("quantity"),
                        new BigDecimal(l.get("unitPrice").toString())
                ))
                .toList();

        BigDecimal total = lines.stream()
                .map(l -> l.unitPrice().multiply(BigDecimal.valueOf(l.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        OrderCreatedEvent event = new OrderCreatedEvent(
                UUID.randomUUID().toString(),
                (String) body.get("customerId"),
                (String) body.get("customerEmail"),
                (String) body.getOrDefault("country", "FR"),
                lines,
                total,
                Instant.now()
        );

        // STEP 3 : publication directe SQS (traitement principal)
        queuePublisher.publish(event);

        // STEP 4 : publication SNS (fan-out vers d'autres services)
        eventBus.publishOrderCreated(event);

        return Map.of(
                "orderId", event.orderId(),
                "total", event.total(),
                "status", "accepted"
        );
    }
}
