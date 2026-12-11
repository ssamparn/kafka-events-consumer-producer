package com.microservices.kafkaeventproducer.health;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class KafkaReadinessEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean(name = "kafkaReadiness")
    private KafkaReadinessHealthIndicator indicator;

    @MockitoBean
    private KafkaAdmin kafkaAdmin;

    @BeforeEach
    void setUp() {
        when(indicator.health(anyBoolean())).thenCallRealMethod();
    }

    @Test
    void readinessIsUpWhenKafkaIsAvailable() throws Exception {
        when(indicator.health()).thenReturn(Health.up().build());

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void kafkaFailureAffectsReadinessButNotLiveness() throws Exception {
        when(indicator.health()).thenReturn(Health.down().build());

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"));
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
