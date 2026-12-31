package com.flashsale.mq;

import com.flashsale.config.RabbitMQConfig;
import com.flashsale.dto.FlashSaleOrderMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.ConnectException;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashSaleOrderProducerTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private FlashSaleOrderProducer producer;

    private FlashSaleOrderMessage message;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(producer, "confirmTimeoutMs", 200L);
        message = FlashSaleOrderMessage.builder()
                .messageId("m1")
                .orderId(123L)
                .userId(1L)
                .activityId(10L)
                .createTime(LocalDateTime.now())
                .build();
    }

    private void completeConfirm(boolean ack, ReturnedMessage returned) {
        doAnswer(invocation -> {
            MessagePostProcessor processor = invocation.getArgument(3);
            MessageProperties properties = new MessageProperties();
            Message converted = new Message("{}".getBytes(), properties);
            processor.postProcessMessage(converted);
            assertEquals(MessageDeliveryMode.PERSISTENT, properties.getDeliveryMode());

            CorrelationData correlationData = invocation.getArgument(4);
            if (returned != null) {
                correlationData.setReturned(returned);
            }
            correlationData.getFuture().set(new CorrelationData.Confirm(ack, ack ? null : "nack"));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.ORDER_EXCHANGE),
                eq(RabbitMQConfig.ORDER_ROUTING_KEY),
                eq(message),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));
    }

    @Test
    void brokerAckMeansSuccess() {
        completeConfirm(true, null);

        producer.send(message);
    }

    @Test
    void brokerNackIsDefiniteFailure() {
        completeConfirm(false, null);

        FlashSaleOrderSendException exception = assertThrows(
                FlashSaleOrderSendException.class, () -> producer.send(message));
        assertEquals(FlashSaleOrderSendException.FailureType.DEFINITE, exception.getFailureType());
    }

    @Test
    void unroutableMessageIsDefiniteFailure() {
        ReturnedMessage returned = mock(ReturnedMessage.class);
        when(returned.getReplyText()).thenReturn("NO_ROUTE");
        completeConfirm(true, returned);

        FlashSaleOrderSendException exception = assertThrows(
                FlashSaleOrderSendException.class, () -> producer.send(message));
        assertEquals(FlashSaleOrderSendException.FailureType.DEFINITE, exception.getFailureType());
    }

    @Test
    void connectFailureIsDefiniteFailure() {
        doThrow(new AmqpConnectException(new ConnectException("refused")))
                .when(rabbitTemplate).convertAndSend(
                        eq(RabbitMQConfig.ORDER_EXCHANGE),
                        eq(RabbitMQConfig.ORDER_ROUTING_KEY),
                        any(),
                        any(MessagePostProcessor.class),
                        any(CorrelationData.class));

        FlashSaleOrderSendException exception = assertThrows(
                FlashSaleOrderSendException.class, () -> producer.send(message));
        assertEquals(FlashSaleOrderSendException.FailureType.DEFINITE, exception.getFailureType());
    }

    @Test
    void confirmTimeoutIsUncertainFailure() {
        ReflectionTestUtils.setField(producer, "confirmTimeoutMs", 50L);
        doAnswer(invocation -> null).when(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.ORDER_EXCHANGE),
                eq(RabbitMQConfig.ORDER_ROUTING_KEY),
                any(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));

        FlashSaleOrderSendException exception = assertThrows(
                FlashSaleOrderSendException.class, () -> producer.send(message));
        assertEquals(FlashSaleOrderSendException.FailureType.UNCERTAIN, exception.getFailureType());
    }
}
