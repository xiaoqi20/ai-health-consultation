# 小米手环 9 Pro BLE 实时心率接入技术方案

> [!NOTE]
> **文档定位**：本文档沉淀“小米手环 9 Pro 实时心率直连方案（先 H5 实测，后上线微信小程序）”的完整架构设计、分端技术实现与核心工程难点，作为 Phase 2 智能设备模块从“模拟通道”演进至“真实 BLE 直连”的技术指导基线。
>
> **关联基线文档**：
> - 产品需求基线：[PRD.md](../PRD.md)（`DEV-01` ~ `DEV-04`、`HLT-01` ~ `HLT-03`）
> - 接口契约基线：[03-用户端接口契约草案.md](./03-用户端接口契约草案.md)（第 2.7 节）
> - 开发规范约束：[项目总规范](../../AGENTS.md)、[用户端规范](../../miniapp/AGENTS.md)、[后端规范](../../backend/AGENTS.md)

---

## 1. 背景、现状与实机验证结论

### 1.1 项目现有设备模块基础

当前项目已完成智能监测设备的全链路模拟闭环（数据库、后端业务域与用户端页面均已落地），为平滑升级真实蓝牙提供了极好的底座：

1. **数据库与种子数据**：
   - [V2__init_p1.sql](../../backend/src/main/resources/db/migration/V2__init_p1.sql) 已建好 `device_catalog`（兼容设备目录）、`user_device`（用户绑定设备）和 `health_metric_record`（含 `device_id`、`source_type`）。
   - [V5__seed_device_catalog.sql](../../backend/src/main/resources/db/migration/V5__seed_device_catalog.sql) 已预置 `1~9` 号设备目录（含智能手表、体重秤、血压计、血糖仪、血氧仪），目前尚未收录 `Xiaomi Smart Band 9 Pro`。
2. **后端 `device` 与 `health` 模块**：
   - [AppDeviceController.java](../../backend/src/main/java/com/aihealth/module/device/controller/AppDeviceController.java) 已提供目录查询、绑定、详情、重命名、连接状态切换、数据同步、逻辑删除等 8 个接口。
   - [HealthDataService.java](../../backend/src/main/java/com/aihealth/module/health/service/HealthDataService.java) 已预留 `recordDeviceMetric(currentUserId, deviceId, dto, sourceType)` 方法，且 [MetricSourceType.java](../../backend/src/main/java/com/aihealth/module/health/enums/MetricSourceType.java) 已内置 `DEVICE_SYNC` 枚举值；目前 [DeviceServiceImpl.java](../../backend/src/main/java/com/aihealth/module/device/service/impl/DeviceServiceImpl.java) 的 `syncDevice(...)` 仅按 `MetricSourceType.SIMULATED` 生成随机测试值。
3. **前端 `miniapp/` 基础**：
   - [device.ts (API)](../../miniapp/src/api/device.ts) 与 [device.ts (Types)](../../miniapp/src/types/device.ts) 已与后端对齐。
   - [bluetooth.ts](../../miniapp/src/utils/bluetooth.ts) 已提供 `checkBluetoothAccess()` 与 `openSystemBluetoothSetting()` 基础权限预检框架（当前微信端检测 `scope.bluetooth`，非微信端直接返回模拟通道就绪）。
   - [devices/index.vue](../../miniapp/src/pages-sub/devices/index.vue) 与 [devices/add.vue](../../miniapp/src/pages-sub/devices/add.vue) 已完成原型 45~48 页交互结构。

### 1.2 实机蓝牙服务验证结论（2026-12-02）

通过手环开启「心率广播 / 分享心率」后，在 Windows Chrome `chrome://bluetooth-internals/#devices` 对实机 **`Xiaomi Smart Band 9 Pro ED0D`** 进行 GATT 扫描与服务探测，已确认暴露以下蓝牙标准服务：

