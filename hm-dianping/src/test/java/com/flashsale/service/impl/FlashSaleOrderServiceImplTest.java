package com.flashsale.service.impl;

import com.flashsale.constant.FlashSaleStatus;
import com.flashsale.dto.Result;
import com.flashsale.dto.FlashSaleOrderVO;
import com.flashsale.dto.UserDTO;
import com.flashsale.dto.FlashSaleOrderMessage;
import com.flashsale.mq.FlashSaleOrderProducer;
import com.flashsale.mq.FlashSaleOrderSendException;
import com.flashsale.service.FlashSaleCompensationService;
import com.flashsale.service.FlashSaleRequestService;
import com.flashsale.utils.RedisIdWorker;
import com.flashsale.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashSaleOrderServiceImplTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private RedisIdWorker redisIdWorker;

    @Mock
    private FlashSaleOrderProducer flashSaleOrderProducer;

    @Mock
    private FlashSaleRequestService flashSaleRequestService;

    @Mock
    private FlashSaleCompensationService flashSaleCompensationService;

    @InjectMocks
    private FlashSaleOrderServiceImpl flashSaleOrderService;

    @BeforeEach
    void setUp() {
        UserDTO user = new UserDTO();
        user.setId(1L);
        user.setNickName("tester");
        UserHolder.saveUser(user);
    }

    @AfterEach
    void tearDown() {
        UserHolder.removeUser();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void scriptReturns(long result) {
        when(stringRedisTemplate.execute(
                any(RedisScript.class), anyList(), any(), any()))
                .thenReturn(result);
    }

    @Test
    void acceptedRequestCreatesPendingRecordAndPublishesMessage() {
        scriptReturns(0L);
        when(redisIdWorker.nextId("order")).thenReturn(123L);

        Result result = flashSaleOrderService.seckill(10L);

        assertTrue(result.getSuccess());
        FlashSaleOrderVO data = (FlashSaleOrderVO) result.getData();
        assertEquals(123L, data.getOrderId());
        assertEquals(FlashSaleStatus.PENDING, data.getStatus());
        verify(flashSaleRequestService).createPending(any(FlashSaleOrderMessage.class));
        verify(flashSaleOrderProducer).send(any(FlashSaleOrderMessage.class));
        verify(flashSaleCompensationService, never()).compensate(anyLong(), anyLong());
    }

    @Test
    void stockInsufficientDoesNotCreateRecordOrSendMessage() {
        scriptReturns(1L);

        Result result = flashSaleOrderService.seckill(10L);

        assertFalse(result.getSuccess());
        assertEquals("库存不足", result.getErrorMsg());
        verifyNoInteractions(flashSaleOrderProducer);
        verifyNoInteractions(flashSaleRequestService);
    }

    @Test
    void duplicateUserDoesNotCreateRecordOrSendMessage() {
        scriptReturns(2L);

        Result result = flashSaleOrderService.seckill(10L);

        assertFalse(result.getSuccess());
        assertEquals("不能重复下单", result.getErrorMsg());
        verifyNoInteractions(flashSaleOrderProducer);
        verifyNoInteractions(flashSaleRequestService);
    }

    @Test
    void pendingRecordFailureCompensatesRedis() {
        scriptReturns(0L);
        when(redisIdWorker.nextId("order")).thenReturn(123L);
        doThrow(new RuntimeException("db down"))
                .when(flashSaleRequestService).createPending(any(FlashSaleOrderMessage.class));
        when(flashSaleCompensationService.compensate(10L, 1L)).thenReturn(true);

        Result result = flashSaleOrderService.seckill(10L);

        assertFalse(result.getSuccess());
        verify(flashSaleCompensationService).compensate(10L, 1L);
        verify(flashSaleOrderProducer, never()).send(any(FlashSaleOrderMessage.class));
    }

    @Test
    void definiteSendFailureCompensatesAndMarksFailed() {
        scriptReturns(0L);
        when(redisIdWorker.nextId("order")).thenReturn(123L);
        doThrow(new FlashSaleOrderSendException(
                FlashSaleOrderSendException.FailureType.DEFINITE, "broker nack"))
                .when(flashSaleOrderProducer).send(any(FlashSaleOrderMessage.class));
        when(flashSaleCompensationService.compensate(10L, 1L)).thenReturn(true);

        Result result = flashSaleOrderService.seckill(10L);

        assertFalse(result.getSuccess());
        verify(flashSaleRequestService).markFailed(eq(123L), anyString());
        verify(flashSaleCompensationService).compensate(10L, 1L);
    }

    @Test
    void uncertainSendTimeoutDoesNotCompensateRedis() {
        scriptReturns(0L);
        when(redisIdWorker.nextId("order")).thenReturn(123L);
        doThrow(new FlashSaleOrderSendException(
                FlashSaleOrderSendException.FailureType.UNCERTAIN, "confirm timeout"))
                .when(flashSaleOrderProducer).send(any(FlashSaleOrderMessage.class));

        Result result = flashSaleOrderService.seckill(10L);

        assertTrue(result.getSuccess());
        FlashSaleOrderVO data = (FlashSaleOrderVO) result.getData();
        assertEquals(FlashSaleStatus.UNCERTAIN, data.getStatus());
        verify(flashSaleRequestService).markUncertain(eq(123L), anyString());
        verify(flashSaleCompensationService, never()).compensate(anyLong(), anyLong());
    }
}
