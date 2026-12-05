# business_assistant（智营助手）

基于 Spring Cloud 的 B2B2C 本地生活电商平台：商家入驻开店、管理店铺与商品、发放优惠券、限量秒杀、接单发货；顾客通过小程序端浏览店铺、加购下单、领券抢券、余额支付。全链路服务端计算金额，前后端契约统一。

## 技术栈

| 组件 | 版本 / 用途 |
|---|---|
| Java | 17 |
| Spring Boot | 3.3.5 |
| Spring Cloud | 2023.0.4（Gateway 网关） |
| Spring Cloud Alibaba | 2023.0.3.2（Nacos 注册中心 + 配置中心、OpenFeign） |
| MyBatis-Plus | 3.5.8 |
| MySQL 8 | 每服务独立 database |
| Redis | 会话缓存、业务缓存、防重挡板、秒杀预扣（Lua） |
| RabbitMQ | 秒杀订单异步落库 |
| Hutool / JJWT / Knife4j | 5.8.11 / 0.12.6 / 4.5.0 |
| 阿里云 OSS | 图片对象存储 |
| DeepSeek API | AI 经营分析（OpenAI 兼容接口） |

中间件部署于云服务器，地址由环境变量 `NACOS_SERVER_ADDR` 等注入，仓库内不写明文。

## 模块结构

```
business_assistant (父 pom)
├── ba-common      公共库：Result / PageQuery / PageResult / 异常体系 /
│                  UserContext & CustomerContext（互斥双身份）/ OssTool /
│                  UserInfoInterceptor / GlobalExceptionHandler 等自动配置
├── ba-api         Feign 客户端（User/Shop/Item/Cart/Trade/VoucherClient）+
│                  DefaultFeignConfig（透传 authorization/user-info/user-type）
├── ba-gateway     :8080 —— JWT(RS256) 验签、Redis 会话校验、身份头注入、
│                  Nacos 动态路由、白名单免登录、/inner/ 内部端点无条件拒绝
├── user-service   :8081 —— 商家验证码/密码登录、微信顾客登录、JWT 签发、
│                  用户资料、改密、换绑手机、收货地址、余额（模拟支付）
├── shop-service   :8082 —— 店铺入驻/编辑/logo、店铺与业态分类、缓存版本号失效、
│                  定时预热、AI 经营分析（DeepSeek）
├── item-service   :8083 —— 商品 CRUD/上下架/回收站、分类、库存管理
│                  （补货/报损/盘库）、限量活动划拨与取消、秒杀 Lua 预扣/回补
├── cart-service   :8084 —— 购物车增删改查、勾选、批量操作
├── trade-service  :8086 —— 下单（按店拆单、支持用券锁券）、订单查询
│                  （顾客端/商家端列表与详情）、发货、确认收货、结算试算、
│                  秒杀消息生产与消费落库
├── pay-service    :8085 —— 余额支付、支付单管理
└── voucher-service:8087 —— 券模板管理（创建/上下架/列表）、领券（防超发）、
                   我的券、可用券判定、锁券/核销
```

依赖关系：各服务 → ba-common；跨服务调用一律经 ba-api 的 Feign 客户端。ba-common 中 mybatis-plus、webmvc 等为 provided/optional，保证不连数据库的网关不被污染。

## 环境与启动步骤

1. **JDK 17**：`JAVA_HOME` 指向 JDK 17（Boot 3 最低要求）。
2. **环境变量**：项目根目录 `.env`（已 gitignore），IDEA 运行配置加载（EnvFile 插件或手动设置）：
   ```properties
   NACOS_SERVER_ADDR=<ip:8848>
   NACOS_USERNAME=<nacos用户名>
   NACOS_PASSWORD=<nacos密码>
   REDIS_PASSWORD=<redis密码>
   OSS_KEY_ID=<accessKeyId>
   OSS_KEY_SECRET=<accessKeySecret>
   DEEPSEEK_API_KEY=<大模型密钥>
   ```
3. **Nacos 命名空间**：每个开发者使用自己的 namespace（如 `zjw-dev`），并复制配置：
   `ba-jdbc.yaml`、`ba-swagger.yaml`、`ba-log.yaml`、`ba-redis.yaml`、`ba-exclude.yaml`、`gateway-routes.json`。