| 标准服务 UUID | 服务名称 | 核心特征值 UUID | 当前项目可用性 |
|---|---|---|---|
| `0000180d-0000-1000-8000-00805f9b34fb` | **Heart Rate Service**（心率服务） | `0x2A37`（Heart Rate Measurement） | **可用（核心）**：支持 Notify 订阅，约 1 Hz 实时推送心率（bpm）与传感器佩戴接触状态 |
| `0000180f-0000-1000-8000-00805f9b34fb` | **Battery Service**（电池服务） | `0x2A19`（Battery Level） | **可用（可选增强）**：支持 Read 读取手环实时剩余电量百分比（`0~100%`） |
| `0000180a-0000-1000-8000-00805f9b34fb` | **Device Information**（设备信息服务） | `0x2A29` / `0x2A24` 等 | **可用（可选增强）**：可读取厂商名称、型号、固件信息等（读取失败时优雅跳过） |

### 1.3 能力边界与产品定位

- **真实 BLE 直连能力**：实时心率（`HEART_RATE`）、佩戴接触态与设备电量（`batteryLevel`）。
- **明确不破解/不直连的数据**：小米手环 9 Pro 的**血氧、睡眠、压力、全天历史步数**走小米私有加密协议（需绑定 16 字节 `AuthKey` 与小米账号云端鉴权），H5 与微信小程序均无法直接解密；小米健康开放平台云端 API 亦仅面向企业合作定向开放且非秒级实时。
- **业务协同定位**：小米手环 9 Pro 接入聚焦于**秒级实时心率监测、实时趋势绘制与节流预警联动**；血氧/血压/血糖等其他指标沿用项目现有的手动录入或模拟演示通道。

---

## 2. 总体跨端架构与数据流设计

为实现 **“当前 H5 端实测联调，后续零返工上线微信小程序，同时保留无蓝牙环境的模拟兜底”**，前端采用 **4 层解耦 + 条件编译适配器模式**，后端保持统一 REST 契约并向后兼容模拟同步。

### 2.1 四层跨端蓝牙架构

```mermaid
flowchart TB
    subgraph UI["第 4 层：UI 与实时展示层（全端 100% 复用）"]
        P1["设备管理页 /pages-sub/devices/index.vue（状态、电量、实时心率大字、操作抽屉）"]
        P2["添加设备页 /pages-sub/devices/add.vue（目录检索、权限说明、连接引导）"]
        P3["uCharts 实时心率曲线（仅保留最近 60 个内存采样点）"]
    end

    subgraph CORE["第 3 层：协议解析与同步控制层（全端 100% 复用，无 BOM/DOM 依赖）"]
        C1["heartRateParser.ts：纯 DataView 解析 0x2A37 心率流与 0x2A19 电量"]
        C2["heartRateSync.ts：滑动窗口缓存 + 30~60s 节流聚合 + 异常值防抖抢先上报"]
    end

    subgraph ADAPTER["第 2 层：统一蓝牙适配器抽象接口（BleHeartRateAdapter）"]
        I1["isSupported() / connect() / startHeartRateNotify() / readBatteryLevel() / disconnect()"]
    end

    subgraph IMPL["第 1 层：平台具体实现（条件编译严格隔离）"]
        A1["#ifdef H5：WebBluetoothAdapter（navigator.bluetooth）"]
        A2["#ifdef MP-WEIXIN：WxBleAdapter（uni.* BLE API + getConnectedBluetoothDevices）"]
        A3["全端兜底：MockBleAdapter（无蓝牙浏览器/微信开发者工具演示）"]
    end

    UI --> CORE
    CORE --> ADAPTER
    ADAPTER --> A1
    ADAPTER --> A2
    ADAPTER --> A3
```

### 2.2 双通道数据流转设计（实时展示线 vs 节流落库线）

> [!IMPORTANT]
> **严禁每秒调用后端写库接口**：BLE 心率推送频率约为 1 次/秒（`1 Hz`）。若每次回调都请求后端写入 MySQL，将造成大量无意义的网络开销与数据库写放大。必须将“前端实时展示”与“后端持久化预警”拆为两条独立链路。

