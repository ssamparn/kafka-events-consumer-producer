package com.microservices.kafkaeventproducer.service;

import com.microservices.kafkaevents.dto.ItemEvent;
import com.microservices.kafkaeventproducer.producer.ItemEventsProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ItemEventsService {

    private final ItemEventsProducer eventsProducer;

    /**
     * Assigns an event ID and returns the published record's value after a successful send.
     */
    public ItemEvent createNewItem(ItemEvent itemEvent) {
        itemEvent = itemEvent.withEventId(UUID.randomUUID());
        return eventsProducer.sendItemEventSync(itemEvent)
                .getProducerRecord()
                .value();
    }

    /**
     * Returns the published record's value after a successful send.
     */
    public ItemEvent updateItem(ItemEvent itemEvent) {
        return eventsProducer.sendItemEventSync(itemEvent)
                .getProducerRecord()
                .value();
    }
}
