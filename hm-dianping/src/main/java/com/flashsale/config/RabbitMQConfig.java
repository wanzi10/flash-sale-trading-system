package com.flashsale.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

/**
 * RabbitMQ 拓扑与消费者容器配置。
 *
 * <p>所有交换机、队列均为 durable；订单消息由生产者显式设置为 persistent。
 * 订单队列绑定死信交换机，消费重试耗尽后由容器 reject，broker 自动转入 DLQ。</p>
 */
@Configuration
public class RabbitMQConfig {

    public static final String ORDER_EXCHANGE = "flash.order.exchange";
    public static final String ORDER_QUEUE = "flash.order.queue";
    public static final String ORDER_ROUTING_KEY = "flash.order.create";

    public static final String DEAD_LETTER_EXCHANGE = "flash.order.dlx";
    public static final String DEAD_LETTER_QUEUE = "flash.order.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "flash.order.dead";

    @Bean
    public DirectExchange flashSaleOrderExchange() {
        return new DirectExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    public Queue flashSaleOrderQueue() {
        return QueueBuilder.durable(ORDER_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding flashSaleOrderBinding() {
        return BindingBuilder.bind(flashSaleOrderQueue())
                .to(flashSaleOrderExchange())
                .with(ORDER_ROUTING_KEY);
    }

    @Bean
    public DirectExchange flashSaleOrderDeadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue flashSaleOrderDeadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding flashSaleOrderDeadLetterBinding() {
        return BindingBuilder.bind(flashSaleOrderDeadLetterQueue())
                .to(flashSaleOrderDeadLetterExchange())
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    /**
     * 消息体统一使用 JSON，避免 Java 原生序列化的兼容性问题。
     * 只信任项目 DTO 包，防止反序列化任意类型。
     */
    @Bean
    public Jackson2JsonMessageConverter flashSaleOrderMessageConverter(ObjectMapper objectMapper) {
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTrustedPackages("com.flashsale.dto", "java.lang", "java.util");
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            ConnectionFactory connectionFactory,
            Jackson2JsonMessageConverter flashSaleOrderMessageConverter) {

        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setMessageConverter(flashSaleOrderMessageConverter);
        // 手动 ACK：消费者只在数据库事务提交后调用 basicAck。
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        // 即便误走到容器级拒绝，也不允许无限重新入队。
        factory.setDefaultRequeueRejected(false);
        return factory;
    }

    /**
     * 消费者手动使用的重试模板。显式重试结束后由消费者 basicNack(requeue=false)，
     * 这样手动 ACK 模式下的最终拒绝是确定的，再由队列 DLX 转入死信队列。
     */
    @Bean
    public RetryTemplate flashSaleOrderRetryTemplate(
            @Value("${app.rabbitmq.consumer-max-attempts:3}") int maxAttempts,
            @Value("${app.rabbitmq.retry-initial-interval-ms:1000}") long initialInterval,
            @Value("${app.rabbitmq.retry-multiplier:2.0}") double multiplier,
            @Value("${app.rabbitmq.retry-max-interval-ms:5000}") long maxInterval) {

        RetryTemplate retryTemplate = new RetryTemplate();
        retryTemplate.setRetryPolicy(new SimpleRetryPolicy(maxAttempts));

        ExponentialBackOffPolicy backOffPolicy = new ExponentialBackOffPolicy();
        backOffPolicy.setInitialInterval(initialInterval);
        backOffPolicy.setMultiplier(multiplier);
        backOffPolicy.setMaxInterval(maxInterval);
        retryTemplate.setBackOffPolicy(backOffPolicy);
        return retryTemplate;
    }
}
