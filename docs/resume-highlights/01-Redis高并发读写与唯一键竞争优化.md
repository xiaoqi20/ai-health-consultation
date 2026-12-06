# 亮点 01：Redis 高并发读写与唯一键竞争优化

> 适用模块：`backend/` 健康预警规则配置、每日健康小常识与推荐提问、管理端 JWT 鉴权链路  
> 关联提交：`07c541f`（L1+L2 缓存）、`fb7f97b`（Pub/Sub 广播装配修复）、`e312f24`（连接池与 `afterCommit` 异步淘汰）、`8c1c26e`（`SET NX PX` + Lua 互斥锁与 `DuplicateKeyException` 双层防线）

---

## 一、标准校招简历版（推荐，直接放项目职责/亮点）

- **热点配置两级缓存与多实例一致性架构**：针对健康预警规则、每日健康小常识等读多写少场景，设计 **JVM 本地不可变快照（L1）+ Redis 7.4（L2）** 两级缓存架构，结合预解析快照内存分页避免频繁 `COUNT(*)` 与重复 JSON 反序列化；采用 **基础 TTL + 随机抖动** 防雪崩、空列表缓存防穿透，并通过 **`TransactionSynchronization.afterCommit` + 独立线程池异步淘汰 + Redis Pub/Sub 失效广播** 保障多实例最终一致性与主事务低延迟，同时内置 Redis 故障自动降级机制。基于 `asyncio + httpx` 同口径阶梯压测，50 并发下两模块只读 QPS 分别提升 **+33.7%（536.3 → 716.8）** 与 **+41.6%（573.8 → 812.6）**，P99 延迟分别下降 **35.6%** 与 **34.7%**，10 并发峰值突破 **1,055 QPS**，全阶梯成功率 **100%**。
- **高并发唯一键写竞争双层防线**：针对并发创建同编码规则时“先查后插（TOCTOU）”穿透数据库触发唯一索引冲突与 `50000` 报错的问题，落地 **纯内存校验前置 + Redis 编码级互斥挡板（`SET NX PX` + UUID 令牌 + Lua 脚本原子校验释放）+ MySQL 唯一索引与 `DuplicateKeyException` 全局兜底** 双层防护（Redis 异常自动降级放行由 DB 约束兜底）。在 3 轮 50 并发同起跑线（`asyncio.Barrier`）压测中，`50000` 报错率由 **10%~16%（5~8/50）降至 0%**，严格收敛为 **1 成功 + 49 业务拦截**，后端 `ERROR` 日志与 MySQL 冲突穿透均归零（三轮落库主键严格连续，无自增空洞）。

---

## 二、核心项目深度展开版（适合作为 1 号主打项目，拆成 3 条）

- **L1+L2 两级缓存与异步失效广播**：设计本地不可变快照（L1）+ Redis（L2）两级缓存支撑热点配置查询，配合空值缓存与 TTL 随机抖动防止缓存穿透与雪崩；写操作通过事务提交后钩子（`afterCommit`）提交独立线程池异步淘汰 L2，并通过 Redis Pub/Sub 广播失效事件（携带 `instanceId` 规避本机重复清理），结合 HikariCP 连接池调优（最大连接数调至 `25`），使 50~100 并发只读吞吐提升 **23.2%~41.6%**，P99 延迟最高降低 **35.6%**。
- **轻量分布式锁防并发写穿透**：基于 `StringRedisTemplate` 封装 `SET NX PX`（3 秒短租约）互斥占坑与 Lua 原子解锁（校验持有令牌防误删他人锁），不引入 Redisson 等重型依赖即可在内存层拦截同编码瞬时并发写请求；搭配前置纯内存参数校验、数据库唯一约束及全局 `DuplicateKeyException` 异常转译，实现 50 并发同起跑线竞争 **0 错误码异常、0 数据库冲突穿透、0 自增 ID 空洞**。
- **全链路并发压测与瓶颈归因**：自研 Python 异步压测脚本覆盖只读阶梯（10~300 并发）、读写混合（20~100 并发）与唯一键写竞争三类场景；通过对比 `redis-cli INFO stats` 中 `keyspace_hits` 与 `keyspace_misses` 增量，精准定位 200~300 并发只读吞吐收敛在约 500 req/s 的根因为鉴权过滤器逐次同步校验 Redis Token 黑名单，叠加单机 Tomcat 默认 200 工作线程限制，为后续性能演进提供明确方向。