4. **密钥文件**（gitignore，keytool 自行生成）：`user-service/src/main/resources/ba.jks`（RSA 私钥，签发用）；user/gateway 的 `ba-public.cer`（公钥，验签用）。
5. **建库**：执行 `sql/` 下脚本（ba-user / ba-shop / ba-item / ba-cart / ba-trade / ba-pay / ba-voucher）。
6. **启动顺序**：user-service → shop/item/cart/trade/pay/voucher-service → ba-gateway。
7. **接口文档**：`http://localhost:8080/{服务路径}/doc.html`，或直连各服务端口 `/doc.html`。

## 认证与鉴权

```
商家：POST /users/login(验证码) 或 /users/login-password(密码) ─┐
顾客：POST /wx/login(code2session) ────────────────────────────┴─→ RSA 私钥签发 JWT(RS256)
                                                                    claim 含 idKind(USER/CUSTOMER)
请求头 authorization: {裸 token，无 Bearer}
  → ba-gateway AuthGlobalFilter：
      1. 路径含 /inner/ —— 无条件 404（内部端点从公网不可达，防白名单误配）
      2. 白名单(ba-exclude.yaml)放行
      3. 公钥验签 + Redis(login:token:{token}) 校验未登出/未过期，滑动续期
      4. 覆盖式注入 user-info={id}、user-type={USER|CUSTOMER} 转发下游
  → 各服务 UserInfoInterceptor：按 type 写入 UserContext 或 CustomerContext（互斥不回退），
    并按 @RequireIdentity(USER_ONLY/CUSTOMER_ONLY/ANY) 做方法级准入（方法覆盖类）
  → 服务间调用由 DefaultFeignConfig 继续透传身份头
```

两套账号（user / wx_user）主键都是自增，靠 idKind 声明区分归属——这是全部越权防线的基础。

## 核心机制速览

**优惠券**
- 领取：Lua 之外采用「条件 UPDATE(stock>0) + uk_user_voucher 唯一索引 + 本地事务」保正确性，Redis Set 作已领挡板让重复请求零 SQL；stock 宁少发不超发（DEFAULT 0，创建强校验 >0）。
- 状态机：1未使用 →（下单原子锁券 WHERE status=1）2已锁定 →（支付回调幂等核销）3已使用；抵扣额 min(面额, 订单额) 在服务端固化进账单。
- 展示：scopeDesc（全场/分类名/部分商品）与有效期文案由后端拼好；持券快照在领取瞬间固化，商家改模板不影响已发券。

**限量秒杀（划拨制）**
- 创建活动时一条条件 UPDATE 原子完成：普通 stock 划拨为 seckill_stock + 归属校验 + 防超拨 + 防覆盖进行中活动；取消活动名额原路回拨。之后秒杀只动活动库存，无双扣纠缠。
- 抢购：Lua 一次往返原子完成判库存/一人一份/扣减/打标 → 预生成雪花 orderId → MQ 异步落库（显式主键 INSERT = 天然幂等闸）；失败反向 Lua 回补（SREM 判重成功才 INCR）。
- 消费者不伪造登录态：消息体携带 customerId/addressId 等业务事实，下游 inner 接口 ANY + 归属参数校验。

**库存管理（商家端）**：补货(+N)、报损(-N，不减成负)、盘库(设绝对值)，均为带 shop_id 条件的原子 UPDATE + 详情缓存失效；编辑商品接口忽略表单 stock，防旧快照覆盖并发扣减。

**缓存体系**：TTL + 空值防穿透 + 版本号 key（INCR 使不可枚举的分页缓存 O(1) 集体失效）+ 凌晨定时预热；写路径同步删除。图片契约：库存 objectName、出口 urlOf() 拼 URL，换桶无需清缓存。

**AI 经营分析**：trade 聚合多维指标（销售额/客单价/履约积压/券核销等）→ 受约束 Prompt（结论仅限给定数据、缺失维度显式声明、只谈经营）→ DeepSeek 输出报告与多轮问答；上下文仅传聚合值，不含订单明细与顾客隐私。

