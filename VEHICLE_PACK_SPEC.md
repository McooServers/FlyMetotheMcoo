# Fly Me to the Mcoo — 载具包与平台规格（VEHICLE_PACK_SPEC）

> 状态：**v1.40（2027-01-02）**。对应 Fly Me to the Mcoo `26.91.173+26.2` 与公开 API 1.13。沿用载具包格式、定义 schema v4、协议 v4 和 SavedData v3。驾驶加力快捷键使用已有动作通道并按双方能力协商，见 §6.2–6.3。机库、双工坊与无框 HUD 要求客户端 HiOre ≥ `26.101.119+26.2`，专用服务器无需安装。
> 不复制决策表：产品决策与 D1–D17 见 `REQUIREMENTS.md` §9；GUI 8 屏坐标与组件映射见 `GUI_DESIGN_MAPPING.md`；HiOre 3D 预览跨仓契约见 `HIORE_MODEL_PREVIEW.md`；阶段进度见 `PLAN.md`。
> 所有 IA 26.2 类名、字段名、默认值与模型统计均来自仓库内 `.research/ia-262-src/ImmersiveAircraft-26.2/` 真实源码与官方 `data/immersive_aircraft/aircraft/*.json`、`assets/immersive_aircraft/objects/*.bbmodel`，不凭记忆臆造。
> 本规格冻结现行契约；Phase 2/3/4/6 按 §10 验收映射逐项落地。

---

## 1. 文档定位与五版本独立演进矩阵

### 1.1 文档定位

本规格约束以下五类产物，任何实现不得越过本文件自行发明字段或语义：

1. **载具包 `.zip`**：服主投放在服务端 `config/flymetothemcoo/packs/` 的数据与资产容器；
2. **载具定义 `vehicle.jsonc`**：schema v4 的完整字段字典（§4）；
3. **网络协议 v4**：客户端/服务端自定义 payload 的字段、频率与限速（§6）；
4. **持久化数据 v3**：世界 `SavedData` 的实例与玩家档案结构（§7）；
5. **IA 26.2 移植边界**：哪些类直接复用、哪些解耦移植、哪些明确不移植（§8）。

文档变更规则：任何影响作者、服主或客户端行为的字段/协议/持久化变更，必须同步提升本文件版本、更新 `REQUIREMENTS.md` 与 `PLAN.md`，并通过 `./gradlew docsCheck`。

### 1.2 五版本独立演进

| 编号 | 版本维度 | 当前值 | 冻结值 | 声明位置 | 独立性要求 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| V1 | Minecraft / 适配层版本 | `26.2` | **`26.2`** | `gradle.properties` 的 `minecraft_version`、`fabric.mod.json` 的 `depends.minecraft` | 只允许 `adapter-262` 引用 MC/Fabric API；未来跨 MC 版本另建 `adapter-<ver>`，不得在同一适配层混用 |
| V2 | 网络协议版本 | `4`（`FlyMeToTheMcoo.PROTOCOL_VERSION`） | **`4`** | `ClientHelloPayload.protocolVersion` / `ServerHelloAckPayload.serverProtocolVersion` | 与 schema、包格式、模型格式互不绑定；协议升级不得强制载具包改格式；v4 客户端只注册 v2/v3 丢弃接收器，v4 服务端不注册旧标识 |
| V3 | 载具定义 schema 版本 | `4`（兼容 `1`/`2`/`3`） | **`4`** | `vehicle.jsonc` 的 `schema_version` | schema 升级只影响定义解析与迁移；不得改变已发布协议的字段语义 |
| V4 | 载具包格式版本 | `0`（无 `manifest.json`，根 `vehicle.jsonc` 兼作清单） | **`1`** | `manifest.json` 的 `pack_format` | 包格式只管目录/清单布局；不得把 schema 或模型版本塞进 `pack_format` |
| V5 | 模型格式版本 | Blockbench `format_version` `4.9`/`4.10`/`5.0` | **支持 `4.0`–`5.0`，一等支持 `4.9`/`4.10`/`5.0`** | `.bbmodel` 的 `meta.format_version` 与 `meta.model_format` | 模型解析失败只影响该模型渲染，不得使载具定义或协议失效 |

> IA 26.2 官方模型实测：`biplane`/`gyrodyne`/`quadrocopter` 等使用 `format_version = 4.9`，`bamboo_hopper`/`airship`/`cargo_airship`/`warship` 使用 `4.10`，全部 `model_format = "free"`。这是 V5 支持范围的直接依据。

### 1.3 版本不匹配矩阵与降级契约

| 场景 | 判定 | 服务端行为 | 客户端行为 | 用户可见提示 | 日志事件 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 服务端协议 v4，客户端协议 v2/v3 | v2/v3 客户端只注册无版本标识的旧接收器；v4 服务端不注册这些标识 | 不建立 v4 会话；不向该连接发送任何 v4 编码 payload；记录一次 `protocol.legacy_client` | v4 客户端额外注册**只丢弃**的 v2/v3 接收器，仅记录 `event=protocol.legacy_server payload=<name>`；无 v4 功能时保留原版游玩与代理实体观察 | 一次性显示“客户端载具组件版本过旧，请更新客户端 mod” | `event=protocol.reject direction=client_too_old client=<2|3> server=4 player=<name>` |
| 客户端协议 v4，服务端协议 v2/v3 | v4 客户端发送 `v4/client_hello`；旧服务端忽略未知标识，不发 `v4/server_hello_ack` | 旧服务端继续按 v2/v3 逻辑运行，但不会向 v4 客户端发送可解码的 v4 会话 | 客户端 Hello 最多重试 10 次（1 Hz）；未收到 Ack → 禁用载具功能，legacy 接收器丢弃旧 payload | 一次性显示“服务端载具组件版本过旧，请联系服主更新”；GUI/HUD 不启动 | `event=protocol.reject direction=server_too_old client=4 server=<2|3> player=<name>` |
| 未装 mod 原版客户端 | 无握手、无自定义 payload 能力 | 所有 S2C 发送前必须 `ServerPlayNetworking.canSend`；为 false 一律跳过 | 仅看到原版代理实体（幼年快乐恶魂/矿车）及红/黄发光；无 GUI、驾驶、召唤 | 无 | 不产生拒绝刷屏；仅在首次识别时 `event=client.vanilla player=<name>`（限次） |
| 载具包 `pack_format` 高于平台 | `manifest.pack_format > 1` | 单包隔离：保留该包旧快照（首次则跳过）；不加入 Manifest | 不展示该包定义；已缓存旧资产按 Manifest 裁剪 | 服主侧 `reload` 输出明确错误；玩家侧无感 | `event=pack.reject reason=pack_format_unsupported pack=<file> value=<n> supported=1` |
| 载具包 `pack_format` 缺失 | 视为 `0`（PoC 旧包） | 以兼容模式尝试解析；成功后以警告标记为 legacy | 正常接收；若迁移字段缺失则提示服主 | 服主侧一次性警告“旧包格式，请迁移到 pack_format=1” | `event=pack.legacy pack=<file> pack_format=0` |
| `schema_version` 高于平台 | `schema > 4` | 单包隔离，保留旧快照（首次跳过） | 不展示该定义；旧缓存按 Manifest 清理 | 服主侧错误；玩家侧无感 | `event=pack.reject reason=schema_unsupported pack=<file> schema=<n> supported=4` |
| `schema_version` 为 1/2/3 | 旧 schema | 在内存中迁移为 v4；弃用字段按 §4.9 忽略并警告 | 无感；仅使用 v4 语义 | 服主侧迁移摘要（每包一次） | `event=pack.migrate pack=<file> from=<n> to=4` |
| 模型 `format_version` 低于 `4.0` 或高于 `5.0` | 不支持 | 服务端在包校验阶段拒绝该 `.bbmodel`（该包隔离） | 若已缓存旧模型则继续用旧哈希；否则回退原版代理；GUI 预览显示占位 | 服主侧错误；玩家侧限次提示“模型格式不支持” | `event=model.reject reason=format_unsupported file=<name> format=<v>` |
| 模型 `format_version` 为 `4.0`–`4.8` | 兼容解析 | 允许加载；记录警告 | 尽力渲染；失败回退原版代理/占位 | 服主侧警告 | `event=model.compat file=<name> format=<v>` |
| MC 版本非 26.2 | Fabric 依赖不满足 | mod 不被加载；服务端/客户端按原版运行 | 无载具功能 | Fabric Loader 自带依赖错误 | 无（mod 未初始化） |

**硬性不变量**：以上任何不匹配都不得崩溃服务端、不得中断客户端整帧渲染、不得污染同步 registry、不得阻止玩家进行原版游玩。

---

## 2. 1 包 1 载具 `.zip` 目录结构与命名空间规范（D16）

### 2.1 部署与所有权

- 唯一投放路径：服务端 `config/flymetothemcoo/packs/*.zip`。
- 服务端展示策略配置：`config/flymetothemcoo/server.json`，首次启动自动生成，仅服主可编辑；字段与热重载契约见 §2.6。
- **仅服主可手动投放**；平台不提供任何玩家 GUI 上传/删除/替换载具包的入口，也不接受客户端通过 payload 传输定义或资产。
- 平台 jar **不内置任何第三方载具模型/纹理**；所有载具内容只来自服主投放的 `.zip` 包。
- 客户端本地 `config/flymetothemcoo/cache/<serverKey>/` 只缓存当前服务器下发的资产，不是事实源，不与其他服务器复用。

### 2.2 严格目录布局

```text
config/flymetothemcoo/packs/<包名>_v<version>.zip
├─ manifest.json                 # 或 manifest.jsonc；二者必须恰好存在一个
├─ vehicle.jsonc                 # 或 manifest.entry 指向的 vehicle.json
├─ models/
│  └─ <model>.bbmodel
├─ textures/
│  └─ <texture>.png              # 1 个或多个，供 .bbmodel 引用
├─ lang/
│  ├─ zh_cn.json                 # 可选
│  └─ en_us.json                 # 可选
├─ LICENSE                       # 可选但强烈建议
└─ README.txt                    # 可选
```

| 路径 | 必需 | 说明 |
| :--- | :--- | :--- |
| 压缩包外部文件名 | 是 | `<包名>_v<version>.zip`，版本号必须与 `manifest.version` 严格一致；规范见 §2.5 |
| `manifest.json` / `manifest.jsonc` | 是（恰好一个） | 包清单；字段见 §3 |
| `vehicle.jsonc` / `vehicle.json` | 是（由 `manifest.entry` 指定） | 载具定义；字段见 §4 |
| `models/<model>.bbmodel` | 是 | 单模型；文件名须与 `model.file` 一致 |
| `textures/<texture>.png` | 条件必需 | `.bbmodel` 引用的每个非命名空间纹理必须存在 |
| `lang/<locale>.json` | 否 | 包内 i18n 覆盖；作为 `kind=lang` 资产参与 SHA-256 分发 |
| `LICENSE` / `README.txt` | 否 | 许可与作者说明；不参与运行时渲染 |

### 2.3 文件名与优先级（消除歧义）

1. **清单文件**：包根必须存在 `manifest.json` 或 `manifest.jsonc`，且**只能存在一个**。两者同时存在 → 整包拒绝，错误码 `AMBIGUOUS_MANIFEST`，不猜测优先级。
2. **定义文件**：`manifest.entry` 必填（平台 `pack_format=1`），值只能是 `vehicle.jsonc` 或 `vehicle.json` 的单段安全文件名；`entry` 指向的文件必须存在。
3. 若包根同时存在 `vehicle.jsonc` 与 `vehicle.json`：
   - `manifest.entry` 明确其一 → 只读取 `entry` 指定的文件，另一个忽略并记录一次警告；
   - `manifest.entry` 缺失（仅 legacy `pack_format=0`）→ 整包拒绝 `AMBIGUOUS_ENTRY`，不按扩展名猜测。
4. **JSONC 支持**：`manifest.json`、`manifest.jsonc`、`vehicle.json`、`vehicle.jsonc` 全部经过 `JsoncStripper` 预处理；扩展名只用于人类阅读，不改变解析规则。带注释的正式模板统一使用 `.jsonc`。
5. **大小上限**：`manifest` ≤ 64 KiB；`vehicle` ≤ 512 KiB；单个 `lang` ≤ 64 KiB；均以 UTF-8 解码后的字节计。

### 2.4 命名空间与 ID 语法

- 载具定义 ID 固定为 **`<pack_id>:<vehicle_id>`**。
- 完整正则：`^[a-z0-9_.-]+:[a-z0-9_./-]+$`。
- 附加约束：
  - 总长度 ≤ 128 字符；
  - 不允许大写、空格、控制字符、NUL、反斜杠；
  - `pack_id` 与 `vehicle_id` 均不得为空；
  - `vehicle_id` 不得包含 `..`、不得以 `/` 开头或结尾、不得出现空路径段；
  - `pack_id` 必须与 `manifest.pack_id` 完全一致；
  - `minecraft` 命名空间保留给原版，禁止使用；
  - **`flymetothemcoo` 命名空间保留给平台开发/兼容回退定义**，第三方载具包禁止使用。
- **命名空间规则**：第三方包必须使用自己的 `pack_id` 命名空间（如 `example:sky_hopper`）；仅 `minecraft` 与 `flymetothemcoo` 保留。

### 2.5 加载顺序与重复 ID 判定

1. 扫描 `packs/` 下外部文件名匹配 `^[\p{IsHan}a-z0-9_.-]+\.zip$` 的普通文件，按**文件名小写字典序升序**加载。**新制与公开发布的载具包必须以 `<包名>_v<version>.zip` 命名**（如 `双翼机_v1.1.0.zip`、`福特野马65_v1.1.0.zip`、`水滴_v1.0.5.zip`），且文件名中的 `<version>` 必须与 `manifest.json` 的 `"version"` **严格一致**。运行时仍兼容旧式无版本号文件名（如 `水滴.zip`）以保护既有部署；但仓库 `载具包/`、公开发布附件与包构建/校验工具一律强制版本化命名。**更新同一 `pack_id` 的包时，先删除旧版本号 `.zip`，再放入新版本号 `.zip`**，避免两个归档声明同一 `definitionId` 触发重复 ID 隔离。
2. 同一 `definitionId` 被多个包声明时：
   - 字典序最前的包获得该 ID；
   - 后续冲突包被**单包隔离**：若该包此前有有效快照则保留旧快照，否则跳过；
   - 输出结构化错误 `event=pack.reject reason=duplicate_definition_id id=<id> owner=<file> conflict=<file>`；
   - 不影响其他合法包。
3. 符号链接 `.zip`、非普通文件、文件名不合规的归档一律拒绝并记录 `reason=unsafe_archive`。

### 2.6 服务端配置文件 `server.json`

首次启动时，服务端在 `config/flymetothemcoo/server.json` 自动生成格式化 JSON；文件缺失时立即补写默认值。

```json
{
  "broadcastVehicleDestroyed": true,
  "driftSpin": true,
  "vehicleCollision": true
}
```

| 字段 | 类型 | 默认 | 说明 |
| :--- | :--- | :--- | :--- |
| `broadcastVehicleDestroyed` | boolean | `true` | 玩家驾驶的载具耐久从 `> 1%` 跌至 `≤ 1%`（含高速撞毁与地面载具入水瞬间归零 `0%`）时，以及载具↔载具碰撞导致任意一方（含无人停放、他人载具）耐久从 `> 1%` 跌至 `≤ 1%` 时，向全服在线玩家（含纯原版客户端）播报一次 `<玩家名> 的载具 [<载具名>] 被摧毁了`；播报名优先驾驶员，其次在线车主，再查服务端玩家名缓存，最后使用短 UUID 兜底；维修回 `> 1%` 后重置，单次边沿触发不刷屏。`false` 完全关闭聊天播报，但 API 1.10 `VehicleDestroyedListener` 事件仍派发。 |
| `driftSpin` | boolean | `true` | 仅控制地面动态漂移失控；缺省 `true`，显式 `false` 或非布尔字段禁用；支持 `/flymetothemcoo reload` 热重载；不影响普通驾驶与单独轮式转向。 |
| `vehicleCollision` | boolean | `true` | 服务端载具↔载具 OBB 碰撞总开关；缺省 `true`，显式 `false` 或非布尔字段禁用；支持 `/flymetothemcoo reload` 热重载。关闭后完全不进入配对检测、不推送移与不结算碰撞耐久。 |
| `broadcast_vehicle_destroyed` | boolean | — | 兼容别名（旧拼写）；与驼峰键同时存在时**驼峰键优先**。 |

- 修改该文件后执行 `/flymetothemcoo reload` 即可热重载，同时刷新载具包与 `server.json`，无需重启服务器。
- 升级后旧版合法 `server.json` 缺少新增字段时，加载/热重载会先完整读取并保留既有设置（含兼容旧键解析出的值），再自动补写缺失字段；已包含全部规范键的文件不会被重写，损坏文件仍不覆写。
- JSON 损坏或字段类型非法时回退默认值并输出 `[server-config]` 警告，不中断服务器 tick。
- 本文件只承载**服务端展示、可选漂移策略与载具碰撞开关**；耐久、归属、燃料与经济仍以世界 `SavedData` 为唯一事实源，客户端不能通过任何 payload 修改该配置。

---

## 3. `manifest.json` 规范与第三方载具包许可边界（NFR-05 / D1 / D16）

### 3.1 字段字典

| 字段 | 类型 | 必需 | 默认 | 校验与语义 |
| :--- | :--- | :--- | :--- | :--- |
| `pack_format` | int | 是 | — | 平台包格式版本；平台固定为 `1`。缺失视为 legacy `0`；`>1` 整包拒绝 |
| `pack_id` | string | 是 | — | `^[a-z0-9_.-]+$`，长度 ≤ 64；不得为 `minecraft`/`flymetothemcoo`；决定 ID 命名空间 |
| `version` | string | 是 | — | 包自身版本，建议语义化 `^\d+\.\d+\.\d+([+-].*)?$`，长度 ≤ 32 |
| `name` | string | 是 | — | 包显示名，非空，长度 ≤ 64 |
| `author` | string | 是 | — | 作者署名，非空，长度 ≤ 128 |
| `license` | string | 是 | — | SPDX 标识或明确许可名（如 `MIT`、`CC-BY-4.0`、`GPL-3.0-only`、`All-Rights-Reserved`），非空，长度 ≤ 64 |
| `vehicle_type` | string | 是 | — | 只能是 `AIR` 或 `GROUND`；必须与 `vehicle.jsonc` 的 `type` 完全一致，否则整包拒绝 |
| `entry` | string | 是（v1） | `vehicle.jsonc`（仅 legacy） | `vehicle.jsonc` 或 `vehicle.json` 的单段安全文件名；见 §2.3 |
| `minecraft_version` | string | 否 | `26.2` | 若声明则必须为 `26.2`；不匹配整包拒绝 `MC_VERSION_MISMATCH` |
| `min_platform_version` | string | 否 | 无 | 最低平台 mod 版本（如 `26.16.0+26.2`）；平台版本更低时整包跳过并提示服主升级 |
| `description` | string | 否 | 空 | 包简介，长度 ≤ 512 |
| `homepage` | string | 否 | 空 | 仅展示，不抓取；必须 `http://`/`https://` 开头，长度 ≤ 256 |
| `credits` | string | 否 | 空 | 额外致谢，长度 ≤ 512 |

- 未知字段：容忍并记录一次 `event=manifest.unknown_field`（每包每字段一次），不得导致拒绝，以免未来向后兼容字段误伤。
- 嵌套深度：manifest JSON 深度 ≤ 8；`vehicle.jsonc` 深度 ≤ 32（§5）。
- 任何 manifest 字段都不得包含本地绝对路径、`..` 路径段或 `file://` 引用。

### 3.2 第三方载具包许可边界（NFR-05）

1. **平台 mod 本体**：`GPL-3.0-only`。发布产物按 `AGENTS.md` 铁律十二携带 `LICENSE`、`NOTICE`、完整对应源码与 Immersive Aircraft 署名。
2. **运行时载具包 `.zip`**：由服主投放、运行时解析的**纯数据/资产作品**（JSONC 配置、`.bbmodel` 几何、`.png` 纹理、`lang` 文本、可选 `LICENSE`/`README.txt`），**不包含任何链接进 JVM 的 Java 字节码**，因此不是平台 mod 的衍生代码作品，可独立采用其自身许可（`MIT`、`CC-BY-4.0`、`GPL-3.0`、`All-Rights-Reserved` 等）。
3. 但**必须**在 `manifest.json` 中显式声明 `author` 与 `license`；平台会在 GUI“关于/载具详情”展示，服主有责任确认其有权使用与分发该包。
4. **IA 派生资产**：任何来自 Immersive Aircraft 的 `.bbmodel`、纹理、动画或其修改版，必须保留 **GPL-3.0** 许可与对 **Luke100000 / Immersive Aircraft** 的署名；包内必须有 `LICENSE` 或 `credits` 说明。不得把 GPL 派生资产反向放入 LGPL 的 HiOre。
5. **禁止可执行内容**：载具包内出现 `.class`、`.jar`、`.js`、`.sh`、`.dll`、`META-INF/` 等可执行/可加载内容时整包拒绝，错误码 `EXECUTABLE_CONTENT_FORBIDDEN`；这同时是安全边界与许可边界。
6. 平台只校验声明是否存在与格式是否合法，不提供法律裁决；`All-Rights-Reserved` 仅表示服主自用/私有分发，公开分发仍需授权。

---

## 4. `vehicle.jsonc` Schema v4 完整字段字典

### 4.1 JSONC 预处理规范

`JsoncStripper`（纯 Java、零第三方 JSONC 依赖）必须满足：

1. 移除 `//` 行注释与 `/* ... */` 块注释；注释内的换行必须保留，以维持错误行号可读。
2. 移除**尾逗号**（`}`/`]` 前最后一个逗号），但不得改动字符串字面量内部的逗号、`//`、`/*`。
3. 正确处理字符串转义（`\"`、`\\`）；未闭合字符串/块注释 → 解析错误，整个包隔离。
4. 保留原始字符偏移与行号，供错误消息定位（`line`/`column`）。
5. UTF-8 解码；允许并剥离 UTF-8 BOM。
6. 重复键 → 整包拒绝 `DUPLICATE_JSON_KEY`（不得静默后者覆盖前者）。
7. 未知键 → 容忍并警告（IA 兼容必需，见 §4.4 注）；每包最多记录 16 条未知键警告，超出汇总一条。

### 4.2 Meta 与身份

| 字段 | 类型 | 必需 | 默认/范围 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `schema_version` | int | 是 | `4` | 平台 v4；`1`/`2`/`3` 迁移，`>4` 拒绝 |
| `id` | string | 是 | — | `<pack_id>:<vehicle_id>`，语法见 §2.4 |
| `type` | string | 是 | — | `AIR` 或 `GROUND`；必须与 manifest 一致 |
| `flight_profile` | string | 否 | `AIRPLANE` | `AIRPLANE`/`ROTORCRAFT`/`AIRSHIP`/`QUADCOPTER`/`HELICOPTER`/`SPACESHIP`；仅 `AIR` 有效（§8/§9） |
| `display.name` | string | 否 | `id` | 默认显示名；多语言兜底；**不得含括号或涂装名**（如 `(Silver)`、`（黑红涂装）`），涂装差异只由包文件与预览体现 |
| `display.name_key` | string | 否 | 空 | i18n 键；必须匹配 `^[a-z0-9_.-]+$` |
| `display.description` | string | 否 | 空 | 默认简介，长度 ≤ 512 |
| `display.description_key` | string | 否 | 空 | i18n 键；规则同上 |
| `display.performance_summary` | object | 否 | 自动推导 | 可选 `max_speed` / `max_altitude` / `durability` 三个字符串；缺省时 GUI 按物理参数与 `altitude.max_y` 自动生成 |

**本地化解析顺序**（客户端）：包内 `lang/<当前 locale>.json` 的 `display.name_key` → 平台语言文件的同键 → `display.name` → `id`。`description` 同理。`lang` 文件是可选资产，服务器以 `kind=lang` 分发。

### 4.3 模型、外置纹理与动画

| 字段 | 类型 | 必需 | 默认/范围 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `model.file` | string | 是 | — | `^[a-z0-9_.-]+\.bbmodel$`；位于 `models/`（legacy 兼容 `objects/`） |
| `model.textures` | array/object | 否 | 从 `.bbmodel` 推导 | 两种等价写法：数组 `[{name,file}]` 或对象 `{name: file}`；不得同时出现 |
| `model.scale` | float | 否 | `1.0`，范围 `0.05`–`16.0` | 世界渲染整体缩放 |
| `model.lod_distance` | float | 否 | `48.0`，范围 `8.0`–`256.0` | LOD 切换距离（格）；`0` 表示禁用 LOD |
| `model.preview_scale` | float | 否 | `1.0`，范围 `0.05`–`16.0` | HiOre `OreModelPreview` 预览缩放 |
| `model.preview_offset` | array[3] | 否 | `[0,0,0]` | 预览偏移 `[x,y,z]` |
| `model.yaw_offset` | float | 否 | `0.0`，范围 `-360`–`360` | 模型局部偏航修正（度）；社区 `-Z` 车头模型填 `180`，几何顶点保持不动 |
| `model.origin_offset` | array[3] | 否 | `[0,0,0]`，每分量 `-16`–`16` | 模型局部原点平移（格）；在偏航修正前应用 |
| `animation.name` | string | 否 | 首个动画 | 选择 `.bbmodel` `animations[].name`；找不到则回退首个 |
| `animation.speed` | float | 否 | `1.0`，范围 `0.1`–`10.0` | 动画时间倍率 |
| `animation.variables` | object | 否 | 空 | 变量名 → 常量覆盖，仅允许 §4.3.2 白名单变量；主要用于作者调试 |
| `collision_box` | object | 否 | 自动从 `.bbmodel` 提取 | 载具↔载具 OBB 覆写；`width`/`height`/`length` 必填（格，>0），`offset` 可选 `[x,y,z]` 或 `{x,y,z}`（相对代理实体脚底，缺省 `(0,height/2,0)`）。声明后优先于模型提取结果 |

#### 4.3.3 载具间 OBB 碰撞（模型驱动）

- **GROUND**：以全部可见几何的紧凑车身盒为 OBB（真实车宽 × 车高 × 车长 + 中心偏移）；**AIR**：自动提取核心机身，剔除左右细长机翼、旋翼桨叶、螺旋桨盘与孤立翼尖装饰，保留机身长度、核心宽度与机身高度；水滴/飞艇等紧凑整体造型不会被误裁为细棍。
- 提取时应用 `.bbmodel` 元素/骨骼静态变换、`1/16`、`model.scale`、`model.yaw_offset`、`model.origin_offset`；未写 `collision_box` 的现有载具包无需修改即可自动生效。
- 服务端按 `vehicleCollision` 开关启动配对检测：GROUND↔GROUND 仅做水平 X/Z SAT，不把车顶飞；含 AIR 的对按 `yaw/pitch/roll` 做 3D 15 轴 SAT。MTV 按质量比分离，单 tick 位移限幅；目标位姿必须先通过方块碰撞查询，贴墙一侧的分离量转给另一侧，双方都被夹死则截断法向速度。
- **双边耐久**：以相对法向靠近速度（m/s）对照双方各自的 `collision_safe_speed`，超阈值时双方独立扣耐久、独立 10 tick 冷却并播放原版撞击音效/粒子；停机与 ≤1% 摧毁边沿沿用既有逻辑。停放无人载具可被撞移并获得受限幅冲击速度，随后由摩擦自然停稳。
- 所有速度、位置、耐久与销毁判定均在服务端完成；零新增网络包，客户端只接收既有代理位姿/遥测。

