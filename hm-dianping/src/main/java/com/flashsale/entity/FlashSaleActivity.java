package com.flashsale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 限时抢购活动。
 *
 * <p>库存、开始时间、结束时间放在独立的库存表中；这里通过非数据库字段接收创建请求。</p>
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("tb_flash_sale_activity")
public class FlashSaleActivity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String title;

    private String subTitle;

    private String rules;

    /**
     * 支付金额，单位分。
     */
    private Long payValue;

    /**
     * 抵扣金额，单位分。
     */
    private Long actualValue;

    /**
     * 活动类型：1 限时抢购。
     */
    private Integer type;

    /**
     * 状态：1 上架，0 下架。
     */
    private Integer status;

    /**
     * 创建活动时传入的初始库存。
     */
    @TableField(exist = false)
    private Integer stock;

    @TableField(exist = false)
    private LocalDateTime beginTime;

    @TableField(exist = false)
    private LocalDateTime endTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