```mermaid
sequenceDiagram
    autonumber
    participant Band as 小米手环 9 Pro (0x180D)
    participant Adapter as BleHeartRateAdapter (H5 / 微信)
    participant Parser as 解析与节流控制器
    participant View as 设备监测 UI & uCharts
    participant API as Spring Boot 后端 (/api/app/devices)
    participant DB as MySQL & 预警引擎

    View->>Adapter: 用户点击「连接手环」（触发用户手势）
    Adapter->>Band: GATT 连接并订阅 0x2A37 Notify + 读取 0x2A19 电量
    Band-->>Adapter: 连接就绪
    Adapter-->>View: 回调已连接态 + 实时电量
    View->>API: POST /api/app/devices/bind 或 PUT /connection（确认真连后落库）

    loop 约每秒 1 次推送 (实时展示线)
        Band-->>Adapter: 推送 0x2A37 ArrayBuffer
        Adapter->>Parser: 传递原始二进制包
        Parser->>Parser: DataView 解析 bpm 与接触状态
        Parser-->>View: 立即更新页面心率大字 + 滑动窗口曲线
    end

    alt 每满 30~60 秒周期 OR 心率异常(<50 或 >120 bpm 且过防抖期) OR 手动同步/断开前
        Parser->>API: POST /api/app/devices/{id}/sync（上报真实聚合值 + measuredAt）
        API->>DB: 写入 health_metric_record (source_type=DEVICE_SYNC) + 评估预警规则
        DB-->>API: 返回记录与 triggeredWarnings[]
        API-->>View: 更新「最近同步时间」，若触发预警则弹出提示与查看详情入口
    end
```

---

## 3. 分端详细技术实现

### 3.1 公共协议解析与节流同步层（100% 跨端复用）

#### 1) 标准 GATT UUID 常量清单

```ts
export const BLE_GATT_UUID = {
  /** 心率服务 (Heart Rate Service) */
  HEART_RATE_SERVICE: '0000180d-0000-1000-8000-00805f9b34fb',
  /** 心率测量特征值 (Heart Rate Measurement, Notify) */
  HEART_RATE_MEASUREMENT: '00002a37-0000-1000-8000-00805f9b34fb',
  /** 电池服务 (Battery Service) */
  BATTERY_SERVICE: '0000180f-0000-1000-8000-00805f9b34fb',
  /** 电池电量特征值 (Battery Level, Read) */
  BATTERY_LEVEL: '00002a19-0000-1000-8000-00805f9b34fb',
} as const
```

#### 2) `0x2A37` 二进制数据包位级解析规则

蓝牙官方 GATT 规范对 `0x2A37` 的结构定义如下：
- **Byte 0（`Flags` 标志位）**：
  - `bit 0`（`flags & 0x01`）：心率值格式位。`0` 表示心率值占 **1 字节 `Uint8`**（位于 Byte 1）；`1` 表示心率值占 **2 字节小端序 `Uint16`**（位于 Byte 1~2）。
  - `bit 1~2`（`(flags >> 1) & 0x03`）：皮肤接触状态（Sensor Contact Status）。`2` 表示未检测到接触（离腕），`3` 表示接触良好，`0` / `1` 表示不支持该标志位。
- **核心解析实现**（仅依赖标准 `DataView`，可在 H5、微信小程序及任何 JS 运行时复用）：

```ts
export interface HeartRatePacket {
  /** 解析出的心率值（bpm） */
  bpm: number
  /** 是否检测到有效佩戴接触（未支持该位时默认 true） */
  contactDetected: boolean
  /** 采样本地时间戳（毫秒） */
  sampledAt: number
}

export function parseHeartRatePacket(buffer: ArrayBuffer): HeartRatePacket {
  const view = new DataView(buffer)
  if (view.byteLength < 2) {
    throw new Error('无效的心率数据包长度')
  }
  const flags = view.getUint8(0)
  const isUint16 = (flags & 0x01) === 1
  const bpm = isUint16 ? view.getUint16(1, true) : view.getUint8(1)
  const contactBits = (flags >> 1) & 0x03
  const contactDetected = contactBits !== 2

  return {
    bpm,
    contactDetected,
    sampledAt: Date.now(),
  }
}
```

