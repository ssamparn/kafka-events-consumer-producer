package com.microservices.kafkaeventconsumer.health;

import com.microservices.kafkaevents.dto.ItemEvent;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.Node;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Checks Kafka cluster connectivity as part of consumer readiness.
 *
 * GET /actuator/health/readiness checks application (Kafka consumer) readiness.
 * At least one available broker yields UP.
 * Where as connection failures, timeouts, or no brokers yield DOWN, making readiness return HTTP 503.
 * The configured /actuator/health/liveness group remains independent of Kafka.
 *
 * Configure item-events.consumer.readiness-timeout-ms (default: 5000) to bound each check.
 * A shared Admin client reuses the consumer's connection and security properties and is closed on application shutdown.
 *
 * This check does not publish messages or verify topic write permissions, successful delivery, or consumer processing.
 */
@Slf4j
@Component("kafkaReadiness")
public class KafkaReadinessHealthIndicator implements HealthIndicator, DisposableBean {

    private final Admin kafkaAdmin;
    private final int timeoutMs;

    @Autowired
    public KafkaReadinessHealthIndicator(KafkaTemplate<String, ItemEvent> kafkaTemplate,
                                         @Value("${item-events.consumer.readiness-timeout-ms:5000}") int timeoutMs) {
            this(createAdmin(kafkaTemplate, timeoutMs), timeoutMs);
    }

    KafkaReadinessHealthIndicator(Admin kafkaAdmin, int timeoutMs) {
        this.kafkaAdmin = kafkaAdmin;
        this.timeoutMs = timeoutMs;
    }

    private static Admin createAdmin(KafkaTemplate<String, ItemEvent> kafkaTemplate, int timeoutMs) {
        if (timeoutMs <= 0) {
            throw new IllegalArgumentException("Kafka readiness timeout must be positive");
        }
        Map<String, Object> config = new HashMap<>(kafkaTemplate.getProducerFactory().getConfigurationProperties());
        config.keySet().retainAll(AdminClientConfig.configNames());
        config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, timeoutMs);
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, timeoutMs);
        config.put(AdminClientConfig.SOCKET_CONNECTION_SETUP_TIMEOUT_MS_CONFIG, (long) Math.min(timeoutMs, 1000));
        config.put(AdminClientConfig.SOCKET_CONNECTION_SETUP_TIMEOUT_MAX_MS_CONFIG, (long) timeoutMs);
        return Admin.create(config);
    }

    @Override
    public Health health() {
        try {
            Collection<Node> nodes = kafkaAdmin.describeCluster(new DescribeClusterOptions().timeoutMs(timeoutMs))
                    .nodes().get(timeoutMs, TimeUnit.MILLISECONDS);
            if (nodes.isEmpty()) {
                log.warn("Kafka readiness check failed: no brokers available");
                return Health.down()
                        .withDetail("reason", "No Kafka brokers available")
                        .build();
            }
            return Health.up()
                    .withDetail("brokerCount", nodes.size())
                    .build();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Kafka readiness check interrupted", ex);
            return Health.down(ex).build();
        } catch (ExecutionException | TimeoutException | KafkaException ex) {
            log.warn("Kafka readiness check failed", ex);
            return Health.down(ex).build();
        }
    }

    @Override
    public void destroy() {
        kafkaAdmin.close(Duration.ZERO);
    }
}
