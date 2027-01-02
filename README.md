<p align="center">
  <img src="docs/assets/readme-banner.png" alt="Fly Me to the Mcoo — 面向 Minecraft Java Edition 26.2 的通用陆空载具平台" width="100%"/>
</p>

<p align="center">
  <strong>面向 Minecraft Java Edition 26.2（Fabric）的通用载具平台</strong><br/>
  服务端权威 · 载具包热加载驱动 · 零同步注册表污染 · 纯原版客户端直连
</p>

<p align="center">
  <img alt="Minecraft 26.2" src="https://img.shields.io/badge/Minecraft-26.2-52A535?style=flat-square"/>
  <img alt="Fabric" src="https://img.shields.io/badge/Loader-Fabric%200.19.3%2B-DBD0B4?style=flat-square"/>
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-ED8B00?style=flat-square"/>
  <img alt="Version 26.91.173+26.2" src="https://img.shields.io/badge/Version-26.91.173%2B26.2-2F80ED?style=flat-square"/>
  <img alt="API 1.13" src="https://img.shields.io/badge/Public%20API-1.13-6E56CF?style=flat-square"/>
  <img alt="License GPL-3.0-only" src="https://img.shields.io/badge/License-GPL--3.0--only-B42318?style=flat-square"/>
</p>

<p align="center">
  <a href="https://github.com/McooServers/FlyMetotheMcoo/releases">下载 Releases</a> ·
  <a href="https://github.com/McooServers/FlyMetotheMcoo/wiki">完整文档 Wiki</a> ·
  <a href="https://github.com/McooServers/FlyMetotheMcoo/wiki/Vehicle-Pack-Quickstart">载具包制作教程</a> ·
  <a href="https://github.com/McooServers/FlyMetotheMcoo/wiki/Flight-Control-API">飞行 API 1.13</a> ·
  <a href="https://github.com/McooServers/FlyMetotheMcoo/wiki/Ground-Vehicle-API">地面 API 1.13</a>
</p>

---

**Fly Me to the Mcoo** 是一套以「载具包（Vehicle Pack）」为核心驱动的 Minecraft 26.2 陆空载具平台。平台本体不内置第三方载具模型，也不注册任何参与网络同步的自定义实体、物品、方块或粒子——服务端使用原版实体代理并裁决全部物理与经济逻辑，装了 Mod 的客户端可体验完整的 3D Blockbench 模型、骨骼动画、音效、双工坊界面与 HUD，而**未安装任何 Mod 的纯原版 26.2 客户端也能无缝直连服务器**。

## 核心亮点

### 平台架构与联机安全
- **服务端权威**：位置、物理、耐久、燃料、解锁、制造、维修、召唤与收纳全部由服务端裁决，客户端仅发送输入与操作请求。
- **零注册表污染**：不向同步 registry 注册任何内容，纯原版客户端直连不报协议错误；资产按当前服务器隔离缓存并经 SHA-256 差量同步（默认 256 MiB LRU 配额）。
- **1 包 1 载具热加载**：模型、贴图、动画、物理、灯光、音效与材料全部封装在单个 `.zip` 中，放入 `config/flymetothemcoo/packs/` 后执行 `/flymetothemcoo reload` 即刻生效，单包异常自动隔离。

### 航空与地面载具物理
- **全谱系飞行剖面**：固定翼采用统一 Simcade 气动物理（横滚偏转升力、有符号迎角/侧滑角、软失速改出、诱导阻力能量感、三轴角惯性、5 大机种模板与老包自动推导、原生 HUD `AoA`/`G`/`STALL` 提示与高 G 翼尖涡流增强）；另支持飞艇、旋翼机、四旋翼、直升机与航天器（可配彩色喷口、起降程序、三轴悬停与转向惯性滑行），内置油门响应引擎声与鼠标飞行。
- **地面三剖面与真实路感**：提供 `STREET` / `RACE` / `OFFROAD` 三种剖面与 4 类轮胎（`ROAD` / `RACE` / `OFFROAD` / `SNOW`），支持长行程悬挂、1 格越障限高与平滑吸震、砂砾/沙类松散路面阻力、原生轮式转向、手刹连续漂移、可选动态漂移失控、原地拉转弹射起步、自动轰油门声浪及入水即损。
- **服务端载具间 OBB 碰撞**：自动从 `.bbmodel` 提取地面完整车身与航空核心机身边界（支持 `collision_box` 覆写），相撞时按质量比安全分离并校验不穿墙，停放载具可被撞移，双方按相对法向速度扣耐久并在跌破 1% 时触发停机与全服摧毁播报（载具永不永久销毁，可维修恢复）。