#### 3) 节流聚合与异常抢先上报策略

- **过滤无效值**：当 `bpm === 0` 或 `contactDetected === false`（手环刚离腕）时，界面提示“未佩戴或信号检测中”，不计入聚合均值，也不上报后端。
- **常规周期节流上报**：维护一个时间窗口缓存（例如每 **30 秒** 计算一次有效采样均值，四舍五入取整），调用 `syncDeviceData` 上报后端入库。
- **异常值防抖即时上报**：当连续 3 秒采样心率低于 `50 bpm` 或高于 `120 bpm`（且距离上次异常上报已超过 `15 秒` 防抖冷却）时，立即触发一次上报，确保后台预警引擎能在数秒内生成 `health_warning_record` 并提醒用户。
- **尾包兜底**：用户点击“断开连接”或离开监测会话前，若缓冲区仍有未同步的有效采样点，先刷出最后一次聚合上报再释放蓝牙连接。

---

### 3.2 前端 `miniapp/` 多端适配与页面改造

#### 1) 适配器接口抽象（`miniapp/src/utils/ble/types.ts`）

统一对外暴露纯语义化的事件与操作接口，屏蔽底层平台差异：

- `isSupported(): BleSupportCheckResult`：返回当前运行环境是否支持真实 BLE 及不支持时的可读中文原因。
- `connectAndSubscribe(options)`:
  - H5 端直接唤起浏览器选择器并连接订阅；
  - 小程序端先选定扫描到的 `deviceId` 再执行连接与订阅。
- `readBatteryLevel(): Promise<number | null>`：连接后可选读取 `0x2A19` 电量，失败返回 `null` 不阻断心率订阅。
- `disconnect(): Promise<void>`：取消特征值监听、断开 GATT 连接并释放资源。
- 回调钩子：`onHeartRate(packet)`、`onDisconnected(reason)`、`onError(message)`。

#### 2) `#ifdef H5`：Web Bluetooth 适配器（`miniapp/src/utils/ble/webBluetoothAdapter.ts`）

严格遵循 [miniapp/AGENTS.md](../../miniapp/AGENTS.md) 规范，整段浏览器 API 调用必须包裹在 `// #ifdef H5 ... #endif` 条件编译内，并在模块内部定义轻量 `WebBluetooth` 接口类型（不使用 `any`），防止污染小程序构建产物与类型检查：

1. **能力检测**：检查 `typeof navigator !== 'undefined' && 'bluetooth' in navigator` 以及 `typeof window !== 'undefined' && window.isSecureContext`。
2. **手势触发设备选择**：
   ```ts
   const device = await navigator.bluetooth.requestDevice({
     filters: [{ services: ['heart_rate'] }],
     optionalServices: ['battery_service', 'device_information'],
   })
   ```
   - `filters: [{ services: ['heart_rate'] }]` 直接在弹窗中精准筛选已开启心率广播的设备（如 `Xiaomi Smart Band 9 Pro ED0D`）；
   - `optionalServices` 必须显式声明 `'battery_service'`，否则 Web Bluetooth 安全策略会拒绝访问 `0x180F`。
3. **GATT 连接与订阅**：
   - 注册 `device.addEventListener('gattserverdisconnected', handleDisconnect)` 监听断线；
   - `await device.gatt.connect()` → `getPrimaryService('heart_rate')` → `getCharacteristic('heart_rate_measurement')`；
   - `await char.startNotifications()` 并绑定 `characteristicvaluechanged`，将 `char.value.buffer` 交给 `parseHeartRatePacket()`。
4. **电量读取**：通过 `try/catch` 读取 `battery_service` → `battery_level`，将 `value.getUint8(0)` 解析为电量百分比。

