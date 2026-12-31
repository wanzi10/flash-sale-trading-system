# 限时抢购交易系统 (Flash Sale Trading System)

> AI 辅助开发的个人后端练习，使用虚构演示数据；在本地验证业务可靠性，并非线上生产系统。

一个以后端可靠性为重点的限时抢购项目：Redis 脚本做资格预占，RabbitMQ 做持久化投递，消费者在数据库事务提交后手动确认，失败重试耗尽后进入死信队列，订单超时未支付自动取消并释放库存。

## 1. 核心链路

```text
POST /flash-order/seckill/{activityId}
  → Redis Lua：库存校验 + 一活动一单 + 预占
  → 生成订单号 / 消息号
  → tb_flash_sale_request 写 PENDING
  → RabbitMQ 发送 persistent 消息
  → Publisher Confirm
  → 返回 orderId + PENDING
  → 消费者数据库事务：扣库存、插订单、状态 SUCCESS
  → 事务提交 → 手动确认
  → 失败重试 3 次 → NACK(false) → DLX → DLQ
```

不宣称“绝对不丢/绝对不重复”。准确语义是：

> **至少一次投递 + 消费端幂等**。

## 2. 技术栈

- Java 8
- Spring Boot 2.7.18
- MyBatis-Plus 3.4.3
- MySQL 8.x
- Redis 6.2+
- RabbitMQ 4.x
- Docker Compose
- JMeter 5.6.3

## 3. 主要能力

- Redis Lua 原子预占，避免并发超卖
- RabbitMQ 持久化消息、发布确认、无法路由退回
- 消费者手动确认，事务提交后才确认消息
- 消费失败重试 3 次（1 次首投 + 2 次重试），耗尽进入死信队列
- 数据库唯一索引 `(user_id, activity_id)` + 订单号主键双重幂等
- 请求状态查询：PENDING / SUCCESS / FAILED / UNCERTAIN / CANCELLED
- 订单超时未支付自动取消，释放数据库和 Redis 库存
- 用户主动取消未支付订单
- 14 个单元测试覆盖主流程和失败分支

## 4. 数据库

```powershell
mysql -uroot -p < sql/01_flash_sale_schema.sql
mysql -uroot -p flash_sale < sql/02_demo_flash_sale.sql
```

表说明：

| 表 | 作用 |
|---|---|
| `tb_user` | 用户 |
| `tb_flash_sale_activity` | 抢购活动 |
| `tb_flash_sale_stock` | 活动库存 |
| `tb_flash_sale_order` | 订单，用户+活动唯一索引 |
| `tb_flash_sale_request` | 请求状态与对账记录 |

## 5. Redis 预热

```bash
redis-cli SET flash:stock:10 100
redis-cli DEL flash:buyers:10
redis-cli HSET login:token:demo-token-1 id 1 nickName demo icon ''
redis-cli EXPIRE login:token:demo-token-1 86400
```

## 6. 启动

```powershell
Copy-Item .env.example .env
# 编辑 .env：MySQL 密码、RabbitMQ 用户名/密码
docker compose up -d
.\scripts\run-local.ps1 -SkipTests
```

应用默认端口：`8081`。

## 7. 接口

### 7.1 创建活动

```http
POST /flash-sale/activities
Content-Type: application/json

{
  "title": "100 元限时抢购券",
  "subTitle": "限量 100 份",
  "rules": "每人限购 1 份",
  "payValue": 1000,
  "actualValue": 2000,
  "stock": 100,
  "beginTime": "2026-12-10T10:00:00",
  "endTime": "2026-12-31T23:59:59"
}
```

### 7.2 秒杀

```http
POST /flash-order/seckill/10
authorization: demo-token-1
```

成功受理返回：

```json
{
  "success": true,
  "data": {
    "orderId": 503537419344,
    "status": "PENDING",
    "message": "请求已受理，订单处理中，请稍后查询"
  }
}
```

### 7.3 查询状态

```http
GET /flash-order/{orderId}/status
authorization: demo-token-1
```

### 7.4 取消未支付订单

```http
POST /flash-order/{orderId}/cancel
authorization: demo-token-1
```

## 8. 订单超时取消

- 默认超时时间：15 分钟，可通过 `ORDER_TIMEOUT_MINUTES` 覆盖
- 扫描间隔：60 秒，可通过 `ORDER_TIMEOUT_SCAN_MS` 覆盖
- 定时任务查询 `status=1` 且超过超时时间的订单
- 取消使用条件更新 `status=1 → status=4`，只有更新成功的线程释放库存
- 数据库库存 +1，Redis 库存同步归还
- 当前业务规则是“一人一单”：取消后只释放库存，不恢复该用户的购买资格，避免恶意占用库存；如果以后允许取消后重购，需要调整数据库唯一索引策略

## 9. 测试与压测

```powershell
mvn -f hm-dianping/pom.xml test
```

当前：14 个单元测试通过，覆盖脚本分支、PENDING 失败补偿、明确发送失败补偿、确认超时不补偿、手动确认、重复键、事务失败 3 次后拒绝、发布确认分类。

JMeter 计划：`jmeter/seckill.jmx`，路径已改为 `/flash-order/seckill/{activityId}`。

## 10. 已知限制

1. 至少一次投递，不是恰好一次。
2. 没有事务性发件箱，存在崩溃窗口。
3. PENDING/UNCERTAIN 需要定时或人工对账。
4. RabbitMQ 单节点，不是机器级高可用。
5. 取消只释放库存，不恢复用户购买资格。
6. 压测是单机开发环境数据，不能外推生产容量。


## GitHub 发布说明
本仓库仅包含当前源码与可复现配置。未上传本机的真实或测试 token、运行记录、数据库、压测原始报告。运行 JMeter 前请先生成独立演示账号的 Redis Token，以 `token` 为 CSV 首行，并将真实测试值保存在本地 `jmeter/data/tokens.csv`；参考 `jmeter/data/tokens.example.csv`（仅占位符）。不要使用真实账号或向生产环境压测。
