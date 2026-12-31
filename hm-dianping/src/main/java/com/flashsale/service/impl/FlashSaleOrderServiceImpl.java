package com.flashsale.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.flashsale.constant.FlashSaleOrderStatus;
import com.flashsale.constant.FlashSaleStatus;
import com.flashsale.dto.OrderStatusVO;
import com.flashsale.dto.Result;
import com.flashsale.dto.FlashSaleOrderVO;
import com.flashsale.dto.UserDTO;
import com.flashsale.dto.FlashSaleOrderMessage;
import com.flashsale.entity.FlashSaleRequest;
import com.flashsale.entity.FlashSaleOrder;
import com.flashsale.mapper.FlashSaleOrderMapper;
import com.flashsale.mq.FlashSaleOrderProducer;
import com.flashsale.mq.FlashSaleOrderSendException;
import com.flashsale.service.IFlashSaleOrderService;
import com.flashsale.service.FlashSaleCompensationService;
import com.flashsale.service.FlashSaleRequestService;
import com.flashsale.utils.RedisIdWorker;
import com.flashsale.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.UUID;

/**
 * 秒杀服务：
 * Redis Lua 快速校验并预占 → 落一条 PENDING 请求记录 → 发送持久化 RabbitMQ 消息。
 *
 * <p>数据库订单由消费者异步创建；秒杀接口不再启动 JVM 线程，也不再写 Redis Stream。</p>
 */
