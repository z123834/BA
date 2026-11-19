-- 收货地址表规整（ba-user 库）
-- 前提：address 仅存放微信顾客(wx_user.id)的地址，商家不使用本表。
--   ⚠️ user_id 与商家 user.id 都是自增，靠约定隔离是脆弱的；若将来商家也要存地址，
--   必须加 user_type 列或改用独立表，否则同号会共用同一批地址。

ALTER TABLE `address`
    --1. is_default: varchar(1) -> tinyint。'1'/'0' 转 1/0，MySQL 隐式转换即可，无需手工清洗
    MODIFY COLUMN `is_default` TINYINT NULL DEFAULT 0 COMMENT '是否默认地址：1-是，0-否',

    --2.核心字段补 NOT NULL。原表全部可空，脏数据会让下单时才发现地址不完整
    MODIFY COLUMN `user_id`   BIGINT       NOT NULL COMMENT '顾客ID (wx_user.id)',
    MODIFY COLUMN `province`  VARCHAR(20)  NOT NULL COMMENT '省',
    MODIFY COLUMN `city`      VARCHAR(20)  NOT NULL COMMENT '市',
    MODIFY COLUMN `town`      VARCHAR(20)  NOT NULL COMMENT '县/区',
    MODIFY COLUMN `mobile`    VARCHAR(20)  NOT NULL COMMENT '手机号',
    MODIFY COLUMN `street`    VARCHAR(255) NOT NULL COMMENT '详细地址',
    MODIFY COLUMN `contact`   VARCHAR(50)  NOT NULL COMMENT '联系人',

    --3.可选字段保留可空
    MODIFY COLUMN `notes`     VARCHAR(255) NULL COMMENT '备注';

--4.省市区原本是 varchar(10)，utf8 下只够 10 个字符，"内蒙古自治区"+少数民族长地名会被截断，上面已放宽到 20

--5.按用户查地址是本表唯一的高频访问路径，且"设默认"要按 (user_id, is_default) 定位，补联合索引
ALTER TABLE `address`
    ADD INDEX `idx_user_default` (`user_id`, `is_default`);

-- ⚠️ 执行前先确认存量数据能过 NOT NULL：
--    SELECT COUNT(*) FROM address WHERE user_id IS NULL OR province IS NULL OR city IS NULL
--        OR town IS NULL OR mobile IS NULL OR street IS NULL OR contact IS NULL;
--    有结果就得先补齐或删掉，否则这条 ALTER 直接失败。
