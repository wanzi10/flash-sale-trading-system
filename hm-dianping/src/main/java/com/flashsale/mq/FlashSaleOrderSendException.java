package com.flashsale.mq;

/**
 * 消息发送结果异常。
 *
 * <p>DEFINITE 表示可以确认 broker 没有接收/没有路由该消息，允许补偿 Redis。
 * UNCERTAIN 表示等待确认超时或连接状态不明，不能擅自恢复库存。</p>
 */
public class FlashSaleOrderSendException extends RuntimeException {

    public enum FailureType {
        DEFINITE,
        UNCERTAIN
    }

    private final FailureType failureType;

    public FlashSaleOrderSendException(FailureType failureType, String message) {
        super(message);
        this.failureType = failureType;
    }

    public FlashSaleOrderSendException(FailureType failureType, String message, Throwable cause) {
        super(message, cause);
        this.failureType = failureType;
    }

    public FailureType getFailureType() {
        return failureType;
    }

    public boolean isUncertain() {
        return failureType == FailureType.UNCERTAIN;
    }
}