@Slf4j
@Service
public class FlashSaleOrderServiceImpl extends ServiceImpl<FlashSaleOrderMapper, FlashSaleOrder>
        implements IFlashSaleOrderService {

    private static final DefaultRedisScript<Long> FLASH_SALE_SCRIPT;
    private static final String PENDING_MESSAGE = "请求已受理，订单处理中，请稍后查询";

    static {
        FLASH_SALE_SCRIPT = new DefaultRedisScript<>();
        FLASH_SALE_SCRIPT.setLocation(new ClassPathResource("flash-sale.lua"));
        FLASH_SALE_SCRIPT.setResultType(Long.class);
    }

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private FlashSaleOrderProducer flashSaleOrderProducer;

    @Resource
    private FlashSaleRequestService flashSaleRequestService;

    @Resource
    private FlashSaleCompensationService flashSaleCompensationService;

    @Override
    public Result seckill(Long activityId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        Long userId = user.getId();

        Long scriptResult = stringRedisTemplate.execute(
                FLASH_SALE_SCRIPT,
                Collections.emptyList(),
                activityId.toString(),
                userId.toString());
        if (scriptResult == null) {
            log.error("秒杀 Lua 脚本返回 null: activityId={}, userId={}", activityId, userId);
            return Result.fail("系统繁忙，请稍后重试");
        }

        int result = scriptResult.intValue();
        if (result == 1) {
            return Result.fail("库存不足");
        }
        if (result == 2) {
            return Result.fail("不能重复下单");
        }
        if (result != 0) {
            log.error("秒杀 Lua 脚本返回未知值: {}, activityId={}, userId={}", result, activityId, userId);
            return Result.fail("系统繁忙，请稍后重试");
        }

        // Redis 预占成功后才生成订单号和消息号；订单号不参与 Lua 库存判断。
        long orderId = redisIdWorker.nextId("order");
        String messageId = UUID.randomUUID().toString().replace("-", "");
        FlashSaleOrderMessage orderMessage = FlashSaleOrderMessage.builder()
                .messageId(messageId)
                .orderId(orderId)
                .userId(userId)
                .activityId(activityId)
                .createTime(LocalDateTime.now())
                .build();

        try {
            // 先落 PENDING 审计记录，才能查询“处理中”并给发送失败做对账依据。
            flashSaleRequestService.createPending(orderMessage);
        } catch (Exception e) {
            log.error("保存秒杀请求状态失败，准备补偿 Redis: messageId={}, orderId={}",
                    messageId, orderId, e);
            boolean compensated = flashSaleCompensationService.compensate(activityId, userId);
            return Result.fail(compensated
                    ? "系统繁忙，请稍后重试"
                    : "系统繁忙，库存回补异常，请联系客服");
        }

        try {
            flashSaleOrderProducer.send(orderMessage);
        } catch (FlashSaleOrderSendException e) {
            if (e.isUncertain()) {
                // 确认超时不能恢复库存：消息可能已经在队列中，恢复库存会制造超卖风险。
                log.error("订单消息状态不确定，保留 Redis 预占并记录 UNCERTAIN: messageId={}, orderId={}",
                        messageId, orderId, e);
                try {
                    flashSaleRequestService.markUncertain(orderId, e.getMessage());
                } catch (Exception statusException) {
                    log.error("记录 UNCERTAIN 状态失败，需要人工核对: messageId={}, orderId={}",
                            messageId, orderId, statusException);
                }
                return Result.ok(new FlashSaleOrderVO(orderId, FlashSaleStatus.UNCERTAIN,
                        "消息确认超时，订单结果待确认，请稍后查询"));
            }

            log.error("订单消息明确发送失败，准备补偿 Redis: messageId={}, orderId={}",
                    messageId, orderId, e);
            try {
                flashSaleRequestService.markFailed(orderId, e.getMessage());
            } catch (Exception statusException) {
                log.error("记录 FAILED 状态失败，需要人工核对: messageId={}, orderId={}",
                        messageId, orderId, statusException);
            }
            boolean compensated = flashSaleCompensationService.compensate(activityId, userId);
            return Result.fail(compensated
                    ? "下单失败，库存已恢复，请重试"
                    : "下单失败，库存回补异常，请联系客服");
        } catch (Exception e) {
            // 生产者的异常类型不应走到这里；未知异常按“不确定”处理，避免错误回补。
            log.error("发送订单消息出现未知异常，状态不确定: messageId={}, orderId={}",
                    messageId, orderId, e);
            try {
                flashSaleRequestService.markUncertain(orderId, "发送异常，状态不确定");
            } catch (Exception statusException) {
                log.error("记录 UNCERTAIN 状态失败: messageId={}, orderId={}",
                        messageId, orderId, statusException);
            }
            return Result.ok(new FlashSaleOrderVO(orderId, FlashSaleStatus.UNCERTAIN,
                    "订单结果待确认，请稍后查询"));
        }

        return Result.ok(new FlashSaleOrderVO(orderId, FlashSaleStatus.PENDING, PENDING_MESSAGE));
    }

    @Override
    public Result queryOrderStatus(Long orderId) {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            return Result.fail("请先登录");
        }
        Long userId = user.getId();

        FlashSaleRequest request = flashSaleRequestService.getByOrderId(orderId);
        FlashSaleOrder order = getById(orderId);

        if (request == null && order == null) {
            return Result.fail("订单不存在");
        }
        if (order != null && !userId.equals(order.getUserId())) {
            return Result.fail("订单不存在或无权查看");
        }
        if (request != null && !userId.equals(request.getUserId())) {
            return Result.fail("订单不存在或无权查看");
        }

        if (order != null) {
            if (order.getStatus() != null && order.getStatus() == FlashSaleOrderStatus.CANCELLED) {
                return Result.ok(new OrderStatusVO(orderId, FlashSaleStatus.CANCELLED,
                        "订单已超时取消，库存已释放", order));
            }
            return Result.ok(new OrderStatusVO(orderId, FlashSaleStatus.SUCCESS,
                    "下单成功", order));
        }

        String status = request.getStatus();
        if (FlashSaleStatus.FAILED.equals(status)) {
            return Result.ok(new OrderStatusVO(orderId, FlashSaleStatus.FAILED,
                    "下单失败，可联系客服核对后重新处理", null));
        }
        if (FlashSaleStatus.UNCERTAIN.equals(status)) {
            return Result.ok(new OrderStatusVO(orderId, FlashSaleStatus.UNCERTAIN,
                    "消息状态待确认，请稍后查询或联系客服", null));
        }
        if (FlashSaleStatus.SUCCESS.equals(status)) {
            // 理论上不会出现：订单和状态在同一事务。返回非成功，避免前端误判。
            log.error("请求记录为 SUCCESS 但订单不存在: orderId={}, messageId={}",
                    orderId, request.getRequestId());
            return Result.ok(new OrderStatusVO(orderId, FlashSaleStatus.UNCERTAIN,
                    "订单状态待确认，请稍后查询", null));
        }

        return Result.ok(new OrderStatusVO(orderId, FlashSaleStatus.PENDING,
                "订单处理中，请稍后查询", null));
    }
}
