package com.longPooling.LongPooling.controller;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class PaymentSseService {

    private final Map<String, List<SseEmitter>> clients = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String paymentId) {

        SseEmitter emitter = new SseEmitter(300_000L);

        clients
                .computeIfAbsent(paymentId, key -> new CopyOnWriteArrayList<>())
                .add(emitter);

        emitter.onCompletion(() -> remove(paymentId, emitter));
        emitter.onTimeout(() -> remove(paymentId, emitter));
        emitter.onError(error -> remove(paymentId, emitter));

        return emitter;
    }

    public void publish(String paymentId, String status) {

        List<SseEmitter> emitters = clients.get(paymentId);

        if (emitters == null) {
            return;
        }

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(
                        SseEmitter.event()
                                .name("payment-status")
                                .data(Map.of(
                                        "paymentId", paymentId,
                                        "status", status
                                ))
                );
            } catch (IOException | IllegalStateException e) {
                remove(paymentId, emitter);
                emitter.completeWithError(e);
            }
        }
    }

    private void remove(String paymentId, SseEmitter emitter) {
        clients.computeIfPresent(paymentId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}