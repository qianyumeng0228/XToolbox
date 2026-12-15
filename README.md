# X 工具箱（XToolbox）

聚合型 Android 系统治理工具箱 · **四档权限统一调度**（普通 / Shizuku / DeviceOwner / Root）· 深度融合 ShizukuX

> 当前版本 **v1.0.0 全功能版**：29 个功能模块全部落地，编译零警告。
> 界面布局与功能分区参考「爱玩机工具箱」，便于后续按个人习惯改写。
> 设计方案见 [`docs/设计方案.html`](docs/设计方案.html)。

---

## 一、项目定位

一个把「应用治理 / 性能调校 / 系统微调 / 刷机维护」收进同一套权限底座的工具箱：

- **免 Root 优先**：能用 Shizuku 完成的事绝不要 Root；只有内核参数类写入才强制 Root。
- **单一执行入口**：所有命令走 `PrivilegeRouter`，按当前最高权限自动选执行器，权限不足**显式引导升级**，绝不静默失败。
- **写操作必须可回滚**：每个写操作都有显式还原命令或超时自动还原。
- **先探测后渲染**：能力不支持时如实标注「部分可用 / 不支持」并给出原因，不假装可用。

---

## 二、功能清单

### 权限与框架

| 模块 | 说明 |
|---|---|
| 四档权限底座 | NORMAL / SHIZUKU / DEVICE_OWNER / ROOT 自动探测，取最高档执行 |
| 能力审计 | 13 项能力逐条探测，四态徽章（可用 / 部分可用 / 不支持 / 需更高权限）+「查看原因」明细 |
| ShizukuX 借权 | 通过 ShizukuX 扩展 API 获取设备所有者级能力（Dhizuku 兼容层），三态探测 |
| 操作审计 | 所有写操作落 `AuditLog`，可回溯谁在何时改了什么 |

### 应用治理

| 模块 | 说明 |
|---|---|
| 应用管理 | 应用列表 + **冻结三态**：冻结（`pm disable-user`）/ 停用（`pm suspend`）/ 休眠（standby bucket restricted），强度递进、逐档可回滚 |
| 应用相关 | 卸载（L3 二次确认，数据不可逆提示）/ 隐藏（可恢复）/ 降级安装（签名不一致直接拒绝） |
| 组件管理 | Activity / Service / Receiver / Provider 全量枚举，`pm` 级启停与恢复默认，系统应用高危二次确认 |
| 自启分级 | 扫描自启广播接收器，三档拦截强度（禁自启 / 限制后台 / 禁通知与网络） |
| AppOps 矩阵 | 按权限项批量授予 / 忽略，API 33+ 受限项如实降级为「部分可用」 |
| ART 编译 | `speed` / `speed-profile` / `verify` 三种编译过滤器 + `--reset` 恢复默认 |

### 性能调校

| 模块 | 说明 |
|---|---|
| 处理器 | 按 cluster 分组读写频点、切换 governor、四档预设；**温度 >70℃ 或电量 <20% 拦截写入**，写后回读校验，不一致自动还原 |
| 内存 ZRAM | ZRAM 大小重设（二次确认）、swappiness、压缩算法、Swap 用量 |
| GPU 调频 | kgsl / devfreq / mali 三类后端按路径探测，频率与 governor 写入，回读校验 |
| IO 调度 | 调度器切换（记录原值可回滚）+ readahead 滑杆 |
| 温控 | `thermal_zone` → 热源类型映射，冷却设备档位；映射不明的条目标注「不确定」而不伪造 |
| 界面显示调节 | 全局 peak / min 刷新率档位 + **10 秒倒计时超时自动还原**，支持应用级覆盖能力探测 |
| 电池管理 | 充电电流 / 电压 / 功率 / 温度只读展示，停充开关与恢复默认；机芯不支持的整块置灰 |
| 情景模式 | 规则引擎（触发包名 + 动作 + 优先级，最后写入胜出）、定时触发（HH:mm）、前台应用自动触发、试运行、紧急全局停用、规则导入导出 |

### 系统与维护