### 机库与双专业工坊
- **HiOre 机库 GUI**：按 `V` 打开机库，在展厅查看 3D 模型，在底部工具栏打开载具目录、统计、维护和工坊。翻页跟随游戏窗口的实际边缘，支持 32∶9 窗口。设置页的 18 个键位与原版控制页双向同步。
- **高级改装工坊**：覆盖 29 项地面专业调校轴与 17 项固定翼气动/飞控/辅助调校轴（旋翼与航天器 5 轴），附带实时性能模拟读数、双曲线图（含固定翼升力曲线、姿态响应与过载包线）与四轮/机翼包线图，支持官方/载具包预设、跨存档自定义槽位、文件导入导出与 `FMTM2:` 分享码。
- **高级幻化工坊**：全部免费且纯客户端视觉渲染（零真光源方块与自定义粒子），支持灯组语义改色（安全灯与航行灯锁原厂）、地面双侧柔光贴地底盘氛围灯（`U`）、航空多瓣体积表演拉烟（`J`）及「屏蔽他人自定义灯光」开关。

---

## 前置与生态附属

本平台提供独立的纯 Java 公开契约模块 **`flymetothemcoo-api`（当前 API 1.13）**，支持第三方附属扩展飞控、地面高级驾驶、仪表、调校/外观编辑器与光影视觉效果。

