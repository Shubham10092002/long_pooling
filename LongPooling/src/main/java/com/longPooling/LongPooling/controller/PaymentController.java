package com.longPooling.LongPooling.controller;


import com.longPooling.LongPooling.dto.PaymentEvent;
import com.longPooling.LongPooling.service.PaymentEventPublisher;
import com.longPooling.LongPooling.service.PaymentWaiterService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final PaymentWaiterService waiterService;
    private final PaymentEventPublisher eventPublisher;
    private final String instancePort;
    private final boolean redisEnabled;
    private final PaymentSseService sseService;

    public PaymentController(
            PaymentWaiterService waiterService,
            PaymentEventPublisher eventPublisher,
            PaymentSseService sseService,

            @Value("${server.port}")
            String instancePort,

            @Value("${app.redis.enabled:false}")
            boolean redisEnabled) {

        this.waiterService = waiterService;
        this.eventPublisher = eventPublisher;
        this.instancePort = instancePort;
        this.redisEnabled = redisEnabled;
        this.sseService=sseService;
    }

    @GetMapping("/{id}/status")
    public DeferredResult<String> getPaymentStatus(@PathVariable String id) {

        System.out.println("Status request received on instance: " + instancePort);

        return waiterService.register(id);
    }

    @PostMapping("/{id}/callback/status")
    public ResponseEntity<Map<String, String>> paymentCallback(@PathVariable String id,
                                                               @RequestParam(defaultValue = "SUCCESS") String status) {

        System.out.println("Bank callback received on instance: " + instancePort);

        PaymentEvent event = new PaymentEvent(id, status);

        // Notify clients waiting on this instance.
        waiterService.notifyPayment(id, status);

        // Notify clients waiting on other instances.
        eventPublisher.publish(event);

        return ResponseEntity.ok(
                Map.of(
                        "paymentId", id,
                        "status", status,
                        "handledBy", instancePort
                )
        );
    }

    @GetMapping("/{id}/debug")
    public ResponseEntity<Map<String, Object>> debug(@PathVariable String id) {

        return ResponseEntity.ok(
                Map.of(
                        "instance", instancePort,
                        "paymentId", id,
                        "waitingClients",
                        waiterService.getWaitingCount(id),
                        "redisEnabled", redisEnabled
                )
        );
    }


    @GetMapping(value = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String id) {
        return sseService.subscribe(id);
    }

    @PostMapping("/{id}/callback")
    public ResponseEntity<String> callback(@PathVariable String id, @RequestParam String status) {

        sseService.publish(id, status);

        return ResponseEntity.ok("Callback processed");
    }
}
