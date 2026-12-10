package com.microservices.kafkaeventproducer.unit.producer;

import com.microservices.kafkaeventproducer.exception.ItemEventPublishException;
import com.microservices.kafkaeventproducer.producer.ItemEventsProducer;
import com.microservices.kafkaeventproducer.util.TestUtil;
import com.microservices.kafkaevents.dto.ItemEvent;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemEventsProducerUnitTest {

    private ItemEvent itemEvent;
    private ProducerRecord<String, ItemEvent> producerRecord;
    private RecordMetadata recordMetadata;
    private SendResult<String, ItemEvent> sendResult;

    @Mock
    private KafkaTemplate<String, ItemEvent> kafkaTemplate;

    @InjectMocks
    private ItemEventsProducer itemProducer;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(itemProducer, "topic", "item-event-topic");
        ReflectionTestUtils.setField(itemProducer, "syncSendTimeoutMs", 5000L);
        itemEvent = TestUtil.newItemEventRecordWithItemEventId();

        producerRecord = new ProducerRecord<>("item-event-topic", itemEvent.eventId().toString(), itemEvent);
        recordMetadata = new RecordMetadata(new TopicPartition("item-event-topic", 1), 1L, 0, System.currentTimeMillis(), 1, 2);
        sendResult = new SendResult<>(producerRecord, recordMetadata);
    }

    @Test
    void sendItemEventAnotherApproachTest_OnSuccess() {
        CompletableFuture<SendResult<String, ItemEvent>> expectedCompletableFuture = CompletableFuture.supplyAsync(() -> sendResult);

        when(kafkaTemplate.send(isA(ProducerRecord.class))).thenReturn(CompletableFuture.supplyAsync(() -> expectedCompletableFuture));

        CompletableFuture<SendResult<String, ItemEvent>> actualCompletableFuture = itemProducer.sendItemEvent(itemEvent);

        actualCompletableFuture.whenComplete((successResult, ex) -> {
            if (ex != null) {
                var exception = assertThrows(Exception.class, actualCompletableFuture::get);
                assertEquals("Exception Calling Kafka", exception.getMessage());
            } else {
                // This code block will be executed in case of success
                SendResult<String, ItemEvent> sendResult1;
                try {
                    sendResult1 = actualCompletableFuture.get();
                } catch (InterruptedException | ExecutionException e) {
                    throw new RuntimeException(e);
                }
                assert sendResult1.getRecordMetadata().partition() == 1;
            }
        });
    }

    @Test
    void sendItemEventAnotherApproachTest_OnFailure() {
        CompletableFuture<SendResult<String, ItemEvent>> expectedCompletableFuture = CompletableFuture.supplyAsync(() -> sendResult)
                .thenApply((sendResult1) -> {
                    throw new RuntimeException("Exception Calling Kafka");
                });

        when(kafkaTemplate.send(isA(ProducerRecord.class))).thenReturn(CompletableFuture.supplyAsync(() -> expectedCompletableFuture));

        CompletableFuture<SendResult<String, ItemEvent>> actualCompletableFuture = itemProducer.sendItemEvent(itemEvent);

        actualCompletableFuture.whenComplete((successResult, ex) -> {
            if (ex != null) {
                // This code block will be executed in case of failure
                var exception = assertThrows(Exception.class, actualCompletableFuture::get);
                assertEquals("Exception Calling Kafka", exception.getMessage());
            } else {
                SendResult<String, ItemEvent> sendResult1;
                try {
                    sendResult1 = actualCompletableFuture.get();
                } catch (InterruptedException | ExecutionException e) {
                    throw new RuntimeException(e);
                }
                assert sendResult1.getRecordMetadata().partition() == 1;
            }
        });
    }

    @Test
    void sendItemEventSyncWaitsForSendResult() throws Exception {
        CompletableFuture<SendResult<String, ItemEvent>> pendingSend = new CompletableFuture<>();
        CountDownLatch sendCalled = new CountDownLatch(1);
        when(kafkaTemplate.send(isA(ProducerRecord.class))).thenAnswer(invocation -> {
            sendCalled.countDown();
            return pendingSend;
        });
        FutureTask<SendResult<String, ItemEvent>> task = new FutureTask<>(() -> itemProducer.sendItemEventSync(itemEvent));
        Thread thread = new Thread(task);
        thread.start();
        try {
            assertTrue(sendCalled.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> task.get(100, TimeUnit.MILLISECONDS));
            pendingSend.complete(sendResult);
            assertSame(sendResult, task.get(5, TimeUnit.SECONDS));
        } finally {
            task.cancel(true);
            thread.join(5000);
        }
    }

    @Test
    void sendItemEventSyncPropagatesSendFailure() {
        RuntimeException failure = new RuntimeException("Exception Calling Kafka");
        when(kafkaTemplate.send(isA(ProducerRecord.class))).thenReturn(CompletableFuture.failedFuture(failure));

        ItemEventPublishException exception = assertThrows(ItemEventPublishException.class, () -> itemProducer.sendItemEventSync(itemEvent));

        assertSame(failure, exception.getCause());
    }

    @Test
    void sendItemEventSyncPropagatesInterruption() {
        CompletableFuture<SendResult<String, ItemEvent>> pendingSend = new CompletableFuture<>();
        when(kafkaTemplate.send(isA(ProducerRecord.class))).thenReturn(pendingSend);
        Thread.currentThread().interrupt();
        try {
            ItemEventPublishException exception = assertThrows(ItemEventPublishException.class, () -> itemProducer.sendItemEventSync(itemEvent));
            assertTrue(exception.getCause() instanceof InterruptedException);
            assertTrue(Thread.currentThread().isInterrupted());
            assertFalse(pendingSend.isCancelled());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void sendItemEventSyncTimesOutWithoutCancellingSend() {
        ReflectionTestUtils.setField(itemProducer, "syncSendTimeoutMs", 10L);
        CompletableFuture<SendResult<String, ItemEvent>> pendingSend = new CompletableFuture<>();
        when(kafkaTemplate.send(isA(ProducerRecord.class))).thenReturn(pendingSend);

        ItemEventPublishException exception = assertThrows(ItemEventPublishException.class, () -> itemProducer.sendItemEventSync(itemEvent));
        assertTrue(exception.getCause() instanceof TimeoutException);
        assertFalse(pendingSend.isCancelled());
        assertTrue(pendingSend.complete(sendResult));
    }
}