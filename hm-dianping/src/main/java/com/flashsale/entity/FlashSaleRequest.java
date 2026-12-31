package com.flashsale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 秒杀请求受理记录。
 *
 * <p>它不是“订单已创建”的证明，而是消息从产生到最终处理完成的可查询状态。
 * PENDING 表示已通过 Redis 校验并准备投递 RabbitMQ。</p>
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("tb_flash_sale_request")
public class FlashSaleRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /**
     * 消息唯一标识，对应 FlashSaleOrderMessage.messageId。
     */
    private String requestId;

    private Long orderId;

    private Long userId;

    private Long activityId;

    /**
     * PENDING / SUCCESS / FAILED / UNCERTAIN。
     */
    private String status;

    private String errorMsg;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
