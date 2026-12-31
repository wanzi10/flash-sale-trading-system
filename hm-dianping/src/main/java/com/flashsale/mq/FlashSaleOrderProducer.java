package com.flashsale.mq;

import com.flashsale.config.RabbitMQConfig;
import com.flashsale.dto.FlashSaleOrderMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpTimeoutException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 持久化订单消息生产者。
 *
 * <p>发送后等待 broker 的 correlated publisher confirm：
 * 明确失败才允许补偿；确认超时属于状态不确定，不做库存回补。</p>
 */
@Slf4j
@Component
public class FlashSaleOrderProducer {

    @Resource
    private RabbitTemplate rabbitTemplate;

    @Value("${app.rabbitmq.confirm-timeout-ms:5000}")
    private long confirmTimeoutMs;

    public void send(FlashSaleOrderMessage orderMessage) {
        CorrelationData correlationData = new CorrelationData(orderMessage.getMessageId());

        MessagePostProcessor persistentMessage = message -> {
            MessageProperties properties = message.getMessageProperties();
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setMessageId(orderMessage.getMessageId());
            properties.setTimestamp(new Date());
            properties.getHeaders().put("x-order-id", orderMessage.getOrderId());
            return message;
        };

        try {
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.ORDER_EXCHANGE,
                    RabbitMQConfig.ORDER_ROUTING_KEY,
                    orderMessage,
                    persistentMessage,
                    correlationData);
        } catch (AmqpConnectException e) {
            throw new FlashSaleOrderSendException(
                    FlashSaleOrderSendException.FailureType.DEFINITE,
                    "RabbitMQ 连接失败，消息未发送", e);
        } catch (AmqpTimeoutException e) {
            throw new FlashSaleOrderSendException(
                    FlashSaleOrderSendException.FailureType.UNCERTAIN,
                    "RabbitMQ 发送超时，消息状态不确定", e);
        } catch (AmqpException e) {
            throw new FlashSaleOrderSendException(
                    FlashSaleOrderSendException.FailureType.UNCERTAIN,
                    "RabbitMQ 发送异常，消息状态不确定", e);
        }

        try {
            CorrelationData.Confirm confirm = correlationData.getFuture()
                    .get(confirmTimeoutMs, TimeUnit.MILLISECONDS);

            ReturnedMessage returned = correlationData.getReturned();
            if (returned != null) {
                throw new FlashSaleOrderSendException(
                        FlashSaleOrderSendException.FailureType.DEFINITE,
                        "消息无法路由到订单队列: " + returned.getReplyText());
            }
            if (!confirm.isAck()) {
                throw new FlashSaleOrderSendException(
                        FlashSaleOrderSendException.FailureType.DEFINITE,
                        "RabbitMQ broker 拒绝消息: " + confirm.getReason());
            }
            log.info("订单消息已被 broker 确认: messageId={}, orderId={}",
                    orderMessage.getMessageId(), orderMessage.getOrderId());
        } catch (TimeoutException e) {
            throw new FlashSaleOrderSendException(
                    FlashSaleOrderSendException.FailureType.UNCERTAIN,
                    "等待 RabbitMQ 确认超时，不能确定消息是否已投递", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FlashSaleOrderSendException(
                    FlashSaleOrderSendException.FailureType.UNCERTAIN,
                    "等待 RabbitMQ 确认被中断，消息状态不确定", e);
        } catch (ExecutionException e) {
            throw new FlashSaleOrderSendException(
                    FlashSaleOrderSendException.FailureType.UNCERTAIN,
                    "RabbitMQ 确认通道异常，消息状态不确定", e);
        }
    }
}