## API 一览（均经网关 :8080）

### user-service `/users` `/wx`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| POST | `/users/code?phone=` | 发送验证码 | 白名单 |
| POST | `/users/login` | 验证码登录（未注册自动建档），data=token | 白名单 |
| POST | `/users/login-password` | 商家密码登录（手机号+密码，须已设密码） | 白名单 |
| GET | `/users/me` | 当前账号信息（Redis 会话） | USER |
| PUT | `/users/change` | 修改密码（BCrypt），成功后强制登出 | USER |
| PUT | `/users/update` / `icon` | 更新资料 / 上传头像 | USER |
| POST | `/users/verify` + PUT `/users/phone` | 验证原号后换绑手机 | USER |
| POST | `/users/logout` | 登出（删 Redis 登录态） | 任意身份 |
| POST | `/wx/login` | 微信顾客登录（code2session，首次自动建档） | 白名单 |
| GET | `/wx/me` | 当前顾客资料 | CUSTOMER |
| GET/POST/DELETE | `/wx/address/**` | 收货地址增删改查、设默认 | CUSTOMER |
| PUT | `/wx/balance/add` | 充值余额 | CUSTOMER |

### shop-service `/shop` `/category-shop` `/shop-ai`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| PUT | `/shop/enter` / `update` / `icon` | 入驻 / 编辑 / logo | USER |
| GET | `/shop/shop` | 当前用户店铺 id（Feign 内部用） | USER |
| GET | `/shop/detail` | 本店详情（缓存） | USER |
| GET | `/shop/public` `/shop/list` `/shop/search` | 店铺公开信息 / 分页 / 关键词搜店 | 免登录 |
| GET | `/category-shop/categories` / `public` | 业态分类（管理/公开） | ANY |
| POST | `/shop-ai/report` `{days}` | AI 经营分析报告 | USER |
| POST | `/shop-ai/ask` `{question,days,history}` | 就本店数据多轮追问 | USER |

### item-service `/items` `/category`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| GET | `/items/info` | 本店商品分页（分类/状态筛选，排序白名单） | USER |
| GET | `/items/public` `/items/detail/{id}` | 顾客端商品列表 / 详情（缓存） | 免登录 |
| POST | `/items/save` / PUT `/items/update` | 新增 / 编辑（编辑不改库存） | USER |
| POST | `/items/status/{id}` | 上下架切换（归属校验 + 删缓存） | USER |
| DELETE | `/items/deleteItem/{id}` / POST `restore/{id}` / DELETE `delete/{id}` | 逻辑删除 / 恢复 / 彻底删除 | USER |
| GET | `/items/recycle` | 回收站分页 | USER |
| GET/PUT | `/items/stock/{id}`、`.../increase`、`.../decrease`、PUT `/items/stock/{id}?stock=` | 查库存 / 补货 / 报损 / 盘库(设绝对值) | USER |
| PUT/GET/DELETE | `/items/limit`、`limit/{id}`、`GET limit`、`GET public/limit` | 设置限量活动(划拨) / 取消(回拨) / 商家列表 / 顾客列表 | USER / 免登录 |
| GET | `/category/categories` / `public?shopId=` | 本店商品分类 | USER / 免登录 |

### cart-service `/carts`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| POST | `/carts/add` | 加入购物车 | CUSTOMER |
| GET | `/carts/list` | 我的购物车分页（含商品快照） | CUSTOMER |
| PUT | `/carts/{id}/quantity` / `{id}/selected` / `selected` | 改数量 / 勾选 / 全选 | CUSTOMER |
| DELETE | `/carts/{id}` / `` | 删一行 / 批量删 | CUSTOMER |

### trade-service `/order`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| POST | `/order` | 下单：{addressId, details, userVoucherId?}，按店拆单，选券则原子锁券并按限量/券后金额落账 | CUSTOMER |
| POST | `/order/seckill?addressId=&itemId=` | 限量秒杀参与：Lua 预扣 → MQ 异步落库，返回预生成订单号 | CUSTOMER |
| GET | `/order/{id}` | 顾客订单详情（明细/物流/优惠明细） | CUSTOMER |
| GET | `/order/list?status=` | 我的订单分页 | CUSTOMER |
| GET | `/order/shop/list?status=` / `shopDetail/{id}` | 商家本店订单列表 / 详情（手机号列表脱敏、详情完整） | USER |
| PUT | `/order/shop/{id}/ship?logisticsNumber=&logisticsCompany=` | 发货（待发货→已发货，写物流单号） | USER |
| PUT | `/order/{id}/receive` | 确认收货（已发货→交易成功） | CUSTOMER |