#### 4.3.1 `.bbmodel` 必需结构

平台按 IA 26.2 `BBModel` 解析器读取以下结构，缺失即模型无效（该包隔离）：

- `meta.format_version`（string，支持 `4.0`–`5.0`）与 `meta.model_format`（string，必须 `"free"`）；Blockbench 5.0 允许把骨骼元数据放在顶层 `groups[]`，`outliner[]` 节点可仅含 `uuid`/`isOpen`/`children`，解析时按 UUID 合并；
- `resolution.width` / `resolution.height`（正数，≤ 4096）；
- `textures[]`：每项必须有 `uuid`、`id`、`name`；`source` 字段（含 base64 data URI）**允许存在但一律忽略**，外部 PNG 以 `textures/<name>` 为唯一事实源；
- `elements[]`：`type` 为 `cube` 或 `mesh`；未知类型记录警告并跳过；
- `outliner[]`：骨骼/元素树（4.x 内嵌式或 5.0 UUID 引用式）；
- `animations[]`（可选）：IA 关键帧结构，`animators` 位置/旋转/缩放表达式由 mXparser 求值；`loop="once"`/`"hold"` 在 `length` 后保持末帧，`loop="loop"` 或空循环播放。

#### 4.3.2 物理变量动画白名单（对齐 IA `BBAnimationVariables`）

平台注册且每帧写入以下 **49 个变量**（客户端渲染前）：11 个活动变量、6 个保留变量、12 个执行器/操纵杆动态变量、20 个地面物理变量（P6-2）。`animation.variables` 只允许下表中的键。

| 变量 | 来源 | 状态 |
| :--- | :--- | :--- |
| `time` | 世界时间（秒） | 启用 |
| `engine_rotation` | 引擎累计旋转 | 启用 |
| `pressing_interpolated_x` | 平滑横向输入 | 启用 |
| `pressing_interpolated_y` | 平滑油门输入 | 启用 |
| `pressing_interpolated_z` | 平滑俯仰输入 | 启用 |
| `yaw` | 载具偏航角 | 启用 |
| `pitch` | 载具俯仰角 | 启用 |
| `roll` | 载具滚转角 | 启用 |
| `velocity_x` | 速度 X | 启用 |
| `velocity_y` | 速度 Y | 启用 |
| `velocity_z` | 速度 Z | 启用 |
| `turret_yaw` | 炮塔偏航 | 保留，恒 0（武器不启用） |
| `turret_pitch` | 炮塔俯仰 | 保留，恒 0 |
| `turret_cooldown` | 炮塔冷却 | 保留，恒 0 |
| `balloon_pitch` | 气球俯仰 | 保留，恒 0（气囊不启用） |
| `balloon_roll` | 气球滚转 | 保留，恒 0 |
| `chest` | 宝箱开合 | 保留，恒 0 |
| `door_l` / `door_r` | 左/右门执行器进度 | 动态（0–1，服务端开关状态插值） |
| `sidedoor_l` / `sidedoor_r` | 侧门/舱门执行器进度 | 动态（0–1） |
| `landing_gear` | 起落架收放进度 | 动态（0–1） |
| `gear_hatch` | 起落架舱盖开合进度 | 动态（0–1） |
| `gear_state` | 起落架当前状态快照 | 动态（0–1，供表达式离散判断） |
| `lever_stick` / `lever_stick_z` | 驾驶杆横向/纵向位移 | 动态（输入插值） |
| `stick` / `stick_animation` | 驾驶杆姿态/动画总线 | 动态（输入插值） |
| `throttle` | 油门杆位移 | 动态（输入插值） |
| `wheel_spin` | 车轮累计旋转角（度，连续外推） | 地面（P6-2） |
| `wheel_steer` | 前轮标准化转向 `[-1,1]`；A 左转为正、D 右转为负，与 `variable.wheel_steer * 28`（度）对齐 | 地面（P6-2） |
| `steering_wheel` | 方向盘标准化转向 `[-1,1]`，与 `variable.steering_wheel * 180`（度）对齐 | 地面（P6-2） |
| `speed` | 总速度（m/s，非负） | 地面（P6-2） |
| `forward_speed` | 纵向速度（m/s，倒车为负） | 地面（P6-2） |
| `brake` | 脚刹状态 `0/1` | 地面（P6-2） |
| `handbrake` | 手刹状态 `0/1` | 地面（P6-2） |
| `drift_angle` | 侧滑角（度） | 地面（P6-2） |
| `body_pitch_dyn` | 加速抬头/刹车点头动态俯仰（度） | 地面（P6-2） |
| `body_roll_dyn` | 过弯动态侧倾（度） | 地面（P6-2） |
| `suspension_fl` / `suspension_fr` | 前左/前右悬挂行程 | 地面（P6-2） |
| `suspension_rl` / `suspension_rr` | 后左/后右悬挂行程 | 地面（P6-2） |
| `on_ground` | 接地状态 `0/1` | 地面（P6-2） |
| `headlights` | 大灯总开关 `0/1`（仅跟随 `lightsOn`，不依赖 AGL） | 地面/灯光（P6-2） |
| `brake_lights` | 刹车灯 `0/1`（脚刹或手刹点亮） | 地面/灯光（P6-2） |
| `reverse_lights` | 倒车灯 `0/1` | 地面/灯光（P6-2） |
| `turn_left` / `turn_right` | 自动左/右转向灯状态 `0/1`（含 8 tick 灭灯保持与反向立即切换；双闪时两侧同为 1） | 地面/灯光（P6-8） |
| `hazard` | 低耐久自动双闪状态 `0/1`（耐久严格 `<20%`，无人停放也保持） | 地面/灯光（P6-8） |
| `hood` / `trunk` | 机盖/后备箱执行器预留，默认 `0` | 地面（P6-2） |

任何 `animation.variables` 覆盖键不在上表内 → 整包拒绝 `UNKNOWN_ANIMATION_VARIABLE`；覆盖值为有限 float。执行器变量每帧由 `ClientActuatorController` 的服务端权威状态与本地插值写入，不来自 `animation.variables` 常量。地面变量由 `ProxyGroundTelemetryPayload` 的 10 Hz 遥测经 `GroundTelemetrySmoother` 插值后写入；非地面载具每帧归零，禁止跨载具复用上一帧值。

**地面车灯配置约定（P6-2）**：`lights.json` 的 `objectName` 既可命中 cube/mesh 名称（原有 `emissive` 灯面），也可命中**骨骼组名**（如 `mustang2` / `jeep-body`）。命中骨骼时只渲染 `blendableComponents[]` 的 flare/beam，`pos` 作为骨骼局部坐标；若声明 `center`，则按 `pos - center` 换算（无 `center` 时直接用 `pos`）。刹车灯/倒车灯建议配置 `independent: true`，使 `lightsOn=false` 时仍能作为安全信号点亮。

**地面自动转向与双闪（P6-8）**：`turn_left_light` / `turn_right_light`（别名 `turn_signal_*`、`*_turn_light`）由服务端自动判断：`A`（`steer>0.1`）点亮左侧、`D`（`steer<-0.1`）点亮右侧，松开后保持 8 tick，反向立即切换；耐久严格 `<20%` 时 `hazard` 位让左右两侧同时为 1。`hazard_light` / `hazard_lights` 仅双闪时为 1。转向灯/双闪灯条必须 `independent: true`，并在 `brightnessAnimations` 中同时挂接 `8_8_0_cycle`（8 tick 亮/8 tick 灭）；左右与前后共用同一周期变量即可保证绝对同相。三款地面包的 `turn_*` 灯位：吉普后转向在上层琥珀灯位（x=±0.389, y=0.692, z=-1.142）、前转向在前杠大灯下方（x=±0.47, y=0.30, z=1.225）；野马前转向在大灯下方（x=±0.84, y=0.50）、后转向在最外侧三连灯条（x=±0.875）。吉普倒车灯位于后保险杠左右外下角（x=±0.44, y=0.30, z=-1.14）。左侧恒为 `+X`、右侧恒为 `-X`（车头朝 `+Z`）。

### 4.4 代理实体与统一碰撞箱（D3 / D17 + T3 实测）

#### 4.4.1 `proxy`

| 字段 | 类型 | 必需 | 默认 | 约束 |
| :--- | :--- | :--- | :--- | :--- |
| `proxy.entity` | string | 否 | AIR `minecraft:happy_ghast`；GROUND `minecraft:minecart` | 只允许与类型匹配的这两种原版实体；其他 ID 整包拒绝 |
| `proxy.baby` | boolean | 否 | AIR `true`；GROUND 忽略 | AIR 代理是否为幼年快乐恶魂；v4 必须 `true`（设为 `false` → 整包拒绝 `PROXY_BABY_REQUIRED`） |
| `proxy.glow_color` | string | 否 | AIR `red`；GROUND `yellow` | 只允许 `red`/`yellow`，与 D3 一致 |
| `proxy.max_passengers` | int | 否 | `1` | v4 固定 `1`；`>1` 记录警告并钳制为 1 |
| `proxy.owner_only` | boolean | 否 | `true` | v4 固定 `true`；`false` 整包拒绝 |

**T3 实测工程结论（必须写进实现）**：

- MC 26.2 `HappyGhast.sanitizeScale(float)` 字节码为 `Math.min(scale, 1.0f)`，原版客户端无法把幼年快乐恶魂的**客户端**碰撞箱放大到超过约 `0.95 × 0.95`。
- 平台因此采用“**服务端/装 mod 客户端精确统一 AABB + `blocksBuilding=true` + 原版 `Level.isUnobstructed` 放置校验回滚**”作为权威方案：即使原版客户端预测命中盒较小，服务端仍按载具包声明的 `3.00 × 1.50` 等尺寸拦截方块放置并下发回滚，载具不会被方块卡入或窒息掉血。
- `EntityDimensionsMixin` 与 `LivingEntityDimensionsMixin` 在服务端与装 mod 客户端覆写 `getDimensions`/`LivingEntity#getDimensions`，返回统一 AABB；`HappyGhast` 的 `Attributes.SCALE` 仅作为原版客户端视觉兜底（钳制 ≤ 1.0）。
- 若 Phase 3 需要原版客户端“预测碰撞箱”也 1:1 对齐超大载具，可选成年快乐恶魂（基础 `4.0 × 4.0`）并 `Attributes.SCALE = clamp(width / 4.0, 0.24, 1.0)`；这是视觉体积与精准度的权衡，不改变服务端权威 AABB。

#### 4.4.2 `boundingBoxes` 与统一 AABB 推导

- `boundingBoxes`：`BoundingBoxDescriptor` 数组，最多 64 项；每项 `{width,height,x,y,z}` 均为有限 float，`width/height > 0`。语义与 IA 一致：`x/y/z` 是相对载具原点的**中心偏移**。
- 可选 `hitbox`：`{width,height}`，显式覆盖包络计算；用于模型外轮廓复杂或超大载具。
- AIR 代理保持包定义的宽高。服务端和装有本模组的客户端将局部中心 `(0,height/2,0)` 按模型姿态转到世界空间，再建立轴对齐碰撞箱。飞行原点、座位和遥测坐标保持不变。方块扫掠使用前后两刻各自的箱底中心。
- 触地时同时检查碰撞箱底面、随姿态转动的原上表面，以及自动提取碰撞体时记录的静态模型最高点。显式 `collision_box` 或模型提取失败时沿用包定义尺寸。此判定不逐帧追踪翼尖、螺旋桨或其他动画部件。
- 倒置时按本刻姿态将静态最高点范围的四角和中心分别投影到世界坐标，在各自所在列查找支撑。每个采样点用自身相对原点的高度换算最低原点 Y。只查询已加载区块，不将上方桥面当作地面。
- 同一载具定义热加载后，已有代理、求解器和跟踪客户端使用同一份新尺寸与驾驶位。无需收纳重召。
- 统一 AABB 推导算法（`BoundingBoxDescriptor.computeUnified`）：

```text
halfWidth  = max over boxes of max(|x| + width/2, |z| + width/2)
top        = max over boxes of (y + height/2)
bottom     = min(0, min over boxes of (y - height/2))
unifiedW   = 2 * halfWidth
unifiedH   = top - bottom
```

- 结果钳制：宽/高 ∈ `[0.5, 4.0]`；眼高默认 `0.85 × height`（可被相机 `eye_height` 覆盖，且 ≤ height）。
- 若 `hitbox` 显式给出正宽高，优先于包络；`hitbox` 与 `boundingBoxes` 同时存在时，前者覆盖尺寸，后者仅用于客户端/调试显示。
- 统一 AABB 必须同时作用于：服务端碰撞与放置校验、装 mod 客户端 `getDimensions`、载具 GUI 调试显示；未装 mod 客户端只看到原版代理自身尺寸，但服务端权威拦截仍生效。

### 4.5 IA `VehicleData` 物理与 `properties` 骨架（D15）

`properties` 对象由 IA 26.2 `VehicleData` 的 `properties` 直接对应；缺失键取 IA `VehicleStat.defaultValue`，未知键容忍并警告。

| 键 | 类型 | IA 默认 | 建议范围 | 单位 | 行为含义（与 IA 26.2 对齐） |
| :--- | :--- | ---: | :--- | :--- | :--- |
| `engineSpeed` | float | `0.0` | `0.0`–`1.0` | 格/秒系数 | 最大前进速度 ≈ `engineSpeed × 500` 格/秒；推力 ∝ 油门² |
| `verticalSpeed` | float | `0.0` | `0.0`–`1.0` | 格/tick | 旋翼/浮空垂直推力系数；仅 `ROTORCRAFT`/`AIRSHIP`/`QUADCOPTER` 使用 |
| `yawSpeed` | float | `0.0` | `0.0`–`20.0` | 度/tick | 偏航角速度 |
| `pitchSpeed` | float | `0.0` | `0.0`–`20.0` | 度/tick | 俯仰角速度（离地时） |
| `pushSpeed` | float | `0.0` | `0.0`–`1.0` | 格/tick | 地面低速/倒车推力 |
| `brakeFactor` | float | `0.95` | `0.0`–`1.0` | 比例 | 刹车后速度保留比例；1 = 不减速 |
| `acceleration` | float | `1.0` | `0.05`–`10.0` | 倍率 | 引擎响应速度；<0.05 钳到 0.05 |
| `durability` | float | `1.0` | `0.1`–`100.0` | 除数 | 承伤系数；伤害除以该值 |
| `fireResistance` | float | `0.0` | `0.0`–`1.0` | 比例 | 火焰伤害减免 |
| `fuel` | float | `1.0` | `0.0`–`100.0` | 倍率 | 满油门燃料消耗倍率；0 = 不耗油 |
| `friction` | float | `0.015` | `0.0`–`1.0` | 比例 | 速度与机头对齐阻力 |
| `glideFactor` | float | `0.0` | `0.0`–`1.0` | 比例 | 下降换速度的滑翔增益 |
| `lift` | float | `0.0` | `0.0`–`1.0` | 比例 | 速度向机头方向的重定向（升力） |
| `rollFactor` | float | `0.0` | `0.0`–`90.0` | 倍率 | 横向输入 → 滚转角 |
| `groundPitch` | float | `0.0` | `0.0`–`30.0` | 度 | 地面姿态回正强度 |
| `stabilizer` | float | `0.0` | `0.0`–`1.0` | 比例 | 每 tick 俯仰稳定衰减 |
| `wind` | float | `0.0` | `0.0`–`1.0` | 敏感度 | 天气/速度风扰动 |
| `mass` | float | `1.0` | `0.1`–`100.0` | 惯量 | 风扰动噪声的时间尺度分母 |
| `hud` | float | `-1.0` | `-1.0`–`1.0` | 开关 | IA 驾驶舱 HUD 开关（0 = 开）；平台不启用，仅解析容忍 |
| `dials` | float | `-1.0` | `-1.0`–`1.0` | 开关 | IA 仪表盘开关；平台不启用，仅解析容忍 |
| `groundFriction` | float | `0.95` | `0.0`–`1.0` | 比例 | 地面速度衰减 |
| `waterFriction` | float | `0.9` | `0.0`–`1.0` | 比例 | 水中速度衰减 |
| `lavaFriction` | float | `0.7` | `0.0`–`1.0` | 比例 | 岩浆速度衰减 |
| `rotationDecay` | float | `0.97` | `0.0`–`1.0` | 比例 | 输入插值旋转衰减 |
| `horizontalDecay` | float | `0.97` | `0.0`–`1.0` | 比例 | 水平速度衰减 |
| `verticalDecay` | float | `0.97` | `0.0`–`1.0` | 比例 | 垂直速度衰减 |

**IA 真实数据兼容注记（已核实）**：

- `driftDrag` 出现在 IA 26.2 全部官方 `aircraft/*.json` 与 schema 需求中，但 IA 26.2 Java 源码**没有任何读取点**（全仓仅数据文件出现）。平台将其列为“容忍但不生效”的 IA 历史键；不得据此报错或赋予自定义语义。
- `maxRoll`、`maxPitch`、`fuelConsumption` **不是** IA 26.2 `VehicleStat` 的真实键（全仓无注册）：IA 26.2 没有速度相关的最大滚转/俯仰限制，滚转由 `rollFactor` 表达，燃料消耗率来自平台 `fuel_system.blocks_per_fuel`（legacy 包回退 `consumption`），距离制不受 IA `fuel` 倍率扭曲。载具包若写入这三个键 → 按未知键警告并忽略，不得伪造 IA 语义。
- 平台物理求解器保留 75° 俯仰安全钳制（T3 移植值）；若未来要支持按速度变化的俯仰限制，必须作为平台扩展字段在规格修订中定义，不能塞进 `properties`。
- IA 官方 `bamboo_hopper.json` 实际含拼写错误 `fraction` 与 `wasterFriction`；平台必须容忍未知 `properties` 键（警告但继续），否则会误杀官方模型。
- `properties` 内不得出现字符串/数组/对象值；非数值忽略并警告。

#### 4.5.1 绝对 Y 最大高度（D17）

```jsonc
"altitude": {
  "max_y": 256.0
}
```

- `altitude.max_y`：**绝对世界 Y 坐标**（非相对地面），float，默认 `256.0`，范围 `-64.0`–`2048.0`。
- 服务端硬上限：物理步进后 `y = min(y, max_y)`；接近上限时反向垂直速度按剩余距离衰减；到顶后继续抬头会被抑制。
- 地形支撑和限高无法同时容纳本刻的新姿态时，优先保留能容纳的上一姿态。方块碰撞回写和载具间分离也须遵守原点绝对限高。
- 兼容别名：`limits.max_altitude_y`（PoC v2）。优先级：`altitude.max_y` > `limits.max_altitude_y` > `256.0`；两者同时存在且数值不同 → 警告并使用前者。

#### 4.5.2 加力模式（FR-02）

```jsonc
"afterburner": {
  "enabled": true,
  "speed_multiplier": 1.5,
  "fuel_multiplier": 2.0,
  "max_heat": 0.0
}
```

| 字段 | 类型 | 默认 | 范围 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `enabled` | boolean | `false` | — | 是否在 GUI 展示并按实例持久化加力开关 |
| `speed_multiplier` | float | `1.5` | `1.0`–`5.0` | 开启时推力/最大速度倍率；实际满油门稳态极速应达到该倍率 ±5%（受阻力与推力上限影响） |
| `fuel_multiplier` | float | `2.0` | `1.0`–`10.0` | 开启时燃料消耗倍率；燃料系统关闭时忽略 |
| `max_heat` | float | `0.0` | `0.0`–`100.0` | 预留过热度；v1 解析并忽略，不改变行为 |

#### 4.5.3 Mcoo-Flight-Simulator 软兼容（FR-02）

```jsonc
"flight_simulator": {
  "supported": true
}
```

- `supported`：boolean；`AIR` 默认 `true`，`GROUND` 默认 `false` 且强制 `false`。
- 仅 `AIR` 且 `supported=true` 时允许飞控。API 1.2 客户端默认尝试已注册的飞控，由附属决定是否接管。机库不显示模拟飞行开关，旧存档位与旧客户端数据布局保留。见 §9.2。
- 平台只提供开关持久化与客户端控制接管接口（§9.2），不内置该 mod，也不硬依赖其类。

#### 4.5.4 IA 前向兼容保留字段

| 字段 | IA 结构 | v1 处置 |
| :--- | :--- | :--- |
| `trails` | `TrailDescriptor[]`：`x,y,z,size,rotate,gray,length` | 解析为不可变 `TrailEmitterConfig` 并同步到装 mod 客户端；固定翼渲染带状尾迹，其他机型沿用原版尾迹粒子。`size`/`rotate`/`gray` 忽略，`length` 作为 `lifetime` 回退 |
| `inventorySlots` | IA `VehicleInventoryDescription` 槽位数组 | 解析容忍；v1 不创建库存/武器槽 |
| `weaponMounts` | IA 武器挂点数组 | 解析容忍；v1 不安装武器 |
| `upgrades` | IA 升级槽数据 | 解析容忍；v1 不启用升级 |

- 这些字段的结构错误**不得**使载具物理或渲染失败：只记录 `event=vehicle.compat_field_invalid field=<name>` 并跳过该字段。
- 数组条目上限：`trails` ≤ 16、`inventorySlots` ≤ 64、`weaponMounts` ≤ 64、`upgrades` ≤ 32（防 DoS）。

`trails` 正式字段（每项均按载具本地坐标，渲染时经平滑 `yaw/pitch/roll` 矩阵变换）：

| 字段 | 类型/默认 | 约束 | 说明 |
| :--- | :--- | :--- | :--- |
| `x`,`y`,`z` | number / 必填 | 有限数值 | 本地发射点偏移（格） |
| `min_speed` | number / AIR `4.0`、GROUND `2.0` | ≥ 0（格/秒） | 形成新尾迹的最低速度 |
| `interval` | int / `1` | 钳制 `[1,20]` 客户端 tick | 采样或粒子发射间隔 |
| `lifetime` | int / `20` | 钳制 `[2,100]` tick | 决定视觉尾迹长度 |
| `spread` | number / `0.04` | 钳制 `[0,1]` 格 | 固定翼下游扰动幅度，其他尾迹的粒子散布半径 |
| `length`（IA 兼容） | number / 仅当无 `lifetime` | 钳制 `length/2` 到 `[2,100]` | IA 旧尾迹寿命回退 |

- `AIRPLANE` 仅在离地且遥测有效时采样，通过复用 IA 历史环形缓冲和连片几何，沿真实飞行路径留下渐隐带面。近端用同帧平滑姿态贴合翼尖。以 14–32 m/s 平滑增加下游扩散和卷绕的可见程度。凝结雾从近翼处的细窄带逐步变宽，柔边透明纹理随下游位置推进，卷绕层与主雾迹部分重叠。横向偏移符号决定左右卷绕方向，两侧相反。尾迹随飞行速度和 `lifetime` 延长，显示长度上限 72 格。下游有轻微下沉、扰动与淡出。距离机身约 36–48 格时淡出卷绕细节，96 格外清理尾迹。触地或低于起效速度后让已有轨迹自然消散。瞬移、重绑和换维度时不跨位置接线。
- `SPACESHIP` 复用带状尾迹，`x: 0` 的发射点在下游形成单股螺旋涡流。尾迹为客户端视觉效果，使用现有 `proxy_config`、`proxy_flight_params` 和姿态遥测。其他 AIR 类型继续使用原版尾迹粒子，GROUND 仅接地时发射车轮粒子。
- 非对象条目、`x/y/z` 非有限数值、负 `min_speed`/`spread` 或超过 16 项一律以 `TRAILS_INVALID` 拒绝整个包，保证原子切换。

`smoke_emitters`（可选，Phase 7A AIR 表演拉烟喷口）：

- 根键 `smoke_emitters` 为可选数组，**最多 4 项**，每项字段与 `trails` 完全一致（`x,y,z,min_speed,interval,lifetime,spread`；`min_speed` 缺省按 AIR 的 `4.0`）。
- **仅 AIR 载具使用**；GROUND 载具声明该字段会被解析但客户端永不渲染（保存外观时 `smokeEnabled` 也会被强制归 false）。
- 喷口回退链：`smoke_emitters`（包声明） → 模型 `meta.fly_exhausts` 的前 4 个 `position` → 默认机身尾部单点 `(0, 0.2, -max(1.2, hitbox_width * 0.7))`。
- 视觉为客户端半透明带状烟迹（约 60 tick / 3 秒自然扩散淡出），不注册粒子、不发送任何 payload；关闭拉烟后既有烟带自然消散。
- 非数组、条目不是对象、`x/y/z` 非有限、负 `min_speed`/`spread`、`lifetime`/`length` 为负或超过 4 项一律以 `SMOKE_EMITTERS_INVALID` 拒绝整个包。

#### 4.5.5 引擎音效（`sound`，客户端本地）

```jsonc
"sound": {
  "engine": "propeller",
  "engine_start": "engine_start",
  "volume": 0.35,
  "pitch": 1.0
}
```

| 字段 | 类型/默认 | 约束 | 说明 |
| :--- | :--- | :--- | :--- |
| `engine` | string / 按 `flight_profile` | 预设键或 `""` | 循环脉冲音色；空串静音 |
| `engine_start` | string / 按 `flight_profile` | 预设键或 `""` | 启动提示音；空串不播放 |
| `volume` | number / 按 profile | `[0, 2]` | 基础音量倍率 |
| `pitch` | number / 按 profile | `[0.25, 2.0]` | 基础音高倍率 |

允许预设键：`propeller`、`propeller_bamboo_hopper`、`propeller_small`、`propeller_tiny`、`woosh`、`warship`、`engine_start`、`engine_start_bamboo_hopper`、`engine_start_warship`。

- 缺省映射：`AIRPLANE` → `propeller` + `engine_start`；`AIRSHIP` → `propeller_small` + `engine_start`；`ROTORCRAFT` → `woosh` + `woosh`；`QUADCOPTER` → `propeller_tiny` + `engine_start`；`GROUND_BASIC` → `propeller_small` + `engine_start`（`volume=0.30`、`pitch=0.85`）。其余飞行 profile 默认 `0.35` / `1.0`。
- 非法预设、非有限数值或越界 `volume`/`pitch` 以 `SOUND_INVALID` 拒绝整个包；多出的子键仅记录 `event=vehicle.unknown_field`。
- 客户端以 `SoundEvent.createVariableRangeEvent` 播放本地 `sounds.json` 中同名 `.ogg`，**绝不注册 `SoundEvent`**；未装客户端不发送该 payload，因而完全静音。
- 音频资产来自 Immersive Aircraft（GPL-3.0），署名见 `NOTICE`。

#### 4.5.6 执行器（`actuators`，可选）

```jsonc
"actuators": {
  "doors": [
    {
      "id": "left",
      "variable": "door_l",
      "move_ticks": 10,
      "reach": 3.0,
      "closed_hitbox": { "center": [0.0, 1.0, 0.0], "half": [0.4, 0.7, 0.2] },
      "open_hitbox": { "center": [0.1, 1.1, 0.5], "half": [0.5, 0.8, 0.3] },
      "auto_close_on_mount": false,
      "auto_close_on_engine_start": true,
      "open_sound": "doorplaneopen",
      "close_sound": "doorplaneclose"
    }
  ],
  "lights": {
    "enabled": true,
    "default_on": false,
    "definition_file": "lights/e500.json",
    "lod_distance": 96.0
  },
  "landing_gear": {
    "enabled": true,
    "deployed_by_default": true,
    "gear_variable": "landing_gear",
    "hatch_variable": "gear_hatch",
    "move_ticks": 10
  }
}
```