#### 3) `#ifdef MP-WEIXIN`：微信小程序 BLE 适配器（`miniapp/src/utils/ble/wxBleAdapter.ts`）

沿用并扩展现有 [bluetooth.ts](../../miniapp/src/utils/bluetooth.ts) 的权限预检能力，标准调用链如下：

1. **权限与初始化**：`checkBluetoothAccess()` 校验 `scope.bluetooth` → `uni.openBluetoothAdapter()`。
2. **双路设备发现（关键）**：
   - 启动 `uni.startBluetoothDevicesDiscovery({ services: ['0000180d-0000-1000-8000-00805f9b34fb'], allowDuplicatesKey: false })`，监听 `uni.onBluetoothDeviceFound`；
   - **同时调用 `uni.getConnectedBluetoothDevices({ services: ['0000180d-0000-1000-8000-00805f9b34fb'] })`**，防止手环已被手机系统或小米 App 连接时无法被广播扫描发现。
3. **连接与延时就绪**：用户选择目标设备后先 `uni.stopBluetoothDevicesDiscovery()`，再 `uni.createBLEConnection({ deviceId })`；连接成功后**延时 `500~800ms`** 再调用 `uni.getBLEDeviceServices({ deviceId })` 规避部分 Android 机型的服务发现竞态问题。
4. **开启通知与接收数据**：获取 `0x180D` 下的 `0x2A37` 特征值 → `uni.notifyBLECharacteristicValueChange({ ..., state: true })` → 注册 `uni.onBLECharacteristicValueChange` 监听并传入 `parseHeartRatePacket()`。
5. **生命周期清理**：断开或页面 `onUnload` 时依次关闭特征值监听、调用 `uni.closeBLEConnection` 并移除回调监听，避免反复进出页面产生重复回调。

#### 4) 页面层改造要点（`src/pages-sub/devices/`）

在保留原有原型 45~48 页结构及 [PRD.md](../PRD.md) `DEV-01 ~ DEV-04` 验收条件的基础上做增量升级：

- **[add.vue](../../miniapp/src/pages-sub/devices/add.vue)**：
  - 为“小米手环 9 Pro”目录项提供“真实蓝牙直连”主路径与“模拟设备体验”兜底路径（仅在当前环境不支持 Web Bluetooth / 无真机时明确提示后供演示）；
  - **H5 端**：点击“连接手环”直接触发浏览器设备选择弹窗；
  - **微信端**：弹出扫描到的真实设备列表供用户点选；
  - **真实连接落库顺序（`DEV-02`）**：必须等待 BLE 真实握手且 `0x2A37` 订阅成功后，才调用 `bindDevice` 落库 `CONNECTED` 状态并回传平台侧 `device.id` / `deviceId` 作为 `deviceSn`。
- **[index.vue](../../miniapp/src/pages-sub/devices/index.vue)**：
  - 已连接的小米手环卡片顶部/展开区增加**实时监测面板**：跳动心率大数字（bpm）、佩戴接触态标签、手环实时电量（%）、`uCharts` 最近 60 秒实时心率折线、以及“自动节流同步中（距下次同步 Xs）/ 立即同步”控制条；
  - 非蓝牙刷新后重新进入 H5 页面时，因浏览器安全限制无法后台静默重连，卡片应真实提示“点击重新连接以恢复实时心率”，不伪造在线状态。

---

### 3.3 后端 `backend/` 与数据库增量改造

后端原有 8 个设备接口路径无需变动，仅做**向后兼容扩展**，严格遵循 [backend/AGENTS.md](../../backend/AGENTS.md)（构造器注入、DTO/VO 隔离、`user_id` 越权校验、不动历史 Flyway 脚本）：

1. **新增 Flyway 种子脚本 `V6__seed_xiaomi_band_9_pro.sql`**：
   - 使用显式主键 `id = 10` + `INSERT IGNORE` 插入 `小米` / `Xiaomi Smart Band 9 Pro`，类别为 `SMART_WATCH`，`supported_metrics_json` 为 `JSON_ARRAY('HEART_RATE')`，`connect_guide` 写明手环端开启「心率广播 / 分享心率」的操作步骤及佩戴要求。
