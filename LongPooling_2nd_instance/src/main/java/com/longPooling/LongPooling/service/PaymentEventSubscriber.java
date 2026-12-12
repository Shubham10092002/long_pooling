package com.longPooling.LongPooling.service;


import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class PaymentEventSubscriber implements MessageListener {

    private final PaymentWaiterService waiterService;

    public PaymentEventSubscriber(PaymentWaiterService waiterService) {

        this.waiterService = waiterService;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {

        String body = new String(message.getBody(), StandardCharsets.UTF_8);

        System.out.println("Redis message received: " + body);

        String[] parts = body.split(":", 2);

        if (parts.length != 2) {
            System.out.println("Invalid Redis message");
            return;
        }

        String paymentId = parts[0];
        String status = parts[1];

        waiterService.notifyPayment(paymentId, status);
    }
}