| 字段 | 类型/默认 | 约束 | 语义 |
| :--- | :--- | :--- | :--- |
| `doors[]` | array / 空 | ≤ **4** 项；`id` 唯一且匹配 `^[a-z0-9_.-]+$`（≤64） | 每项一扇可交互舱门 |
| `doors[].variable` | string / 空 | 必须是 §4.3.2 动态变量（如 `door_l`/`door_r`/`sidedoor_l`/`sidedoor_r`） | 驱动骨骼动画变量 |
| `doors[].move_ticks` | int / `10` | 钳制 `[1,200]`；`0` 取默认 | 开关动画时长 |
| `doors[].reach` | float / `3.0` | 钳制 `[1,8]` | 服务端射线交互距离 |
| `doors[].closed_hitbox` / `open_hitbox` | object / 默认包围盒 | `center`/`half` 或 `center_x/y/z`、`half_x/y/z` 三元组 | 命中盒随门状态插值 |
| `doors[].auto_close_on_mount` | boolean / `false` | — | 上车自动关门 |
| `doors[].auto_close_on_engine_start` | boolean / `true` | — | 启动引擎自动关门 |
| `doors[].open_sound` / `close_sound` | string / 空 | ≤128；包资产键或原版音效 ID | 本地播放，不注册 `SoundEvent` |
| `lights.enabled` | boolean / `false` | — | 是否启用灯光系统 |
| `lights.default_on` | boolean / `false` | — | 实例默认灯光状态 |
| `lights.definition_file` | string / 空 | 归一化为 `lights/<安全文件名>.json` | 包内灯光定义（≤64 KiB、≤64 条目） |
| `lights.lod_distance` | float / `96.0` | ≥ 0 | 远处停止渲染灯光 |
| `landing_gear.enabled` | boolean / `false` | — | 是否启用可收放起落架 |
| `landing_gear.deployed_by_default` | boolean / `true` | — | 初始放下 |
| `landing_gear.gear_variable` / `hatch_variable` | string / `landing_gear`、`gear_hatch` | 必须属于 §4.3.2 白名单 | 驱动起落架/舱盖骨骼 |
| `landing_gear.move_ticks` | int / `10` | 钳制 `[1,200]` | 收放动画时长 |

- 客户端快捷键：`L` 切换灯光、`G` 切换起落架；舱门由准星射线交互（`reach` 内），全部请求经 `ActuatorActionPayload` 发往服务端裁决。
- 服务端按实例持久化 `actuatorFlags`（4 位门 + 灯光 + 起落架），重连/重启恢复；客户端只做视觉插值，不写状态。
- 整个 `actuators` 段可省略；省略时零执行器、零额外 payload 字段。未知键记录 `event=vehicle.unknown_field`，非法值以 `ACTUATORS_INVALID` 隔离整包。

#### 4.5.6.1 灯光定义（`lights/*.json`，可选）

`actuators.lights.definition_file` 指向的 JSON 由 `LightDefinition` 解析；支持根数组、`{"lights":[...]}` 包装或单个对象。

| 字段 | 类型/默认 | 约束 | 语义 |
| :--- | :--- | :--- | :--- |
| `objectName` | string / 必填 | ≤128；精确匹配模型对象名（可含 `&`） | 灯具所在的 mesh/cube/bone 对象 |
| `emissive` | boolean / `false` | — | 是否用纯白加色重绘该对象的灯面 |
| `independent` | boolean / `false` | — | 局部灯具独立于机身灯开关，亮度仍服从该灯具的动画 |
| `color` | string / `FFFFFF` | 6 位 RGB | 灯面、flare 与 beam 颜色 |
| `center` | float[3] / 可省略 | 模型空间坐标 | 组件 `pos` 的参照中心；省略时组件相对灯具对象局部中心 |
| `brightnessAnimations[]` | array / 空 | ≤8 项 | `visibility`/`inhibitor`/`translation` 条件链 |
| `custom_slot` | string / 省略 | `none`/`primary`/`accent` | 显式覆写可改色槽：`none` 锁定原厂色；`primary`/`accent` 允许玩家改色；省略走安全灯自动分类 |
| `blendableComponents[]` | array / 空 | ≤8 项 | 每个光斑/光锥组件 |
| `blendableComponents[].pos` | float[3] | — | 组件锚点（模型空间）；与 `center` 差值作为灯具对象局部偏移 |
| `blendableComponents[].axis` | float[3] / `[0,1,0]` | 非零向量 | 光斑朝向门控与光锥方向 |
| `blendableComponents[].flareWidth/Height` | float / `0` | ≥0 | 光斑尺寸；为 0 时不画光斑 |
| `blendableComponents[].beamDiameter/beamLength` | float / `0` | ≥0 | 光锥直径/长度；**任一为 0 即不发射光锥**（航行灯/频闪灯只保留光斑） |

- 灯具可挂在任意活动骨骼下；客户端在 `BBModelRenderer` 的对象局部变换内绘制，位置、朝向随门/起落架/动画骨骼同步。
- 亮度动画变量 `flight_speed` 在接地或无有效遥测时为 0。空中速度从 0 增至 8 m/s 时，变量从 0 线性增至 1。灯面网格可在常规模型纹理中使用完全透明的像素，只在加色灯面绘制时可见。
- 光斑与光锥使用平台自有 GPL-3.0 `ADDITIVE` 发光管线（`GlowRenderTypes`），不写 raw OpenGL，不注册 `Light`/`ParticleType` 等同步 registry。
- 所有写入 QUADS 顶点的几何必须按 4 顶点/面组织；禁止把三角形混入同一缓冲。

#### 4.5.7 渲染扩展（`render`，可选）

`.bbmodel` 的 `meta.fly_hide_in_first_person: true` 使驾驶员在第一人称中隐藏自己的机身、机身灯和尾迹。第三人称及其他观察者继续渲染。

```jsonc
"render": {
  "translucent_parts": ["#translucent_window"],
  "propeller_blurs": [
    { "blade_bone": "propeller", "blur_bone": "blur_propeller",
      "blur_start": 0.35, "blur_full": 0.75 }
  ]
}
```

| 字段 | 类型/默认 | 约束 | 语义 |
| :--- | :--- | :--- | :--- |
| `translucent_parts` | string[] / 空 | ≤ **32** 项；按骨骼/元素名精确匹配 | 使用 `entityTranslucent` 渲染该部件 |
| `propeller_blurs` | array / 空 | ≤ **8** 项 | 螺旋桨模糊盘绑定 |
| `blade_bone` / `blur_bone` | string / 必填 | 非空骨骼名 | 按 RPM/转速插值切换实体桨叶与模糊盘 |
| `blur_start` / `blur_full` | float / `0.35`、`0.75` | `[0,1]` | 模糊盘开始/完全显现阈值 |

#### 4.5.8 包内动态 OGG 循环音效（`sound.loop_profile` + `sound.assets`，可选）

```jsonc
"sound": {
  "engine": "warship",
  "engine_start": "engine_start_warship",
  "volume": 0.6,
  "loop_profile": {
    "start_key": "pw610f_start",
    "stop_key": "pw610f_stop",
    "sputter_key": "pw610f_sputter",
    "crank_key": "pw610f_crank",
    "crank_inside_key": "",
    "distant_start": 24.0,
    "far_distant_start": 64.0,
    "max_distance": 140.0,
    "interior_mix": 1.0,
    "exterior_mix": 1.0,
    "rev": "pw610f_rev",
    "rev_volume": 0.95,
    "rev_cooldown_ticks": 24,
    "bands": [
      { "center": 0.2, "width": 0.3, "pitch_min": 0.9, "pitch_max": 1.2, "volume": 0.8,
        "exterior": "pw610f_2000_out", "interior": "pw610f_2000_in",
        "distant": "pw610f_2000_far", "far_distant": "pw610f_2000_more" }
    ]
  },
  "assets": [
    { "key": "pw610f_2000_out", "file": "sounds/engine/enginepw610f_running_2000.ogg" }
  ]
}
```

| 字段 | 类型/默认 | 约束 | 语义 |
| :--- | :--- | :--- | :--- |
| `loop_profile.start_key` / `stop_key` / `sputter_key` / `crank_key` / `crank_inside_key` | string / 空 | 必须存在于 `sound.assets` 的 key | 启动/停止/熄火/启动机内外单次音 |
| `loop_profile.bands[]` | array / 空 | ≤ **16** 层 | 按 RPM/油门分层的循环层 |
| `bands[].exterior` / `interior` / `distant` / `far_distant` | string / 空 | 资产 key；缺失层回退 exterior | 外/内/远/更远四距离层 |
| `bands[].center` / `width` | float / `0.5`、`0.5` | `[0,1]`；`width>0` | 该层生效的 RPM 中心与带宽 |
| `bands[].pitch_min` / `pitch_max` | float / `1.0`、`1.0` | `[0.01,8]` | 转速音高映射范围 |
| `bands[].volume` | float / `1.0` | `[0,4]` | 层音量 |
| `loop_profile.distant_start` / `far_distant_start` / `max_distance` | float / `24`、`64`、`140` | `[0,512]` | 距离层切换与最大可听距离 |
| `loop_profile.interior_mix` / `exterior_mix` | float / `1.0`、`1.0` | `[0,2]` | 座舱内/外部监听音量乘数（CA 活塞机内舱约 0.2×） |
| `loop_profile.rev` | string / 空 | 必须存在于 `sound.assets`；仅 `GROUND` 生效 | `Space` 前进键**上升沿**触发一次的轰油门 one-shot OGG；空表示该车型不轰油门（如越野吉普） |
| `loop_profile.rev_volume` | float / `1.0` | `[0,2]` | 轰油门音量乘数（与车型 OGG 峰值共同决定响度） |
| `loop_profile.rev_cooldown_ticks` | integer / `24` | `[1,200]` | 两次轰油门最小间隔；默认 24 tick ≈ 1.2 s |
| `sound.assets[]` | array / 空 | ≤ **64** 项；`key` 匹配 `^[a-z0-9_.-]+$`（≤64）；`file` 位于 `sounds/**/*.ogg` | 客户端动态流式加载的 OGG 资产 |

- OGG 必须为合法 Ogg Vorbis（魔数 `OggS`），**单文件 ≤ 1 MiB、单包合计 ≤ 8 MiB**；超限以 `SOUND_INVALID` 隔离。
- 客户端按 `AssetIndexEntry.kind=sound` + SHA-256 从服务端差量拉取并写入缓存，播放时流式解码；**零 `SoundEvent` 注册**，未装客户端不接收该 payload。
- `sound.assets` 的 key 与 `loop_profile` 引用必须闭合；缺失引用回退为空/预设音，不使渲染或物理失败。
- **`Space` 轰油门语义（P6-5）**：`W` 与 `Space` 是同一个前进油门，物理推进力完全相同；只有配置了 `loop_profile.rev` 的车型才在驾驶员座位的 `Space` 上升沿播放一次 `rev` OGG（按 `rev_cooldown_ticks` 限流，资产按 SHA-256 就绪后才播放）。未配置 `rev` 的车型按 `Space` 安静正常加速；按住 `Shift` 手刹 + `Space` 可原地轰油门。轰油门只走包内内容寻址 OGG，零 `SoundEvent` 注册。

#### 4.5.9 引擎响应速度（`physics.engine_reaction_speed`）

```jsonc
"physics": {
  "engine_reaction_speed": 72.0
}
```

- 合法范围 `[0,1000]`；`<= 0` 保留历史 `acceleration` 推导公式。
- 读取优先级：`physics.engine_reaction_speed` > `properties.engine_reaction_speed`。
- 现代 v4 包中 `physics` **仅含该键**时是合法新形态，不得输出 `event=vehicle.deprecated_field field=physics`；若 `physics` 仍含旧版物理键（如 `engineSpeed`/`rollFactor`），继续按 v1/v2 迁移告警并映射到 `properties`。

#### 4.5.10 地面 0 油门滑行速度（`physics.ground_taxi_speed`）

```jsonc
"physics": {
  "engine_reaction_speed": 72.0,
  "ground_taxi_speed": 4.5
}
```

- 单位 **m/s**，范围 `[0,20]`；缺省不写表示沿用旧的 `pushSpeed` 公式，完全兼容旧包。
- 配置后，地面 0 油门（`engineTarget < 1`）且按前进/后退轴时，服务端将水平前向速度平滑收敛到该值（每 tick 最大变化 `0.02` 格 = `0.4 m/s`），**稳态不受 `groundFriction` / `horizontalDecay` 影响**。
- 配置 `0.0` 时地面前后输入严格不产生水平位移；直升机在地面工作转速下也不得自行前滑。
- 与 legacy `properties` 可共存：`properties` 提供 26 个 IA 键，`physics.ground_taxi_speed` 由平台单独读取；两者同时存在时都生效。
- 现代 `physics` 仅含此处列出的平台字段（含 §4.5.12）时，不输出 `event=vehicle.deprecated_field field=physics`。

#### 4.5.11 直升机自动油门与敏捷度（`properties` 平台扩展键）

这些键与 26 个 IA 物理键同处 `properties` 对象；未声明时使用默认值，对固定翼/其它机型无影响。

```jsonc
"properties": {
  "helicopterAutoThrottle": 1.0,
  "helicopterSpinUpSeconds": 2.5,
  "helicopterTiltResponse": 1.35,
  "helicopterStrafeSpeed": 0.045,
  "helicopterForwardBoost": 1.2,
  "yawSpeed": 2.15,
  "pitchSpeed": 1.5
}
```

| 字段 | 类型/默认 | 约束 | 语义 |
| :--- | :--- | :--- | :--- |
| `helicopterAutoThrottle` | float / `0.0` | `0`/`1` | `1`：有驾驶员时油门从 0 平滑升至 100%，无人时目标为 0 |
| `helicopterSpinUpSeconds` | float / `2.5` | `[0.05,30]` | 自动油门 0→100% 的爬升时长（秒） |
| `helicopterTiltResponse` | float / `1.0` | `[0.1,4]` | pitch/roll 姿态响应倍率（仅 `HELICOPTER`） |
| `helicopterStrafeSpeed` | float / `0.0` | `[0,1]` | 横向移动速度系数；`0` 保持原版仅前飞 |
| `helicopterForwardBoost` | float / `1.0` | `[0.1,4]` | 直升机前飞推力倍率 |
| `helicopterBrakeAcceleration` | float / `10.0` | `[2,24]` m/s² | 松开前后或侧移操控时，速度反馈额外提供的最大制动加速度 |
| `helicopterAttitudeDamping` | float / `0.90` | `[0.35,0.95]` | 松杆参考模型的阻尼比；默认近临界，数值越低回摆越明显 |
| `helicopterClimbSpeed` | float / `5.5` | `[0.5,16]` m/s | 普通模式满输入目标爬升率 |
| `helicopterDescentSpeed` | float / `4.5` | `[0.5,16]` m/s | 普通模式满输入目标下降率 |

上述平台扩展键仅用于 `HELICOPTER` 普通模式，缺省采用表中值，超界数值限制到最近端点。旧包加载后使用相同的默认辅助，无需迁移 schema。动力达到 80% 后，带驾驶员且处在干燥环境的普通直升机由服务端按下列规则计算。

- 空中前后和侧向输入控制各轴目标速度，取决于 `engineSpeed`、`helicopterForwardBoost`、`helicopterStrafeSpeed` 和 `horizontalDecay`。普通俯仰和侧倾共享相同的姿态速率限制。每轴实际角速度上限为 **3.45°/tick**，角速度每 tick 最多变化 **0.90°/tick**。按住时分别用 0.24 和 0.44 的响应系数跟随目标倾角，反打时从当前角速度开始过渡。
- 松杆时从当前姿态和角速度建立二阶参考。参考角速度与角加速度分别限制为 **3°/tick** 和 **0.60°/tick²**，实际姿态跟随参考角速度加 **0.35/tick** 的角度误差修正。反倾目标由余速决定，最大 **15°**，约 16 m/s 达到满倾角。参考角穿过中立位后逐步建立制动，纵向与侧向分别使用包配置制动上限的 **85%** 和 **100%**。速度接近 3 m/s 时逐步卸载反倾，低速减速继续收敛到悬停。
- 松杆参考模型的默认阻尼为 0.90，接近临界阻尼。`helicopterAttitudeDamping`（0.35–0.95）可调，较低值允许更明显的回摆。参考角和实际角进入小死区后收平。该模型用于有动力的空中普通操控。
- 启用侧移的包在低速保留 22% 的偏航响应。根据机身前后速度，从 4 m/s 到 18 m/s 平滑过渡至全偏航并逐步减弱侧移。偏航速率连续变化。未配置侧移时维持完整偏航权限。
- 升降输入按比例设置目标垂直速度，松键时目标回到零。普通模式的垂直速度由辅助控制，垂直加速度上限为 12 m/s²，倾斜时按旋翼的垂直分量降低响应。正常重力、高度限制及平台总速上限继续生效。地面起飞同样可使用升降辅助；地面水平滑行仍由 `ground_taxi_speed` 控制。
- 旋翼方向在 `HELICOPTER` 上采用随航向旋转的局部轴，竖直分量只取决于俯仰和侧倾。低动力、液体中和高级三轴路径沿用原有输入与动力计算。驾驶权失效时清理辅助状态。
- **绝对总距/调速旋翼（API 1.7）**：`v4/control_rotor_collective` 首轴为 `0..1` 绝对总距，不再是旧 `setRotorAxes` 的有符号油门。调速模型读取包内 `helicopterClimbSpeed`、`helicopterDescentSpeed`、`FRICTION`、`YAW_SPEED` 等基础参数；额定转速下 75% 悬停基准、离地 3 格内最高 8% 地效、8–12 m/s 平移升力最高 15%、低速带功率急降涡环最多损失 30% 升力均为平台统一近似常量，不由包覆盖。地面绝对总距同样按 `YAW_SPEED` 与调速权限积分偏航，不再静默丢弃偏航轴。

- 油门目标由服务端权威计算并随 `ProxyTelemetryPayload.enginePower/engineTarget` 下发；客户端 HUD、旋翼动画与引擎音效只消费该值。
- 无人/熄火时客户端在 enginePower 回到 `< 0.02` 后立即停止循环音层，避免低转速层在 throttle=0 时仍满音量播放。

#### 4.5.12 固定翼起飞滑跑与落地刹车距离

```jsonc
"physics": {
  "takeoff_roll_distance": 90,
  "landing_brake_distance": 45
}
```

两个字段均可独立声明，单位为格，取值为 `[1, 1024]` 的有限数。只适用于 `AIR` 的 `AIRPLANE` 剖面。非法值或配置在其他剖面上时按单包隔离处理。缺省字段沿用对应的 IA 行为。schema、包格式、网络协议和存档版本无需迁移。

- `takeoff_roll_distance` 是静止、直线、干燥平地上，以全油门滑跑至抬轮速度的标称距离。服务端按 `a = v²/(2d)` 计算加速度，引擎起转中的可用推力仍限制加速。达到抬轮速度时自动抬头，驾驶员可用俯冲输入延后离地。加力只在离地后改变起飞后的推力，滑跑基准使用正常推力。已有地速、转向、阻挡和逐 tick 积分会影响实跑结果。
- `landing_brake_distance` 是在抬轮参考速度触地后立即全刹至停稳的标称距离。落地后持续按住刹车，服务端以 `a = v²/(2d)` 对水平速度减速。以不同速度触地时，实际距离随触地速度平方变化。触地后收油且未持续刹车时，高于滑行档的余速以全刹的 25% 衰减（未指定滑行速度时以 5 m/s 分界）。熄火或无人接管时，地面自动全刹。低速主动滑行继续由 `ground_taxi_speed` 驱动。
- 调校时以 `d = v²/(2a)` 从参考速度和目标减速度计算距离。目标减速度可表示轮刹，或具备反推的机型在落地全刹时的综合效果。两种机型共用同一刹车输入。
- 抬轮参考速度取正常标称极速 `engineSpeed × 500` 的 70% 与 IA 翼升力平飞参考 `2 / lift` 的 105% 中较大值，限制在 `[8, 35] m/s`。`lift` 不为正时只使用标称极速。液体与离地后沿用 IA 飞行解算，地面高差与碰撞仍由服务端解析。
- 替换载具包并执行 `/flymetothemcoo reload` 后，新召唤的载具使用新的距离。已召唤的载具可收纳后重新召唤来应用配置。

#### 4.5.13 固定翼统一 Simcade 气动（`physics.aero`）

```jsonc
"physics": {
  "aero": {
    // 可选模板：BIPLANE / CRUISER / AEROBATIC / JET / HEAVY（大小写不敏感）
    "profile": "CRUISER",
    // 以下 22 个数值均可选；未写的字段继承模板
    "cl0": 0.36,
    "lift_slope": 0.085,
    "inverted_lift_ratio": 0.55,
    "max_lift_g": 4.0,
    "stall_aoa_deg": 17.0,
    "post_stall_lift_floor": 0.50,
    "stall_nose_drop": 0.35,
    "induced_drag": 0.035,
    "side_force_gain": 0.70,
    "knife_edge_lift": 0.15,
    "high_speed_authority": 0.80,
    "roll_response": 0.30,
    "pitch_response": 0.28,
    "yaw_response": 0.28,
    "angular_damping": 0.52,
    "assist_auto_trim": 0.90,
    "assist_coord_turn": 0.80,
    "assist_auto_level": 0.50,
    "assist_aoa_cushion": 0.80,
    "reference_speed": 18.0,
    "stall_speed": 8.1,
    "corner_speed": 16.2
  }
}
```

`physics.aero` 仅对 `AIR` + `AIRPLANE` 生效。未声明该对象的旧固定翼包按 `properties` 的 `engineSpeed` / `rollFactor` / `mass` / `glideFactor` 自动选择模板并推导 `referenceSpeed = clamp(engineSpeed × 500, 8, 55)`、`stallSpeed = referenceSpeed × 0.45`、`cornerSpeed = referenceSpeed × 0.90`；`limits.stall_speed` 若已声明则优先作为 `stall_speed`。非 `AIRPLANE` 剖面忽略该对象（记录未知键告警，不崩溃）。

| 字段 | 类型/默认（CRUISER） | 安全范围 | 语义 |
| :--- | :--- | :--- | :--- |
| `profile` | string / 自动推导 | 5 个模板之一 | 选择基础手感模板；未知名称按单包隔离 |
| `cl0` | float / `0.36` | `[0.01, 2.0]` | 零迎角升力系数 |
| `lift_slope` | float / `0.085` | `[0.01, 0.50]` | 线性区升力斜率（每度） |
| `inverted_lift_ratio` | float / `0.55` | `[0, 1.5]` | 负迎角升力斜率相对正迎角的比例 |
| `max_lift_g` | float / `4.0` | `[0.5, 15]` | 允许的最大法向过载 |
| `stall_aoa_deg` | float / `17.0` | `[5, 45]` | 正侧临界迎角（负侧按 70%） |
| `post_stall_lift_floor` | float / `0.50` | `[0.05, 1.0]` | 完全失速后保留的峰值升力比例 |
| `stall_nose_drop` | float / `0.35` | `[0, 2]` | 失速时温和低头改出的角加速度系数 |
| `induced_drag` | float / `0.035` | `[0, 0.50]` | 诱导阻力系数（随 CL² 增长） |
| `side_force_gain` | float / `0.70` | `[0, 2]` | 侧滑抑制力增益 |
| `knife_edge_lift` | float / `0.15` | `[0, 2]` | 90° 侧飞时机身侧向托举系数 |
| `high_speed_authority` | float / `0.80` | `[0.1, 1]` | 高速时的操纵权威收敛值 |
| `roll_response` | float / `0.30` | `[0.01, 2]` | 滚转响应与最大滚转角速度 |
| `pitch_response` | float / `0.28` | `[0.01, 2]` | 俯仰响应与最大俯仰角速度 |
| `yaw_response` | float / `0.28` | `[0.01, 2]` | 偏航响应 |
| `angular_damping` | float / `0.52` | `[0.01, 1.5]` | 松杆角速度衰减；越大衰减越快 |
| `assist_auto_trim` | float / `0.90` | `[0, 1]` | 原生模式平飞自动配平强度 |
| `assist_coord_turn` | float / `0.80` | `[0, 1]` | 原生模式隐形协调转弯强度 |
| `assist_auto_level` | float / `0.50` | `[0, 1]` | 原生模式松杆自动回平强度 |
| `assist_aoa_cushion` | float / `0.80` | `[0, 1]` | 原生模式迎角缓冲保护强度 |
| `reference_speed` | float / 自动 | `[6, 55]` m/s | 升力/阻力标定参考速度；`<=0` 自动 |
| `stall_speed` | float / 自动 | `(0, 0.95×reference)` m/s | 失速参考速度；`<=0` 自动 |
| `corner_speed` | float / 自动 | `[stall×1.05, reference×1.10]` m/s | 最大角速度对应速度；`<=0` 自动 |

**五大模板**（详细默认值见 `FixedWingAeroProfile.java`）：

| 模板 | 适用场景 | 特征 |
| :--- | :--- | :--- |
| `BIPLANE` | 双翼机 / 慢速观光机 | 高升力、低翼载、极柔和失速，滚转适中 |
| `CRUISER` | 通用运输机 | 中性稳定、易上手 |
| `AEROBATIC` | 特技机 | 近对称翼型、滚转/俯仰最快、回平最弱 |
| `JET` | 喷气机 | 高速权威好、高速阻尼强、刀锋飞行能力强 |
| `HEAVY` | 重轰炸机 / 客机 | 响应最慢、角阻尼最弱、自动配平最强 |

- 数值越界、NaN/Infinity、未知 `profile` 或非数字类型一律抛 `PHYSICS_INVALID`，由载具包加载器按单包隔离，不影响其他载具。
- `advanced` 独立轴或 `assistEnabled=false` 时服务端自动配平、协调转弯、自动回平与迎角缓冲全部关闭，保证纯气动响应和外部飞控接管干净；原生模式默认开启四项护栏。
- 空中 tick 的升力/阻力/侧向力与角速度全部由 `FixedWingAeroModel` 统一计算；地面滑跑、`takeoff_roll_distance`、`landing_brake_distance` 与 `ground_taxi_speed` 继续沿用既有逻辑。

#### 4.5.14 航天器（`SPACESHIP`）

基础控制帧的油门控制垂直速度，转向轴控制偏航，前后轴控制沿水平航向的推进与倒车。落地时正垂直输入启动起飞。飞行中释放推进或升降后，服务端将对应速度目标收至零。失去驾驶权、燃料/耐久不可用或进入液体后交回已有重力与阻力逻辑。

普通降落接地后，若支撑面未变且尚未放行上升，飞船原点随姿态回正下移，保持停机。移除地面、确认起飞或特技擦地保持时不强制吸附。

包可在 `properties` 逐项设置数值。以下为缺省值，越界值按表中范围限制。

| 键 | 默认 | 范围 | 单位 |
| --- | ---: | ---: | --- |
| `spaceshipForwardSpeed` | 45 | 0.5–55 | m/s |
| `spaceshipReverseSpeed` | 10 | 0.5–55 | m/s |
| `spaceshipStrafeSpeed` | 10 | 0.5–55 | m/s |
| `spaceshipVerticalSpeed` | 8 | 0.5–30 | m/s |
| `spaceshipAcceleration` | 42 | 1–100 | m/s² |
| `spaceshipBraking` | 36 | 1–100 | m/s² |

`afterburner.speed_multiplier` 只提高正向推进目标。倒车、横移和升降分别采用各自的速度配置。组合输入先合成速度向量，再按平台 55 m/s 上限等比缩放。水平方向的余速纳入加减速，转头时速度不会瞬间改变。