| 项目 | 类型 | 一句话简介 |
| :--- | :--- | :--- |
| [HiOre](https://github.com/McooServers/HiOre) | 客户端可选前置（LGPL-3.0-only） | 面向 Minecraft Java Edition 26.2（Fabric）的原生 UI 前端框架，为机库、双工坊和无框驾驶仪表提供支持（需 `>= 26.101.119+26.2`，服务端无需安装） |
| [Mcoo Like Jagger](https://github.com/RSEGordon/Mcoo-Like-Jagger) | 客户端附属 | 面向本平台的特技飞控与地面高级驾驶附属，提供特技轴操纵、辅助回正、悬停、漂移控制与跟踪镜头 |
| [Mcoo Flight Simulator](https://github.com/RSDPolarbear/Mcoo-Flight-Simulator) | 生态附属 | 提供 Minecraft 模拟飞行相关的插件与扩展支持 |
| [Clair de Mcoo](https://github.com/RSEGordon/Clair-de-Mcoo) | 客户端光影附属 | 面向 Fabric 与 Iris 的光影视觉增强附属，提供体积光、PBR 反射、折射与飞行尾迹效果 |

---

## 环境要求

| 组件 | 最低要求 | 说明 |
| :--- | :--- | :--- |
| Minecraft Java Edition | **26.2** | 服务端与客户端一致 |
| Java | **25** | 运行环境 |
| Fabric Loader | **>= 0.19.3** | 服务端与装 Mod 客户端 |
| Fabric API | **>= 0.153.0+26.2** | FlyMe 本体的最低要求。使用机库的客户端建议按 [HiOre 安装指南](https://github.com/McooServers/HiOre/wiki/Installation) 安装联测版本 `0.161.0+26.2` |
| HiOre（可选） | **>= 26.101.119+26.2** | 客户端机库和无框 HUD 需要，独立下载、从不内置 |

> 专用服务器**不需要、也不应安装** HiOre。未安装 HiOre 的客户端仍可正常看见载具模型、驾驶与使用基础文字 HUD，仅打开机库时会提示安装。

---

## 快速安装

前往 [Releases](https://github.com/McooServers/FlyMetotheMcoo/releases) 下载本体 `flymetothemcoo-26.91.173+26.2.jar`。升级时移走旧版本。玩家无需另装 `-api`、`-sources` 或 `-javadoc` 文件。

### 多人服务器
1. 安装 Fabric Loader `0.19.3` 或更高版本，以及适用 26.2 的 Fabric API `0.153.0+26.2` 或更高版本。
2. 将 `flymetothemcoo-26.91.173+26.2.jar` 放入服务端 `mods/`。
3. 将载具包 `.zip` 原样放入服务端 `config/flymetothemcoo/packs/`（不要解压，也不要多套一层文件夹）。
4. 启动服务器或在游戏内执行 `/flymetothemcoo reload`。

### 装了 Mod 的客户端（连接多人服务器）
1. 按上表安装 Fabric Loader、Fabric API 与本 Mod。使用机库、双工坊或无框驾驶仪表时，请把客户端旧版 HiOre 替换为 [HiOre `26.101.119+26.2`](https://github.com/McooServers/HiOre/releases/tag/v26.101.119%2B26.2) 或适用 26.2 的更新版本。下载 `hiore2.0-26.101.119+26.2.jar` 即可，无需示例 Mod。
2. 直接进服即可自动同步服务端载具包，**无需在客户端手动投放载具包**。

### 单人存档 / 局域网联机
1. 按上述客户端步骤装好依赖与本 Mod。
2. 将载具包 `.zip` 放入客户端游戏目录的 `config/flymetothemcoo/packs/`。
3. 进入存档即可使用；替换包后执行 `/flymetothemcoo reload` 热加载，开局域网时自动向客机同步资产。

### 纯原版 26.2 客户端
无需安装 Fabric 或任何 Mod 即可直接加入装有本 Mod 的服务器；载具以发光原版代理实体（空中幼年快乐恶魂 / 地面矿车）呈现，保证世界交互兼容，但不提供模型渲染、驾驶与机库功能。

---

## 示例载具包

下载 `public-example-packs.zip`，只解压外层。将需要的载具 ZIP 原样复制到 `config/flymetothemcoo/packs/`。

| 载具包 | 类型 | 许可与说明 |
| :--- | :--- | :--- |
| `双翼机_v1.1.0.zip` | 固定翼（AIR） | GPL-3.0-only，预设起降滑跑距离 |
| `竹跃机_v1.1.0.zip` | 旋翼/轻型飞行器（AIR） | GPL-3.0-only |
| `水滴_v1.0.5.zip` | 航天器（AIR） | GPL-3.0-only，默认仅限末地召唤 |
| `福特野马65_v1.1.1.zip` | 街道跑车（GROUND / `STREET`） | CC-BY-4.0 模型（`@9greenworks`）+ MIT 音效（Polaris-Vehicle） |

支持中英文 `.zip` 文件名；制作自定义载具包请参阅 [载具包制作教程](https://github.com/McooServers/FlyMetotheMcoo/wiki/Vehicle-Pack-Quickstart)。

---

## 服务端配置（`server.json`）

首次启动会自动创建 `config/flymetothemcoo/server.json`（旧版升级时也会自动保留原配置并补齐缺失的新增开关），修改后执行 `/flymetothemcoo reload` 即刻生效：

```json
{
  "broadcastVehicleDestroyed": true,
  "driftSpin": true,
  "vehicleCollision": true
}
```

| 字段 | 默认值 | 说明 |
| :--- | :---: | :--- |
| `broadcastVehicleDestroyed` | `true` | 载具耐久跌破 `≤ 1%`（含高速撞毁、地面入水归零与载具互撞摧毁）时向全服播报 |
| `driftSpin` | `true` | 允许地面动态特技驾驶触发漂移失控与惯性滑停（不影响普通驾驶与单独轮式转向） |
| `vehicleCollision` | `true` | 开启服务端权威载具间 OBB 碰撞分离与双方耐久结算 |

---

## 默认按键与常用指令

### 默认操控按键
所有按键均可在**原版「选项 → 控制」**或**机库「设置 → 按键绑定」**中双向修改：

| 场景 | 按键 |
| :--- | :--- |
| **通用** | `V` 打开机库 · `I` 切换当前载具加力模式（需载具包与服务端支持） · `R` 下车（空中双击防误触） · `Left Alt` 自由视角 · `U` 底盘氛围灯（地面） · `J` 表演拉烟（航空） |
| **飞行载具** | `W` / `S` 俯冲与拉升 · `A` / `D` 转向 · `Space` 加油门 · `Left Shift` 收油门/刹车 · `M` 鼠标飞行（航天器另支持 `Z` / `C` 左右横移） |
| **地面载具** | `W` 油门 · `Space` 专用脚刹 · `S` 刹车/停稳倒车 · `A` / `D` 转向与自动转向灯 · `Left Shift` 手刹漂移 · `W + Space`/`Shift` 原地弹射起步 · `L` 车灯 · `G` 喇叭 |

### 常用指令

| 作用域 | 指令 | 说明 |
| :--- | :--- | :--- |
| 客户端 | `/fmtm garage` · `/fmtm mouseflight <on\|off\|toggle>` · `/fmtm hud <位置\|off>` | 打开机库、开关鼠标飞行、调整或隐藏角落 HUD |
| 试飞（OP 2） | `/fmtm unlockall` · `/fmtm restore` | 解锁全部车型各发一台 / 补满当前载具燃料与耐久 |
| 管理员（OP 2） | `/flymetothemcoo reload` · `/flymetothemcoo list [玩家]` | 热加载载具包与 `server.json` / 查看定义或玩家资产 |
| 管理员（OP 2） | `/flymetothemcoo give\|summon\|store\|remove <玩家> ...` | 发放、召唤、收纳或删除指定载具实例 |

---

## 兼容性与缓存

- **光影与性能优化 Mod**：渲染走 Minecraft 26.2 标准管线与远距离 LOD，兼容 **Sodium** 与 **Iris**。
- **客户端资产缓存**：存放在 `config/flymetothemcoo/cache/<serverCacheKey>/<sha256>.bin`，按服务器隔离、写入前校验 SHA-256、默认 256 MiB 全局 LRU 配额；服务端删除包并 reload 后自动清理关联实例与缓存。
- **无框驾驶仪表**　客户端安装兼容版本的 HiOre 后，在机库设置中选择一个角落或关闭仪表。新配置默认右上角，升级保留已选位置。仪表会避开已知的聊天、快捷栏和已登记的 HUD 区域。飞行时显示速度、高度和油门，按可用遥测补充迎角、过载或旋翼信息。地面驾驶以 km/h 为主，另显示 m/s 和当前驾驶状态。
- **给其他 HUD 留位置**　若右上角有未登记的小地图，可先运行 `/fmtm hud topright`，再用 `/fmtm hud offset 0 110` 将仪表下移。两个数字分别控制向内的水平与垂直距离，范围 0–512 个 HiOre 逻辑单位。手动偏移最多移到窗口中线。四角各自保存，`/fmtm hud reset` 只重置当前角。
- **低燃料 / 低耐久告警**：低于阈值时屏幕顶部居中展示脉冲横幅（关闭角落 HUD 时仍可见）；地面载具耐久低于 20% 自动开启双闪，入水即损但绝不永久销毁。

---

## 开源许可与致谢

- 本项目本体与公开 API 采用 **GPL-3.0-only**。请参阅 [LICENSE](LICENSE)、[第三方声明](NOTICE)和[参考项目、文档与示例包署名](REFERENCE.md)。
- 飞行物理、动画、相机与 `.bbmodel` 渲染代码源自 [ImmersiveAircraft](https://github.com/Luke100000/ImmersiveAircraft)（GPL-3.0），感谢原作者 Luke100000 与社区贡献者。
- [HiOre](https://github.com/McooServers/HiOre) 为独立客户端 GUI 依赖（**LGPL-3.0-only**），不随本项目捆绑分发。

## 免责声明

本项目为非官方 Minecraft Mod，与 Mojang Studios 或 Microsoft 无任何隶属或背书关系。部署或升级前请做好存档备份，并遵守所在服务器与社区的相关规则。
