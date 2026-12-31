package com.flashsale.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * RabbitMQ 中的订单创建消息。
 * 消息体只携带创建订单需要的数据，不携带任何可以直接用于减免库存的客户端参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlashSaleOrderMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息唯一标识，用于排查、对账和日志关联。
     */
    private String messageId;

    private Long orderId;

    private Long userId;

    private Long activityId;

    private LocalDateTime createTime;
}