| 模块 | 说明 |
|---|---|
| 系统微调 | 分辨率 / DPI（改后 10 秒倒计时确认，超时自动还原）、动画倍率（写前备份）、SELinux 状态只读 |
| 高级重启 | 软重启(L2) / 重启(L2) / Recovery(L3) / Bootloader(L3) / EDL(L3)，L3 强制阅读风险说明 |
| 文件与媒体 | 存储总览、逐包缓存扫描、**清理一律移入回收站可撤销**、≥100MB 大文件扫描 |
| 通信相关 | **VPN 冲突检测**（防火墙前明示排他）、AppOps 联网矩阵、一键断网 / 恢复 |
| hosts 管理 | 读写 hosts、写前自动备份、规则格式校验、一键恢复备份、与 VPN 排他提示 |
| 刷机工具箱 | 应用数据 `ab` 格式备份（时间戳命名不可覆盖）、还原前版本一致性校验 |
| Magisk 专区 | Magisk / KernelSU / APatch 分框架探测，模块 `module.prop` 读取与 disable 启停，LSPosed 检测 |
| MI 专区 | MIUI/HyperOS 定制项与插件增强入口 |

### 诊断与工具

| 模块 | 说明 |
|---|---|
| 监控辅助 | CPU / 温度 / 内存 / 刷新率实时监测 |
| 悬浮窗 | 前台服务常驻，FPS（Choreographer 帧回调）/ 温度 / 内存 / 频率四类指标，三档采样（250/500/1000ms），拖动移动、单击折叠，息屏自动暂停 |
| 一个终端 | 内置 Shell 执行环境，走当前最高权限档 |
| 附加工具箱 | 实时 Logcat（缓冲区 / 级别 / 关键字三重过滤）、崩溃捕获（FATAL EXCEPTION 解析）、ANR 捕获（dropbox 解析）、一键导出 |
| 设备详情 | Build 全画像、传感器自检、CPU 素数筛测速、私有目录存储测速（不触碰用户数据） |

---

## 三、权限模型

| 档位 | 获取方式 | 能力范围 |
|---|---|---|
| `NORMAL` | 系统普通权限 | 只读信息、应用列表、自身数据 |
| `SHIZUKU` | Shizuku / ShizukuX 授权 | `pm` / `am` / `appops` / `settings` / `dumpsys` 等 shell 级操作 |
| `DEVICE_OWNER` | Dhizuku / ShizukuX 借权 | 设备所有者 API（部分策略、应用挂起等） |
| `ROOT` | Magisk / KernelSU / APatch | 内核参数写入（`/sys` 调频、ZRAM、温控、hosts 等） |

写操作统一返回 `Outcome` 五态：`Success / PartialSuccess / Failed / Unsupported / Rejected`，失败必带原因。

---

## 四、界面结构

底部五页：**首页**（设备仪表盘：存储 / 内存 / Swap 仪表 + 八核 CPU 占用与频率 + 温度电流功耗 + 设备信息 + 应用统计）、**工具**（分区双列功能网格）、**监控**、**模块**、**我的**（权限中心 + 服务中心）。

> 工具页的卡片名称与分区沿用爱玩机工具箱，每张卡片在 `feature/tools/ToolsScreen.kt` 的 `Entry(actionIndex = n)` 里绑定到具体功能；改数字即可重新绑定，`-1` 表示「待绑定」。

---

## 五、环境要求与构建

| 依赖 | 版本 |
|---|---|
| JDK | 17+ |
| Android SDK | compileSdk 35 / targetSdk 35，minSdk 26（Android 8.0+） |
| Gradle | 8.14（wrapper 已配置并自带 `gradle-wrapper.jar`） |
| AGP / Kotlin | 8.10.0 / 2.0.20 |

```bash
git clone https://github.com/qianyumeng0228/XToolbox.git
cd XToolbox
./gradlew :app:assembleDebug     # 产物：app/build/outputs/apk/debug/app-debug.apk
```