协议 v4 增加可选 `CAPABILITY_SPACESHIP_AXES` 位 7 和 `FEATURE_SPACESHIP_AXES` 位 9。协商后使用 `control_spaceship_axes`，帧沿用三轴载荷字段并追加纵向、横向两个 `[-1,1]` float 与一个机身轴布尔标记。普通和特技模式均可通过 Z/C 横移。自 26.58.116 起，机身轴标记开启且离地后，推进、横移和升降全部沿机身轴。普通模式及接地起飞沿世界 Y 升降。旧客户端沿用基础帧。该通道与其他飞控共用序号、驾驶身份和限频校验。

普通操控在 `flight_simulator.supported: false` 时仍可使用协商后的航天器通道，包括横移。机身轴帧和 `spaceshipTravelInput()` 均要求包允许飞行附属。

Fly 客户端在驾驶位且游戏接受飞行输入时优先分发载具按键。附属提交的高级帧须匹配当前控制通道才能接管。拒收时继续尝试后续附属，全部失效时交回原生操控。接管方可通过 `priorityKeyMappings()` 声明自己的注册键位。可选的 `spaceshipTravelInput()` 允许输入模组在普通模式提供升降、偏航和前后推进。

需要扩展飞控的载具包应为 `yawSpeed`、`pitchSpeed` 和 `rollFactor` 提供正值。姿态轴无法启用时退回基础控制帧。

### 4.6 座位与自定义相机（D17）

#### 4.6.1 `passengerPositions`（IA 骨架）

- 结构：`List<List<PassengerPositionDescriptor>>`；每个内层数组是一项“乘客数量布局”。
- 每项字段：`x`、`y`、`z`、`yaw`、`pitch`、`roll`（度）、`posture`（`SEATED`/`STANDING`/...，IA `PassengerPosture`）、`cameraOffsetX/Y/Z`。
- v3 单驾驶员：只使用**第 0 个布局的第 0 个座位**；多余布局/座位解析容忍、记录一次警告并忽略。
- 若 `passengerPositions` 缺失，使用 `seats`（PoC v2 别名）：`[{x,y,z,cameraOffsetX,cameraOffsetY,cameraOffsetZ}]`；两者同时存在 → `passengerPositions` 优先并警告。
- 默认（AIR）：`x=0,y=0.625,z=0.9375,cameraOffset=(0,0.25,0.35)`；GROUND：`x=0,y=0.3,z=0,cameraOffset=(0,0.15,0)`。

#### 4.6.2 `camera`

```jsonc
"camera": {
  "first_person": {
    "x": 0.0,
    "y": 0.25,
    "z": 0.35,
    "eye_height": 0.85
  },
  "third_person": {
    "distance": 6.0,
    "y_offset": 0.0,
    "pitch_offset": 0.0
  },
  "mouse_flight": {
    "enabled_by_default": true,
    "sensitivity": 1.0,
    "deadzone": 0.05
  }
}
```

| 字段 | 类型 | 默认 | 范围 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `first_person.x/y/z` | float | 座位 `cameraOffset*` | `-4`–`4` | 第一人称眼位相对载具原点偏移；优先级高于 `passengerPositions[0].cameraOffset*` |
| `first_person.eye_height` | float | `0.85 × hitbox.height` | `0.1`–`hitbox.height` | 眼高；影响相机、下机安全位置与骑乘视线 |
| `third_person.distance` | float | AIR `6.0`/GROUND `2.5` | `1.0`–`16.0` | 第三人称相机距离 |
| `third_person.y_offset` | float | `0.0` | `-4`–`4` | 第三人称相机垂直偏移 |
| `third_person.pitch_offset` | float | `0.0` | `-30`–`30` | 第三人称相机俯仰偏移（度） |
| `mouse_flight.enabled_by_default` | boolean | AIR `true`/GROUND `false` | — | 进入驾驶时是否默认启用鼠标飞行 |
| `mouse_flight.sensitivity` | float | `1.0` | `0.1`–`10.0` | 鼠标飞行灵敏度倍率 |
| `mouse_flight.deadzone` | float | `0.05` | `0.0`–`0.5` | 鼠标飞行死区比例 |

- 相机实现复用 IA `VehicleCameraTransform` 的坐标变换与 `CameraMixin` 的第三人称距离/准星偏移；平台只把包内参数注入，不得另写一套投影逻辑。
- 第一人称必须支持 `MouseFlight` 开启/自由视角两种模式；关闭鼠标飞行时按 IA 行为应用载具 roll/pitch 旋转。
- 鼠标飞行使用拖动转向。停手约 0.15 秒后，视线按最短角差向载具朝向收回。回中系数与限速在随后 1.00 秒内从零平滑上升至 `4 s⁻¹` 与 `24°/s`，小角差按比例减速。跨过中位或进入 0.05° 的收尾范围后，该轴随载具朝向归中。再次拖动立即接管并重置计时。自由视角、菜单、失焦和附属接管时暂停回中。

### 4.7 经济、材料与燃料（D4 / D6 / D7 / D8 / D9）

#### 4.7.1 `research`

```jsonc
"research": { "levels": 3 }
```

- `levels`：int，必需，`≥ 0`；`0` 表示免费解锁。
- 解锁即时、无 CD、无队列、不可取消、不返还经验（D7 修订）。

#### 4.7.2 `craft`

```jsonc
"craft": {
  "materials": [
    { "item": "minecraft:bamboo", "count": 64 },
    { "tag": "#minecraft:planks", "count": 8 }
  ]
}
```

- `materials`：必需，非空数组；**上限 `MAX_CRAFT_MATERIALS = 10`**（GUI 单行最多 10 个材料槽）；超过 10 项整包拒绝 `MATERIALS_TOO_MANY`。每项必须**恰好**包含 `item` 或 `tag` 之一。
- `item`：完整物品 ID，`^[a-z0-9_.-]+:[a-z0-9_./-]+$`。
- `tag`：以 `#` 开头的标签 ID，如 `#minecraft:planks`；解析时去掉 `#` 后校验。
- `count`：int，必需，`≥ 1`。
- 语义（D7 修订）：客户端红/绿实时预览；**所有材料在背包中全部充足**才允许点击“提交材料”；服务端复核后一次性原子扣除全部材料并记录 `submitted`；随后“制造载具”即时生成实例进入 `STORED`。无 CD、无队列、不可取消、不返还。
- **v4 禁止** `time_seconds`、`queue_size`、`instant`：`instant` 在 v2 迁移中忽略并警告；v4 定义出现 `time_seconds`/`queue_size` → 整包拒绝 `DEPRECATED_SCHEDULING_FIELD`。

#### 4.7.3 `repair`

```jsonc
"repair": {
  "materials": [
    { "item": "minecraft:iron_ingot", "count": 4 }
  ],
  "health_per_batch": 100.0
}
```

- `materials`：必需，非空，规则同 `craft.materials`；**上限 `MAX_REPAIR_MATERIALS = 10`**（维护弹窗单行最多 10 个材料槽），超过整包拒绝 `MATERIALS_TOO_MANY`。
- `health_per_batch`：float，必需，`> 0`；单次维修恢复的耐久值，超过 `max_health` 时钳制。
- 维修一次性扣除单次全部材料并立即恢复；耐久已满时按钮禁用（FR-05）。
- `instant` 字段为 v2 遗留，v3 忽略并警告。

#### 4.7.4 `fuel_system`

```jsonc
"fuel_system": {
  "enabled": true,
  "capacity": 100.0,
  "blocks_per_fuel": 40.0,
  "accepted": [
    { "item": "minecraft:coal", "count": 1, "fuel_value": 1.0 },
    { "item": "minecraft:charcoal", "count": 1, "fuel_value": 1.0 },
    { "tag": "#minecraft:coals", "count": 1, "fuel_value": 1.0 }
  ]
}
```

| 字段 | 类型 | 必需 | 默认 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `enabled` | boolean | 否 | `true` | 是否启用燃料系统；`false` 时 GUI 隐藏燃料条与加注入口 |
| `capacity` | float | 是（`enabled=true`） | 无（legacy v2 为 `100.0`） | 燃料上限，`> 0` |
| `blocks_per_fuel` | float | 与 `consumption` 至少一个（`enabled=true`） | `40.0`（两者都省略时） | 每 1 单位燃料可飞行的格数，`> 0` |
| `consumption` | float | 与 `blocks_per_fuel` 至少一个（`enabled=true`） | 无（legacy v2 为 `1.5`） | 旧版按秒消耗率；仅当包未声明 `blocks_per_fuel` 时作为兼容回退，`≥ 0` |
| `accepted` | string/array | 是（`enabled=true`） | 无（legacy v2 为煤炭/木炭） | `vanilla_furnace_fuel` 预设，或燃料条目数组；必须非空 |

- v3 载具包必须显式声明 `capacity` 与 `accepted`，并且 `blocks_per_fuel` 与 `consumption` 至少声明一个；缺失 → 整包拒绝 `FUEL_SYSTEM_INCOMPLETE`。仅 legacy v2 / `pack_format=0` 包在迁移时按上述默认值补齐并警告。
- `blocks_per_fuel` 显式出现时必须有限且 `> 0`，否则整包拒绝 `FUEL_INVALID: blocks_per_fuel must be > 0`。省略 `blocks_per_fuel` 且同时省略 `consumption` 时默认 `40.0`；省略 `blocks_per_fuel` 但声明 `consumption` 时保持旧版按秒消耗（兼容旧包）。
- `accepted` 两种写法：
  1. **预设** `"vanilla_furnace_fuel"`：展开为 MC 26.2 原版熔炉燃料表；每个有效燃料物品 **+1 燃料**（仍以 `burnDuration > 0` 校验是否为合法熔炉燃料）。
  2. **数组**：每项 `{item|tag, count, fuel_value}`；`count` 默认 `1`，`≥ 1`；`fuel_value` 可选，**缺省 `1.0`**；显式值必须有限且 `> 0`，否则 `FUEL_INVALID: fuel_value must be > 0`。
- **默认值（D4/FR-05，仅 legacy v2 迁移）**：legacy 包 `accepted` 缺省时等价于 `minecraft:coal` 与 `minecraft:charcoal` 各 `count=1`、`fuel_value=80.0`；服务器应以原版燃料表复核数值。v4 新包必须显式声明 `accepted`，不得依赖缺省。
- 加注语义：GUI 展示所有可接受燃料条目；玩家点击“加注燃料”时，服务端按声明顺序选择**第一个背包中可用**的条目，消耗该条目的 `count` 个物品，增加 `count × fuel_value` 燃料（钳制到 capacity）。原子操作，全部成功或全部不扣。无“选择某一种燃料再提交”的额外协议层。
- **动力飞行按距离消耗**：`engineTarget > 0` 时每 tick 按实际移动距离计算
  `burn = lastTickDistanceMoved / blocks_per_fuel × afterburner.fuelMultiplier`，
  再与怠速微耗 `0.0002 × engineTarget × fuelMultiplier` 取较大值；滑翔（`engineTarget == 0`）不耗燃料。`blocks_per_fuel = 40` 表示每 1 单位燃料可飞 40 格，飞行 40 格恰好消耗 `1.0` 燃料，不受 `properties.fuel` 倍率扭曲。
- 燃料耗尽 → `powered=false`：AIR 滑翔降落且无法起飞；GROUND 滑行停稳；必须加注恢复（D6/FR-05）。
- 燃料单位统一为平台单位；仅 `blocks_per_fuel <= 0`（legacy 包）回退 IA `VehicleStat.FUEL` 作为按秒消耗倍率。

#### 4.7.5 `limits`

```jsonc
"limits": {
  "max_owned": 1,
  "max_health": 100.0,
  "min_durability": 1.0,
  "allowed_dimensions": ["minecraft:overworld"],
  "collision_safe_speed": 5.0,
  "collision_damage_scale": 3.0
}
```

| 字段 | 类型 | 默认 | 范围 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `max_owned` | int | `1` | `1`–`100` | 每名玩家该定义的最大拥有数（FR-02）；1 包 1 载具即每类型上限 |
| `max_health` | float | `100.0` | `1.0`–`100000.0` | 满耐久 |
| `min_durability` | float | `1.0` | `0.0`–`max_health` | 血量归零后的最低耐久（D6）；`health ≤ min_durability` 即失去动力 |
| `allowed_dimensions` | string/array | `["minecraft:overworld"]` | 1+ 个合法维度 ID | 允许召唤的维度；支持单个字符串或非空数组 |
| `stall_speed` | float | 未声明 | `(0, 55]` m/s | 固定翼可选的失速告警参考，仅供仪表读取，详见 §9.2 |
| `collision_safe_speed` | float | `5.0` | `>= 0`（格/秒） | 安全撞击速度；不超过该速度的方块撞击造成 **0 耐久伤害** |
| `collision_damage_scale` | float | `3.0` | `>= 0` | 超出安全速度后每超出 1 格/秒的耐久伤害基数 |

- **`allowed_dimensions` 解析规则**：优先读取 `limits.allowed_dimensions`；缺省时回退顶层 `allowed_dimensions`；仍缺省则默认 `["minecraft:overworld"]`。条目支持友好简称 `overworld`、`nether`/`the_nether`、`end`/`the_end` 与完整 `namespace:path` ID；解析时 trim、转小写、去重保序。显式空数组、非字符串元素、含 `..`、空段或超过 128 字符的 ID → 整包拒绝 `LIMITS_INVALID`。
- **`collision` 别名**：也接受顶层 `"collision": { "safe_speed": 5.0, "damage_scale": 3.0 }`；同时存在时 `limits.collision_*` 优先，未声明的单项各自回退到别名/默认值。负值、NaN/infinity 或非数字 → 整包拒绝 `LIMITS_INVALID`；`0` 合法（`safe_speed=0` 表示任何撞击都会受伤，`damage_scale=0` 表示关闭碰撞伤害）。
- **碰撞伤害公式**：`excess = impactSpeedMps - safeSpeedMps`；`damage = excess × damageScale × (1 + excess × 0.08)`，严格递增且超线性；服务端按 `0.5 s` 冷却结算，耐久最低收敛到 `min_durability`（此时引擎失效但实例仍可维修/收纳）。撞击速度对水平/垂直阻挡位移按 `格/tick × 20` 换算；碰撞体以统一碰撞箱建立，脚部抬升 `0.15`、四周内缩 `0.05`，逐轴贴近方块滑动。反馈只用原版 `SoundEvents.WOOD_BREAK` 与 `ParticleTypes.CRIT`。
- **服务端召唤裁决**：`SUMMON` 时当前维度不在 `allowed_dimensions` → `DIMENSION_NOT_ALLOWED`，不生成代理实体、不改变实例状态。
- **`destroy_confirm_seconds` 已按 D9 移除**：v4 出现该字段 → 警告并忽略；v2 迁移时静默忽略并记录一次 `event=vehicle.deprecated_field field=destroy_confirm_seconds`。v4 定义不得再依赖销毁倒计时或销毁 token。
- `limits` 与 `altitude` 分离：最大高度不放 `limits`（§4.5.1）。

### 4.8 完整可复制 `vehicle.jsonc` 示例

以下示例是**合法 v4**，可作为一个 AIR 载具包的 `vehicle.jsonc` 起手模板；所有注释均为 JSONC，加载前由 `JsoncStripper` 剥离。

```jsonc
{
  // ===== 身份与版本 =====
  "schema_version": 3,
  "id": "example:sky_hopper",
  "type": "AIR",
  "flight_profile": "AIRPLANE",

  // ===== 展示信息（GUI / 本地化） =====
  "display": {
    "name": "示例·天跃者",
    "name_key": "vehicle.example.sky_hopper.name",
    "description": "轻型双翼飞行载具，适合短途侦察与观光。",
    "description_key": "vehicle.example.sky_hopper.description",
    "performance_summary": {
      "max_speed": "约 13 格/秒",
      "max_altitude": "绝对 Y 256",
      "durability": "100"
    }
  },

  // ===== 模型、纹理与动画 =====
  "model": {
    "file": "sky_hopper.bbmodel",
    "textures": [
      { "name": "sky_hopper.png", "file": "sky_hopper.png" }
    ],
    "scale": 1.0,
    "lod_distance": 48.0,
    "preview_scale": 1.0,
    "preview_offset": [0.0, 0.0, 0.0]
  },
  "animation": {
    "name": "animation",
    "speed": 1.0
  },

  // ===== 代理实体（原版实体，不注册 registry） =====
  "proxy": {
    "entity": "minecraft:happy_ghast",
    "baby": true,
    "glow_color": "red",
    "max_passengers": 1,
    "owner_only": true
  },

  // ===== 统一碰撞箱（直接映射到原版代理实体） =====
  "hitbox": {
    "width": 1.75,
    "height": 0.85
  },
  "boundingBoxes": [
    { "width": 1.0, "height": 0.7, "x": 0.0, "y": 0.65, "z": 1.125 },
    { "width": 1.0, "height": 0.7, "x": 2.25, "y": 0.65, "z": 1.125 },
    { "width": 1.0, "height": 0.7, "x": -2.25, "y": 0.65, "z": 1.125 }
  ],

  // ===== 单驾驶员座位与相机 =====
  "passengerPositions": [
    [
      {
        "x": 0.0,
        "y": 0.375,
        "z": -0.6,
        "yaw": 0.0,
        "pitch": 0.0,
        "roll": 0.0,
        "posture": "SEATED",
        "cameraOffsetX": 0.0,
        "cameraOffsetY": 0.2,
        "cameraOffsetZ": 0.1
      }
    ]
  ],
  "camera": {
    "first_person": { "x": 0.0, "y": 0.2, "z": 0.1, "eye_height": 0.72 },
    "third_person": { "distance": 3.0, "y_offset": 0.0, "pitch_offset": 0.0 },
    "mouse_flight": { "enabled_by_default": true, "sensitivity": 1.0, "deadzone": 0.05 }
  },

  // ===== IA 26.2 物理参数（缺失键取 IA 默认） =====
  "properties": {
    "fuel": 1.25,
    "yawSpeed": 5.0,
    "pitchSpeed": 4.0,
    "engineSpeed": 0.0275,
    "friction": 0.001,
    "horizontalDecay": 0.995,
    "verticalDecay": 0.995,
    "groundFriction": 0.85,
    "brakeFactor": 0.98,
    "pushSpeed": 0.03,
    "glideFactor": 0.05,
    "lift": 0.15,
    "rollFactor": 45.0,
    "groundPitch": 4.0,
    "wind": 0.025,
    "mass": 1.0
  },

  // ===== 绝对 Y 最大高度（D17） =====
  "altitude": {
    "max_y": 256.0
  },

  // ===== 加力与模拟飞行软兼容（FR-02） =====
  "afterburner": {
    "enabled": true,
    "speed_multiplier": 1.5,
    "fuel_multiplier": 2.0
  },
  "flight_simulator": {
    "supported": true
  },

  // ===== 引擎音效（可选；缺省按 flight_profile 选择，"" 表示静音） =====
  "sound": {
    "engine": "propeller",
    "engine_start": "engine_start",
    "volume": 0.35,
    "pitch": 1.0
  },

  // ===== IA 前向兼容字段（v1 解析容忍、不启用） =====
  "trails": [],
  "inventorySlots": [],
  "weaponMounts": [],
  "upgrades": [],

  // ===== 研发 / 制造 / 维修 =====
  "research": { "levels": 5 },
  "craft": {
    "materials": [
      { "item": "minecraft:bamboo", "count": 128 },
      { "item": "minecraft:string", "count": 32 },
      { "tag": "#minecraft:planks", "count": 8 }
    ]
  },
  "repair": {
    "materials": [
      { "item": "minecraft:iron_ingot", "count": 4 }
    ],
    "health_per_batch": 50.0
  },

  // ===== 燃料（支持单种或多种；默认煤炭/木炭） =====
  "fuel_system": {
    "enabled": true,
    "capacity": 120.0,
    "blocks_per_fuel": 40.0,
    "accepted": [
      { "item": "minecraft:coal", "count": 1, "fuel_value": 1.0 },
      { "item": "minecraft:charcoal", "count": 1, "fuel_value": 1.0 }
    ]
  },

  // ===== 上限（destroy_confirm_seconds 已移除） =====
  "limits": {
    "max_owned": 1,
    "max_health": 120.0,
    "min_durability": 1.0,
    "allowed_dimensions": ["minecraft:overworld"],
    "collision_safe_speed": 5.0,
    "collision_damage_scale": 3.0
  }
}
```

### 4.9 v1/v2/v3 → v4 迁移与 legacy 处置

#### 4.9.1 legacy 定义目录

- 路径：`config/flymetothemcoo/vehicles/<id>/vehicle.json`（v1/v2 目录形态）。
- 只读兼容：启动/reload 时仍扫描；与 `.zip` 同 ID 时 **`.zip` 胜出**，legacy 目录跳过并警告。
- 新功能（afterburner / flight_simulator / camera 扩展 / altitude 等）只能写入 v4 包；legacy 目录不自动改写。
- 删除 legacy 目录并 reload 触发与 zip 相同的 D13 清理。

#### 4.9.2 v2/v3 → v4 字段迁移表

| v2/v3 字段 | v4 处置 | 警告/错误 |
| :--- | :--- | :--- |
| 根 `vehicle.jsonc` 兼作清单（无 manifest） | 视为 `pack_format=0`；从 `id` 前缀推导 `pack_id` | `event=pack.legacy` |
| `physics` | 旧 IA 键映射到 `properties`；两者同时存在时 `properties` 优先。仅含 §4.5 所列平台字段的 `physics` 不迁移、不告警 | 含旧物理键时 `event=vehicle.deprecated_field field=physics` |
| `model.texture`（单字符串） | 映射到 `model.textures` 单条目 | 警告 |
| `model.lod`（boolean） | 忽略；使用默认 `lod_distance=48.0` | 警告 |
| `seats` | 映射到 `passengerPositions` 单布局单座位 | 警告 |
| `limits.max_altitude_y` | 映射到 `altitude.max_y` | 警告 |
| `craft.instant` / `repair.instant` | 忽略（平台恒为即时） | 警告 |
| `repair.health_per_batch` 缺失 | 默认 `max_health`（一次性满修） | 警告 |
| `destroy_confirm_seconds` | 忽略（D9 已移除销毁） | 警告 |
| `time_seconds` / `queue_size` | 忽略（D7 已取消队列/CD） | 警告 |
| `accepted` 缺省 | 默认煤炭/木炭各 1 | 警告 |
| `schema_version` 缺失 | 视为 `1` 并迁移 | `event=pack.migrate` |

- 迁移失败（字段类型错误、必需字段缺失）→ 单包隔离：保留旧快照（首次加载跳过），不影响其他载具。
- 迁移成功后在内存中统一为 v4 对象；**不写回**原文件，避免意外破坏服主资产。
- v4 定义显式出现已废弃字段：除 `destroy_confirm_seconds` 容忍忽略外，`time_seconds`/`queue_size` 一律整包拒绝，防止“看似配置了队列但实际即时”的语义误解。

---

#### 固定喷口（API 1.4 起）

飞机和航天器的 `vehicle.json` 中，`trails` 表示主世界的翼尖扰流。仅有翼模型需要在左右翼尖各配置发射点。水滴等无翼模型省略 `trails`。喷口流光独立于翼尖扰流，在末地仍可见。

`SPACESHIP` 每个喷口可在 `meta.fly_exhausts` 指定 `color`，支持 `#RRGGBB` 或 `RRGGBB`，省略或格式错误时使用 `#68DFFF`。`EngineStatus.Nozzle.colorRgb()` 返回 `0xRRGGBB`。26.61.119 起，航天器遥测 `pressingZ` 为有符号纵向推进指令。喷口在有动力的飞行中发光，焰长按该值绝对值从零到五倍喷口大半径变化，加力提升流光速度与亮度，停靠时关闭。由 FlyMe 内置绘制，独立于喷气加力接管和 `fly_reheat`。

```json
{"id":"main","type":"SPACESHIP","position":[0,1.125,-2.235],"direction":[0,0,-1],"radii":[0.49,0.49],"color":"#68DFFF"}
```

未声明 `meta.fly_exhausts` 时返回空喷口列表，视觉加力默认关闭。有喷口但省略 `type` 时按 `JET` 处理。只有显式声明 `AFTERBURNING_JET` 才能触发加力视觉，动力加速本身不触发尾焰。

可选 `.bbmodel` 的 `meta.fly_exhausts` 数组最多 16 项。每项包含唯一 `id`、`type`（JET、AFTERBURNING_JET 或 SPACESHIP）、模型局部格单位的 `position`、向外的 `direction`、`radii` 两个正半径。`threshold` 默认 0.55，范围 [0,1)。方向基准上方为 +Y。视觉强度为实际加力时功率超过阈值的归一化比例，仅加力型喷口生效。`variable.fly_reheat` 为整机最大强度，外部渲染接管后置零。复用原模型同步和遥测。

可选 `v4/control_spaceship_boost` 沿用 `control_spaceship_axes` 布局，仅按住加力时替代常规帧，共用驾驶权、序号、超时和限频。触地清空水平余速。观察偏角范围为水平 ±160°、俯仰 ±75°，按部分 tick 插值。

### 4.10 GROUND 地面物理（`ground`）

仅地面特技驾驶默认允许失控。`config/flymetothemcoo/server.json` 中 `driftSpin` 缺省为 `true`，显式 `false` 或非布尔字段禁用，支持 `/flymetothemcoo reload`。仅对接地、非水中或熔岩中且正在请求动态漂移的驾驶输入生效。普通驾驶和单独启用轮式转向均不触发。水平速度超过 8 m/s、前进中持续手刹或大油门且未反打时，过度转向可突破原有侧滑上限；侧滑达到 78° 且仍向外旋转时进入惯性滑行。此前可收油松手刹或反打救车。失控中仍可转向、收油和制动；有驱动布局的车辆松手刹后继续给油，轮胎仍能向车身传递有限的牵引力。低速停车、倒车和弹射起步不会主动触发。无需修改车包。

漂移模式在轮胎表查值后、左右平均前，淋雨车轮乘 `1 - 0.25 × rainLevel`。摩擦圆按每单位车重的加速度求解，假定静态前后各半，重心高度为轴距的 18%，前轴载荷占比限制 30%–70%。脚刹按前 60% 后 40% 分配，驱动和手刹作用于后轴。

`ground.tire_type` 可省略，默认 `DEFAULT`，不从 `profile` 推断。`DEFAULT` 的普通驾驶仅在硬地上沿用原有中心摩擦手感；在松散路面上（砂砾/混凝土粉末/沙类）普通驾驶与漂移驾驶一致，同步使用 `ROAD` 基线的四轮路面表；显式选择 `ROAD`/`RACE`/`OFFROAD`/`SNOW` 后，普通与漂移驾驶都按四轮路面表计算。下表为基础附着系数，仍受车辆地表敏感度影响。

| 胎型 | 硬地 | 草土 | 砂砾 | 沙 | 泥 | 雪 | 冰 | 蓝冰 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ROAD | 1 | .82 | .72 | .64 | .56 | .48 | .24 | .18 |
| RACE | 1.10 | .63 | .54 | .45 | .38 | .30 | .16 | .12 |
| OFFROAD | .90 | .98 | .96 | .92 | .88 | .66 | .31 | .24 |
| SNOW | .88 | .80 | .76 | .66 | .62 | .95 | .64 | .54 |

显式胎型按各轮支撑面取附着系数，同轴左右平均。`ROAD` 硬地 1、草土 0.82、砂砾 0.72、沙 0.64、泥 0.56、雪 0.48、冰 0.24、蓝冰 0.18；`DEFAULT` 的漂移驾驶和松散路面上的普通驾驶均使用同一组基线。包的地表敏感度调节差异。

