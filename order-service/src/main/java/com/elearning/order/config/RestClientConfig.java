package com.elearning.order.config;

import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class RestClientConfig {

    /**
     * Bean mặc định (KHÔNG @LoadBalanced) để Eureka Client dùng gọi trực tiếp tới Eureka Server.
     * Nếu chỉ có 1 bean @LoadBalanced, Eureka Client sẽ bị chặn bởi LoadBalancer và không đăng ký được.
     */
    @Bean
    @Primary
    RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    /** RestClient có Client-side Load Balancing dùng riêng cho gọi nội bộ (http://COURSE-SERVICE). */
    @Bean("loadBalancedRestClientBuilder")
    @LoadBalanced
    RestClient.Builder loadBalancedRestClientBuilder() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().requestFactory(factory);
    }
}
