/*
 Navicat Premium Data Transfer

 Source Server         : cloud
 Source Server Type    : MySQL
 Source Server Version : 80027 (8.0.27)
 Source Host           : 【云服务器IP】:3306
 Source Schema         : ba-voucher

 Target Server Type    : MySQL
 Target Server Version : 80027 (8.0.27)
 File Encoding         : 65001

 Date: 14/11/2026 21:27:07
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ===================================================================
-- 本文件与线上 ba-voucher.voucher 表对齐（以实际列为准，只新增 user_voucher）。
--
-- voucher 相对原始导出的唯一改动：valid_type 默认值 0 -> 1。
--   注释里只有 1/2 两个取值，DEFAULT 0 会让新建的券落到未定义状态
--   （与刚修过的 order.status=0 同类问题）。存量修正：
--     UPDATE `voucher` SET valid_type = 1 WHERE valid_type = 0;
--
-- ⚠️ 三点提醒：
--   1) id / shop_id / stock 是 bigint UNSIGNED，而其他表的 id 都是 signed bigint。
--      Java 侧统一映射成 Long，接近上限时溢出；跨表比较也可能出现意外符号。
--      本次没有擅自改（涉及存量迁移），但建议后续统一为 signed。
--   2) threshold 原本是 NULL 可空，线上已改为 NOT NULL —— 与本文件一致。
--   3) 表里没有 per_user_limit：每人限领只能靠 user_voucher 的唯一索引实现（即固定限领 1 张）。
-- ===================================================================

-- ----------------------------
-- Table structure for voucher
-- ----------------------------
DROP TABLE IF EXISTS `voucher`;
CREATE TABLE `voucher`  (
  `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `shop_id` bigint UNSIGNED NULL DEFAULT NULL COMMENT '商铺id,空则为平台券（跨店：整张券的抵扣额记到金额最大的那一单）',
  `title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '代金券标题',
  `sub_title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '副标题',
  `rules` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '使用规则',
  --NOT NULL DEFAULT 0：无门槛用 0 表示，不允许再用 NULL（两种空值会让判断写成两处且极易漏一处）
  `threshold` decimal(10, 2) NOT NULL DEFAULT 0.00 COMMENT '使用门槛（元）；0 表示无门槛。平台券按本次下单总金额判断',
  `actual_value` decimal(10, 2) NOT NULL COMMENT '抵扣金额（元）',
  `scope_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '适用范围，ALL / CATEGORY / ITEM',
  `scope_ref` json NOT NULL COMMENT '适用的分类或商品 id 列表；scope_type=ALL 时存 []',
  --默认值必须是 1：0 不在取值集合内，会让新建的券落到未定义状态（与刚修过的 order.status=0 同类问题）
  `valid_type` tinyint NOT NULL DEFAULT 1 COMMENT '1=FIXED(固定日期) 2=RELATIVE(领取后N天)',
  `start_time` datetime NULL DEFAULT NULL COMMENT '开始日期',
  `end_time` datetime NULL DEFAULT NULL COMMENT '结束日期',
  `valid_day` int NULL DEFAULT NULL COMMENT '有效天数（valid_type=2 时使用）',
  --库存只此一列。刻意让它 DEFAULT 0：漏填的后果是"券领不出去"（少发），
  --而不是"无限领取"（超发）—— 少发可补救，超发要追回已发出的券，代价不对等。
  `stock` bigint NOT NULL DEFAULT 0 COMMENT '剩余可领数量。扣减靠条件 UPDATE ... WHERE stock > 0 防超发；0=已抢光',
  `status` tinyint UNSIGNED NOT NULL DEFAULT 1 COMMENT '1,上架; 2,下架; 3,过期',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  --商家后台按店铺列券是最高频查询；status 在前便于"某店进行中的券"走同一索引
  INDEX `idx_shop_status` (`shop_id`, `status`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 14 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Dynamic;


-- ----------------------------
-- Table structure for user_voucher（新增：用户持券）
--
-- 为什么必须有这张表：voucher 只描述"券长什么样"，无法回答
-- "谁领了、还剩几张、这张是否已被某笔订单占用"。缺它就做不了领券与核销。
-- ----------------------------
DROP TABLE IF EXISTS `user_voucher`;
CREATE TABLE `user_voucher`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '顾客id (wx_user.id)。⚠️不是 user.id，两套自增主键会串号',
  `voucher_id` bigint UNSIGNED NOT NULL COMMENT '券模板id (voucher.id)',

  -- ↓↓↓ 领取瞬间的快照：商家事后改面额/门槛，不能影响已经发到用户手里的券 ↓↓↓
  `shop_id` bigint UNSIGNED NULL DEFAULT NULL COMMENT '店铺id快照，NULL=平台券。冗余以便按店过滤可用券而不 join',
  `title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '标题快照',
  `threshold` decimal(10, 2) NOT NULL COMMENT '门槛快照（元）',
  `actual_value` decimal(10, 2) NOT NULL COMMENT '抵扣金额快照（元）',
  `scope_type` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '适用范围快照',
  `scope_ref` json NOT NULL COMMENT '适用商品/分类快照',
  -- ↑↑↑ 快照结束 ↑↑↑

  `status` tinyint NOT NULL DEFAULT 1 COMMENT '1未使用 2已锁定(下单未支付) 3已使用 4已过期',
  --双花防护：并发下两笔订单用同一张券，靠 status 前置条件让只有一个成功
  `lock_order_id` bigint NULL DEFAULT NULL COMMENT '锁定/使用该券的订单id；核销后仍保留用于追溯',
  --平台券跨多单时，抵扣额整笔记在这一单上（规则：金额最大的单，相同则 shop_id 小的）。
  --刻意不用 JSON 分摊明细：既然不拆分，就不需要记录比例，一个外键足够且不会与 lock_order_id 不一致。
  `applied_order_id` bigint NULL DEFAULT NULL COMMENT '实际记账的那笔订单id（平台券为其中最大的一单）',
  `applied_amount` decimal(10, 2) NULL DEFAULT NULL COMMENT '该单实际抵扣金额 = min(actual_value, 该单金额)',

  `receive_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '领取时间',
  `expire_time` datetime NOT NULL COMMENT '失效时间。RELATIVE 型在领取时算出并固化，之后改模板不影响已发的券',
  `use_time` datetime NULL DEFAULT NULL COMMENT '使用时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  --防重复领取：voucher 表没有 per_user_limit 列，所以限领张数固定为 1，由这条唯一索引兜并发。
  --比"先 COUNT 再 INSERT"可靠 —— 后者在并发下两个线程都能通过检查。
  UNIQUE INDEX `uk_user_voucher` (`user_id`, `voucher_id`) USING BTREE,
  --结算页"本店可用券"查询路径：user_id + status 过滤，expire_time 排序
  INDEX `idx_user_status_expire` (`user_id`, `status`, `expire_time`) USING BTREE,
  --按订单反查用了哪张券（退款退券时用）
  INDEX `idx_lock_order` (`lock_order_id`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Dynamic;

SET FOREIGN_KEY_CHECKS = 1;

-- ===================================================================
-- ⚠️ 执行前必读
--
-- 1) voucher 部分含 DROP TABLE，会清空现有 13 条数据。
--    若线上已是截图的结构，只需补 valid_type 默认值与存量修正：
--      ALTER TABLE `voucher` MODIFY valid_type TINYINT NOT NULL DEFAULT 1;
--      UPDATE `voucher` SET valid_type = 1 WHERE valid_type = 0;
--    user_voucher 是新表，直接建即可。
--
-- 2) stock DEFAULT 0 是刻意的：漏填的后果是"券领不出去"（少发），
--    而不是"无限领取"（超发）。少发商家自己改一下就好，超发要追回已发出的券，代价不对等。
--    代价：新建券后必须显式设置库存才能领，服务层应在创建时强校验 stock > 0 并给出提示。
--
-- 3) 平台券（shop_id IS NULL）的抵扣记账规则 —— 不拆分金额：
--      - 从本次下单的多张订单里选「金额最大」的那一单，整张券记在它身上
--      - 金额相同时取 shop_id 较小的那一单（保证结果确定，不随查询顺序漂移）
--      - applied_amount = min(actual_value, 该单金额)，不会出现负账单
--      - 门槛判断用「本次下单总额」，不是逐单判断（否则跨店凑单无意义）
--      - 只有被记账的那一单关联这张券；退其他单不影响券，退这一单则券不退回（视为已消耗）
--    ⚠️ 副作用：面额大于最大单金额时超出部分作废。已确认这是可接受的取舍。
--
-- 4) id / shop_id / stock 是 bigint UNSIGNED，而其他表的 id 全是 signed bigint。
--    Java 侧统一映射成 Long，接近上限会溢出、跨表比较可能出现符号问题。
--    本次没擅自改动（涉及存量迁移），建议后续统一。
-- ===================================================================