2. **向后兼容扩展 `SyncDeviceDTO` 与 `DeviceServiceImpl.syncDevice`**：
   - 在 [SyncDeviceDTO.java](../../backend/src/main/java/com/aihealth/module/device/dto/SyncDeviceDTO.java) 新增可选字段：
     - `List<SyncMetricItemDTO> metrics`（含 `metricType`、`valuePrimary`、`valueSecondary`、`measuredAt`）；
     - `String sourceType`（可选，传入真实 `metrics` 时默认按 `MetricSourceType.DEVICE_SYNC` 写入）。
   - 兼容规则：
     - 若 `metrics` 为空，保持现有逻辑不变（走 `MetricSourceType.SIMULATED`，不影响原有单元测试与模拟体验）；
     - 若 `metrics` 非空，校验 `@Valid` 数值与 `measuredAt`，调用 `healthDataService.recordDeviceMetric(currentUserId, device.getId(), metricDTO, MetricSourceType.DEVICE_SYNC)` 完成生理范围校验、落库和预警规则评估。
3. **跨端 `deviceSn` 刷新支持**：
   - 在 [UpdateDeviceConnectionDTO.java](../../backend/src/main/java/com/aihealth/module/device/dto/UpdateDeviceConnectionDTO.java) 中增加可选 `deviceSn` 字段；当同一用户在 H5 和微信小程序之间切换并重连同一台逻辑设备时，允许刷新最新平台的设备标识，不做 MAC 地址格式强校验。
4. **更新契约文档**：同步补充 [03-用户端接口契约草案.md](./03-用户端接口契约草案.md) 第 2.7 节中 `SyncDeviceDTO` 与 `UpdateDeviceConnectionDTO` 的新增可选字段。

---

## 4. 核心技术难点与工程应对方案

### 难点 1：小米私有加密协议（`AuthKey`）与标准广播能力边界
- **成因分析**：小米手环 9 Pro 的全量健康数据（血氧、睡眠、历史步数、固件配置等）通过小米私有特征值通信，握手过程依赖 16 字节账号 `AuthKey` 进行 AES 加密认证，客户端与小程序均无法合法获取该密钥；而云端 API 不对个人/非合作企业开放。
- **应对方案**：不逆向或破解私有协议，精准利用手环官方公开的 **「心率广播（Heart Rate Service `0x180D`）」** 与 **「电池服务（`0x180F`）」** 标准 GATT 协议。产品侧与文档明确界定：手环直连专注“实时心率与预警”，其余多维指标保留手工录入与模拟演示通道，兼顾技术真实性与系统完整性。

### 难点 2：H5 Web Bluetooth 与微信小程序 BLE 交互模型及条件编译隔离
- **成因分析**：
  1. Web Bluetooth 的 `requestDevice()` 由浏览器统一接管设备列表弹窗，且强制要求在用户点击事件（User Gesture）同步上下文内触发，不能后台静默扫描；微信小程序则允许自定义扫描 UI 列表。
  2. [miniapp/AGENTS.md](../../miniapp/AGENTS.md) 明确严禁在公共代码中出现 `navigator`、`window` 等浏览器 BOM/DOM 对象，否则会影响小程序构建或引发运行时报错。
- **应对方案**：
  - 将“设备发现与连接”封装为平台差异化适配器，H5 端页面按钮直接触发浏览器选择器，微信端展示扫描列表组件；
  - 所有 `navigator.bluetooth` 与 `window.isSecureContext` 调用严格隔离在 `// #ifdef H5 ... #endif` 代码块中，确保 `pnpm --dir miniapp build:mp-weixin` 编译产物零残留。

