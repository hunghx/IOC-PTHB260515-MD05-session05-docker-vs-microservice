package com.elearning.order.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic orderPaidTopic(@Value("${app.kafka.topics.order-paid}") String name) {
        return TopicBuilder.name(name).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic orderExpiredTopic(@Value("${app.kafka.topics.order-expired}") String name) {
        return TopicBuilder.name(name).partitions(3).replicas(1).build();
    }
}