**松散路面阻力**：普通操控、轮式转向和漂移驾驶共用服务端计算。接地时，砂砾和混凝土粉末权重为 1，沙类为 1.5；其余路面（含硬化混凝土和冰）为 0。按四个轮位平均，悬空轮贡献 0，远处单点采样沿用中心材质。松散路面上 `DEFAULT` 胎型的普通驾驶同步采用 `ROAD` 基线的四轮附着系数（与漂移驾驶基线一致），仅在普通硬地保留中心摩擦手感。额外减速度为 `min(19, 权重 × 胎型系数 × (0.8 × min(1, v/4) + 0.024 × v²))` m/s²，`v` 为水平速率（m/s）。`OFFROAD` 系数 0.52，`RACE` 为 1.12，其余为 1。该项在动力计算前同时衰减纵横向速度，全油门也生效；驶回硬地即停止附加阻力。空中、水中和熔岩中不叠加。无需新增车包字段。

可选 `v4/control_drift_pedals` 在 `control_ground` 帧后追加 float 脚刹深度 [0,1]。与原帧共用序号、驾驶位校验和超时。双踩时正油门独立于脚刹，制动深度达到按附着估算的抱死阈值（0.65–0.98）时切断轮上驱动。仅请求漂移时生效。

API 1.5 允许获胜地面提供方请求 `v4/control_drift`，布局同 `control_ground`，每次只发送一种。仅有效驾驶帧选择漂移分支，轮式偏好独立保存。前后轴在每 tick 四个子步中按接地点侧向速度和地表附着求解。后轴受动力与手刹影响，低速衔接轮式转向和前轴烧胎。跟随镜头水平角限制 ±70°，自由观察优先。

可选 `v4/wheel_steering` C2S 仅传一个布尔值，客户端在驾驶时通过 `canSend` 判断支持后同步本地首选项。服务端只对当前连接本人实际驾驶的实例生效，断线清除。默认关闭。原控制包、遥测布局和存档格式沿用既有版本。

开启时，GROUND 使用 `ground.wheelbase` 与后轮中点积分弧线，前轮角上限从 28° 提到 40°。`wheel_steer` 维持按 28° 换算的模型比例，允许超过 ±1。转速上限由 `turn_rate_max` 和 `turn_rate_high_speed_factor` 决定，低附着表面进一步降低上限。烧胎蓄力时以 FL、FR 的局部中点为支点，满舵转速由 35% 至 100% 的 `turn_rate_max` 随蓄力递增，最大 120°/秒。AIRPLANE 在干地按等效轴距 4 格、主轮距中心后方 1 格、满舵 40° 和包内偏航速率上限转向，制动且低于 0.1 m/s 时归零。

`type=GROUND` 的 `vehicle.jsonc` 可声明可选根键 `ground`（对象）。未声明时使用 `STREET` 模板以保证旧包 100% 向后兼容；`AIR` 不消费本节。`profile` 仅选择默认模板，任意字段可在同一节内覆盖。`launch_*` 控制 `W/Space + Shift` 原地拉转：蓄力期间手刹锁车、转速与后轮空转抬升，松开 `Shift` 且仍给正油门时按 `launch_speed_ratio × max_forward_speed × charge` 给出弹射初速；提前松油门/离地/断油/下车会快速取消，绝不误冲。非法枚举名、`NaN`/`Infinity`、越界值或非 4×3 的 `wheel_positions` 以 `GROUND_INVALID` 结构化错误拒绝，单包隔离不崩溃。

| 字段 | 含义 | STREET / RACE / OFFROAD 默认 | 合法范围 |
| :--- | :--- | :--- | :--- |
| `profile` | 默认模板 | `STREET` / `RACE` / `OFFROAD` | 三枚举之一 |
| `step_height` | 可跨越台阶高度（格） | 0.5 / 0.0 / 1.0 | `[0, 1.5]` |
| `body_length` | 碰撞体全长（格），按当前朝向展开多子盒车身足迹；`0` = 按轮位自动推导 `max(|wheel.z|) × 2 + 2 × wheel_radius` | `0`（自动） | `[0, 16]` |
| `max_forward_speed` | 前进极速（m/s） | 28 / 36 / 21 | `[1, 80]` |
| `max_reverse_speed` | 倒车极速（m/s） | 8 / 9 / 7.5 | `[0, 40]` |
| `acceleration` | 驱动加速度（m/s²） | 7.5 / 9.5 / 5.8 | `[0.5, 40]` |
| `braking` | 脚刹减速度（m/s²） | 14 / 17 / 12.5 | `[0.5, 60]` |
| `engine_braking` | 松油门发动机制动（m/s²） | 1.6 / 2.0 / 1.8 | `[0, 20]` |
| `handbrake_decel` | 手刹减速度（m/s²） | 11 / 10 / 12 | `[0, 60]` |
| `turn_rate_max` | 最大转向角速度（°/s） | 90 / 105 / 78 | `[5, 360]` |
| `turn_rate_high_speed_factor` | 高速转向衰减系数 | 0.55 / 0.60 / 0.48 | `[0, 0.95]` |
| `steering_smoothing` | 转向平滑系数 | 0.35 / 0.42 / 0.28 | `[0.01, 1]` |
| `grip` | 正常横向抓地 | 0.90 / 0.88 / 0.82 | `[0.05, 1]` |
| `drift_grip` | 手刹横向抓地 | 0.52 / 0.34 / 0.48 | `[0.05, 1]` |
| `drift_yaw_gain` | 漂移转向增益（纯耗散，无 Boost） | 1.25 / 1.45 / 1.18 | `[0.5, 3]` |
| `surface_friction_sensitivity` | 方块摩擦敏感度 | 0.85 / 1.0 / 0.45 | `[0, 1.5]` |
| `suspension_travel` | 悬挂行程（格） | 0.14 / 0.08 / 0.36 | `[0, 1]` |
| `suspension_stiffness` | 悬挂弹簧刚度（0=最柔，1=最硬；同时提高四轮行程与地形姿态跟随频率） | 0.55 / 0.85 / 0.28 | `[0.05, 1]` |
| `suspension_damping` | 悬挂阻尼（0=最松，1=临界阻尼；越大回弹越稳） | 0.78 / 0.92 / 0.66 | `[0.05, 1]` |
| `body_pitch_factor` | 动态俯仰载荷系数 | 0.45 / 0.35 / 0.36 | `[0, 2]` |
| `body_roll_factor` | 动态横滚载荷系数 | 0.55 / 0.40 / 0.42 | `[0, 2]` |
| `mass_kg` | 质量（kg） | 1300 / 1150 / 1650 | `[100, 10000]` |
| `rolling_resistance` | 滚动阻力 | 0.018 / 0.015 / 0.025 | `[0, 0.2]` |
| `drag_coefficient` | 风阻系数 | 0.42 / 0.35 / 0.55 | `[0, 2]` |
| `steering_deadzone` | 转向死区 | 0.03 | `[0, 0.5]` |
| `climb_speed` | 台阶/贴地最大抬升（格/tick） | 0.28 | `[0.02, 1]` |
| `wheel_radius` | 车轮半径（格） | 0.45 | `[0.1, 2]` |
| `wheelbase` | 轴距（格） | 2.6 | `[0.5, 10]` |
| `track_width` | 轮距（格） | 1.5 | `[0.5, 10]` |
| `max_pitch_deg` | 最终俯仰限幅（°） | 32 | `[1, 89]` |
| `max_roll_deg` | 最终横滚限幅（°） | 26 | `[1, 89]` |
| `launch_control_enabled` | 启用原地拉转弹射起步 | `true` | 布尔 |
| `launch_charge_seconds` | `W/Space + Shift` 满蓄力所需秒数 | 1.5 | `[0.3, 5.0]` |
| `launch_speed_ratio` | 满蓄力释放时获得的极速比例 | 0.38 / 0.48 / 0.30 | `[0.0, 0.7]` |
| `wheel_positions` | 4 个 `[x,y,z]`，顺序 FL/FR/RL/RR，车头 `+Z` | 前轮 `z=+wheelbase/2`、后轮 `-wheelbase/2`；左 `x=-trackWidth/2`、右 `+trackWidth/2` | 恰 4 个三元组，坐标 `[-32, 32]` |

可选 `ground.tuning_bounds`（对象）为每辆地面载具声明调教轴的可调子区间：`gear_ratio`、`drift_balance`、`brake_bias`、`suspension`、`steering_ratio` 各为一个 `[min, max]` 数组，取值必须在 `[-1, 1]` 且 `min <= max`；缺省轴继承 `profile` 的默认子区间，`[0, 0]` 表示该轴锁定。地面载具的调教已接入 `GroundPhysicsSolver`，并会在服务端权威校验后即时生效。

可选 `physics.tuning_bounds`（对象）为 `AIR` 载具声明同一套 5 轴子区间，语法与 `ground.tuning_bounds` 完全一致；未声明时按 `flight_profile` 使用内置保守模板（`AIRPLANE`/`AIRSHIP`/`HELICOPTER`/`ROTORCRAFT`/`QUADCOPTER`/`SPACESHIP` 各自区间），`[0, 0]` 锁定该轴。航空调教的后 3 个差速器轴始终归零。

可选 `ground.drivetrain`（对象）启用 opt-in 驱动形式与限滑差速器：`layout` 必填（`FWD`/`RWD`/`AWD`）；`FWD`/`RWD` 的 `front_torque_ratio` 固定为 1/0 且不得显式声明；仅 `AWD` 可设 `front_torque_ratio`（`[0.05, 0.95]`，缺省 `0.5`）；`lsd_accel`/`lsd_coast` 为 `[0, 1]`（缺省 0，开放式差速器）。未声明该块的旧包保持原有行为；声明后 `GroundPhysicsSolver` 按四轮附着与限滑差速结算有效驱动力与偏航力矩，差速器调教经 `reconfigure` 在下一 tick 生效。

#### 4.10.1 载具包内置预设（可选，`tuning.presets` / `appearance_presets`）

载具包可在 `vehicle.jsonc` 中可选声明两类工坊预设；**每类最多 4 套，按数组从上到下优先保留**，超出部分忽略并产生非致命 reload 告警（不影响该包加载）。非空时 GUI 以包内预设覆盖 Mod 内置预设列表；原厂恢复仍由工坊底部的「恢复原厂」按钮独立提供。

- `tuning.presets`（对象 `tuning` 内的数组）每项支持：可选 `id`（缺省 `pack_tuning_<序号>`）、必填非空 `name`（≤32 字符、控制字符剔除）、可选 `name_key`、可选 `description`（≤80 字符）与 `description_key`；legacy 8 轴 `gear_ratio`/`drift_balance`/`brake_bias`/`suspension`/`steering_ratio`/`diff_split`/`diff_accel`/`diff_coast`（缺省 `0f`）；可选嵌套 `advanced` 对象或同名平铺键（地面支持 21 个 `GroundTuningAxes` snake_case 轴；固定翼 `AIRPLANE` 支持 12 个 `AirAdvancedAxes` 轴，可置于 `advanced`、`air_aero`/`air_control`/`air_assist` 分组或平铺键：`wing_camber`/`wing_aspect`/`knife_edge`/`corner_speed_bias`/`high_speed_authority`/`roll_response`/`pitch_response`/`yaw_response`/`auto_level`/`coord_turn`/`auto_trim`/`aoa_cushion`）。所有数值先 sanitize，再按该载具的 `ground.tuning_bounds`/`physics.tuning_bounds` 与 `ground.drivetrain` 钳制；非固定翼 `AIR` 剖面自动清零高级轴。
- `appearance_presets`（顶层数组）每项支持：可选 `id`（缺省 `pack_appearance_<序号>`）、必填非空 `name`（≤32 字符）、可选 `name_key`、`description`（≤80 字符）与 `description_key`；`primary_light_rgb`/`accent_light_rgb` 支持 `"#RRGGBB"` 或整数（缺省 `-1` 原厂色）；`ambient_enabled`、`ambient_mode`（`OFF`/`STATIC`/`BREATHE`/`RAINBOW`/`DUAL_CYCLE`）、`ambient_primary_rgb`、`ambient_secondary_rgb`、`ambient_cycle_seconds`（钳制 `[2.0, 8.0]`）、`smoke_enabled`、`smoke_rgb`；GROUND 强制 `smoke_enabled=false`，AIR 强制 `ambient_enabled=false` 且 `ambient_mode=OFF`（底盘氛围灯为 GROUND-only，与 GROUND 的拉烟限制对称）。
- 单条预设格式错误只跳过该条并产生非致命告警，不拒绝整包；同一列表条目数超过 4 时记录 `event=pack.presets_capped` 结构化日志，并在 `/flymetothemcoo reload` 输出黄色非致命告警摘要。

```json
"ground": {
  "profile": "OFFROAD",
  "max_forward_speed": 22.0,
  "step_height": 1.0,
  "body_length": 4.55,
  "wheel_positions": [[-0.75,0,1.3],[0.75,0,1.3],[-0.75,0,-1.3],[0.75,0,-1.3]]
}
```

## 5. 安全校验、单包隔离原子热加载与 D13 清理契约（Iron Rule 4 & 6）

### 5.1 资产与归档硬上限

| 对象 | 上限 | 说明 |
| :--- | :--- | :--- |
| 单个 `.zip` | ≤ **16 MiB** | 以磁盘文件大小计 |
| 解压后总字节 | ≤ **32 MiB** | 防止 zip bomb |
| 单条目解压大小 | ≤ **8 MiB** | 与 `registerLarge` 上限一致 |
| 条目总数 | ≤ **128** | 含目录条目；为多音效/多纹理包留出空间 |
| 路径深度 | ≤ **6** | 以 `/` 分段计 |
| 单条目压缩比 | ≤ **200:1** | 解压大小/压缩大小；超出拒绝 |
| `.bbmodel` 文件 | ≤ **4 MiB** | 单独更严；`meta`/`elements`/`outliner` 完整 JSON |
| `.bbmodel` 面数 | ≤ **3000** | 所有 `elements[].faces` 合计；另限 cube/element 数 ≤ 512、骨骼 ≤ 256 |
| `.png` 纹理 | PNG 魔数 + `IHDR` 合法；宽高 ≤ **2048 × 2048** | 逐文件校验，不依赖扩展名 |
| `.ogg` 音效 | Ogg Vorbis 魔数；单文件 ≤ **1 MiB**、单包合计 ≤ **8 MiB** | 逐文件校验；`sound.assets` ≤ 64 个 key |
| `lights/*.json` | ≤ **64 KiB**、≤ **64** 个灯光条目 | 仅在 `actuators.lights.enabled=true` 时校验 |
| 执行器门 | ≤ **4** 扇 | `PackSecurity.MAX_DOORS`；超出 `ACTUATORS_INVALID` |
| `manifest.json(c)` | ≤ **64 KiB** | UTF-8 |
| `vehicle.json(c)` | ≤ **512 KiB** | UTF-8 |
| `lang/*.json` | 每文件 ≤ **64 KiB** | UTF-8 |
| JSON 嵌套深度 | ≤ **32** | 定义/资产；manifest ≤ 8 |
| 模型坐标绝对值 | ≤ **4096** | 防止极端浮点/NaN 破坏渲染 |
| 纹理/模型路径 | 单段安全文件名 `^[a-z0-9_.-]+$`，≤ 128 字符 | 不允许子目录穿越 |

> 面数上限依据真实模型：IA 26.2 官方 `warship` 241 个 elements / **1519 个 faces**，`bamboo_hopper` 51/306，`cargo_airship` 15/313，`biplane` 5/101；民用航空 26.2 的五款机型最大 **2491 面**（Vulcanair，修复前 quad 2475 + 三角面 16）。`3000` 面可容纳两者并拒绝异常超大模型；若要支持更复杂模型，必须走规格修订而非静默放宽。

### 5.2 路径与归档安全

以下任一情况 → 整包拒绝，错误码写入结构化日志，不写任何临时文件到包目录之外：

- 路径含 `..` 段、`.` 段、空段、前导 `/`、反斜杠 `\`、Windows 盘符前缀、NUL 字节；
- 绝对路径或 `file://`/`http://` 引用；
- **zip 符号链接条目**（Unix external attributes 的 file type 为 `0120000`）或指向包外的硬链接语义；
- 重复条目名（大小写不敏感）或归一化后冲突；
- 条目名含非 ASCII 控制字符；
- `.class`、`.jar`、`.dll`、`.sh`、`.js`、`META-INF/` 等可执行/可加载内容；
- 文件名不符合 §2.3/§2.4 的安全文件名规则。

实现要求：`PackSecurity.normalizeZipEntryPath` 负责路径归一化与拒绝；`PackZipLoader` 必须在**解压前**读取 zip central directory/external attributes 判定符号链接，并在解压时按字节计数执行 §5.1 上限（不得先全量解压再校验）。

### 5.3 单包隔离原子热加载状态机

```text
reload 请求
  → 扫描 packs/*.zip（文件名排序）
  → 逐包解析 manifest → 校验包格式/许可/类型
  → 解析 vehicle.jsonc（JSONC + schema 迁移 + 字段校验）
  → 解析 .bbmodel 结构/面数/格式 + 外置 PNG 头/尺寸
  → 构建该包完整快照（定义 + 资产字节 + SHA-256）
  → PackReloadPlanner.merge(previousBySource, scanned)
       ├─ 成功包：替换该包旧快照
       ├─ 失败包：保留旧快照（首次失败则跳过）
       ├─ 重复 ID：字典序最前胜出，其余隔离
       └─ 已删除包：记录 removedDefIds
  → 原子构建新 VehicleDefinitionRegistry + 资产索引
  → volatile 一次性替换 current 快照
  → D13 清理 removedDefIds（§5.4）
  → 向在线 mod 客户端下发新 Manifest + 差量资产
```

硬性规则：

1. **单包错误隔离**：任何单包失败都不得中断其他包加载，也不得使服务器 tick 异常。
2. **包内原子**：1 包 1 载具，因此“单包快照替换”等价于“单定义原子替换”；不得出现定义已换、资产仍旧的中间态。
3. **全量校验后切换**：先完成 manifest/schema/模型/纹理/路径全部校验，再替换指针；禁止边解析边改当前状态。
4. **失败保留**：更新包损坏时保留该包上一个有效快照，世界中已存在实例/代理继续使用旧定义，直到服主修复。
5. **删除即清理**：包文件消失或改为非法，`removedDefIds` 进入 D13；不返还任何材料/经验。
6. **可观测**：一次 reload 输出 `loaded=<n> errors=<n> removed=<n> assets=<n> version=<n>`；单包输出 `pack=<file> result=ok|isolated reason=<code>`；热路径不得每帧打印。

### 5.4 D13 删除清理顺序（`VehicleCleanup`）

当 `removedDefIds` 非空时，按以下顺序执行；每一步独立 try/catch，单步失败记录 `event=d13.step_failed` 并继续：

1. **安全下机**：对每个该定义的代理实体，若有乘客则 `stopRiding()`、`resetFallDistance()`；记录 `dismounted`。
2. **移除代理**：向追踪者发送 `ProxyRemovePayload(entityId, reason=D13)`（仅 `canSend` 为 true 的客户端），随后 `discard()` 代理并从 `VehicleRuntimeRegistry` 移除；记录 `proxiesRemoved`。
3. **删除实例**：从 `VehicleStore` 移除所有 `definitionId ∈ removedDefIds` 的实例（无论 STORED/ACTIVE/ACTIVE_DISABLED）；记录 `instancesRemoved`。
4. **清理玩家进度**：清除对应 `submittedCraftDefIds`、`unlockedDefIds`、`favoriteDefIds`；**不返还**制造/维修材料与经验（D13）；记录 `craftSlotsCleared`/`unlocksRevoked`/`favoritesCleared`。
5. **持久化**：`store.setDirty()` 并尽快落盘；删除清理结果进入结构化日志。
6. **客户端清理**：下一次 `ManifestPayload` 中不再包含该定义与资产哈希；客户端据此裁剪模型/纹理/语言缓存与 HiOre 预览 handle。若客户端未收到新 Manifest（断线），重连时按新 Manifest 全量对账。

**边界**：删除定义只清“该定义拥有/引用的数据”；共享纹理（其他定义仍引用同一 SHA-256）不得删除，直到 Manifest 资产索引不再包含该哈希。

---

## 6. 网络协议 v4 完整规范（Iron Rule 1, 2, 6, 11）

### 6.1 通用约束

- 所有自定义通信只使用 Fabric `CustomPacketPayload` + `PayloadTypeRegistry`；协议标识 `flymetothemcoo:v4/<短名>`。
- **版本化标识**：v4 全部 payload 的实际 registry 标识统一为 **`flymetothemcoo:v4/<短名>`**（例如 `flymetothemcoo:v4/client_hello`）；严禁复用 v2/v3 的无版本或旧版本标识，避免同名不同 codec 的跨版本解码崩溃。v4 客户端额外注册**只丢弃**的 legacy 接收器处理 v2/v3 已知标识（仅记录 `event=protocol.legacy_server payload=<name>`，不执行任何旧逻辑）；v4 服务端不注册任何 v2/v3 标识。
- **所有 S2C 发送前必须 `ServerPlayNetworking.canSend(player, TYPE)`**；未装客户端不发送任何载具 payload。
- 所有 C2S 在服务端主线程处理；服务端重新校验归属、距离、状态、`seq`、`requestId` 与频率，绝不信任客户端状态。
- 协议字段使用 `RegistryFriendlyByteBuf` + `StreamCodec`；字符串必须设置最大长度；集合必须设置数量上限；字节数组必须限制大小。
- 协议版本 v4 与 schema v4、pack_format v1、model format 无耦合；任何一项独立升级都不得要求其他项同步升级。

### 6.2 Payload 总表