### 难点 3：H5 安全上下文（`HTTPS`/`localhost`）与移动端浏览器兼容性限制
- **成因分析**：
  - Web Bluetooth 属于强硬件权限 API，仅在 **`http://localhost`、`http://127.0.0.1` 或 `https://`** 下暴露；若用手机在局域网直接访问 `http://192.168.x.x:端口`，`navigator.bluetooth` 直接为 `undefined`。
  - iOS 全系浏览器（Safari / iOS Chrome）以及微信内置浏览器打开的 H5 页面均不支持 Web Bluetooth。
- **应对方案**：
  - H5 实测阶段优先采用 **Windows/Mac Chrome 或 Edge 访问 `http://localhost`** 直连小米手环 9 Pro；若需在 Android Chrome 上测试，通过 HTTPS 反向代理或内网穿透提供安全上下文；
  - 适配器提供统一的 `isSupported()` 检测，遇到 iOS H5 或微信内打开 H5 时，给出清晰的图文原因提示（建议在桌面 Chrome 测试或等待小程序版本），并引导使用模拟体验模式。

### 难点 4：跨端 `deviceId` 异构与多端切换绑定冲突
- **成因分析**：同一台小米手环 9 Pro（实体 MAC 为 `D0:AE:05:22:ED:0D`），在不同运行环境下返回的标识完全不同：
  - **Chrome Web Bluetooth**：返回浏览器按站点生成的随机 Base64 字符串（如 `aB3x...==`）；
  - **Android 微信小程序**：返回标准蓝牙 MAC 地址；
  - **iOS 微信小程序**：返回由 iOS CoreBluetooth 分配的动态 UUID（换机或重装微信后会变）。
- **应对方案**：
  - 后端 `user_device.device_sn`（`VARCHAR(64)`）仅作不透明字符串存储，不做 MAC 正则校验；
  - 业务数据维度上，`health_metric_record` 按 `(user_id, metric_type, measured_at)` 聚合趋势，因此用户在 H5 绑定并同步后，即使后续在微信小程序重连并刷新了 `device_sn`，历史心率曲线与预警记录仍保持 100% 连续。

### 难点 5：1Hz 高频推送下的前端渲染卡顿与后端写入风暴
- **成因分析**：手环连接后每秒推送 1 条心率数据。如果每次收到数据包都全量重绘 `uCharts` 动画或发起 HTTP `POST` 请求，会导致小程序端掉帧发热、后端数据库连接池与 `health_metric_record` 表被无意义高频小记录塞满。
- **应对方案**：
  - **前端图表控频**：内存仅保留最近 60 个采样点组成滑动窗口，关闭实时高频重绘动画（`animation: false`）或以固定频率增量刷新；
  - **后端写入节流**：采用“30~60 秒聚合均值上报 + 异常心率（`<50` 或 `>120` bpm）15 秒防抖抢先上报 + 断连尾包刷新”机制，把数据库写入频率从 `60 次/分钟` 降至 `1~2 次/分钟`，同时保证异常预警零延迟。

### 难点 6：BLE 通道占连、Android 服务就绪延迟与监听泄漏
- **成因分析**：实操中极易出现 4 类蓝牙连接异常：
  1. 手环已与手机「小米运动健康 App」保持专属连接，导致电脑或微信扫描不到广播；
  2. 在 `chrome://bluetooth-internals` 调试页点击 Connect 后忘记 Disconnect，导致测试网页连接时超时；
  3. 部分 Android 机型在微信小程序 `createBLEConnection` 成功瞬间底层 GATT 服务尚未解析完成，立刻调用 `getBLEDeviceServices` 会报错 `10004`；
  4. 页面关闭或断线重连未移除 `onBLECharacteristicValueChange` / `characteristicvaluechanged` 监听，导致回调叠加触发多次。
- **应对方案**：
  - 在 `connect_guide` 与未找到设备的排查弹窗中明确提示“检查是否被小米运动健康 App 或调试工具占用连接”、“确认手环佩戴在手腕并已开启心率广播”；
  - 微信小程序端在扫描阶段并发查询 `getConnectedBluetoothDevices`，并在 `createBLEConnection` 成功后增加 `500~800ms` 延迟再发现服务；
  - 适配器内部强制执行“单实例连接锁 + 页面 `onUnload` 自动 `disconnect()` + 解绑事件监听器”，杜绝回调泄漏。

