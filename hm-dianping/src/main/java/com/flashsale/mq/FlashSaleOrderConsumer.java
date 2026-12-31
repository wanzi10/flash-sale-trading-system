package com.flashsale.mq;

import com.flashsale.config.RabbitMQConfig;
import com.flashsale.dto.FlashSaleOrderMessage;
import com.flashsale.service.FlashSaleRequestService;
import com.flashsale.service.FlashSaleOrderPersistenceService;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.IOException;

/**
 * 订单消费者：手动 ACK，数据库事务提交成功后才确认消息。
 *
 * <p>重试使用显式 RetryTemplate，而不是容器 advice，原因是在 MANUAL ack 模式下
 * 只有消费者自己 basicNack(deliveryTag, false, false) 才能确定地把最终失败消息交给 DLX。</p>
 */
@Slf4j
@Component
public class FlashSaleOrderConsumer {

    @Resource
    private FlashSaleOrderPersistenceService persistenceService;

    @Resource
    private FlashSaleRequestService flashSaleRequestService;

    @Resource
    private RetryTemplate flashSaleOrderRetryTemplate;

    @RabbitListener(queues = RabbitMQConfig.ORDER_QUEUE)
    public void consume(FlashSaleOrderMessage orderMessage, Message rawMessage, Channel channel) throws IOException {
        long deliveryTag = rawMessage.getMessageProperties().getDeliveryTag();
        log.info("收到订单消息: messageId={}, orderId={}, userId={}, redelivered={}, deliveryTag={}",
                orderMessage.getMessageId(), orderMessage.getOrderId(), orderMessage.getUserId(),
                rawMessage.getMessageProperties().isRedelivered(), deliveryTag);

        try {
            flashSaleOrderRetryTemplate.execute(context -> {
                int attempt = context.getRetryCount() + 1;
                if (attempt > 1) {
                    log.warn("订单消费重试第 {} 次: messageId={}, orderId={}",
                            attempt - 1, orderMessage.getMessageId(), orderMessage.getOrderId());
                }
                try {
                    persistenceService.createOrder(orderMessage);
                } catch (DuplicateKeyException e) {
                    // 唯一索引已经阻止重复行；这里处理 ACK，不触发重试。
                    persistenceService.handleDuplicate(orderMessage);
                }
                return null;
            });
        } catch (Exception e) {
            handleExhausted(channel, deliveryTag, orderMessage, e);
            return;
        }

        acknowledge(channel, deliveryTag, orderMessage.getMessageId());
    }

    /**
     * 重试耗尽：先落 FAILED 状态，再明确 NACK(requeue=false)。
     * 不能 ACK，也不能重新入队；broker 根据队列的 DLX 配置把消息转发到 DLQ。
     */
    private void handleExhausted(Channel channel, long deliveryTag,
                                 FlashSaleOrderMessage orderMessage, Exception cause) throws IOException {
        log.error("订单消费重试耗尽，准备 NACK 并进入死信队列: messageId={}, orderId={}, deliveryTag={}",
                orderMessage.getMessageId(), orderMessage.getOrderId(), deliveryTag, cause);
        try {
            flashSaleRequestService.markFailed(orderMessage.getOrderId(),
                    "消息重试耗尽，已进入死信队列: " + rootMessage(cause));
        } catch (Exception statusException) {
            log.error("死信消息状态更新失败，仍执行 NACK: messageId={}, orderId={}",
                    orderMessage.getMessageId(), orderMessage.getOrderId(), statusException);
        }
        channel.basicNack(deliveryTag, false, false);
        log.error("订单消息已 NACK(requeue=false)，进入 DLQ: messageId={}, orderId={}",
                orderMessage.getMessageId(), orderMessage.getOrderId());
    }

    private void acknowledge(Channel channel, long deliveryTag, String messageId) throws IOException {
        channel.basicAck(deliveryTag, false);
        log.info("订单消息已手动 ACK: messageId={}, deliveryTag={}", messageId, deliveryTag);
    }

    private String rootMessage(Throwable cause) {
        Throwable current = cause;
        while (current != null && current.getCause() != null) {
            current = current.getCause();
        }
        return current == null ? "unknown" : current.getClass().getSimpleName() + ": " + current.getMessage();
    }
}
