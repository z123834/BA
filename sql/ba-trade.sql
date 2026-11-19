-- ===================================================================
-- 订单相关表改造（对齐 item 表实际字段）
-- 库：ba-trade / ba-pay
--
-- 三项决策：
--   1) 金额统一用 DECIMAL(10,2) 元 —— 与 Item.price(BigDecimal) 直接对齐，
--      不再做"分/元"转换（原 int 分 与 BigDecimal 元 混用是本项目反复出现的坑）
--   2) order_detail 按 item 真实字段存快照，删掉 item 里不存在的 spec
--   3) order.id 用雪花 id（保留 NOT NULL 无默认值，由 MP @TableId(ASSIGN_ID) 填充）
-- ===================================================================

SET NAMES utf8mb4;

-- ⚠️⚠️ 执行前必读三件事 ⚠️⚠️
--
-- 1) 本文件用 DROP TABLE，会**清空存量数据**（order_detail 原本 AUTO_INCREMENT=34，说明有记录）。
--    若要保留历史订单，改用文末的 ALTER 版本，别直接跑这个文件。
--
-- 2) `order` 是 MySQL 保留字。建表/查询必须反引号；Java 侧 PO 要写成
--      @TableName("`order`")
--    否则 MP 生成 "INSERT INTO order ..." 直接语法错误（已实测确认）。
--    更省心的做法：把表名改成 trade_order，避开所有反引号陷阱。
--
-- 3) 金额从"分(int)"改成"元(DECIMAL)"，如果保留旧数据，数值要除以 100：
--      UPDATE `order` SET total_fee = total_fee / 100;
--      UPDATE order_detail SET price = price / 100;
--    漏了这一步，4.88 元的商品会变成 488 元。