### pay-service `/pay-orders`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| POST | `/pay-orders/pay` `{orderIds}` | 余额支付：服务端核算金额 → 扣余额 → 标记订单已付（幂等） | CUSTOMER |

### voucher-service `/voucher` `/user-voucher`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| POST | `/voucher/insert` | 创建券模板（默认下架，强校验库存/时限） | USER |
| GET | `/voucher/list` | 本店券分页（含 scopeDesc/validTimeDesc） | USER |
| POST | `/voucher/status/{id}` | 上架/下架（删店铺券缓存） | USER |
| GET | `/voucher/list_shop/{shopId}` | 店铺页在售券列表（缓存，过滤过期） | 免登录 |
| POST | `/user-voucher/receive/{id}` | 领券（防超发+一人一张） | CUSTOMER |
| GET | `/user-voucher/list?status=` | 我的券分页（含适用范围名称明细、有效期文案） | CUSTOMER |
| POST | `/user-voucher/available` `[{itemId,num}]` | 确认订单页可用券试算（不落库）：可用在前、抵扣大的在前，不可用带原因 | CUSTOMER |

## 接口契约约定

- 统一响应 `Result{code,msg,data}`，成功 `code===200`；业务错误码见 `ExceptionEnum`（4xxx 账号 / 5xxx 订单 / 6xxx 店铺商品 / 7xxx 优惠券 / 9xxx 通用）。
- Jackson 全局序列化（ba-common CommonAutoConfiguration）：Long→字符串（防 JS 精度截断）、时间→`yyyy-MM-dd HH:mm:ss`、BigDecimal 数字、枚举 @JsonValue 数字输出；必须 `modulesToInstall` 而非 `modules`。
- Token 裸传不加 Bearer；Controller 统一返回 Result，Service 返回裸业务对象；Feign 签名与对端 Controller 严格一致；同一服务名仅一个 @FeignClient。
- 金额一律 DECIMAL(10,2) 元、服务端计算，前端提交的价格/库存不采信。
- 免登录接口需同时满足两处：Nacos `ba-exclude.yaml`（网关放行）+ `@RequireIdentity(ANY)`（服务端放行）；`/inner/` 路径网关无条件拒绝，仅供服务间 Feign 直连。

## 数据库

| 服务 | database | 关键表 |
|---|---|---|
| user-service | ba-user | user、wx_user、address |
| shop-service | ba-shop | shop、category |
| item-service | ba-item | item（含 seckill_price/seckill_stock）、category |
| cart-service | ba-cart | cart |
| trade-service | ba-trade | order（含 shop_id/user_voucher_id）、order_detail、order_logistics |
| pay-service | ba-pay | pay_order |
| voucher-service | ba-voucher | voucher、user_voucher（uk_user_voucher 唯一索引） |

连接模板在 Nacos `ba-jdbc.yaml`，库名由各服务本地 `ba.db.database` 指定。

## Redis Key 一览

| Key | 用途 |
|---|---|
| `login:token:{token}` | 登录会话（hash），网关滑动续期 |
| `login:code:{phone}` / `user:phone-verify:{userId}` | 验证码 / 换绑凭证 |
| `cache:shop:{id}`、`cache:shop-list:{ver}:…` | 店铺缓存，列表按版本号整体失效 |
| `cache:item:{id}` | 商品详情（存 objectName，出口拼 URL） |
| `cache:voucher:{shopId}` | 店铺在售券列表（含展示文案） |
| `voucher:received:{voucherId}` | 已领顾客 Set（挡板，权威是 DB 唯一索引） |
| `seckill:stock:{itemId}` / `seckill:order:{itemId}` | 秒杀余量 / 已购名单（Lua 原子操作对） |
