package com.longPooling.LongPooling.config;



import com.longPooling.LongPooling.constant.RedisChannels;
import com.longPooling.LongPooling.service.PaymentEventSubscriber;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

@Configuration
public class RedisConfig {

    @Bean
    public RedisMessageListenerContainer
    redisMessageListenerContainer(RedisConnectionFactory connectionFactory,
                                  PaymentEventSubscriber subscriber,
                                  @Value("${app.redis.enabled:false}") boolean redisEnabled) {

        RedisMessageListenerContainer container = new RedisMessageListenerContainer();

        container.setConnectionFactory(connectionFactory);

        if (redisEnabled) {

            container.addMessageListener(subscriber, new ChannelTopic(RedisChannels.PAYMENT_STATUS));
        }

        return container;
    }
}
