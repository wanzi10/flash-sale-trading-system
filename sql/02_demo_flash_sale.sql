-- ============================================================
-- 演示数据：限时抢购活动 + 测试用户
-- 在 flash_sale 数据库执行
-- ============================================================

USE `flash_sale`;

INSERT INTO `tb_user` (`id`, `phone`, `nick_name`, `icon`)
VALUES (1, '13800000001', '演示用户', '')
ON DUPLICATE KEY UPDATE `nick_name` = VALUES(`nick_name`);

INSERT INTO `tb_flash_sale_activity`
(`id`, `title`, `sub_title`, `rules`, `pay_value`, `actual_value`, `type`, `status`)
VALUES
(10, '100 元限时抢购券', '演示活动：限量 100 份', '每个用户限购 1 份；演示数据仅供本地开发', 1000, 2000, 1, 1)
ON DUPLICATE KEY UPDATE
    `title` = VALUES(`title`),
    `status` = 1;

INSERT INTO `tb_flash_sale_stock`
(`activity_id`, `stock`, `begin_time`, `end_time`)
VALUES
(10, 100, DATE_SUB(NOW(), INTERVAL 1 HOUR), DATE_ADD(NOW(), INTERVAL 1 DAY))
ON DUPLICATE KEY UPDATE
    `stock` = 100,
    `begin_time` = DATE_SUB(NOW(), INTERVAL 1 HOUR),
    `end_time` = DATE_ADD(NOW(), INTERVAL 1 DAY);

-- Redis 需要同步预热库存和用户集合：
-- SET flash:stock:10 100
-- DEL flash:buyers:10