| 方向 | Identifier（短名；实际为 `flymetothemcoo:v4/<短名>`） | Payload | 频率/预算 | 核心字段 | 编码要点 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| C2S | `v4/client_hello` | `ClientHelloPayload` | 入服一次；未收到 Ack 时最多 1 Hz 重试 10 次 | `protocolVersion`、`knownAssetHashes`、`capabilities` | `protocolVersion` ≤ 16 字符；哈希 ≤ **2048** 个、每个 64 hex；capabilities 位集 |
| S2C | `v4/server_hello_ack` | `ServerHelloAckPayload` | 每次 Hello 一次 | `serverProtocolVersion`、`accepted`、`reason`、`serverCacheKey`、`features` | 拒绝后不得再发任何载具 S2C |
| S2C | `v4/manifest` | `ManifestPayload` | join/reload/手动同步；每玩家 ≤ 1 次/5 s | `manifestVersion`、`serverCacheKey`、`definitions[]`、`assets[]` | 原始 ≤ 512 KiB；assets 按 SHA-256 去重 |
| S2C | `v4/asset_data` | `AssetDataPayload` | 仅差量；每玩家 ≤ 2 资产/tick、≤ 256 KiB/tick；全服 ≤ 1 MiB/tick | `sha256`、`kind`、`fileName`、`data` | `registerLarge` 上限 8 MiB；无 `definitionId`（共享资产只传一次） |
| C2S | `v4/sync_request` | `SyncRequestPayload` | 手动按钮，≤ 1 次/5 s | `requestId` | 触发 Manifest 重发与缺失资产重新排队 |
| S2C | `v4/proxy_config` | `ProxyConfigPayload` | tracking 建立/重绑时一次 | `entityId`、`definitionId`、模型/碰撞箱/座位/相机、类型、toggles、`trails[]`（≤16）、`smokeEmitters[]`（≤4，可选尾随）、`sound`（engine/engine_start/volume/pitch）、`actuators`（门/灯光/起落架）、`render`（半透明/模糊盘）、`loopProfile`、`soundAssetSha256` | 仅追踪者与 owner；`canSend`；执行器与渲染段按包配置裁剪，音效资产只传 key→SHA-256；`smokeEmitters` 为尾随可选块，旧客户端忽略、旧服务端缺失时按空解码 |
| S2C | `v4/proxy_model_render` | `ProxyModelRenderPayload` | tracking 建立/重绑时一次 | `entityId`、`yawOffset`、`originX/Y/Z`、`animationName`、`animationSpeed` | 独立可选通道，旧 v4 客户端线格式不变；动画名有长度上限，速度 clamp 到模型配置范围 |
| S2C | `v4/proxy_sound_rev` | `ProxySoundRevPayload` | tracking 建立/重绑时一次；仅 GROUND | `entityId`、`revKey`、`revVolume`、`revCooldownTicks` | `revKey` ≤ 64 字符且为空表示禁用；音量 clamp、冷却 ticks 有上限与默认值 |
| S2C | `v4/proxy_flight_params` | `ProxyFlightParamsPayload` | proxy config/toggle 广播时一次 | `entityId`、`flightProfile`、`engineSpeed`、`yawSpeed`、`pitchSpeed`、`lift`、`glideFactor`、`rollFactor`、`mass` | 只读参数；profile ≤ 32 字符，非有限 float 归一化为 `0` |
| S2C | `v4/proxy_ground_config` | `ProxyGroundConfigPayload` | tracking 建立/重绑时一次；仅 `VehicleType.GROUND` | `entityId`、`groundProfile`、`maxForwardSpeed`、`maxReverseSpeed`、`stepHeight`、`wheelRadius`、`wheelbase`、`trackWidth`、`collisionSafeSpeed`、`launchControlEnabled`、`launchChargeSeconds`、`launchSpeedRatio`、`revSoundSupported` | API 1.3 独立可选通道；仅 `definition.isGround()` 且 `canSend`；`proxy_config` 线格式不变，AIR/旧客户端零影响 |
| S2C | `v4/proxy_aero_params` | `ProxyAeroParamsPayload` | tracking 首帧、config reload、5 轴调校保存广播时一次；仅 `FLIGHT_PROFILE_AIRPLANE` | `entityId`、`present`（boolean）；present 时 `instanceId`（≤64）、`definitionId`（≤128）、18 × float（`referenceSpeed`、`stallSpeed`、`cornerSpeed`、`cl0`、`liftSlope`、`invertedLiftRatio`、`maxLiftG`、`stallAoaDeg`、`postStallLiftFloor`、`stallNoseDrop`、`inducedDrag`、`sideForceGain`、`knifeEdgeLift`、`highSpeedAuthority`、`rollResponse`、`pitchResponse`、`yawResponse`、`angularDamping`）；`params=null` 为清除帧 | API 1.12 可选静态包线；严格 `canSend` 门禁；携带当前生效 `FixedWingAeroConfig`（含 5 轴调校热刷新）；解码经 `AeroParams` 构造器消毒，非有限值归零、有限越界 clamp |
| S2C | `v4/proxy_remove` | `ProxyRemovePayload` | 移除/收纳/删除时 | `entityId`、`reason` | reason ∈ `STORE`/`D13`/`TRACKING`/`DESPAWN` |
| S2C | `v4/proxy_telemetry` | `ProxyTelemetryPayload` | ≤ 10 Hz（每 tracking viewer） | `entityId`、`serverTick`、权威 `x/y/z`、yaw/pitch/roll、enginePower/engineTarget、pressingXYZ、velocityXYZ、onGround、flags、`actuatorFlags` | 在 112 B 预算内保持 10 Hz；`actuatorFlags` 为 VarInt，仅门/灯光/起落架状态 |
| C2S | `v4/control` | `ControlPayload` | ≤ 20 Hz；服务端上限 25 包/s | `seq`、`throttle`、`steer`、`pitch`、`brake` | 轴值 ∈ `[-1,1]`；`seq` 单调；4 tick 无输入自动 idle |
| C2S | `v4/control_ground` | `ControlGroundPayload` | 与地面输入共享 20 Hz；服务端上限 25 包/s | `seq`、`instanceId`、`throttle`、`steer`、`brake`、`handbrake` | 仅 GROUND 客户端使用；轴值 clamp 到 `[-1,1]`；旧服务端回退到 `v4/control`（无手刹位） |
| C2S | `v4/control_drift` | `DriftPayload` | 与地面输入共享 20 Hz；服务端上限 25 包/s | `ControlGroundPayload` 完整帧 | 仅 GROUND 客户端使用；服务端按驾驶权与实例校验后转为漂移输入 |
| C2S | `v4/control_drift_pedals` | `PedalPayload` | 与地面输入共享 20 Hz；服务端上限 25 包/s | `ControlGroundPayload` 完整帧 + `pressure`（float） | 仅 GROUND 客户端使用；`pressure` 必须有限并 clamp 到合法范围 |
| C2S | `v4/wheel_steering` | `WheelSteeringPayload` | 事件驱动；设置变化时一次 | `enabled`（boolean） | 仅协商后的轮式载具；服务端持久化到实例转向模式 |
| C2S | `v4/horn` | `HornPayload` | 事件驱动；服务端 8 tick（400 ms）冷却 | `seq` | 服务端校验 owner/驾驶位后播放原版山羊号角，附近未装客户端也可听见 |
| S2C | `v4/proxy_ground_telemetry` | `ProxyGroundTelemetryPayload` | ≤ 10 Hz；仅 `VehicleType.GROUND` | `entityId`、wheelSpin/Steer、steeringWheel、forwardSpeed、driftAngle、bodyPitch/Roll、4 × suspension、`flags`（低 5 位 braking/reversing/handbraking/drifting/onGround；bit 5..12 为量化 `launchCharge`） | 每次发送前 `canSend`；只发已安装客户端的 tracking viewer 与 pilot；连续量由客户端平滑，`wheelSpin` 按角速度外推 |
| S2C | `v4/pilot_wheel_feedback` | `PilotWheelFeedback` | ≤ 10 Hz（现有 HUD 节拍）；仅声明 `ground.drivetrain` 且驾驶员请求动态驾驶 | `instanceId`（UUID）、`entityId`（VarInt）、`physicsTick`（VarLong，服务端世界 `gameTime`）、`spinning`（boolean）、`yawRateDegPerSec`（float）、4 ×（flags 一字节：bit0 接地/bit1 驱动/bit2 抱死；`slipRatio` 有符号 short ÷ 32767） | API 1.11；发送前 `canSend`；仅当前 owner 驾驶员（`pilot`）；固定 FL/FR/RL/RR 顺序；解码端 clamp short 到 `[-1,1]` 并拒绝负 tick、非有限 yaw 与离地非零滑移/抱死 |
| C2S | `v4/control_axes` | `ControlAxesPayload` | 与其他输入帧共享频率和序号，每 tick 至多一帧 | seq (VarInt)、instanceId (UUID)、throttle/yaw/pitch/roll (4 × float)、brake (boolean) | §9.2；双端协商，服务端校验有限值、范围、实例、驾驶权和剖面 |
| C2S | `v4/control_rotor_axes` | `ControlRotorAxesPayload` | 三种输入帧共享频率与序号，每 tick 至多一帧 | `ControlAxesPayload` 原布局后接 lateral (float) | §9.2；仅协商后用于 `HELICOPTER`，横移输入须有限且在 [-1,1] |
| C2S | `v4/control_rotor_collective` | `CollectiveControl` | 与旋翼输入共享频率与序号，每 tick 至多一帧 | `ControlAxesPayload`（首轴 `0..1` 绝对总距，yaw/pitch/roll `[-1,1]`） | API 1.7 可选；通道边界校验实例非空、全部轴有限且非越界，非法帧直接丢弃 |
| C2S | `v4/control_spaceship_axes` | `ControlSpaceshipAxesPayload` | 与其他输入帧共享频率和序号，每 tick 至多一帧 | `ControlAxesPayload` + `longitudinal`、`strafe`（float）+ `bodyAxes`（boolean） | 仅 SPACESHIP；全部轴有限并在 `[-1,1]`，`bodyAxes` 开启时 brake 位表示制动穿地分量 |
| C2S | `v4/control_spaceship_coast` | `ShipCoastPayload` | 与航天器输入共用驾驶权、实例、序号、频率和超时 | `ControlSpaceshipAxesPayload` 完整帧 | 可选，空中机体系三平移轴为零时保持世界速度，仍可旋转。恢复普通输入即退出，地面、无动力、碰撞和高度限制按原规则处理 |
| C2S | `v4/control_spaceship_boost` | `ShipBoostPayload` | 与航天器输入共享频率与序号，每 tick 至多一帧 | `ControlSpaceshipAxesPayload` 完整帧 | 加力布尔随轴帧发送；服务端按驾驶权/实例校验 |
| C2S | `v4/control_ship_program` | `ProgramControl` | 起降程序活跃期替代普通轴帧，每 tick 至多一帧 | `ControlSpaceshipAxesPayload` + `boost`（boolean）+ `program`（phase/progress 各一字节） | 程序优先；phase 0–7、progress 百分比 0–100，共用身份/限频/序号校验 |
| S2C | `v4/rotor_status` | `RotorTelemetry` | ≤ 10 Hz；仅旋翼载具的 tracking viewer 与 pilot | `entityId`、`instanceId`、8 × 归一化 float、2 × boolean；`status=null` 为清除帧 | API 1.7 可选；tracking 首帧立即补发当前快照，消除 100 ms 空白 |
| S2C | `v4/aero_status` | `AeroTelemetry` | ≤ 10 Hz；仅 `FLIGHT_PROFILE_AIRPLANE` 的 tracking viewer 与 pilot | `entityId`（VarInt）、`instanceId`（UUID）、1 × `boolean present`；present 时 8 × float（airspeed/aoa/sideslip/yawRate/pitchRate/rollRate/loadFactor/stallFactor）+ 2 × boolean（stalling/aeroActive）；`status=null` 为清除帧 | API 1.12 可选；严格 `canSend` 门禁；tracking 首帧立即补发；接地时保留真实空速但清零角速度/过载且 `aeroActive=false`，切换为非固定翼后发送一次清除帧；解码经 `AeroStatus` 构造器消毒 |
| S2C | `v4/ship_program` | `ProgramState` | 按遥测频率 ≤ 10 Hz | `entityId`（VarInt）、`instanceId`（UUID）、`program`（phase/progress 各一字节） | 退出起降程序时发送空闲帧；旧端继续使用普通轴帧 |
| S2C | `v4/ship_throttle_cut` | `ShipThrottleCut` | 事件驱动；水平碰撞切断推进时一次 | `instanceId`（UUID）、`forward`（boolean） | 仅通知支持该通道的驾驶员清除对应方向巡航；原轴帧不变 |
| C2S | `v4/actuator_action` | `ActuatorActionPayload` | 事件驱动；每玩家 ≤ 4 次/s | `entityId`、`action`、`targetIndex`、`requestId` | action 0–5 保留原值，6 为加力开关。服务端校验归属、驾驶位或射线距离、限频和 requestId 去重 |
| S2C | `v4/hud` | `HudPayload` | ≤ 10 Hz（旧客户端驾驶员） | 速度、油量、耐久、动力、加力、告警、旧模拟飞行位、目标功率、高度 | 与旧遥测配对发送 |
| S2C | `v4/pilot_telemetry` | `PilotTelemetryPayload` | ≤ 10 Hz（支持该通道的驾驶员） | 实例 UUID、代理遥测、HUD | 替代两条旧帧，详见 §9.2 |
| S2C | `v4/proxy_flight_limits` | `ProxyFlightLimitsPayload` | 随配置 | 实体、实例、飞行包线 | 按通道能力发送，详见 §9.2 |
| C2S | `v4/dismount` | `DismountPayload` | 事件驱动；按键触发 | `seq`（VarInt） | 服务端校验骑乘中的代理与 owner 后安全下机；无该通道的旧端走原版 Shift |
| C2S | `v4/gui_request` | `GuiRequestPayload` | GUI 事件；令牌桶 8 burst / 5 Hz 补充 | `requestId`、`action`、`defId`、`instanceId`、`toggle`、`value` | 无 `DESTROY`；`requestId` 30 s 去重 |
| C2S | `v4/apply_ground_tuning` | `ApplyGroundTuningPayload` | 事件驱动；专用令牌桶 6 burst / 2 Hz 补充 | `instanceId`、8 × 调教轴 float、`presetName`、`requestId`、可选尾随 21 × `GroundTuningAxes` 高级轴 float | GROUND 与 AIR 共用（通道名保留向后兼容）；全部轴必须有限且在 `[-1,1]`；尾随高级轴缺失时按 STOCK 解码，兼容旧客户端/旧 UI 调用点；AIR 的 3 个差速器轴与高级轴自动归零；`presetName` ≤ 48、`requestId` 为正 VarInt；复用共享 30 s 去重窗口，独立于 20 Hz 驾驶输入桶；服务端复查 owner/停稳/接地/包 bounds/drivetrain 后持久化并回发 `gui_state` |
| C2S | `v4/apply_appearance` | `ApplyAppearancePayload` | 事件驱动；共享 GUI 令牌桶 8 burst / 5 Hz 补充 | `instanceId`、`requestId`、`appearance`（9 字段外观草稿） | 换色完全免费；服务端校验 owner/限频/`requestId` 30 s 去重；`appearance.sanitize(def.type())` 后稀疏落盘、同步在线 runtime 并广播 `v4/proxy_appearance`；最后回发 `gui_state` |
| S2C | `v4/proxy_appearance` | `ProxyAppearancePayload` | tracking 建立/重绑时一次；外观/热开关变化时广播 | `entityId`、`ownerId`、`appearance` | 严格 `canSend`，绝不发给未装端玩家；绝不放入 10 Hz `proxy_telemetry`/`proxy_ground_telemetry` |
| S2C | `v4/gui_state` | `GuiStatePayload` | 由请求/状态变化触发 | `requestId`、`experienceLevel`、`resultCode`、`messageKey`、`definitions[]`（含 `tuningBounds`：5 轴 min/max + drivetrain 原厂值 + `flightProfile` + `stockValues` + `packTuningPresets` / `packAppearancePresets`，各最多 4 套）、`instances[]`（含持久化 `VehicleTuning`：8 基础轴 + `presetName` + 21 高级轴，以及 `appearance` 外观）、`favoriteDefIds` | 只发玩家本人可见数据；字符串按 §6.2 上限校验；AIR 定义填充 5 轴航空 bounds（`hasDrivetrain=false`），旧定义回退为 `LOCKED`/`STOCK`；`appearance` 缺省为原厂外观；包内预设列表按 `MAX_PRESETS=4` 编解码 |

**驾驶加力快捷键** 使用既有 v4/actuator_action 四个 VarInt，action=6，targetIndex=-1。只有握手协商 AFTERBURNER_KEY 时发送和受理，未协商的旧端沿用机库开关。服务端核对请求序号、频率、实体归属、实际驾驶位及载具包 afterburner.enabled 后，翻转并持久化与机库相同的实例开关。油量、飞行阶段和临时加力继续由原有物理逻辑裁决。协议版本和旧动作不变。

**位空间约定**：`ClientHelloPayload.capabilities` 使用 `CAPABILITY_*`（bit0 `HAS_HIORE`、bit1 `HAS_FLIGHT_SIM`、bit2 `HAS_GUI`、bit3 `HAS_HUD`、bit4 `CONTROL_AXES`、bit5 `BODY_AXES`、bit6 `ROTOR_AXES`、bit7 `SPACESHIP_AXES`、bit8 `AERO_TELEMETRY`、bit9 `AFTERBURNER_KEY`）；`ServerHelloAckPayload.features` 使用 `FEATURE_*`（bit0 `ASSET_SYNC`、bit1 `GUI_OPS`、bit2 `AFTERBURNER`、bit3 `FLIGHT_SIM_HOOK`、bit4 `GROUND_PHYSICS`、bit5 `ACTUATORS`、bit6 `CONTROL_AXES`、bit7 `BODY_AXES`、bit8 `ROTOR_AXES`、bit9 `SPACESHIP_AXES`、bit10 `AERO_TELEMETRY`、bit11 `AFTERBURNER_KEY`）。`ProxyGroundTelemetryPayload.flags` 低 13 位已分配（bit0–4：braking/reversing/handbraking/drifting/onGround；bit5–12：量化 `launchCharge`），**高 16 位空闲**，不得占用；所有未定义位接收端必须忽略。

### 6.3 握手与协商

`ClientHelloPayload`：

```text
protocolVersion : string (v4 = "4")
knownAssetHashes : list<string(sha256), max 2048>
capabilities : bitset
  bit0 hasHiOre
  bit1 hasFlightSim
  bit2 hasGui
  bit3 hasHud
  bit4 controlAxes
  bit5 bodyAxes
  bit6 rotorAxes
  bit7 spaceshipAxes
  bit8 aeroTelemetry
  bit9 afterburnerKey
```

`ServerHelloAckPayload`：

```text
serverProtocolVersion : string ("4")
accepted : boolean
reason : enum { OK, PROTOCOL_MISMATCH, SERVER_DISABLED, SERVER_FULL }
serverCacheKey : string (16 hex，当前世界/服务器的缓存命名空间)
features : bitset { ASSET_SYNC, GUI_OPS, AFTERBURNER, FLIGHT_SIM_HOOK, GROUND_PHYSICS, ACTUATORS, CONTROL_AXES, BODY_AXES, ROTOR_AXES, SPACESHIP_AXES, AERO_TELEMETRY, AFTERBURNER_KEY }
```

- 服务端只接受 `protocolVersion == "4"`；不匹配立即 `accepted=false, reason=PROTOCOL_MISMATCH`，并在该连接生命周期内禁用所有载具 S2C。
- v4 客户端额外注册 v2/v3 的**只丢弃**接收器，收到旧服务端 payload 时仅记录 `event=protocol.legacy_server payload=<name>`；v4 服务端不注册任何 v2/v3 标识。
- 客户端收到 `accepted=false` 后停止发送 `GuiRequestPayload`/`ControlPayload`/`ControlAxesPayload`/`SyncRequestPayload`，仅保留原版游玩；GUI 显示 `messageKey=flymetothemcoo.protocol.mismatch`。
- 未装 mod 客户端根本不发送 Hello；服务端不为它们创建会话状态，也不发任何载具 payload。

### 6.4 Manifest 与资产寻址（解决 T5 重复纹理问题）

`ManifestPayload` 的 `definitions[]` 每项为客户端渲染/GUI 所需的最小完整摘要：

```text
DefinitionSummary {
  id, packId, type, flightProfile,
  display { name, description, performanceSummary },
  author, license,
  modelSha256, textureSha256List, langSha256List,
  proxy { entity, baby, glowColor },
  hitbox { width, height, eyeHeight },
  camera { firstPerson, thirdPerson, mouseFlight },
  properties { <26 IA stat keys, float> },
  altitudeMaxY,
  fuel { enabled, capacity, consumption, blocksPerFuel },
  allowedDimensions [string],
  afterburner { enabled, speedMultiplier, fuelMultiplier },
  flightSimulator { supported },
  researchLevels,
  craftMaterials[], repairMaterials[], healthPerBatch,
  maxHealth, minDurability, maxOwned,
  actuators { doors[], lights, landingGear },
  render { translucentParts[], propellerBlurs[] },
  sound { engine, engineStart, volume, pitch, loopProfile, assets { key → sha256 } }
}
```

`assets[]` 为**全服唯一资产索引**：

```text
AssetIndexEntry { sha256, kind, fileName, sizeBytes }
```

- `kind` ∈ `model`、`texture`、`lang`、`sound`、`lights`。
- 同一 `sha256` 无论被多少个定义引用，只出现一次；`AssetDataPayload` 也只发送一次。客户端按 SHA-256 落盘/缓存，从而把 T5 观测到的“同一纹理被两个定义各发一遍”降为一次传输。
- 定义只保存资产哈希列表，不保存 `definitionId → fileName` 的重复副本；文件名仅作为缓存与日志展示。
- `ManifestPayload` 原始大小 ≤ 512 KiB；超出则服务端拒绝 reload 并在日志给出 `manifest_too_large`，不得截断字段发送。

### 6.5 资产分发

`AssetDataPayload`：

```text
sha256 : string(64 hex)
kind : enum { MODEL, TEXTURE, LANG, SOUND, LIGHTS }
fileName : string(≤128, 安全文件名)
data : byte[]
```

- 使用 `PayloadTypeRegistry.clientboundPlay().registerLarge(..., 8 * 1024 * 1024)`。
- 服务端在发送前再次校验：`sha256(data) == payload.sha256`、大小上限、kind 与文件名匹配。
- 客户端收到后先校验 SHA-256 与大小，再写入 `config/flymetothemcoo/cache/<serverCacheKey>/<sha256>.bin`；校验失败丢弃并最多重请求一次。
- **客户端永不向服务端上传资产字节**；不存在资产上传 payload。

### 6.6 GUI 操作协议（D7 / D9 / FR-02 / FR-07）

`GuiRequestPayload.action` 枚举（v3 固定顺序）：

| 值 | 名称 | 目标/参数 | 服务端语义 |
| ---: | :--- | :--- | :--- |
| 0 | `OPEN` | 无 | 返回 `GuiStatePayload`；附带 Manifest（若需要） |
| 1 | `RESEARCH` | `defId` | 扣经验并即时解锁；不可取消/不返还 |
| 2 | `SUBMIT_MATERIALS` | `defId` | **一次性**复核并扣除背包中全部制造材料；全部充足才成功 |
| 3 | `CRAFT` | `defId` | 已提交材料且未达 `max_owned` → 即时生成实例 `STORED` |
| 4 | `REPAIR` | `instanceId` | 一次性扣除单次维修材料并立即恢复耐久 |
| 5 | `REFUEL` | `instanceId` | 一次性扣除第一个可满足燃料条目并加注 |
| 6 | `SUMMON` | `instanceId` | 校验归属/维度/距离/地面/空间；维度不在 `limits.allowed_dimensions` → `DIMENSION_NOT_ALLOWED`；空中默认拒绝；自动收纳旧 ACTIVE |
| 7 | `STORE` | `instanceId` | 安全下机 → 移除代理 → 写回存档 |
| 8 | `SET_TOGGLE` | `instanceId`、`toggle`、`value` | 按实例持久化 `AFTERBURNER`/`FLIGHT_SIMULATOR`/`LOW_FUEL_ALERT`/`LOW_HEALTH_ALERT` |
| 9 | `SET_FAVORITE` | `defId`、`value` | 持久化玩家收藏列表 |

- **无 `DESTROY`**：D9 已弃用主动销毁；任何大于 9 的 action 或 `DESTROY` 常量 → `INVALID_REQUEST`，不得执行删除。
- `GuiStatePayload.resultCode` 固定枚举：

```text
OK
UNKNOWN_DEFINITION
UNKNOWN_INSTANCE
NOT_OWNER
LOCKED
INSUFFICIENT_XP
MATERIALS_INCOMPLETE
MATERIALS_MISSING
MAX_OWNED
ALREADY_ACTIVE
NOT_ACTIVE
AIRBORNE
NO_SPACE
FUEL_FULL
FUEL_NOT_ACCEPTED
HEALTH_FULL
RATE_LIMITED
REPLAY_REJECTED
PROTOCOL_REJECTED
INVALID_REQUEST
DIMENSION_NOT_ALLOWED
```

- `messageKey` 为 i18n 键（如 `flymetothemcoo.result.materials_missing`）；客户端优先本地化，缺失时显示服务端附带的安全英文/中文短句，禁止回传原始异常堆栈。
- `GuiStatePayload` 包含：玩家经验等级、每个定义的背包/资格预览（`required`/`available`/`submitted`）、已解锁 ID、已提交制造 ID、实例（含 toggles、stats、health/fuel/state）、收藏 ID。**不包含**其他玩家数据。

### 6.7 限频、重放与安全预算

| 通道 | 限制 | 超限行为 |
| :--- | :--- | :--- |
| `ControlPayload` 与 `ControlAxesPayload` 合计 | ≤ 20 Hz 名义；服务端滑动窗口 ≤ 25 包/s | 丢弃超额包；记录 `event=net.rate_control`（每玩家每 5 s 最多一条） |
| `GuiRequestPayload` | 令牌桶容量 8、补充 5/s | 返回 `RATE_LIMITED`，不执行任何状态变更 |
| `ActuatorActionPayload` | ≤ 4 次/s；`requestId` 去重 | 丢弃超额包；不改变门/灯光/起落架状态 |
| `requestId` 去重 | 每玩家最近 256 个 requestId / 30 s 窗口 | 重复 → `REPLAY_REJECTED`，返回缓存结果或忽略 |
| `SyncRequestPayload` | ≤ 1 次/5 s | 超限 `RATE_LIMITED` |
| Manifest | 每玩家 ≤ 1 次/5 s（reload 广播除外，但仍逐玩家排队） | 合并为一次待发送 |
| 资产传输（单玩家） | ≤ 256 KiB/tick 且 ≤ 2 资产/tick | 排队到后续 tick |
| 资产传输（全服） | ≤ **1 MiB/tick** 总预算 | 跨玩家轮转调度；单玩家不得连续 200 tick 饥饿 |
| 单 payload | `registerLarge` ≤ 8 MiB；Manifest ≤ 512 KiB；字符串/集合按 §6.2 | 服务端拒绝构造/发送并记错误 |

- 全服 1 MiB/tick 预算直接回应 T5 §7.4 的“100 客户端同时冷加入”风险；T5 已实测单客户端冷加入 8 资产 317,213 B、4 tick、峰值 108,040 B/tick，单玩家预算足够，新增全局上限防止多玩家叠加打满出口带宽。
- 稳态预算（T5 实测，100 驾驶员）：C2S `ControlPayload` 约 **0.74 KB/s/人**，S2C `HudPayload + ProxyTelemetryPayload` 约 **1.6 KB/s/人**（含新增 3×double 权威坐标后约 +0.24 KB/s）；Round 5 新增 `serverTick` 后 `ProxyTelemetryPayload` 实测 **77 B payload / 111 B raw**（≤ 112 B 预算），仍严格保持 10 Hz；新增字段必须保持同量级，不得把大对象塞进 10/20 Hz 通道。
- 距离/归属：`GuiRequestPayload` 的实例操作校验 `owner == player`；`SUMMON` 额外校验玩家所在维度、脚下方块、目标空间与距离（≤ 16 格，可配置）；两种控制帧只接受当前骑乘该代理的 owner。
- `ProxyTelemetryPayload` 只发给 tracking viewer；无 viewer 时不构造对象（T5 热路径优化）。

### 6.8 原版客户端隔离

- `ServerPlayNetworking.canSend` 是所有 S2C 的唯一门禁；`PackSyncManager`、`VehicleRuntimeRegistry`、`VehicleService`、`VehicleCleanup` 均不得绕过。
- 未装客户端连接时：不注册会话、不创建资产队列、不发送 Manifest/Config/Telemetry/HUD/GUI；仅保留原版代理实体与统一 AABB 的服务端权威拦截。
- 客户端独装连原版服：`ClientPlayNetworking.canSend` 为 false，不发送 Hello/GUI/Control，不显示载具入口，安全降级。

### 6.9 航天器协议扩展（v4）

- **撞墙收油**：v4 可选客户端接收 `ship_throttle_cut`（实例 UUID、正向布尔值）。服务器水平碰撞切断推进后仅通知支持此通道的驾驶员，飞控清除对应方向的巡航。原轴帧不变。
- **起降程序字段**：`variable.flight_phase` 为 0 停机、1 起飞确认、2 自动升空、3 降落确认、4 减速调平、5 稳定悬停、6 缓降、7 巡航。起降程序优先。其余时间按接地遥测区分停机和巡航，空中悬停及擦地飞行属于巡航。`variable.is_taking_off` 在 1–2 为 1，`variable.is_landing` 在 3–6 为 1。需要等待确认的动画请使用阶段 2 或 4–6。
- **起降进度字段**：`variable.takeoff_progress` 和 `variable.landing_progress` 为各自程序的 0–1 动画进度。Aerobatics 起飞确认占前 40%，自动升空占余下 60%。降落确认占前 20%，调平等待时维持 20%，稳定悬停推进到 40%，缓降按相对高度完成余下 60%。进度用于动画，非剩余时间。取消、结束或未启用时恢复 0。
- **查询与下行**：`FlyMeApi.currentShipProgram()` 查询当前驾驶实例，`FlyMeApi.shipProgram(instanceId)` 查询跟踪实例。可选 v4 `control_ship_program` 以原航天器轴帧、加力布尔、阶段和百分比各一字节替代活跃期控制帧，共用身份、限频和序号校验。`ship_program` 下行含实体 VarInt、实例 UUID、阶段和百分比，按遥测频率同步，退出时发送空闲帧。旧端继续使用普通轴帧。
- **特技擦地控制（26.59.116）**：v4 航天器帧的 `axes.brake` 位在 `bodyAxes` 开启时表示仅制动穿地分量、保持飞行。默认 false 兼容原接地行为。服务端仅在已离地、驾驶有效且有动力时应用。地面高度与碰撞修正均保留实体阻挡，`onGround` 表示正式停靠。降落缓降期间清除此位。

---

## 7. 持久化数据模型（`SavedData` Schema v3）

### 7.1 存储位置与格式

- 单一事实源：主世界 `SavedData`，`SavedDataType` 标识 `flymetothemcoo:vehicles`。MC 26.2 `SavedDataStorage` 对 `Identifier.withSuffix(".dat")` 调用 `resolveAgainst(<overworld>/data)`，其中 `<overworld>` 由 `DimensionType.getStorageFolder(overworld.dimension(), <worldRoot>)` 决定，即 `dimensions/minecraft/overworld`；真实落盘路径为 `dimensions/minecraft/overworld/data/flymetothemcoo/vehicles.dat`（不是 `data/flymetothemcoo_vehicles.dat`）。
- 首次加载前（每服务器会话一次）把非空旧文件复制为同目录 `dimensions/minecraft/overworld/data/flymetothemcoo/vehicles.dat.bak`；复制采用临时文件 + 原子 move（文件系统不支持原子 move 时回退覆盖 move），IO 失败只记 `event=store.backup_failed`，不阻断服务器。
- 顶层结构（NBT/CompoundTag）：

```text
root {
  schema_version : int = 3    # 可选；缺失或 <= 0 视为 legacy v1/v2
  instances : list<compound>
  profiles : list<compound>
}
```

- **版本保护**：`schema_version < 3` 执行内存迁移并记录 `event=store.migrate from=<found> to=3`，加载完成后 `setDirty()`（空的新建存档不含 `schema_version` 且 `instances`/`profiles` 均为空，不记迁移、不置脏）。`schema_version > 3` 记录 `WARN event=store.future_schema_version found=<n> supported=3`，继续宽容读取已知字段，但本会话 `isDirty()` 恒为 `false`，首次写入尝试记录一次 `event=store.save_skipped_future_schema`，绝不自动覆盖未来版本文件。
- **坏档保护**：`instances`/`profiles` 顶层类型严重异常或解析抛出非 `VirtualMachineError` 异常时，记录 `ERROR event=store.corrupt_root`，进入空 store 并启用与未来版本相同的写保护；单个实例/档案解析失败只记录 `WARN event=store.corrupt_entry kind=instance|profile index=<i> reason=<...>` 并跳过该条，其余合法条目录入。

### 7.2 `VehicleInstance`

**逻辑字段名 ↔ NBT 键映射**：`instanceId` ↔ `id`、`definitionId` ↔ `def`、`ownerId` ↔ `owner`。代码 DTO 使用逻辑名，磁盘 NBT 使用短键以控制体积。

