package com.microservices.kafkaeventproducer.unit.service;

import com.microservices.kafkaeventproducer.exception.ItemEventPublishException;
import com.microservices.kafkaeventproducer.producer.ItemEventsProducer;
import com.microservices.kafkaeventproducer.service.ItemEventsService;
import com.microservices.kafkaeventproducer.util.TestUtil;
import com.microservices.kafkaevents.dto.ItemEvent;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.SendResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemEventsServiceUnitTest {

    @Mock
    private ItemEventsProducer eventsProducer;

    @InjectMocks
    private ItemEventsService itemEventsService;

    @Test
    void createNewItemReturnsPublishedRecordValue() {
        ItemEvent request = TestUtil.itemEventRecord();
        ItemEvent published = TestUtil.newItemEventRecordWithItemEventId();
        ProducerRecord<String, ItemEvent> record = new ProducerRecord<>(
                "item-event-topic", published.eventId().toString(), published);
        when(eventsProducer.sendItemEventSync(any(ItemEvent.class))).thenReturn(new SendResult<>(record, null));

        assertSame(published, itemEventsService.createNewItem(request));

        ArgumentCaptor<ItemEvent> eventCaptor = ArgumentCaptor.forClass(ItemEvent.class);
        verify(eventsProducer).sendItemEventSync(eventCaptor.capture());
        ItemEvent sent = eventCaptor.getValue();
        assertNotNull(sent.eventId());
        assertEquals(request.item(), sent.item());
        assertEquals(request.itemEventType(), sent.itemEventType());
    }

    @Test
    void updateItemReturnsPublishedRecordValue() {
        ItemEvent request = TestUtil.itemEventRecordUpdate();
        ItemEvent published = TestUtil.itemEventRecordUpdate();
        ProducerRecord<String, ItemEvent> record = new ProducerRecord<>(
                "item-event-topic", published.eventId().toString(), published);
        when(eventsProducer.sendItemEventSync(request)).thenReturn(new SendResult<>(record, null));

        assertSame(published, itemEventsService.updateItem(request));
        verify(eventsProducer).sendItemEventSync(request);
    }

    @Test
    void createNewItemPropagatesPublishFailure() {
        ItemEventPublishException failure = new ItemEventPublishException(
                "Failed to publish ItemEvent", new RuntimeException("Kafka unavailable"));
        when(eventsProducer.sendItemEventSync(any(ItemEvent.class))).thenThrow(failure);

        assertSame(failure, assertThrows(ItemEventPublishException.class,
                () -> itemEventsService.createNewItem(TestUtil.itemEventRecord())));
    }

    @Test
    void updateItemPropagatesPublishFailure() {
        ItemEvent request = TestUtil.itemEventRecordUpdate();
        ItemEventPublishException failure = new ItemEventPublishException(
                "Failed to publish ItemEvent", new RuntimeException("Kafka unavailable"));
        when(eventsProducer.sendItemEventSync(request)).thenThrow(failure);

        assertSame(failure, assertThrows(ItemEventPublishException.class,
                () -> itemEventsService.updateItem(request)));
    }
}