### 难点 7：隐私授权合规与医疗安全底线（PRD `DEV-02` / `DEV-04`）
- **成因分析**：PRD 明确规定“搜索到设备不等同于连接成功；蓝牙/健康数据授权被拒绝时不会声称连接成功”，且医疗健康数据属于敏感个人信息。
- **应对方案**：
  - **真实状态机**：仅当 BLE 握手与 `0x2A37` 特征值订阅真正成功后，才调用后端接口写入 `CONNECTED`；用户取消浏览器选择弹窗、拒绝微信 `scope.bluetooth` 授权或手环离腕断线时，状态实时回落并给出中文引导；
  - **数据归属与免责**：所有接口均基于 JWT `currentUserId` 强校验设备归属，页面持续展示“实时心率及预警提示仅供日常健康参考，不能替代执业医生临床诊断”免责声明。

---

## 5. H5 测试与后续微信小程序上线路线清单

### Phase A：当前 H5 端实机联调清单（Chrome / Edge）

1. **测试前释放占连**：若此前在 `chrome://bluetooth-internals/#devices` 点过连接，先点击右上角 **`Disconnect`** 释放手环通道（并避免同时被手机系统蓝牙配对占用）。
2. **确认手环状态**：将小米手环 9 Pro 佩戴在手腕上，确认本机「心率广播 / 分享心率」已开启且屏幕或心率传感器处于活动状态。
3. **安全上下文启动**：在本地通过 `http://localhost:<port>` 访问 `miniapp/` H5 服务（禁止使用无 HTTPS 的局域网 IP 进行蓝牙测试）。
4. **验证项闭环**：
   - 添加设备页选中小米手环 9 Pro → 点击连接 → 浏览器设备弹窗出现 `Xiaomi Smart Band 9 Pro` → 确认后成功进入实时心率页面；
   - 验证页面每秒跳动心率（bpm）与实时电量（%）显示准确；
   - 摘下手环验证 `contactDetected === false` 离腕提示，不写入无效 `0` 值；
   - 等待一个同步周期（或手动点“立即同步”）验证后端 `health_metric_record` 落库 `source_type = DEVICE_SYNC`，并在健康数据趋势页查看到新增记录；
   - 模拟或触发一次超阈值心率，验证自动生成 `health_warning_record` 并在设备页展示预警提示；
   - 点击浏览器弹窗“取消”或手环关闭心率广播，验证页面不伪造 `CONNECTED` 状态并正确提示失败原因。

### Phase B：后续微信小程序上线准备清单

1. **配置蓝牙与定位权限声明**：在 [manifest.config.ts](../../miniapp/manifest.config.ts) 的 `mp-weixin` 节点填入正式 `appid`，补充 `permission['scope.userLocation']` 及 `requiredPrivateInfos`（Android 低功耗蓝牙扫描依赖定位权限）。
2. **微信公众平台合规配置**：
   - 在“开发管理 → 开发设置 → 服务器域名”配置合法的 `https://` `request` 域名；
   - 在“设置 → 服务内容声明 → 《用户隐私保护指引》”中补充勾选并说明 **「蓝牙」** 与 **「位置信息（仅用于蓝牙设备搜索）」** 用途。
3. **真机交叉验证**：微信开发者工具无法模拟真实 BLE 通信，需使用 **Android 真机** 与 **iOS 真机** 通过“真机调试”验证 `WxBleAdapter`（重点验证 `getConnectedBluetoothDevices`、延时读取服务与 `deviceId` 刷新绑定的表现）。
4. **构建校验**：执行 `pnpm --dir miniapp type-check` 与 `pnpm --dir miniapp build:mp-weixin`，确认零报错且 H5 专属 Web Bluetooth 代码已被条件编译裁剪。