| 键 | 类型 | 必需 | 默认 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `id` | string(UUID) | 是 | — | 实例 UUID；代理实体只携带此 UUID |
| `def` | string | 是 | — | 定义 ID `<pack_id>:<vehicle_id>` |
| `owner` | string(UUID) | 是 | — | 所有者；owner-only |
| `health` | float | 是 | `max_health` | 当前耐久 |
| `fuel` | float | 是 | `capacity` | 当前燃料 |
| `dim` | string | 是 | 空 | 维度 ID（如 `minecraft:overworld`） |
| `x`/`y`/`z` | double | 是 | `0` | 世界坐标；`y` 受 `altitude.max_y` 硬上限 |
| `yaw`/`pitch` | float | 是 | `0` | 姿态角（度） |
| `state` | string | 是 | `STORED` | `STORED`/`ACTIVE`/`ACTIVE_DISABLED`；`DESTROYED` 已移除 |
| `lastUsedAt` | long | 否 | `0` | 最后使用时间（epoch ms）；用于 ACTIVE 冲突裁决与排序 |
| `toggles` | compound | 否 | 全 false | `afterburner`/`flightSimulator`/`lowFuelAlert`/`lowHealthAlert`，byte boolean |
| `actuatorFlags` | int | 否 | `0` | 执行器状态位：bit0–3 四扇门、bit4 灯光、bit5 起落架；加载时按定义裁剪未知位 |
| `tuning` | compound | 否 | 缺省（原厂） | 每实例地面性能调教；见 §7.2.2；原厂且无预设名时不写入 |
| `appearance` | compound | 否 | 缺省（原厂外观） | 每实例外观（`KEY_APPEARANCE`）；见 §7.2.3；全部字段为默认值时整段不写入 |
| `stats` | compound | 否 | 全 0 | 见 §7.2.1 |

- `SUMMONING`/`STORING` 是**内存中的过渡态**，不作为持久化状态落盘：进入过渡前先写目标稳定态（`STORED` 或 `ACTIVE`），避免崩溃后卡在中间态。
- `ACTIVE_DISABLED`：血量 ≤ `min_durability` 或燃料耗尽导致的失控/不可动力状态；维修/加注后回到 `ACTIVE`。
- `DESTROYED`：v3 不再产生；旧存档中的 `DESTROYED` 条目录入时直接丢弃并记录 `event=store.migrate_destroyed`。

#### 7.2.1 `stats` 累计统计（FR-02 / GUI 统计弹窗）

| 键 | 类型 | 语义 |
| :--- | :--- | :--- |
| `distanceTraveled` | double | 累计行驶距离（格） |
| `fuelConsumed` | double | 累计消耗燃料（平台单位） |
| `repairMaterialsUsed` | long | 累计消耗维修材料件数 |
| `refuelCount` | int | 加注次数 |
| `summonCount` | int | 召唤次数 |
| `repairCount` | int | 维修次数 |

- 统计由服务端在物理/操作成功时累加，客户端只读；重启后保留。
- `fuelConsumed` 与 `repairMaterialsUsed` 只统计成功扣除的数量，不统计预览。

#### 7.2.2 `tuning` 每实例地面调教（FR-16 / Phase 7B）

`tuning` 是**可选**子 compound：缺失、空 compound 或全部数值为 0 且无 `preset_name` 时等价于原厂 `VehicleTuning.STOCK`。旧存档（schema v3 且无 `tuning` 子标签）直接平滑读取为 STOCK，不改变 `schema_version`，也不会触发不兼容升级。只有非原厂调教或带预设名时才写入，原厂车辆存档体积零增加。

| 键 | 类型 | 必需 | 默认 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `gear_ratio` | float | 否 | `0` | 终传比，`[-1, 1]` 零和权衡 |
| `drift_balance` | float | 否 | `0` | 抓地↔漂移平衡，`[-1, 1]` |
| `brake_bias` | float | 否 | `0` | 刹车前后分配，`[-1, 1]` |
| `suspension` | float | 否 | `0` | 悬挂软硬，`[-1, 1]` |
| `steering_ratio` | float | 否 | `0` | 转向比例，`[-1, 1]` |
| `diff_split` | float | 否 | `0` | AWD 前桥扭矩偏移，`[-1, 1]`；仅 `drivetrain.type=AWD` 生效 |
| `diff_accel` | float | 否 | `0` | 加速限滑锁止偏移，`[-1, 1]`；无 `drivetrain` 时归零 |
| `diff_coast` | float | 否 | `0` | 滑行限滑锁止偏移，`[-1, 1]`；无 `drivetrain` 时归零 |
| `tire_pressure_front` / `tire_pressure_rear` | float | 否 | `0` | 前/后胎压偏移，`[-1, 1]`；显示 24~40 PSI，基准 32 PSI |
| `low_end_torque_bias` | float | 否 | `0` | 低速扭矩带偏移，`[-1, 1]`；`+` 起步更猛、高速更绵 |
| `camber_front` / `camber_rear` | float | 否 | `0` | 前/后外倾角偏移，`[-1, 1]`；显示 -5°~+1°，基准 -1° |
| `toe_front` / `toe_rear` | float | 否 | `0` | 前/后束角偏移，`[-1, 1]`；显示 -1°~+1°，基准 0° |
| `arb_front` / `arb_rear` | float | 否 | `0` | 前/后防倾杆硬度偏移，`[-1, 1]`；显示 1~65，基准 33 |
| `spring_front` / `spring_rear` | float | 否 | `0` | 前/后弹簧刚度偏移，`[-1, 1]`；显示 20~120 N/mm |
| `damping_bump_front` / `damping_bump_rear` | float | 否 | `0` | 前/后压缩阻尼偏移，`[-1, 1]` |
| `damping_rebound_front` / `damping_rebound_rear` | float | 否 | `0` | 前/后回弹阻尼偏移，`[-1, 1]` |
| `ride_height_offset` | float | 否 | `0` | 车高视觉/重心微调偏移，`[-1, 1]`；映射 ±0.08 格，绝不改碰撞箱/`stepHeight` |
| `downforce_front` / `downforce_rear` | float | 否 | `0` | 前/后下压力，`[-1, 1]`；负值视为 0，仅正向增大下压力与风阻 |
| `brake_front_bias` | float | 否 | `0` | 前轴刹车占比偏移，`[-1, 1]`；显示 40%~70%，基准 55% |
| `brake_pressure` | float | 否 | `0` | 制动力度偏移，`[-1, 1]`；显示 65%~135%，基准 100% |
| `lsd_preload` | float | 否 | `0` | 差速器预载，`[-1, 1]`；`0~100%`，无 `drivetrain` 时归零 |
| `preset_name` | string | 否 | 空 | 人类可读预设名；去控制字符并限长 48 字符 |

- 加载时逐轴 `finite`、`[-1, 1]` 宽容修复：单个非法/越界字段归零或钳制，不丢弃整个实例。
- 服务端在实例创建、加载、召唤、应用调教与 `/fmtm reload` 时以 `TuningResolver(definition, tuning)` 重算 `EffectivePhysics` 并缓存；物理 tick 零重算。
- `tuning` 对 GROUND 只影响 `ground.tuning_bounds` 允许的 5 个零和轴与可选差速器轴；对 AIR 只影响 `physics.tuning_bounds` 允许的 5 个零和轴（差速器轴归零）；`stepHeight`、`wheelPositions`、碰撞箱、`maxHealth`、油箱容量、限高与维度等字段严格不可调。
- `/fmtm reload` 收紧范围或移除 `drivetrain` 后，既有 GROUND 实例调教自动 `clampTo` 并持久化；AIR 实例按 `physics.tuning_bounds` 同样 clamp；在线实体立即刷新有效物理并补发 `ProxyGroundConfigPayload` / `ProxyFlightParamsPayload`。

#### 7.2.3 `appearance` 每实例外观（Phase 7A）

`appearance`（常量 `KEY_APPEARANCE = "appearance"`）是可选子 compound：缺失、空 compound 或全部字段等于 `VehicleAppearance.DEFAULT` 时等价于原厂外观，且整段不写入（稀疏存储，旧存档体积零增加）。不改变 `schema_version`，旧存档直接平滑读取为默认外观。

| 键 | 类型 | 必需 | 默认 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `primary_light_rgb` | int | 否 | `-1` | 主灯（前大灯等）颜色；`-1` 保持原厂，否则 `0x000000..0xFFFFFF` |
| `accent_light_rgb` | int | 否 | `-1` | 辅灯（尾灯/频闪等）颜色；`-1` 保持原厂 |
| `ambient_enabled` | byte boolean | 否 | `false` | GROUND 底盘氛围灯热开关；AIR 载具加载/保存/GUI 提交/热切换时强制 `false` |
| `ambient_mode` | int | 否 | `0` | `0=OFF`、`1=STATIC`、`2=BREATHE`、`3=RAINBOW`、`4=DUAL_CYCLE`；无爆闪模式；`OFF` 时强制 `ambient_enabled=false`；AIR 强制 `OFF` |
| `ambient_primary_rgb` | int | 否 | `0x38BDF8` | GROUND 底盘灯主色 |
| `ambient_secondary_rgb` | int | 否 | `0xA855F7` | GROUND 双色循环副色 |
| `ambient_cycle_seconds` | float | 否 | `4.0` | 动画周期，硬钳制 `[2.0, 8.0]` 秒（防闪烁下限双端强制）；非有限回退 `4.0` |
| `smoke_enabled` | byte boolean | 否 | `false` | AIR 表演拉烟热开关；GROUND 载具加载/保存时强制 `false` |
| `smoke_rgb` | int | 否 | `0xFFFFFF` | 拉烟颜色，24-bit RGB |

- 加载时逐字段宽容修复：越界 RGB 取低 24 位、非法枚举回退 `OFF`、非有限周期回退默认、周期钳制到 `[2.0, 8.0]`，单个坏字段不丢弃整个实例。
- 服务端在召唤、GUI 打开、`/fmtm reload` 与外观提交时以 `appearance.sanitize(definition.type())` 重新施加能力约束并持久化（GROUND 去表演拉烟、AIR 去底盘氛围灯）；在线 runtime 与其 `VehicleInstance` 共享同一对象，立即生效并广播 `v4/proxy_appearance`。
- 换色与开关均完全免费，不扣材料/经验；所有写入必须经 `v4/apply_appearance` 或 `v4/actuator_action` 的服务端裁决。

### 7.3 `PlayerProfile`

| 键 | 类型 | 必需 | 默认 | 语义 |
| :--- | :--- | :--- | :--- | :--- |
| `player` | string(UUID) | 是 | — | 玩家 UUID（离线/在线均以 UUID 索引） |
| `unlocked` | list<string> | 否 | 空 | 已解锁定义 ID |
| `craft` | list<compound> | 否 | 空 | 制造材料数量表；每项 `{def:string, items:list<{item:string, count:int}>}`，`count` 为已扣除的材料数量 |
| `submittedCraft` | list<string> | 否 | 空 | 定义级“全量已提交”兼容集合（旧 v3/外部存档）；不含材料明细 |
| `favorites` | list<string> | 否 | 空 | 收藏定义 ID |

- **现网持久化主格式是 `craft`**（`def` + `items` 的定量材料表）：`SUBMIT_MATERIALS` 记录每项需求的实际数量，允许同一载具分批补交剩余材料；`CRAFT` 成功后清除该定义的整个槽位。
- **兼容读取 `submittedCraft`**：当某定义只出现在 `submittedCraft` 而无对应 `craft` 槽位时，`PlayerProfile.submittedDefinitions` 记录该定义级提交（材料在旧版已扣除，不得二次扣料），并记录 `event=store.migrate_submitted_craft player=<uuid> def=<id>`。保存时继续输出 `craft` 明细，并把此类定义写回 `submittedCraft`，保证往返不丢失。
- v2 的 `craft` 材料数量表可直接读取（非空槽位即视为已提交材料，不得二次扣料）；空槽位丢弃。当前实现保留旧数量并作为 `craft` 原样加载，不产生额外迁移事件。
- D13 删除定义时同时移除 `unlocked`/`craft`/`submittedCraft`/`favorites` 中对应 ID，不返还材料与经验。

### 7.4 启动/重连自愈与并发不变量

1. **实例存在、代理缺失**：对每个 `ACTIVE` 实例，在 `dim` 维度按实例 UUID 查找代理；找不到 → 置 `STORED`，记录 `event=reconcile.instance_without_proxy instance=<uuid>`。
2. **代理存在、实例缺失**：扫描所有带平台代理标记的实体；无对应实例 → 发送 `ProxyRemovePayload(reason=DESPAWN)` 并 `discard()`，记录 `event=reconcile.orphan_proxy entity=<id>`。
3. **重复 ACTIVE**：同一玩家多个 `ACTIVE` 实例 → 保留 `lastUsedAt` 最大者，其余置 `STORED`，记录 `event=reconcile.duplicate_active owner=<uuid> kept=<id>`。
4. **维度不一致**：实例记录的 `dim` 与实际代理所在维度不同 → 以实例 `dim` 为准，移除错误维度代理并置 `STORED`；下次召唤重新落位。
5. **代理标记仅服务端使用**：`scoreboard tags` 不参与客户端映射；客户端一律通过 `ProxyConfigPayload` 获取 `entityId → definitionId`，不得依赖标签同步。
6. **落盘时机**：状态变更立即 `setDirty()`；稳态每 100 tick 检查一次 dirty 并落盘；`/stop`/世界保存强制 flush。首次加载前将旧 `vehicles.dat` 轮转为 `vehicles.dat.bak`（每会话一次），防止坏档覆盖。
7. **坏档隔离**：单个实例/档案解析失败 → 跳过该条并记录 `event=store.corrupt_entry`，不使整个 `SavedData` 加载失败；无法解析顶层结构 → 记录 `ERROR event=store.corrupt_root`、进入空 store、**本次会话不自动覆盖原文件**，由服主手动处理备份。
8. **未来版本保护**：`schema_version > 3` 的存档只读加载已知字段，`isDirty()` 恒为 `false` 并记录一次 `event=store.save_skipped_future_schema`，避免旧 codec 覆盖新版本高级字段。

---

## 8. Immersive Aircraft 26.2 核心类映射表（能搬尽搬 D15）

### 8.1 处置策略定义

| 策略 | 含义 |
| :--- | :--- |
| **直接复用** | 逻辑/算法与 IA 26.2 保持一致，仅改包名与必要的空引用适配；行为可通过 IA 原始数值复现 |
| **解耦移植** | 保留核心算法与结构，剥离 IA 的自定义 `EntityType`/物品/武器/升级/网络/粒子依赖；音效改为客户端未注册 `SoundEvent` + 包配置预设，改为平台数据与 payload 驱动 |
| **不移植** | 与铁律一/铁律十四或平台 GUI/经济模型冲突，明确排除；不得以“未来可能需要”为由偷偷注册 |

### 8.2 物理与实体

| IA 26.2 源类 | 职责 | 处置策略 | FlyMe 目标模块与类 | 解耦改造要点 |
| :--- | :--- | :--- | :--- | :--- |
| `entity/VehicleEntity` | 载具基类、乘客/座位、伤害、同步数据 | 解耦移植 | `core/ia/VehicleSimulation` + `adapter-262/server/VehicleRuntime`、`ProxyEntityController` | 去掉自定义 `EntityType`、`EntityDataAccessor`、物品/NBT；音效改由客户端预设播放；位置与旋转只由服务端 `ProxyEntityController` 写入代理实体 |
| `entity/InventoryVehicleEntity` | 库存、摩擦力、重力、伤害 | 解耦移植 | `core/ia/VehicleSimulation` | 删除库存/升级/武器槽；保留 `applyFriction`、重力、ground/water/lava 摩擦与伤害系数 |
| `entity/EngineVehicle` | 引擎、油门、燃料、螺旋桨、警告 | 解耦移植 | `core/ia/VehicleSimulation` | 燃料从 IA 的 boiler 槽数组改为平台标量 `fuel`（§4.7.4）；音效改由客户端 `sound` 预设复刻 IA 脉冲节奏；删除 HUD/警告、creative 特判 |
| `entity/AircraftEntity` | 滑翔、升力、风、滚转、尾迹钩子 | 解耦移植 | `core/ia/VehicleSimulation`、客户端 `WingWake` | 保留 glide/lift/wind/roll 公式；固定翼移植 IA 带状尾迹并解耦实体与渲染入口 |
| `entity/AirplaneEntity` | 固定翼推力/最大速度/刹车 | 解耦移植 | `core/ia/VehicleSimulation` | 保留 `engineSpeed × 500` 最大速度、`pow(enginePower,2)` 推力、地面 0.75 推力系数 |
| `entity/Rotorcraft` | 旋翼水平推进与偏航 | 解耦移植 | `VehicleSimulation` + `flight_profile=ROTORCRAFT` | 以 `flight_profile` + `verticalSpeed` 数据选择，不创建子类 |
| `entity/BiplaneEntity` | 双翼机特化、尾迹宽度 | 不移植为子类 | `VehicleSimulation` + 包数据 | 差异全部参数化（engineSpeed/lift/rollFactor/trails）；不得出现 `if (id == biplane)` |
| `entity/BambooHopperEntity` | 水面/地面特化、浮力 | 不移植为子类 | `VehicleSimulation` + 包数据 | 以 `properties` 与代理行为表达；水域检测在平台侧通用实现 |
| `entity/AirshipEntity` | 浮空、垂直推进 | 不移植为子类 | `VehicleSimulation` + `flight_profile=AIRSHIP` | 使用 `verticalSpeed` 与 `engineSpeed` 数据；不继承 IA 实体 |
| `entity/GyrodyneEntity` | 旋翼垂直+前推 | 不移植为子类 | `VehicleSimulation` + `flight_profile=ROTORCRAFT` | 同上 |
| `entity/QuadrocopterEntity` | 四轴、垂直推进、偏航 | 不移植为子类 | `VehicleSimulation` + `flight_profile=QUADCOPTER` | 同上；`adaptPlayerRotation=false` 行为由相机配置表达 |
| `entity/WarshipEntity` / `CargoAirshipEntity` | 大型浮空/战舰 | 不移植为子类 | `VehicleSimulation` + 包数据 | 仅物理参数与模型不同；武器/多人座位关闭 |
| `entity/PassengerPosture` | 乘客姿态 | 直接复用（枚举） | `core/ia/SeatCameraConfig` 或独立枚举 | 仅保留 `SEATED` 等姿态值用于座位/相机 |
| `entity/PilotInput` / `client/AircraftInput` | 客户端输入抽象 | 解耦移植 | `core/VehicleInput` + `client/input/VehicleInputSender` | 改为平台简单输入或 §9.2 独立三轴输入；不读 IA 按键 |

### 8.3 数据、统计与碰撞箱

| IA 26.2 源类 | 职责 | 处置策略 | FlyMe 目标模块与类 | 解耦改造要点 |
| :--- | :--- | :--- | :--- | :--- |
| `entity/misc/VehicleData` | 解析 `properties`/座位/碰撞箱/尾迹/武器 | 解耦移植 | `core/VehicleDefinition` + `adapter-262/definition/DefinitionLoader` | 保留 IA 骨架；新增平台经济/相机/高度/加力字段；`inventorySlots`/`weaponMounts` 容忍但不启用 |
| `item/upgrade/VehicleStat` | 26 个性能键与默认值 | 直接复用 | `core/ia/VehicleStat` | 保留全部键（含 `hud`/`dials`/`verticalSpeed`/`lavaFriction`）；不得删键导致 IA 数据误判 |
| `entity/misc/VehicleProperties` | 基础值 + 升级倍率 | 解耦移植 | `core/ia/VehicleProperties` | 删除 `getTotalUpgrade`/升级倍率；`get`/`getAdditive` 语义保持（平台无升级，倍率恒 1） |
| `entity/misc/BoundingBoxDescriptor` | 碰撞箱描述与编解码 | 直接复用 | `core/ia/BoundingBoxDescriptor` | 增加 `UnifiedHitbox` 包络/钳制；编解码不再走 IA 网络，改由 Manifest/ProxyConfig 承载 |
| `entity/misc/PassengerPositionDescriptor` | 座位/相机偏移 | 解耦移植 | `core/ia/SeatCameraConfig` | v1 只取索引 0 座位；`yaw/pitch/roll` 角度保留；`posture` 保留字段 |
| `entity/misc/TrailDescriptor` | 尾迹描述 | 解耦移植 | `core/ia/TrailEmitterConfig` / `VehicleDefinition.trails` | 固定翼带状尾迹与原版粒子尾迹共用声明；IA `length` 兼容 |
| `entity/misc/WeaponMount` | 武器挂点矩阵 | 不移植 | 无 | 武器禁用；字段仅在定义中容忍 |
| `entity/inventory/VehicleInventoryDescription` | 库存/武器/升级槽 | 不移植 | 无 | 平台不提供容器 GUI；字段容忍但忽略 |
| `AircraftStats` | 自定义 `CUSTOM_STAT` 注册 | 不移植 | `VehicleInstance.stats`（SavedData） | 铁律一：禁止注册 `CUSTOM_STAT`；统计改为实例字段 |
| `data/VehicleDataLoader` | 数据包加载器 | 不移植 | `DefinitionManager` + `PackZipLoader` | 平台改用 zip 包与原子热加载 |
| `data/UpgradeDataLoader` | 升级数据 | 不移植 | 无 | 升级系统不在 v1 范围 |

### 8.4 动画（mXparser）

| IA 26.2 源类 | 职责 | 处置策略 | FlyMe 目标模块与类 | 解耦改造要点 |
| :--- | :--- | :--- | :--- | :--- |
| `resources/bbmodel/BBAnimationVariables` | 17 个物理变量注册表 + mXparser 全局配置 | 直接复用 | `client/render/bbmodel/BBAnimationVariables` | 保持变量名与 `disableUlpRounding` 等配置；每帧 `set` 由平台遥测填充 |
| `resources/bbmodel/BBAnimator` | 按时间采样位置/旋转/缩放 | 直接复用 | `client/render/bbmodel/BBAnimator` | 不依赖 IA 实体；时间/变量由渲染状态传入 |
| `resources/bbmodel/BBAnimation` / `BBKeyframe` | 动画与关键帧表达式 | 直接复用 | `client/render/bbmodel/BBAnimation` / `BBKeyframe` | 保持 mXparser `Expression`；变量必须来自白名单 |
| `resources/bbmodel/BBModel` / `BBObject` / `BBMesh` / `BBFace` / `BBTexture` / `BBBone` / `BBCube` | BlockBench 图结构 | 解耦移植 | `client/render/bbmodel/*` | `BBTexture` 改为外部 PNG 动态纹理解析；`source` base64 忽略；`banner_` 网格 v1 跳过 |
| `resources/BBModelLoader` | 资源包加载 `.bbmodel` | 解耦移植 | `client/render/bbmodel/BBModelLoader` + `ClientModelCache` | 平台按 SHA-256 从服务器分发字节；保留 classpath 开发回退与限次缺失日志；不移植 IA 资源包监听 |

### 8.5 渲染与 LOD

| IA 26.2 源类 | 职责 | 处置策略 | FlyMe 目标模块与类 | 解耦改造要点 |
| :--- | :--- | :--- | :--- | :--- |
| `client/render/entity/renderer/VehicleEntityRenderer` | 世界实体渲染、相机/阴影/提交 | 解耦移植 | `client/render/ProxyModelRenderer` | 不再按 `EntityType` 注册 renderer；按代理实体动态解析模型；`submitCustomGeometry` 路径保持一致 |
| `client/render/entity/renderer/AircraftEntityRenderer` | IA 具体载具渲染注册 | 不移植 | 无 | 由动态 `ProxyModelRenderer` 统一承载，禁止每个载具一个 renderer |
| `client/render/entity/renderer/utils/BBModelRenderer` | 按骨骼渲染 BlockBench 网格 | 直接复用 | `client/render/bbmodel/BBModelRenderer` | 保持 `lod0`/`lod1` 骨骼切换、`banner_`/mesh 处理；LOD 距离来自 `model.lod_distance` |
| `client/render/entity/renderer/utils/ModelPartRenderHandler` | 可动部件（螺旋桨/炮塔/横幅）绑定 | Phase 3 解耦移植 | 计划 `client/render/bbmodel/ModelPartRenderHandler` | v1 仅骨骼动画；Phase 3 支持可动部件；武器/横幅不启用 |
| `client/render/entity/renderer/utils/DeferredRenderBuffer` | 延迟顶点提交到 `SubmitNodeCollector` | 直接复用 | `client/render/DeferredRenderBuffer` | 保持 `submitCustomGeometry`；禁止 raw OpenGL |
| `client/render/entity/renderer/utils/BBModelRenderer.VertexConsumerProvider` | 渲染类型选择 | 直接复用 | `BBModelRenderer` 内部 | 使用 26.2 `RenderTypes.entityCutoutCull`/`entityCutout`，与 Sodium/Iris 兼容 |

### 8.6 相机与输入

| IA 26.2 源类 | 职责 | 处置策略 | FlyMe 目标模块与类 | 解耦改造要点 |
| :--- | :--- | :--- | :--- | :--- |
| `client/MouseFlight` | 鼠标转向、自由视角、准星偏移 | 直接复用 | `client/camera/MouseFlight` | 适配原版代理根载具；保留 `CROSSHAIR_HEIGHT=0.33`、自由视角按键；键位改平台命名空间 |
| `client/VehicleCameraTransform` | 第一人称相机偏移/旋转 | 直接复用 | `client/camera/VehicleCameraTransform` | 座位/相机偏移来自 `ProxyConfigPayload`；保留四元数变换 |
| `mixin/client/CameraMixin` | 第三人称距离、准星偏移、裁剪 | 直接复用 | `client/mixin/CameraMixin` | 仅对平台代理生效；`isDetached` 与第一人称分支保持 |
| `mixin/client/CameraAccessorMixin` | 访问 `calculateFov` | 直接复用 | `client/camera/CameraFovAccess` + `CameraMixin` | 以接口/`@Shadow` 方式替代 accessor 命名冲突 |
| `client/KeyBindings` / `MultiKeyMapping` | IA 键位 | 不移植 | `client/camera/MouseFlight` 自带平台键位 | 只保留鼠标飞行/自由视角两个平台键位；不迁移 IA 全部键位 |

### 8.7 明确排除的 IA 内容（铁律一 / D14 / FR-01）

| IA 26.2 源类/包 | 排除原因 | 替代 |
| :--- | :--- | :--- |
| `Entities` / 自定义 `EntityType` | 会污染客户端 registry 同步 | 原版 `minecraft:happy_ghast` / `minecraft:minecart` 代理 |
| `Items` / `item/*`（`AircraftItem`、`VehicleItem`、`WeaponItem` 等） | 注册物品，破坏原版客户端兼容 | 载具由 GUI 定义/实例驱动，不进入物品栏 |
| 合成表 / `DataLoaders` | 依赖自定义物品与注册表 | 平台研发/制造材料由包声明，服务端 GUI 扣料 |
| `Sounds` / 自定义 `SoundEvent` | 注册 `SoundEvent` 属铁律一禁止 | 客户端 `SoundEvent.createVariableRangeEvent`（不注册）+ 本地 `sounds.json`；音频来自 IA GPL-3.0 套件，包配置 `sound` |
| `WeaponRegistry` / `WeaponRendererRegistry` / `combat/*` / `ProjectileUtilMixin` | 武器不在 v1 范围，且依赖自定义实体/物品 | 无 |
| `AircraftStats` / `CUSTOM_STAT` | registry 污染（铁律一） | `VehicleInstance.stats` 持久化字段 |
| `screen/VehicleScreenHandler` / `MenuType` | 会注册菜单类型；GUI 全走 HiOre | HiOre 8 屏 GUI（`GUI_DESIGN_MAPPING.md`） |
| `network/NetworkManager` / IA 自定义网络 | 与平台协议 v4 冲突 | 平台 `VehicleProtocol` + `VehicleNetworking` |
| IA 自定义 `ParticleType` / 粒子 | D14 仅原版粒子；注册 `ParticleType` 属铁律一禁止 | 固定翼用客户端半透明尾迹几何，其他尾迹用原版 `ParticleTypes.FIREWORK`，发射点来自 `trails` |
| IA 自定义 HUD/仪表盘（`client/OverlayRenderer`、`hud/*`） | D10 通过 HiOre 全视口层显示单角无框仪表，缺少兼容版本时保留 Fabric 文字 HUD | 复用现有速度、资源、飞行与地面遥测，不增加通道 |