---

## 三、超精简一句话版（适合篇幅紧张时放在项目亮点栏）

- **Redis 高并发读写优化**：落地 **JVM + Redis 两级缓存（`afterCommit` 异步淘汰 + Pub/Sub 失效广播）** 与 **Redis `SET NX PX`/Lua 写前互斥挡板 + DB 唯一索引双层防线**，压测显示热点接口 QPS 提升 **34%~42%**、P99 降 **35%**，50 并发唯一键写竞争 `50000` 报错与 DB 冲突穿透均降至 **0**。

---

## 四、真实量化压测指标对照（同口径 `asyncio + httpx` 实测）

### 1. 热点配置只读与读写混合对比（优化前 vs Redis L1+L2 + 连接池调优后）

| 测试场景 | 并发度 | 优化前 QPS (req/s) | 优化后 QPS (req/s) | QPS 变化 | 优化前 P99 (ms) | 优化后 P99 (ms) | 成功率 |
|---|---:|---:|---:|---:|---:|---:|---:|
| 预警规则只读（A1） | 10 | 609.63 | 665.83 | **+9.2%** | 71.64 | 82.27 | 100.00% |
| 预警规则只读（A1） | 50 | 536.26 | 716.78 | **+33.7%** | 456.57 | 294.24（**-35.6%**） | 100.00% |
| 预警规则只读（A1） | 100 | 544.00 | 616.95 | **+13.4%** | 817.73 | 732.93（**-10.4%**） | 100.00% |
| 预警规则只读（A1） | 200 | 392.79 | 490.57 | **+24.9%** | 2086.92 | 1659.30（**-20.5%**） | 100.00% |
| 预警规则只读（A1） | 300 | 456.68 | 497.58 | **+9.0%** | 2709.41 | 2715.01 | 100.00% |
| 每日小常识只读（A2） | 10 | 842.50 | 1055.88 | **+25.3%** | 42.77 | 47.72 | 100.00% |
| 每日小常识只读（A2） | 50 | 573.77 | 812.57 | **+41.6%** | 401.87 | 262.37（**-34.7%**） | 100.00% |
| 每日小常识只读（A2） | 100 | 516.97 | 709.51 | **+37.2%** | 862.59 | 626.12（**-27.4%**） | 100.00% |
| 每日小常识只读（A2） | 200 | 444.86 | 547.92 | **+23.2%** | 1859.83 | 1587.92（**-14.6%**） | 100.00% |
| 每日小常识只读（A2） | 300 | 502.18 | 486.32 | -3.2% | 2328.60 | 2556.72 | 100.00% |
| 读写混合（B，约 54% 读） | 100 | 256.13 | 288.17 | **+12.5%** | 1647.91 | 1383.94（**-16.0%**） | 100.00% |

> **瓶颈定位观测数据**：在 Redis 压测前后采集 `redis-cli INFO stats`，业务热点缓存几乎全命中 JVM L1 快照（`keyspace_hits` 维持 `10` 不变），而 `keyspace_misses` 增加 `42,300` 次（与约 `4.18 万` 次 HTTP 请求几乎 1:1 对应），从而定位到每次请求在 `JwtAuthenticationFilter` 中同步查询 Redis Token 黑名单带来的往返开销，叠加单机 Tomcat 默认 200 工作线程上限。

### 2. 50 并发同起跑线唯一键写竞争三轮对比（`asyncio.Barrier(50)`）

