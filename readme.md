# business_assistant（智营助手）

基于 Spring Cloud 的微服务项目：商家可在平台上开店、管理店铺分类与商品（上下架、按状态/分类分页查询），登录采用手机号验证码 + JWT。

## 技术栈

| 组件 | 版本 |
|---|---|
| Java | 17 |
| Spring Boot | 3.3.5 |
| Spring Cloud | 2023.0.4 |
| Spring Cloud Alibaba | 2023.0.3.2 |
| MyBatis-Plus | 3.5.8 |
| Hutool | 5.8.11 |
| JJWT | 0.12.6 |
| Knife4j（OpenAPI3 jakarta） | 4.5.0 |

中间件（云服务器地址由环境变量 `NACOS_SERVER_ADDR` 注入，不在仓库中写明）：Nacos 2.1.0（注册中心 + 配置中心）、MySQL、Redis。

## 模块结构

```
business_assistant (父 pom)
├── ba-common     公共库：Result / PageQuery / PageResult / 异常体系 / UserContext
│                 自动配置：MVC拦截器、安全、MyBatis-Plus分页、全局异常处理
├── ba-api        Feign 客户端（UserClient）+ Feign 配置（透传 user-info 头）
├── ba-gateway    网关 :8080 —— JWT 验签、Redis 校验登录态、注入 user-info、动态路由
├── user-service  :8081 —— 验证码登录、JWT 签发、用户信息、改密、登出、查店铺id
├── shop-service  :8082 —— 店铺详情（Redis 缓存）
└── item-service  :8083 —— 商品列表/详情（缓存）、分类列表、上下架
```

依赖关系：各服务 → ba-common；item-service → ba-api（Feign 调 user-service）。
ba-common 中 mybatis-plus、webmvc 等均为 provided/optional，保证不连数据库的网关不被污染。

## 环境与启动步骤

1. **JDK 17**：确认 `JAVA_HOME` 指向 JDK 17（Boot 3 最低要求 17）。
2. **环境变量**：项目根目录创建 `.env`（已被 gitignore）：
   ```properties
   NACOS_SERVER_ADDR=<ip:8848>
   NACOS_USERNAME=<nacos用户名>
   NACOS_PASSWORD=<nacos密码>
   REDIS_PASSWORD=<redis密码>
   ```
   IDEA 需在运行配置中加载（或安装 EnvFile 插件 / 手动设置 Environment variables）。
3. **Nacos 命名空间**：每个开发者使用自己的 namespace（如 `zjw-dev`），并把下列配置复制到该空间：
   `ba-jdbc.yaml`、`ba-swagger.yaml`、`ba-log.yaml`、`ba-redis.yaml`、`ba-exclude.yaml`、`gateway-routes.json`
4. **密钥文件**（gitignore，需自行生成后放到对应 resources）：
   - `user-service/src/main/resources/ba.jks`（私钥，签发用）
   - `user-service` 与 `ba-gateway` 的 `ba-public.cer`（公钥，验签用）
   ```powershell
   keytool -genkeypair -alias ba -keyalg RSA -keysize 2048 -dname "cn=ba" -validity 36500 -keystore ba.jks -storepass <pwd> -keypass <pwd>
   keytool -exportcert -alias ba -keystore ba.jks -storepass <pwd> -file ba-public.cer
   ```
5. **启动顺序**：user-service → shop/item-service → ba-gateway。
6. **接口文档**：经网关访问 `http://localhost:8080/{服务端口对应路径}/doc.html`；直连服务时为 `http://localhost:8081/doc.html`（user）、8082（shop）、8083（item）。

## 认证与鉴权流程

```
前端 --(phone+code)--> POST /users/login --> user-service 用【RSA私钥】签发 JWT(RS256)
                                          --> 用户信息写入 Redis: login:token:{token}
前端后续请求 header: authorization: {裸token，无 Bearer 前缀}
    --> ba-gateway AuthGlobalFilter：
        1. 白名单(ba-exclude.yaml)放行
        2. 【公钥】验签 JWT + 查 Redis 确认未登出/未过期
        3. 通过后注入 header user-info={userId} 转发下游
    --> 各服务 UserInfoInterceptor 读取 user-info 存入 ThreadLocal(UserContext)
    --> 服务间调用由 ba-api 的 Feign RequestInterceptor 继续透传 user-info
```

约定：Controller 统一返回 `Result<T>`；Service 返回裸业务对象；Feign 接口返回类型与对端 Controller 严格一致。

## API 一览（均经网关 :8080）

### user-service `/users`
| 方法 | 路径 | 说明 | 鉴权 |
|---|---|---|---|
| POST | `/users/code?phone=` | 发送验证码（当前仅日志打印） | 白名单 |
| POST | `/users/login` | 验证码登录，data=token | 白名单 |
| GET | `/users/me` | 当前用户信息（从 Redis 读） | 需登录 |
| PUT | `/users/change` | 修改密码（BCrypt），成功后强制登出 | 需登录 |
| POST | `/users/logout` | 登出（删除 Redis 登录态） | 需登录 |
| GET | `/users/shop` | 获取当前用户店铺 id（供内部 Feign 调用） | 需登录 |

### shop-service `/shop`
| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/shop/detail` | 当前用户的店铺详情（Redis 缓存 cache:shop:{userId}，TTL 30min） |

### item-service `/items` `/category`
| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/items/info?pageNo=&pageSize=&sortBy=&isAsc=&category_id=&status=` | 本店铺商品分页；支持按分类、状态(0下架/1上架)筛选，排序字段白名单校验 |
| GET | `/items/detail/{id}` | 商品详情（缓存 cache:item:{id}；下架商品可查） |
| GET | `/items/status/{id}` | 上下架切换（校验 shopId 归属，删缓存）※待改 POST |
| GET | `/category/categories` | 本店商品分类列表 |

## 数据库

目前所有服务共用云服务器 MySQL（测试阶段），规划中每个服务独立 database：

| 服务 | database |
|---|---|
| user-service | ba-user |
| shop-service | ba-shop |
| item-service | ba-item |

连接模板在 Nacos `ba-jdbc.yaml`，通过 `${ba.db.database}` 由各服务本地配置指定库名。

## 已知问题 / TODO

- [ ] 短信通道未接入（验证码目前只打印日志）
- [ ] 上下架接口应改为 POST（GET 有副作用不符合 REST）
- [ ] 商品编辑接口完成后需同步失效 `cache:item:{id}`
- [ ] 服务部署到云服务器后，去掉本机相关的 `discovery.ip` 配置