---

## 9. `GROUND` 地面载具解析器与 `Mcoo-Flight-Simulator` 软兼容扩展点

### 9.1 物理求解器策略接口（core，纯 Java）

Phase 2/3 必须在 `flymetothemcoo-core` 引入（或等价命名）以下纯 Java 契约，使包加载、网络、持久化与具体物理解耦：

```java
package dev.flymetothemcoo.core.physics;

public interface VehiclePhysicsSolver {
    VehicleType type();

    /** 服务端每个游戏 tick 调用一次；输入已 clamp，输出写回求解器内部状态。 */
    void step(VehiclePhysicsInput input);

    VehiclePhysicsState state();

    void restore(VehiclePhysicsState saved);

    void setMaxAltitudeY(double maxAltitudeY);

    void setFuel(float fuel);

    void setHealth(float health);
}

public interface VehiclePhysicsSolverFactory {
    VehicleType supportedType();
    VehiclePhysicsSolver create(VehicleDefinition definition, VehicleInstance instance);
}
```

- `AIR` 求解器：`AirPhysicsSolver`，完整移植 IA 26.2 `AircraftEntity`/`EngineVehicle`/`VehicleStat` 与 `flight_profile`（`AIRPLANE`/`ROTORCRAFT`/`AIRSHIP`/`QUADCOPTER`）。
- `GROUND` 求解器：`GroundPhysicsSolver`（P6-1 已落地）。使用矿车代理；`ground` 节可选地覆盖三套剖面模板（`STREET`/`RACE`/`OFFROAD`），实现油门/脚刹/停稳倒车、手刹漂移（纯耗散，无 Boost）、方块摩擦/涉水、速度敏感转向、四轮坡度姿态、动态俯仰/横滚、悬挂与真实重力；不套用升力/滑翔/风。
- 选择规则：`VehicleType` 决定工厂；`flight_profile` 只决定 AIR 内部的控制方程；**禁止按 `definition.id()` 分支**。
- `VehicleRuntime` 只依赖 `VehiclePhysicsSolver`；`VehicleSimulation` 可作为 `AIRPLANE` 的首个实现，Phase 3 重命名/包装为接口实现，调用方不改。
- 服务端权威不变：求解器只在服务端主线程运行；客户端不上传位置/速度，只发送 `ControlPayload` 或协商后的 `ControlAxesPayload`。

### 9.2 飞行附属 API 1.2

1. 客户端主线程每 tick 在握手通过、本地驾驶、AIR 且 `flight_simulator.supported` 时采样。自主 `IndependentFlightSimControlProvider` 需要有效遥测（距上次接收不超过 10 个客户端 tick）和真实剖面，按 `isActive(context)` 判断；之后尝试所有普通 Provider，忽略旧实例开关。各组按注册顺序，首个返回 true 且写入有效输入者胜出。失败丢弃暂存输入和临时 Camera 请求，全部失败回退原生。旧模拟器检测仍兼容 `elytra_flight_simulator`。
2. API 1.0 的 `VehicleInputSink.set` 和 `v4/control` 原样保留。高级模式要求 Hello 能力 bit4 和 Ack 特性 bit6、Fabric 可发送 `v4/control_axes` 且服务端允许该实例。新帧不传位置、速度、姿态，不支持时不暴露高级 Sink。两通道共享驾驶员校验、限流、单调 seq 与超时，切回旧帧即退出高级模式。
3. `AdvancedVehicleInputSink.setAxes` 各轴均为 [-1,1] 无量纲输入。正 yaw 向右（MC yaw 增）、正 pitch 低头、正 roll 右倾。空中独立角速度按包的 yawSpeed、pitchSpeed、rollFactor / 10（度/tick），三者均须有限且为正；零输入无主动旋转，风、地面回正和动力约束仍有效。地面可转向，俯仰与横滚保留接地保护。高级模式禁用自动压坡和俯仰稳定器。
4. AIRPLANE 允许连续横滚，显示角归一至 [-180°,180°)，俯仰 ±75°，油门每 tick 改变目标功率 0.1 × 输入，零保持，负值减速，brake 全刹。HELICOPTER、ROTORCRAFT 限俯仰和横滚各 ±48°，油门为垂直推力，零不追加升降，沿用剖面动力与升力，ROTORCRAFT 用油门预旋（未满转时每 tick 改变 0.05 × 油门 − 0.035），brake 不参与。无纵向翻转和自动悬停。其他剖面只支持旧输入。
5. Camera 请求限当前 Provider 的 sample 调用与本地实例，只有胜出者生效。同一时刻单持有者，显式 close、落选、失效、下机、换车、断线或换世界时释放。临时策略复用现有 Camera 与 FA 同步路径，抑制 MouseFlight，不写入 client.json，释放后读取最新偏好。
6. `v4/pilot_telemetry` 只给支持该通道的驾驶员，以实例 UUID、原有 `ProxyTelemetryPayload` 和 `HudPayload` 组成同 tick 的一帧，代替该驾驶员的两帧（至多 10 Hz）。其余追踪者仍只收到公开遥测，旧客户端继续收原帧。客户端按实体、实例和驾驶位匹配。状态按姿态回放时钟和 `partialTick` 选最近已到达的离散样本，不预测资源值。旧服无带身份的帧时不公开驾驶状态。`powerAvailable()` 对应服务端燃料和耐久许可，`powered()` 表示许可成立且同帧平滑引擎功率大于零。会话结束恢复数值面板，保留玩家配置。
7. `v4/proxy_flight_limits` 随配置按 `canSend` 同步实体 ID、实例 UUID、失速参考、平台极速、绝对 Y 上限、普通模式最大俯仰和滚转、碰撞安全速度和地面滑行速度。速度用 m/s，角度用度，Y 用格。旧服或不适用项为 `NaN`。高级姿态限制仍以 `currentControlCapabilities()` 为准。
8. `limits.stall_speed` 是可选的固定翼失速告警参考值，单位 m/s，必须有限且在 `(0, 55]`。未声明不估算。该字段不改变物理、包版本或现有默认值。包内非法值按单包隔离处理。
9. 在高级轴能力上另行协商 Hello bit5 与 Ack bit7 后，空中的 `AIRPLANE` 对 `v4/control_axes` 使用机身局部轴角速度，支持连续俯仰与横滚。服务端仍以已验证输入驱动四元数姿态，按原遥测格式同步角度。缺少机身轴能力时，姿态限幅按上文第 4 条执行。
10. 在高级轴能力上另行协商 Hello bit6 与 Ack bit8 并可发送 `v4/control_rotor_axes` 后，`HELICOPTER` 可使用 `setRotorAxes`。空中机身轴支持连续俯仰与横滚。横移正值向航向右侧，工作转速下满输入目标为 6 m/s，单 tick 横向速度改变量上限为 0.045 blocks/tick。接近水平而松开横移后短暂减速。旧高级 Sink 的默认方法退回 `setAxes`，沿用对应剖面限幅。
11. Camera 句柄支持 `setThirdPersonOffset`、`setViewPitchOffset` 与 `setViewPitchLocked`。临时位置偏移按当前镜头基底处理，横向和高度限 ±8 格、距离限 ±16 格，合成位移沿视觉碰撞路径裁剪。视线俯仰限 ±80°。锁定相对机身俯仰需请求跟随俯仰，前视取镜像，水平环顾仍可用。调用、仲裁与释放范围同第 5 条。
12. API 1.7 新增绝对总距通道与旋翼遥测：`setCollectiveAxes(collective, yaw, pitch, roll)` 仅在 `FlyMeApi.collectiveAvailable()` 为 true 且当前载具能力匹配时使用，首轴为 `0..1` 绝对总距；`currentRotorStatus()` / `rotorStatus(instanceId)` 和 `setRotorLook(yaw, pitch)` 只读或只影响镜头，不授予控制权。所有数值在 `RotorStatus` 构造器归一化到 `[0,1]`，非有限值归零。新增能力全部为 additive（默认方法或新增静态查询），1.6 附属无需改动。

### 9.3 GROUND 地面物理与驾驶反馈（P6-1 / P6-2）

- `type=GROUND` 包使用矿车代理、黄色发光、经济/制造/召唤/维修/加注与统一碰撞箱；不注册任何新实体/物品，符合铁律一。完整字段见 §4.10。
- `GroundPhysicsSolver` 以服务端 20 Hz 权威步进（`dt=0.05s`）：油门/脚刹/停稳切倒车、手刹漂移（`driftGrip` 低横向抓地 + `driftYawGain`，松手无任何提速）、方块摩擦与涉水衰减、速度敏感转向、四轮坡度姿态（≤7°/tick）、动态俯仰/横滚、悬挂行程与车轮积分、真实离地重力。
- `GroundStepResolver` 仅在 `blockedX||blockedZ`、`stepHeight>0` 且接近地面时尝试跨越：目标包络最高支撑面必须落在 `(0, stepHeight+0.02]`，并验证抬升后车体净空；垂直目标以 `climbSpeed` 限幅的余弦弧抬升。
- `VehicleRuntime` 对 `GROUND` 按 `wheelPositions` 做 4 点高度采样与脚下方块摩擦/涉水采样；无人静止休眠时复用上次采样（每 20 tick 复检），距最近玩家 >96 格回落单点采样。
- GUI 不显示模拟飞行开关；`afterburner` 对地面求解器不生效。
- **地面键位（P6-2）**：`W` 与 `Space` 任一或同时按下均为 `throttle=+1`（绝不叠加）；`S` 在未按前进时发送 `throttle=-1, brake=false`，由求解器先脚刹停稳再自动倒车；`W`+`S` 为 `throttle=0, brake=true` 双踩紧急制动；`A`/`D` 左/右转（左正）；`Left Shift` 为手刹/漂移；`W`/`Space` 与 `Shift` 同按时原地锁车蓄力（`launch_charge_seconds`），松开 `Shift` 且仍给油时按 `launch_speed_ratio` 弹射；Space 或 `W + Shift` 长按触发 pack 声明的地面 rev 循环（点按短轰、长按持续动态拉转）；`R` 下车；`G` 在地面载具上改为喇叭请求（不再触发起落架）；`L` 沿用灯光总开关；鼠标不接管地面转向/俯仰，保持自由观察。
- **地面网络（P6-2）**：`v4/control_ground` 承载 `handbrake`，旧客户端继续发 `v4/control`（服务端默认 `handbrake=false`）；`v4/horn` 由服务端校验 owner/驾驶位并执行 8 tick 冷却；`v4/proxy_ground_telemetry` 仅对 GROUND 且 `canSend` 的客户端以 ≤10 Hz 发送，`launchCharge` 量化打包在既有 `flags` 高位（bit 5..12），帧仍是 11 float + varint，旧客户端可继续解码并忽略未知位；客户端插值后驱动动画/灯光/HUD/轮胎粒子。地面 rev 通过 `v4/proxy_sound_rev` 声明包内 key，OGG 本身走既有内容寻址音效资产，不新增任何 SoundEvent。
- **地面动画/灯光（P6-2/P6-8）**：§4.3.2 的 20 个地面变量每帧写入；`LightEvaluator` 新增 `headlights`（不依赖 AGL）、`brake_lights`（脚刹或手刹）、`reverse_lights`（倒车）、`turn_left_light`/`turn_right_light`（自动转向，双闪覆盖）与 `hazard_light`（耐久 `<20%`）变量；`VehicleLightRenderer` 支持 `objectName` 命中骨骼组并从 `blendableComponents[].pos` 挂载左右双大灯/尾灯的 flare 与 beam。自动信号位打包在 `v4/proxy_ground_telemetry` 的 `flags` bit 13..15（`FLAG_TURN_LEFT`/`FLAG_TURN_RIGHT`/`FLAG_HAZARD`），帧布局仍是 11 float + varint，v4 旧客户端忽略未知高位；无人停放的受损载具由低频追踪遥测与初始同步持续广播双闪状态。
- **地面 HUD（P6-2/P6-8）**：漂移、高速急刹或弹射蓄力（`launchCharge>0.15`）每 2 tick 在后轮生成原版 `CAMPFIRE_COSY_SMOKE`/`SMOKE`；车速 >5 m/s 时每 3 tick 生成原版 `BLOCK` 尘土（脚下空气跳过）；HUD 显示 m/s、km/h、油量、耐久、`REV`/`BRAKE`/`DRIFT`/`HANDBRAKE`/`HAZARD`/`◀`/`▶`/`LAUNCH n%`/`LAUNCH READY`/`LIGHTS` 状态标签，隐藏高度/油门等纯飞机项。`setVehicleHudPanelVisible(false)` 对地面角落数值同样生效，顶部低油/低耐久告警条仍独立显示。

### 9.4 地面附属 API 1.3（P6-10）

- `flymetothemcoo-api` 1.3 新增 `GroundVehicleStatus`、`GroundVehicleParams`、`GroundControlContext`、`GroundInputSink` 与 `GroundControlProvider`；仅使用 JDK 标准库，保持 API 1.0–1.2 源码与二进制兼容。
- 只读查询：`FlyMeApi.currentGroundStatus()`/`groundStatus(instanceId)` 返回本机驾驶或附近已追踪 `GROUND` 实例的轮速、轮转角、方向盘、滑移角、动态俯仰/横滚、四轮悬挂、`launchCharge`、信号/制动状态与有符号前向速度；`currentGroundParams()`/`groundParams(instanceId)` 返回 `v4/proxy_ground_config` 同步的剖面与包线。AIR、未知实例、旧服与未收到地面遥测时返回 `Optional.empty()`。
- 地面控制：`GroundControlProvider.sample(context, sink)` 仅通过 `GroundInputSink.set(throttle, steer, brake, handbrake)` 提交归一化轴（油门正前进/负刹车倒车，转向正左/负右，平台限幅 `[-1,1]`、非有限归零）；`triggerHorn()` 与 `setRevving(boolean)` 仍受服务端 8 tick 喇叭冷却、驾驶位校验与包内 `sound.loop_profile.rev` 约束。
- 采样与回退：客户端每 tick 在握手通过、本地驾驶受管 `GROUND` 且遥测新鲜时按注册顺序尝试 `isActive` → `sample`；返回 true 且至少一次 `sink.set(...)` 才采纳，异常/未写入/落选继续下一个 provider；全部失败无缝回退原生 `GroundControlMapper`（`W` 油门、`Space` 专用脚刹、`S` 刹车/倒车、`A/D` 转向、`Left Shift` 专用漂移手刹、`W+Space`/`W+Shift` 弹射起步、`G` 喇叭、`L` 车灯、`R` 下车；包声明 `sound.loop_profile.rev` 时由 `GroundAutoRevLogic` 自动轰油门，`setRevving(true)` 仍优先）。
- 控制权与镜头：赢家跨 tick 保持；换车、下机、断线、注销或本 tick 无赢家时对上一赢家精确调用一次 `onControlLost()`。`FlyMeApi.requestCameraOverride(...)` 可在 `sample` 期间申请临时 `CameraFollowOptions`，由 `McooFlightSimCompat` 的地面租约路径与飞行租约隔离管理，失权时先释放镜头再回调。
- 兼容性：`ProxyGroundConfigPayload`/`ProxyGroundTelemetryPayload` 均为 `canSend` 门禁的可选通道，不改变既有 `proxy_config` 与 `proxy_telemetry` 线格式；无 Provider 注册时地面输入路径逐字节保持 P6-9 行为。

---

## 10. Phase 2 / 3 / 4 / 5 / 6 验收映射与冻结清单

### 10.1 冻结清单

| 项 | 冻结值 | 校验点 |
| :--- | :--- | :--- |
| 本规格版本 | `v1.37`（2027-01-01） | `tools/docs_check.py` 将其纳入 ACTIVE_DOCS |
| 网络协议 | `4` | `ClientHelloPayload`/`ServerHelloAckPayload` 实现且拒绝 v2/v3；v4 客户端注册旧版丢弃接收器 |
| 定义 schema | `4` | `vehicle.jsonc` 解析、1/2/3 迁移、废弃字段规则 |
| 载具包格式 | `1` | `manifest.json` + `entry` + 严格目录 |
| SavedData | `3` | `schema_version=3`；实例 toggles/stats/actuatorFlags、`tuning`（含稀疏高级轴）、`appearance`（稀疏外观）、玩家收藏/提交集合 |
| IA 基线 | 26.2（`.research/ia-262-src/ImmersiveAircraft-26.2`） | 类映射表与真实字段一致 |
| 许可 | 平台 GPL-3.0-only；包数据独立许可 | manifest `author`/`license` 强校验 |

### 10.2 Phase 2 — 载具包引擎与资产分发层

验收项（全部通过才算退出）：

- [ ] 解析 `manifest.json(c)` + `vehicle.jsonc`（JSONC、重复键、未知键、大小/深度上限）。
- [ ] `<pack_id>:<vehicle_id>` 命名空间、保留命名空间、重复 ID 字典序判定。
- [ ] zip 安全：16 MiB/32 MiB/8 MiB/64 条目/深度 6/压缩比 200:1/符号链接/路径穿越/可执行内容。
- [ ] `.bbmodel` ≤ 4 MiB、面数 ≤ 3000、`meta`/`resolution`/`textures`/`elements`/`outliner` 校验；外置 PNG 魔数/IHDR ≤ 2048。
- [ ] 单包隔离 + 单包原子快照 + 失败保留旧快照 + 首次失败跳过。
- [ ] D13：下机 → `ProxyRemovePayload` → 实例/制造/解锁/收藏清理 → 清缓存，零返还。
- [ ] Manifest 资产索引按 SHA-256 去重；`AssetDataPayload` 无定义绑定，只发唯一内容。
- [ ] 客户端按 `serverCacheKey` 隔离缓存、SHA-256 校验、断线清理、重连零差量。
- [ ] 证据：坏包/穿越包/重复 ID/超大模型/超大纹理/符号链接各一组实测日志。

### 10.3 Phase 3 — IA 核心完整移植与多模型渲染

- [ ] `VehiclePhysicsSolver` 接口落地；`AIRPLANE` 行为与 IA 26.2 官方 `bamboo_hopper`/`biplane` 参数可复现。
- [ ] `VehicleStat` 全部 26 键（含 `verticalSpeed`/`hud`/`dials`/`lavaFriction`）解析与默认值一致。
- [ ] 统一 AABB、`blocksBuilding`、`Level.isUnobstructed` 回滚与原版客户端实测（T3 结论保持）。
- [ ] `BBAnimationVariables` 17 变量 + mXparser；`lod0`/`lod1` 骨骼按 `model.lod_distance` 切换。
- [ ] `MouseFlight`/`VehicleCameraTransform`/`CameraMixin`；第一/第三人称距离与准星偏移按包配置生效。
- [ ] 动态 `entityId ↔ definitionId` 渲染，无任何按代理实体类型/载具 ID 硬编码模型。
- [ ] 加力（speed/fuel multiplier）与实例开关持久化；`flight_profile` 四类 AIR 控制可运行。
- [ ] Sodium/Iris 实机；原版客户端零 registry/payload 报错。

### 10.4 Phase 4 — 平台级 8 屏 GUI、经济与安全收口

- [ ] 按 `GUI_DESIGN_MAPPING.md` 1:1 实现 8 屏；语言/过滤/收藏/统计弹窗数据来自 `GuiStatePayload`。
- [ ] 背包红/绿全量校验；`SUBMIT_MATERIALS` 原子扣料；`CRAFT` 即时；`REPAIR`/`REFUEL` 单次原子。
- [ ] 实例 toggles/stats、玩家 favorites、D13 清理与 GUI 刷新。
- [ ] GUI 令牌桶、requestId 去重、Control 25/s、Sync 1/5s、Manifest 1/5s；超限返回结构化 `ResultCode`。
- [ ] 无 `DESTROY`；owner-only、距离/维度/空中/空间校验完整。
- [ ] HiOre 缺失时 Garage/预览不可用但驾驶/HUD/世界渲染正常（T4 结论保持）。

### 10.5 Phase 5 — 兼容压测与正式发布

- [ ] 原版 + 装 mod 混服稳定；Sodium/Iris 复验；100 实例 tick 仍 < 1 ms（沿用 T5 口径）。
- [ ] 资产分发：单玩家 256 KiB/tick、2 资产/tick；全服 1 MiB/tick；100 客户端冷加入不饥饿。
- [ ] 移除 Phase 2 过渡 legacy 目录支持；`flymetothemcoo:` 内置回退仅 devHooks，不进入发布 jar 资产。
- [ ] `LICENSE`/`NOTICE`/`fabric.mod.json`/打包策略一致；平台 jar 零第三方载具模型。
- [ ] `docs/evidence/` 留存最终性能/带宽/双端/合规证据。

### 10.6 Phase 6 — GROUND 与示例包生态

- [x] `GroundPhysicsSolver` 实现并接入 `VehiclePhysicsSolverFactory`；不改包加载/网络/持久化。
- [x] 矿车代理统一 AABB/座位/相机/经济全链路可用；GROUND 默认隐藏模拟飞行。
- [x] 提供 `vehicle.example.jsonc` 与 `schema/vehicle.schema.json`（与本文件字段一致）。
- [x] 至少 1 个独立示例载具包（AIR）与 3 个 GROUND 载具包（STREET/RACE/OFFROAD）；均以 `.zip` 投放、不内置 jar。
- [x] 独立示例包许可声明完整；三款地面包声明 CC-BY-4.0 并在 `CREDITS.txt` 预留原作者署名位；IA 派生资产保留 GPL-3.0 署名。

### 10.7 Playtest Round 7 — 平台运行时契约（2026-12-11）

- [x] FMM 代理实体服务端追踪与客户端渲染均放宽到 **12 区块（192 格）**；非代理实体保持原版 `clientTrackingRange` 与 `shouldRenderAtSqrDistance`。
- [x] MC 26.2 长矛 `LivingEntity.stabAttack` 的强制下马分支仅对 FMM 代理骑手返回 false；玩家 R/原版 Shift 下车、服务端收纳、死亡与断线路径不变。
- [x] 全部 GUI 弹窗关闭按钮消费当前点击周期；底层卡片必须 `pointerDown` 命中后才可 `pointerUp` 激活，关闭后 2 tick 内禁止叠层重开。
- [x] 解锁/维护材料单行最多 10 槽；`MAX_CRAFT_MATERIALS = MAX_REPAIR_MATERIALS = 10`，第 11 种以 `MATERIALS_TOO_MANY` 拒绝。
- [x] 设置页左列“操作 + 模型”、右列 2×9 共 18 键位；18 个键位槽底边 < 恢复默认按钮顶边 < 800×450 面板底边。
- [x] 鼠标转向默认死区 `0.005`；1° 误差输入 `0.05`、20° 满舵；地面滑行由 `ground_taxi_speed` 精确收敛且不受地面摩擦漂移。
- [x] 7 包名称无括号/涂装名；加力 `speed_multiplier` 实测约 2× 稳态极速（±5%），`fuel_multiplier` 油耗 ≥2×；每包材料种数 ≤10。

---

## 附录 A：规范性引用

- `AGENTS.md`：铁律一至十二、模块边界、提交前自检。
- `REQUIREMENTS.md`：D1–D17、FR-01–FR-14、NFR-01–NFR-06。
- `GUI_DESIGN_MAPPING.md`：8 屏坐标、HiOre 组件、红/绿材料预览与开关布局。
- `HIORE_MODEL_PREVIEW.md`：`OreModelPreview`/`IModelPreviewHandle`/`IModelPreviewRenderer` 契约与 LGPL 边界。



## 附录 B：术语

| 术语 | 定义 |
| :--- | :--- |
| 载具包（Vehicle Pack） | 一个 `.zip`，1 包 1 载具，含 manifest、定义、模型、纹理与可选语言文件 |
| 载具定义（Vehicle Definition） | `vehicle.jsonc` 解析后的不可变数据；服务端为唯一事实源 |
| 载具实例（Vehicle Instance） | 玩家拥有/制造出的具体载具，含 UUID、耐久、燃料、位置、开关与统计 |
| 代理实体（Proxy Entity） | 承载载具位置/碰撞箱的原版实体；AIR 幼年快乐恶魂、GROUND 矿车 |
| 统一碰撞箱（Unified Hitbox） | 由 `boundingBoxes`/`hitbox` 推导并映射到代理实体的服务端权威 AABB |
| 未装客户端（Vanilla Client） | 未安装本 mod 的原版 26.2 客户端；仅观察代理实体 |
| 包格式（pack_format） | 载具包目录/清单布局版本，独立于 schema/协议/模型格式 |

---

## API 1.11 · 地面驾驶反馈

仅声明驱动布局的车辆在驾驶员请求动态驾驶时提供。服务端按现有 HUD 节拍（最高 10 Hz）向支持 `pilot_wheel_feedback` 的驾驶员单播，原控制帧与车包格式不变。UUID、实体 VarInt、模拟 tick VarLong（服务端世界 `gameTime`，与 `GroundVehicleStatus.serverTick()` 不同纪元，仅用于本通道的单调性与间隔比较）、失控布尔值、偏航角速度（度/秒 float），随后固定 FL/FR/RL/RR 各一字节标记（位 0 接地、1 驱动、2 抱死）和有符号 short 滑移率（除以 32767）。客户端超过 6 tick 无更新、实例不符或离开驾驶位时返回空。驱动布局中的 `4WD` 统一由 `AWD` 表示，`front_torque_ratio` 可取 `0.05–0.95` 以表达前后扭矩分配。

`FlyMeApi.getGroundWheelTelemetry(entityId, partialTick)` 返回最近完整采样，不插值离散控制信号。滑移率为服务端根据逐轮驱动力、制动力和附着预算估算的轮缘速度相对地速差，沿行驶方向归一到 [-1,1]，正为空转、负为制动；离地归零。地面材料沿用求解器的前后轴平均抓地。`spinning` 直接读取服务端失控状态，独立于附属预警。

特技驾驶前进时，反向踏板在停稳前与脚刹按相同制动力处理。先计算纵向速度和接地轮抱死，再求解转向。松油、未抱死制动保留随路面和速度变化的转向响应。按接地前轮的抱死比例降低有效舵角，两前轮全部抱死时保留 20%；解除抱死即恢复。无逐轮数据时不凭踏板力度推断前轮抱死。网络反馈仍只读，不依赖客户端是否订阅。

失控中按 FWD、RWD、AWD 的前后扭矩份额和差速锁分配驱动请求。四轮按各自支撑、路面、载荷和抓地上限计算实际牵引力与轮缘超速，每轮等效惯量取车重的 1.5%，超速上限 20 m/s。前轮牵引力沿实际转向投影，后轮沿车身纵轴，离地轮不贡献牵引力。持续给油允许车身从倒滑过零重新前进，不挂倒挡、不蓄力。轮缘超速降到 0.1 m/s 以下且车身稳定即可在行驶中恢复操控，无需等车身和轮胎停转。旧包未声明驱动布局时保留惯性滑行。逐轮反馈独立，车包 `wheel_spin` 仍为共用动画通道。

*v1.40（2027-01-02）*
