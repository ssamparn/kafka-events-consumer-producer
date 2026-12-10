package com.microservices.kafkaeventproducer.producer;

import com.microservices.kafkaeventproducer.exception.ItemEventPublishException;
import com.microservices.kafkaevents.dto.ItemEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RequiredArgsConstructor
public class ItemEventsProducer {

    @Value("${spring.kafka.template.default-topic}")
    private String topic;

    @Value("${item-events.producer.sync-send-timeout-ms:30000}")
    private long syncSendTimeoutMs;

    private final KafkaTemplate<String, ItemEvent> kafkaTemplate;

    /**
     * Sends an item event asynchronously. The initial send call may block while
     * fetching Kafka metadata or waiting for buffer space.
     *
     * @param itemEvent event to publish
     * @return a future completed with the send result or the delivery failure
     */
    public CompletableFuture<SendResult<String, ItemEvent>> sendItemEvent(ItemEvent itemEvent) {
        ProducerRecord<String, ItemEvent> producerRecord = buildProducerRecord(itemEvent);

        CompletableFuture<SendResult<String, ItemEvent>> future = kafkaTemplate.send(producerRecord);

        return future.whenComplete((successResult, ex) -> {
            if (ex != null) {
                log.error("Failed to publish ItemEvent | topic={}, key={}, value={}, error={}",
                        producerRecord.topic(), producerRecord.key(), itemEvent, ex.getMessage(), ex);
            } else {
                var metadata = successResult.getRecordMetadata();
                log.info("Published ItemEvent | topic={}, partition={}, offset={}, key={}, value={}",
                        metadata.topic(), metadata.partition(), metadata.offset(), producerRecord.key(), itemEvent);
            }
        });
    }

    /**
     * Sends an item event and waits up to the configured timeout for completion.
     * The initial send call may block separately for metadata or buffer space.
     * A timeout or interruption does not cancel the send, which may still succeed.
     *
     * @param itemEvent event to publish
     * @return the Kafka send result
     * @throws ItemEventPublishException if the wait is interrupted, times out, or the send fails
     */
    public SendResult<String, ItemEvent> sendItemEventSync(ItemEvent itemEvent) {
        try {
            return sendItemEvent(itemEvent).get(syncSendTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while waiting to publish ItemEvent | topic={}, key={}",
                    topic, itemEvent.eventId(), ex);
            throw new ItemEventPublishException("Interrupted while waiting to publish ItemEvent", ex);
        } catch (TimeoutException ex) {
            log.error("Timed out waiting to publish ItemEvent; delivery may still succeed | topic={}, key={}, timeoutMs={}",
                    topic, itemEvent.eventId(), syncSendTimeoutMs, ex);
            throw new ItemEventPublishException("Timed out waiting to publish ItemEvent; delivery may still succeed", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            log.error("Failed to publish ItemEvent synchronously | topic={}, key={}", topic, itemEvent.eventId(), cause);
            throw new ItemEventPublishException("Failed to publish ItemEvent", cause);
        }
    }

    private ProducerRecord<String, ItemEvent> buildProducerRecord(ItemEvent itemEvent) {
        List<Header> requestHeader = List.of(new RecordHeader("item-event-source", "item-event-source".getBytes()));
        return new ProducerRecord<>(topic, null, itemEvent.eventId().toString(), itemEvent, requestHeader);
    }
}
