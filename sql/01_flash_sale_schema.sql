-- ============================================================
-- 限时抢购交易系统：数据库初始化脚本
-- MySQL 8.x，执行前请创建数据库 flash_sale
-- ============================================================

CREATE DATABASE IF NOT EXISTS `flash_sale`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `flash_sale`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS `tb_flash_sale_request`;
DROP TABLE IF EXISTS `tb_flash_sale_order`;
DROP TABLE IF EXISTS `tb_flash_sale_stock`;
DROP TABLE IF EXISTS `tb_flash_sale_activity`;
DROP TABLE IF EXISTS `tb_user`;

CREATE TABLE `tb_user` (
    `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `phone` varchar(11) NOT NULL COMMENT '手机号',
    `password` varchar(128) NULL DEFAULT NULL COMMENT '密码',
    `nick_name` varchar(32) NOT NULL COMMENT '昵称',
    `icon` varchar(255) NOT NULL DEFAULT '' COMMENT '头像',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_phone` (`phone`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户表';

CREATE TABLE `tb_flash_sale_activity` (
    `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '活动id',
    `title` varchar(128) NOT NULL COMMENT '活动标题',
    `sub_title` varchar(255) NULL DEFAULT NULL COMMENT '副标题',
    `rules` varchar(1024) NULL DEFAULT NULL COMMENT '活动规则',
    `pay_value` bigint NOT NULL DEFAULT 0 COMMENT '支付金额，单位分',
    `actual_value` bigint NOT NULL DEFAULT 0 COMMENT '抵扣金额，单位分',
    `type` tinyint NOT NULL DEFAULT 1 COMMENT '活动类型：1 限时抢购',
    `status` tinyint NOT NULL DEFAULT 1 COMMENT '状态：1 上架，0 下架',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_create` (`status`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '限时抢购活动';

CREATE TABLE `tb_flash_sale_stock` (
    `activity_id` bigint UNSIGNED NOT NULL COMMENT '活动id',
    `stock` int NOT NULL COMMENT '剩余库存',
    `begin_time` timestamp NOT NULL COMMENT '开始时间',
    `end_time` timestamp NOT NULL COMMENT '结束时间',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`activity_id`),
    CONSTRAINT `chk_stock_non_negative` CHECK (`stock` >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '活动库存';

CREATE TABLE `tb_flash_sale_order` (
    `id` bigint NOT NULL COMMENT '订单号',
    `user_id` bigint UNSIGNED NOT NULL COMMENT '用户id',
    `activity_id` bigint UNSIGNED NOT NULL COMMENT '活动id',
    `pay_type` tinyint NOT NULL DEFAULT 1 COMMENT '支付方式',
    `status` tinyint NOT NULL DEFAULT 1 COMMENT '1 未支付，2 已支付，3 已核销，4 已取消',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `pay_time` timestamp NULL DEFAULT NULL,
    `use_time` timestamp NULL DEFAULT NULL,
    `refund_time` timestamp NULL DEFAULT NULL,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_activity` (`user_id`, `activity_id`),
    KEY `idx_status_create` (`status`, `create_time`),
    KEY `idx_activity` (`activity_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '限时抢购订单';

CREATE TABLE `tb_flash_sale_request` (
    `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `request_id` varchar(32) NOT NULL COMMENT '消息唯一标识',
    `order_id` bigint NOT NULL COMMENT '订单号',
    `user_id` bigint UNSIGNED NOT NULL COMMENT '用户id',
    `activity_id` bigint UNSIGNED NOT NULL COMMENT '活动id',
    `status` varchar(20) NOT NULL COMMENT 'PENDING/SUCCESS/FAILED/UNCERTAIN/CANCELLED',
    `error_msg` varchar(500) NULL DEFAULT NULL COMMENT '失败原因',
    `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_request_id` (`request_id`),
    UNIQUE KEY `uk_request_order_id` (`order_id`),
    KEY `idx_user_activity` (`user_id`, `activity_id`),
    KEY `idx_status_create` (`status`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '抢购请求状态与对账记录';

SET FOREIGN_KEY_CHECKS = 1;