| 阶段 / 轮次 | `code=0` 成功 | `code=40000` 业务拦截 | `code=50000` 系统报错 | 落库条数（主键 ID） | P50 / P99 延迟 | 服务端 `ERROR` / `DuplicateKeyException` |
|---|---:|---:|---:|---|---|---|
| 优化前基线（首轮） | 1 | 44 | **5**（10%） | 1 条 | 111.39 / 167.17 ms | 有唯一键异常堆栈 |
| 仅加 L1+L2 缓存后（次轮） | 1 | 41 | **8**（16%） | 1 条 | 107.51 / 195.22 ms | 有唯一键异常堆栈 |
| **双层优化后 第 1 轮** | **1** | **49**（49 次 Redis 锁拦截） | **0** | 1 条（`id=30`） | 147.15 / 205.03 ms | **0 / 0** |
| **双层优化后 第 2 轮** | **1** | **49**（17 次 Redis 锁 + 32 次查重） | **0** | 1 条（`id=31`） | 203.92 / 354.57 ms | **0 / 0** |
| **双层优化后 第 3 轮** | **1** | **49**（14 次 Redis 锁 + 35 次查重） | **0** | 1 条（`id=32`） | 164.66 / 283.18 ms | **0 / 0** |

---

## 五、对应核心代码索引

- **L2 访问、Pub/Sub 广播与轻量锁封装**：[HotspotRedisClient.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/common/cache/HotspotRedisClient.java)
- **Pub/Sub 订阅与监听容器装配**：[HotspotCacheEvictSubscriber.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/common/cache/HotspotCacheEvictSubscriber.java)、[RedisCacheConfig.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/config/RedisCacheConfig.java)
- **模块两级缓存快照**：[WarningRuleCache.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/module/health/service/WarningRuleCache.java)、[DailyHealthTipCache.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/module/consult/service/DailyHealthTipCache.java)
- **唯一键并发控制与全局转译**：[AdminWarningRuleServiceImpl.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/module/health/service/impl/AdminWarningRuleServiceImpl.java)、[GlobalExceptionHandler.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/common/exception/GlobalExceptionHandler.java)
- **鉴权黑名单与瓶颈分析点**：[JwtAuthenticationFilter.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/security/JwtAuthenticationFilter.java)、[TokenBlacklistStore.java](file:///c:/Users/Administrator/Desktop/miss/backend/src/main/java/com/aihealth/security/TokenBlacklistStore.java)

---

## 六、面试高频追问与高分应答要点

1. **为什么自己基于 `StringRedisTemplate` 封装 `SET NX PX` + Lua 解锁，而不引入 Redisson？**
   - 创建预警规则写库临界区仅几毫秒，属于短时间防重场景，无需 Redisson 的看门狗自动续期或复杂可重入锁；直接复用已有 `StringRedisTemplate`（3 秒短租约 + UUID 防误删令牌），零新增重型依赖，契合 K.I.S.S./YAGNI 原则。同时在 `tryAcquireLock` 内置了降级语义，Redis 异常时返回 `DEGRADED` 放行，最终一致性仍由 MySQL 唯一索引与 `DuplicateKeyException` 兜底，避免缓存组件故障阻塞主业务。

2. **为什么要在 `TransactionSynchronization.afterCommit` 中异步删缓存并广播，而不是在业务方法末尾直接同步删除？**
   - 第一，保证事务可见性：若在事务提交前删除缓存，其他并发读线程回源数据库仍可能读到旧记录并回写缓存，造成脏数据；第二，异步化降延迟：删除 L2 与发送 Pub/Sub 广播涉及网络 I/O，放到 `hotspotEvictExecutor` 异步执行不拖慢写接口响应；若线程池拒绝则自动降级为当前线程同步清理，再叠加 L1/L2 TTL 作为最终兜底。

3. **L1 本地缓存命中率极高，为什么 200~300 并发压测时 QPS 依然收敛在 500 左右？**
   - 压测前后对比 `redis-cli INFO stats` 发现业务只读缓存全部命中 L1，但 `keyspace_misses` 同步增长了约 4.23 万次（与约 4.18 万次 HTTP 总请求 1:1 匹配），顺着调用链排查定位到 `JwtAuthenticationFilter` 每次请求都会同步查询 Redis 校验 Token 黑名单，且受单机 Tomcat 默认 200 最大工作线程制约。若需继续提升纯读上限，可在权衡退出登录实时性后，为 `TokenBlacklistStore` 引入极短 TTL 本地缓存或使用版本号/轻量布隆校验机制。
