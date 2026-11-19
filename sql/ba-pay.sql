-- ===================================================================
-- 支付单表（ba-pay）—— 支持"一张支付单覆盖多个业务订单"
--
-- 为什么必须改结构：下单已按店铺拆单，购物车跨 3 家店会产生 3 个 orderId，
-- 但用户只按一次"立即支付"。原 uk_biz_order_no 唯一索引在结构上只能一对一，
-- 装不下合并支付。
--
-- 支付方式：本期为「扣顾客余额」的模拟实现（无第三方），
-- 将来接微信只需替换 pay-service 里那一步调用，本表与流程不动。
-- ===================================================================

SET NAMES utf8mb4;

DROP TABLE IF EXISTS `pay_order`;
CREATE TABLE `pay_order`  (
  `id`              bigint        NOT NULL COMMENT '主键（雪花，MP ASSIGN_ID）',
  --合并支付：一个支付单可覆盖多张业务订单。
  --⚠️ 原来这里是 bigint + UNIQUE，只能关联一张订单；改成逗号分隔串后唯一约束移到 pay_order_no 上
  `biz_order_nos`   varchar(512)  NOT NULL COMMENT '业务订单号列表，逗号分隔（如 "1001,1002,1003"）',
  `pay_order_no`    bigint        NOT NULL COMMENT '支付单号（本系统生成并传给支付渠道；回调时靠它定位记录）',
  `biz_user_id`     bigint        NOT NULL COMMENT '支付用户id (wx_user.id)',
  --金额口径与 order.total_fee / wx_user.balance 一致：DECIMAL 元
  `amount`          DECIMAL(10,2) NOT NULL COMMENT '支付金额（元）= 各订单 total_fee 之和',
  --默认值从 0 改成 1：0（待提交）这个态在本系统里不会出现，留着会让"脏数据读到 null 枚举"
  `status`          tinyint       NOT NULL DEFAULT 1 COMMENT '支付状态：1待支付 2支付超时或取消 3支付成功',
  `result_code`     varchar(32)   NULL DEFAULT '' COMMENT '渠道返回业务码',
  `result_msg`      varchar(255)  NULL DEFAULT '' COMMENT '渠道返回提示信息',
  `pay_success_time` datetime     NULL DEFAULT NULL COMMENT '支付成功时间',
  `pay_over_time`   datetime      NOT NULL COMMENT '支付超时时间',
  `create_time`     datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`     datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_delete`       tinyint       NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除 1-已删除',
  PRIMARY KEY (`id`) USING BTREE,
  --支付单号全局唯一：这是幂等锚点，重复回调靠它 + status 前置条件保证只生效一次
  UNIQUE INDEX `uk_pay_order_no` (`pay_order_no`) USING BTREE,
  --兜底任务扫"待支付且已过超时时间"
  INDEX `idx_status_overtime` (`status`, `pay_over_time`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '支付订单' ROW_FORMAT = Dynamic;

-- ⚠️ 三个设计说明：
-- 1) biz_order_nos 用逗号串而不是中间表：本期查询只有"按支付单找订单"这一个方向，
--    不需要反查"某订单属于哪个支付单"。若将来要做订单维度的对账/退款统计，
--    再建 pay_order_item 关联表（届时从这列回填数据即可）。
-- 2) id 与 pay_order_no 是两个不同的值：id 是本地自增/雪花主键，
--    pay_order_no 是给外部看的支付单号。刻意分开，避免换存储方案时对外编号变化。
-- 3) 没有 creater/updater 列：支付单只由系统写入，人工审计走日志。
