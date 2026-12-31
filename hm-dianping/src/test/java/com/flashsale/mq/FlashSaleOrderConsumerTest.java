package com.flashsale.mq;

import com.flashsale.dto.FlashSaleOrderMessage;
import com.flashsale.service.FlashSaleRequestService;
import com.flashsale.service.FlashSaleOrderPersistenceService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.retry.backoff.NoBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashSaleOrderConsumerTest {

    @Mock
    private FlashSaleOrderPersistenceService persistenceService;

    @Mock
    private FlashSaleRequestService flashSaleRequestService;

    @Mock
    private Channel channel;

    @Mock
    private Message rawMessage;

    @InjectMocks
    private FlashSaleOrderConsumer consumer;

    private FlashSaleOrderMessage orderMessage;

    @BeforeEach
    void setUp() {
        RetryTemplate retryTemplate = new RetryTemplate();
        retryTemplate.setRetryPolicy(new SimpleRetryPolicy(3));
        retryTemplate.setBackOffPolicy(new NoBackOffPolicy());
        ReflectionTestUtils.setField(consumer, "flashSaleOrderRetryTemplate", retryTemplate);

        MessageProperties properties = new MessageProperties();
        properties.setDeliveryTag(7L);
        when(rawMessage.getMessageProperties()).thenReturn(properties);

        orderMessage = FlashSaleOrderMessage.builder()
                .messageId("m1")
                .orderId(123L)
                .userId(1L)
                .activityId(10L)
                .createTime(LocalDateTime.now())
                .build();
    }

    @Test
    void successfulConsumptionAcksAfterPersistence() throws IOException {
        consumer.consume(orderMessage, rawMessage, channel);

        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }

    @Test
    void duplicateMessageIsAckedWithoutRetry() throws IOException {
        doThrow(new DuplicateKeyException("duplicate"))
                .when(persistenceService).createOrder(any(FlashSaleOrderMessage.class));

        consumer.consume(orderMessage, rawMessage, channel);

        verify(persistenceService, times(1)).createOrder(orderMessage);
        verify(persistenceService).handleDuplicate(orderMessage);
        verify(channel).basicAck(7L, false);
    }

    @Test
    void transactionFailureIsNeverAckedAndIsNackedAfterThreeAttempts() throws IOException {
        doThrow(new RuntimeException("database down"))
                .when(persistenceService).createOrder(any(FlashSaleOrderMessage.class));

        consumer.consume(orderMessage, rawMessage, channel);

        verify(persistenceService, times(3)).createOrder(orderMessage);
        verify(flashSaleRequestService).markFailed(eq(123L), contains("重试耗尽"));
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel).basicNack(7L, false, false);
    }
}