**依赖说明**：ShizukuX 增强 API 以源码内置在 `deps/shizukux-api`（复用 `xyz.shizuku.extra:api:13.1.0-plus`，MIT）。`settings.gradle.kts` 按以下优先级解析该子模块路径：

1. `local.properties` 里的 `shizukuXApiPath`（本机覆盖，不进版本库）
2. `-PshizukuXApiPath=...` 命令行参数
3. 默认 `deps/shizukux-api`

> ⚠️ 若工程放在**含中文的路径**下，外部 `aidl.exe` 写出的依赖文件可能破坏 UTF-8 解析。此时请在 `local.properties` 增加一行
> `shizukuXApiPath=F\:/your/ascii/path/shizukux-api`（指向一份纯 ASCII 路径的副本），或直接把整个工程克隆到纯英文路径。

---

## 六、目录结构

```
XToolbox/
├── app/src/main/kotlin/com/xtoolbox/app/
│   ├── core/
│   │   ├── privilege/        # 四档权限：Level / Router / Status / ShellCommand / 四执行器
│   │   ├── shell/            # ShizukuClient / RootClient / Terminal / Logcat / 冻结 / AppOps / 组件 / 自启
│   │   ├── kernel/           # CPU / GPU / IO / 温控 / ZRAM
│   │   ├── system/           # 系统微调 / 高级重启
│   │   ├── apps/             # 应用治理 / ART 编译
│   │   ├── scene/            # 情景模式规则引擎
│   │   ├── capability/       # 能力审计探测
│   │   ├── maintenance/      # 存储清理（回收站）
│   │   ├── network/ net/     # 联网控制 / hosts
│   │   ├── backup/ root/     # ab 备份 / Root 生态
│   │   ├── overlay/          # 悬浮窗前台服务 + FPS 采集
│   │   └── transaction/      # Outcome 五态 / AuditLog
│   ├── feature/              # 29 个页面（Compose）
│   ├── ui/                   # 主题 / 复用组件（蓝色横幅、分区头、功能卡、能力徽章）
│   ├── di/AppContainer.kt    # 手工依赖容器
│   └── MainActivity.kt       # 五页导航 + 30 条路由
├── deps/shizukux-api/        # 内置 ShizukuX 增强 API（源码子模块）
├── docs/设计方案.html         # 完整设计方案
└── scripts/                  # 图标生成 / 工程自检脚本
```

---

## 七、二次开发

1. **改功能名 / 改分区**：`feature/tools/ToolsScreen.kt` 顶部的 `groups` 与 `extensionGroups`。
2. **加新功能**：在 `core/` 写管理器（统一走 `PrivilegeRouter`，返回 `Outcome`）→ 新建 `feature/xxx/XxxScreen.kt` → `AppContainer` 注入 → `MainActivity` 注册路由 → `ToolsScreen` 加卡片。
3. **改主题**：`ui/theme/Color.kt`（品牌蓝 `#2E6BE6`、浅底 `#F4F6FB`）。
4. **换图标**：`scripts/generate_icon.py`。

---

## 八、安全须知

- 本工具会执行 **`pm` / `am` / `settings` / `/sys` 内核参数**级操作，部分操作可能导致应用不可用、系统异常甚至无法开机（如 Bootloader / EDL）。
- 所有写操作请先确认已备份；不可逆操作（卸载、降级、EDL）均有二次确认与风险说明。
- **仅在你拥有或已获授权管理的设备上使用**。因使用本工具造成的设备故障、数据丢失、保修失效等后果由使用者自行承担。

---

## 九、参考与致谢

- [Shizuku](https://github.com/RikkaApps/Shizuku)（Apache-2.0）及其 API —— 免 Root 权限底座
- [ShizukuX-API](https://github.com/qianyumeng0228/ShizukuX-API)（MIT）—— 增强 API 扩展
- [libsu](https://github.com/topjohnwu/libsu)（Apache-2.0）—— Root Shell
- 界面布局与功能分区参考「爱玩机工具箱」；功能对标参考「Scene」—— 仅作设计调研，未使用其代码

## 十、License

MIT（见 [LICENSE](LICENSE)）。
