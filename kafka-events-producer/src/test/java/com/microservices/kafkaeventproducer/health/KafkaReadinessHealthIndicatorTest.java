package com.microservices.kafkaeventproducer.health;

import com.microservices.kafkaevents.dto.ItemEvent;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.internals.KafkaFutureImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.health.contributor.Status;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KafkaReadinessHealthIndicatorTest {

    @Mock
    private Admin admin;

    @Mock
    private DescribeClusterResult cluster;

    @Mock
    private KafkaTemplate<String, ItemEvent> kafkaTemplate;

    @Mock
    private ProducerFactory<String, ItemEvent> producerFactory;

    @Captor
    private ArgumentCaptor<Map<String, Object>> configCaptor;

    private KafkaReadinessHealthIndicator indicator;

    @BeforeEach
    void setUp() {
        indicator = new KafkaReadinessHealthIndicator(admin, 10);
    }

    @Test
    void reportsUpWhenBrokersAreAvailable() {
        stubNodes(KafkaFuture.completedFuture(List.of(new Node(1, "localhost", 9092))));

        assertEquals(Status.UP, indicator.health().getStatus());
        verify(admin).describeCluster(any(DescribeClusterOptions.class));
    }

    @Test
    void reportsDownWhenNoBrokersAreAvailable() {
        stubNodes(KafkaFuture.completedFuture(List.of()));

        assertEquals(Status.DOWN, indicator.health().getStatus());
    }

    @Test
    void reportsDownWhenKafkaRequestFails() {
        KafkaFutureImpl<Collection<Node>> nodes = new KafkaFutureImpl<>();
        nodes.completeExceptionally(new TimeoutException("Kafka unavailable"));
        stubNodes(nodes);

        assertEquals(Status.DOWN, indicator.health().getStatus());
    }

    @Test
    void reportsDownWhenWaitTimesOut() {
        stubNodes(new KafkaFutureImpl<>());

        assertEquals(Status.DOWN, indicator.health().getStatus());
    }

    @Test
    void restoresInterruptStatus() {
        stubNodes(new KafkaFutureImpl<>());
        Thread.currentThread().interrupt();
        try {
            assertEquals(Status.DOWN, indicator.health().getStatus());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void closesAdminClientOnShutdown() {
        indicator.destroy();

        verify(admin).close(Duration.ZERO);
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 5000})
    void configuresConnectionTimeoutsAndPreservesSecuritySettings(int timeoutMs) {
        when(kafkaTemplate.getProducerFactory()).thenReturn(producerFactory);
        when(producerFactory.getConfigurationProperties()).thenReturn(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092",
                AdminClientConfig.SECURITY_PROTOCOL_CONFIG, "SSL",
                "key.serializer", "unused-by-admin"));

        try (var adminFactory = mockStatic(Admin.class)) {
            adminFactory.when(() -> Admin.create(anyMap())).thenReturn(admin);

            new KafkaReadinessHealthIndicator(kafkaTemplate, timeoutMs);

            adminFactory.verify(() -> Admin.create(configCaptor.capture()));
            Map<String, Object> config = configCaptor.getValue();
            assertEquals("localhost:9092", config.get(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG));
            assertEquals("SSL", config.get(AdminClientConfig.SECURITY_PROTOCOL_CONFIG));
            assertEquals(timeoutMs, config.get(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG));
            assertEquals(timeoutMs, config.get(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG));
            assertEquals((long) Math.min(timeoutMs, 1000),
                    config.get(AdminClientConfig.SOCKET_CONNECTION_SETUP_TIMEOUT_MS_CONFIG));
            assertEquals((long) timeoutMs, config.get(AdminClientConfig.SOCKET_CONNECTION_SETUP_TIMEOUT_MAX_MS_CONFIG));
            assertFalse(config.containsKey("key.serializer"));
        }
    }

    private void stubNodes(KafkaFuture<Collection<Node>> nodes) {
        when(admin.describeCluster(any(DescribeClusterOptions.class))).thenReturn(cluster);
        when(cluster.nodes()).thenReturn(nodes);
    }
}
