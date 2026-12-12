package com.longPooling.LongPooling.service;




import com.longPooling.LongPooling.constant.RedisChannels;
import com.longPooling.LongPooling.dto.PaymentEvent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class PaymentEventPublisher {

    private final StringRedisTemplate redisTemplate;
    private final boolean redisEnabled;

    public PaymentEventPublisher(StringRedisTemplate redisTemplate,
            @Value("${app.redis.enabled:false}") boolean redisEnabled) {

        this.redisTemplate = redisTemplate;
        this.redisEnabled = redisEnabled;
    }

    public void publish(PaymentEvent event) {

        if (!redisEnabled) {
            System.out.println("Redis disabled. Event not published.");
            return;
        }

        String message = event.paymentId() + ":" + event.status();

        redisTemplate.convertAndSend(
                RedisChannels.PAYMENT_STATUS,
                message
        );

        System.out.println("Published Redis event: " + message
        );
    }
}