-- ----------------------------
-- 订单主表
-- ----------------------------
DROP TABLE IF EXISTS `order`;
CREATE TABLE `order`  (
  `id`          bigint        NOT NULL COMMENT '订单id（雪花，MP ASSIGN_ID 生成，非自增）',
  --金额改为元：与 Item.price 同类型同单位，下单时直接相加，无需 *100
  `total_fee`   DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '订单总金额（元）。⚠️服务端按商品快照重算，绝不采信前端提交值',
  `post_fee`    DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '运费（元）。本期不做配送计费，恒为 0，先留列避免将来 ALTER',
  `user_id`     bigint        NOT NULL COMMENT '顾客id (wx_user.id)。⚠️不是 user.id —— 两套自增主键会串号',
  `status`      tinyint       NOT NULL DEFAULT 1 COMMENT '1未付款 2已付款未发货 3已发货未确认 4交易成功 5交易取消/关闭 6已结束(已评价)',
  `create_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `pay_time`    datetime      NULL DEFAULT NULL COMMENT '支付时间',
  `consign_time` datetime     NULL DEFAULT NULL COMMENT '发货时间',
  `end_time`    datetime      NULL DEFAULT NULL COMMENT '交易完成时间',
  `close_time`  datetime      NULL DEFAULT NULL COMMENT '交易关闭时间',
  `comment_time` datetime     NULL DEFAULT NULL COMMENT '评价时间',
  `update_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  --超时取消扫表走这条：条件顺序必须 status 在前才能用上（配合 WHERE status=1 AND create_time < ?）
  INDEX `idx_status_create` (`status`, `create_time`) USING BTREE,
  --"我的订单"列表是最高频查询，按用户+时间倒序
  INDEX `idx_user_create` (`user_id`, `create_time`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '订单' ROW_FORMAT = Dynamic;


-- ----------------------------
-- 订单明细（商品快照）
-- ----------------------------
DROP TABLE IF EXISTS `order_detail`;
CREATE TABLE `order_detail`  (
  `id`          bigint        NOT NULL AUTO_INCREMENT COMMENT '明细id',
  `order_id`    bigint        NOT NULL COMMENT '订单id',
  `item_id`     bigint        NOT NULL COMMENT '商品id (item.id)',
  `shop_id`     bigint        NOT NULL COMMENT '店铺id（冗余，结算/售后按店分组用）',
  `num`         int           NOT NULL COMMENT '购买数量',
  -- ↓↓↓ 下单瞬间的商品快照：商品改名/改价/删除都不能影响历史订单 ↓↓↓
  `name`        varchar(256)  NOT NULL COMMENT '商品名称快照 (item.name)',
  `sub_title`   varchar(256)  NULL DEFAULT '' COMMENT '副标题/卖点快照 (item.sub_title)',
  `price`       DECIMAL(10,2) NOT NULL COMMENT '成交单价快照（元）(item.price)',
  `unit`        varchar(16)   NULL DEFAULT '' COMMENT '计量单位快照 (item.unit)，如 斤/盒/件',
  `image`       varchar(256)  NULL DEFAULT '' COMMENT '主图 objectName 快照 (item.main_image)。存 key 不存 URL，出口拼',
  `category_id` bigint        NULL DEFAULT NULL COMMENT '下单时的商品分类快照 (item.category_id)，售后归因用',
  `item_status` tinyint       NULL DEFAULT NULL COMMENT '下单时商品上下架状态快照 (item.status)',
  `create_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_order_id` (`order_id`) USING BTREE,
  --商家按店看自己卖过什么，这是后台高频查询
  INDEX `idx_shop_create` (`shop_id`, `create_time`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '订单明细（商品快照）' ROW_FORMAT = Dynamic;


-- ----------------------------
-- 订单物流/收货地址
-- ----------------------------
DROP TABLE IF EXISTS `order_logistics`;
CREATE TABLE `order_logistics`  (
  `order_id`          bigint        NOT NULL COMMENT '订单id，与订单表一对一',
  `address_id`        bigint        NULL DEFAULT NULL COMMENT '来源地址id (address.id)，仅溯源用；发货以本表快照为准',
  `logistics_number`  varchar(32)   NULL DEFAULT '' COMMENT '物流单号',
  `logistics_company` varchar(64)   NULL DEFAULT '' COMMENT '物流公司名称',
  -- ↓↓↓ 收货信息必须是快照：用户事后改了默认地址，不能改变已下单的收货地 ↓↓↓
  `contact`           varchar(50)   NOT NULL COMMENT '收件人快照',
  `mobile`            varchar(20)   NOT NULL COMMENT '收件人手机号快照',
  `province`          varchar(20)   NOT NULL COMMENT '省快照',
  `city`              varchar(32)   NOT NULL COMMENT '市快照',
  `town`              varchar(32)   NOT NULL COMMENT '区/县快照',
  `street`            varchar(256)  NOT NULL COMMENT '详细地址快照',
  `notes`             varchar(255)  NULL DEFAULT NULL COMMENT '收货备注快照 (address.notes)',
  `create_time`       datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`       datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`order_id`) USING BTREE,
  INDEX `idx_logistics_number` (`logistics_number`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '订单物流与收货地址' ROW_FORMAT = Dynamic;


-- ===================================================================
-- ba-pay：支付单也要跟着改口径，否则两边单位不一致会算错钱
-- ===================================================================
-- USE `ba-pay`;

DROP TABLE IF EXISTS `pay_order`;
CREATE TABLE `pay_order`  (
  `id`              bigint        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `biz_order_no`    bigint        NOT NULL COMMENT '业务订单号 (= order.id)',
  --原定义是 bigint NOT NULL DEFAULT 0 + UNIQUE，两条"待提交"记录都会插 0 -> Duplicate entry。
  --改成可空：NULL 不参与唯一约束，占位问题消失
  `pay_order_no`    bigint        NULL DEFAULT NULL COMMENT '支付单号（第三方返回前为空）',
  `biz_user_id`     bigint        NOT NULL COMMENT '支付用户id (wx_user.id)',
  `amount`          DECIMAL(10,2) NOT NULL COMMENT '支付金额（元），与 order.total_fee 同口径',
  `status`          tinyint       NOT NULL DEFAULT 0 COMMENT '0待提交 1待支付 2支付超时或取消 3支付成功',
  `result_code`     varchar(32)   NULL DEFAULT '' COMMENT '第三方返回业务码',
  `result_msg`      varchar(255)  NULL DEFAULT '' COMMENT '第三方返回提示信息',
  `pay_success_time` datetime     NULL DEFAULT NULL COMMENT '支付成功时间',
  `pay_over_time`   datetime      NOT NULL COMMENT '支付超时时间',
  `create_time`     datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_delete`       tinyint       NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除 1-已删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_biz_order_no` (`biz_order_no`) USING BTREE,
  UNIQUE INDEX `uk_pay_order_no` (`pay_order_no`) USING BTREE,
  --兜底任务扫"待支付且已过超时时间"的记录
  INDEX `idx_status_overtime` (`status`, `pay_over_time`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '支付订单' ROW_FORMAT = Dynamic;

-- ----------------------------
-- 2026-11-16 券核销链路：order 表加 user_voucher_id
-- 核销回调只带 orderId，靠这列反查用的是哪张券（不跨库 join）。NULL=该单没用券。
-- ----------------------------
ALTER TABLE `order` ADD COLUMN `user_voucher_id` bigint NULL DEFAULT NULL COMMENT '使用的持券id (user_voucher.id)，NULL=未用券' AFTER `user_id`;

-- ----------------------------
-- 2026-11-17 商家端订单列表：order 表加 shop_id（一店一单，建单时落主表，查询直走这列）
-- ⚠️ 先执行本 ALTER + 回填，再重启 trade-service —— 顺序反了会把 order 表所有读写打挂
-- ----------------------------
ALTER TABLE `order` ADD COLUMN `shop_id` bigint NULL DEFAULT NULL COMMENT '店铺id（拆单后一店一单，建单时必写）' AFTER `post_fee`;
ALTER TABLE `order` ADD INDEX `idx_shop_create` (`shop_id`, `create_time`);

-- 存量回填：从明细快照取店（每单一店，MAX 只是聚合语法需要）。回填完可把该列改 NOT NULL。
UPDATE `order` o
SET o.shop_id = (SELECT MAX(d.shop_id) FROM order_detail d WHERE d.order_id = o.id)
WHERE o.shop_id IS NULL;
