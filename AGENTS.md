# AGENTS.md — Fly Me to the Mcoo 开发宪法

> 最高优先级长期开发约束；冲突时以本文件为准。违反任一铁律 = 任务不算完成。
> 单一事实源：需求/D1–D17 见 `REQUIREMENTS.md`；进度见 `PLAN.md`；GUI 映射见 `GUI_DESIGN_MAPPING.md`；HiOre 预览契约见 `HIORE_MODEL_PREVIEW.md`；Phase 0 调研见 `docs/archive/FEASIBILITY.md`；版本号以 `gradle.properties` 的 `mod_version` 为准。

## 1. 定位与技术基线

**定位**：Minecraft Java Edition **26.2**（Fabric）的**通用载具平台（载具包驱动）**。服务端权威、客户端可选安装、交互在 HiOre GUI；载具差异由包配置与模型驱动并热加载。阶段以 `PLAN.md` 为准；包、协议与持久化规格见 `VEHICLE_PACK_SPEC.md`。

| 项 | 值 |
| :--- | :--- |
| 目标游戏版本 | 26.2（单一主目标；未来跨版本另建 `adapter-<ver>`） |
| Fabric Loader | 0.19.3 |
| Fabric API | 0.161.0+26.2 |
| Fabric Loom | 1.19.4（非重映射） |
| Java | 25 |
| Mappings | 无（26.1 起不混淆） |
| GUI 渲染 / 变换 | `GuiGraphicsExtractor` + `GuiRenderState` / `Matrix3x2fStack`（无 `GuiGraphics`、无 GUI `PoseStack`） |
| 世界实体渲染 | `EntityRenderer.submit(PoseStack, SubmitNodeCollector, CameraRenderState)` |
| 渲染后端 | Blaze3D / `RenderPipeline`（禁 raw OpenGL） |
| GUI 前置依赖 | HiOre `26.101.119+26.2`（LGPL-3.0-only） |

**不可假设**：1.21 时代类名/方法名先核实；第三方库先确认支持 26.2；关键数值与协议先落文档再写代码。

## 2. 模块边界

```text
flymetothemcoo-core        → 纯 Java：定义/物理/状态机/协议 DTO/校验
flymetothemcoo-api         → 纯 Java 公开集成 API（GPL-3.0-only）：飞行附属 Provider、姿态/包线与驾驶状态契约
flymetothemcoo-adapter-262 → 唯一可引用 MC 26.2 / Fabric 的模块（main/client、fabric.mod.json、standaloneJar）
flymetothemcoo-mod         → 纯静态资源（语言文件、GUI 图标等），打包时由 adapter-262 合入
```

- `core` 零 MC/Fabric/Gson/AWT/Swing；`api` 仅 JDK、供附属 `compileOnly`、运行时 JiJ、不得依赖 core；`adapter-262` 负责代理实体/网络/渲染/HUD/命令/存档/生命周期，`client` 源集不得在专用服务器加载；`mod` 只放静态资源。
- 依赖方向 `core ← adapter-262`、`api ← adapter-262`、`mod resources → adapter-262`；禁止反向依赖；客户端 GUI 只用 HiOre 公开 API。

## 3. 铁律

### 铁律一：禁止污染同步 registry（生存底线）

服务端**不得注册**任何参与客户端 registry 同步的内容（实体/物品/方块/方块实体/菜单/配方/音效/粒子/属性/数据组件/附魔/状态效果/药水/统计/战利品池等）。只用原版内容与原版代理实体；Fabric payload 不得借此引入客户端不识别的 registry 条目。

### 铁律二：服务端权威

客户端只发输入与操作请求，不得直接改位置、血量、燃料、材料、经验或解锁状态；成本扣除、伤害、召唤、收纳、研发/制造/维修/加注均由服务端裁决；客户端插值/预测只做视觉平滑。

### 铁律三：配置与载具包驱动（1 包 1 载具 + 能搬尽搬 IA）

- **1 包 1 载具 `.zip`**（`config/flymetothemcoo/packs/*.zip`）与热加载；仅服主手动投放、**禁止玩家 GUI 上传**；平台不内置第三方模型；包必须声明 `license`/`author`、`AIR`/`GROUND`、经验、制造/维修材料与燃料。
- **载具包文件名强制带版本号、修改必升版本且必同步本地目录（永久铁律）**：所有载具包 ZIP 文件名（含本地 `载具包/` 与上传至 GitHub Release 的公开示例载具包）**必须**采用 `<包名>_v<version>.zip` 格式（如 `福特野马65_v1.1.0.zip`、`日蚀喷气机_v1.0.2.zip`、`水滴_v1.0.5.zip`），且文件名版本号必须与包内 `manifest.json` 的 `"version"` 严格一致。**每次修改任意载具包内容时（无论用户是否提醒、无论是否处于新对话），必须立即同步递增 `manifest.json` 的 `"version"` 并重命名为新版本号文件名，同时及时把新版本载具包放入 `D:\WorkSpace\FlyMetotheMcoo\载具包`（仓库根 `载具包/`），清理同载具旧版本包并刷新 `载具包/SHA256SUMS.txt` 与 `载具包/载具包清单.md`。**
- 模型、动画、纹理、物理、相机/驾驶位、碰撞箱、代理类型全部包驱动；禁止硬编码具体载具 ID 分支。
- **能搬尽搬 IA**：物理、`BBAnimationVariables` + mXparser、相机、碰撞箱、模型渲染优先移植，仅解耦自定义实体/物品/武器/粒子/网络层；业务规则遵循 D1–D17。

### 铁律四：热加载隔离与原子切换

**单包/单载具错误隔离 + 单项内部原子切换**：先完整解析校验再原子替换；单包失败保留旧快照或跳过，不中断服务器、不影响其他载具。客户端资产按 SHA-256 缓存；删除定义并 reload 后立即清理实例、代理、制造槽与缓存，不返还材料（D13）。

### 铁律五：版本隔离

所有 MC / Fabric API 只允许出现在 `adapter-262`；五版本（MC、网络协议、定义 schema、载具包格式、模型格式）各自独立演进，不匹配时安全降级、不崩溃。

### 铁律六：网络与安全

自定义通信走 Fabric `CustomPacketPayload`，大资产用 `registerLarge`；未装客户端一律 `ServerPlayNetworking.canSend`、不发载具 payload；客户端缓存仅来自当前服务器并按 SHA-256 校验；服务端校验归属（owner-only）、驾驶位、距离、频率、requestId/token、输入范围；zip/路径/JSON/模型/纹理设上限并拒绝 `..`、绝对路径与符号链接逃逸。

### 铁律七：代理实体隔离与统一碰撞箱

代理实体必须无 AI、无重力、静音、无敌、持久化、`noPhysics`；碰撞箱直接反映到原版代理实体（防未装客户端误放方块卡载具掉血、减少服务端计算）；仅 1 名驾驶员且仅 owner 可上车，拦截非 owner 交互与原版喂养/拴绳/繁殖/骑乘；位置与旋转只由 `ProxyEntityController` 写入，team 与发光只影响代理。

### 铁律八：渲染兼容

世界实体渲染走 `SubmitNodeCollector.submitCustomGeometry` 或等价 26.2 路径；**禁止 raw OpenGL**。GUI 3D 预览只用 HiOre 公开扩展点（`OreModelPreview`/`IModelPreviewHandle`/`IModelPreviewRenderer`，见 `HIORE_MODEL_PREVIEW.md`）。保持 Sodium/Iris 兼容与远距离 LOD；HUD 用 Fabric `HudElementRegistry`；只用原版粒子（D14）。

### 铁律九：持久化单一事实源

载具实例与玩家进度以世界 `SavedData` 为唯一事实源；代理实体只携带实例 UUID；状态变更与定时落盘，启动/重连自愈“实体存在但实例丢失 / 实例存在但实体丢失”；每玩家同时仅 1 个 ACTIVE，召唤新载具自动收纳旧的、空中拒绝；单一生存服，不跨服。

### 铁律十：故障隔离与可观测

单包、模型、实例或 GUI 页面异常不得中断服务器 tick 或客户端整帧渲染；加载、reload、状态切换、拒绝、协议不匹配输出结构化日志；热路径不得每帧分配或刷屏。

### 铁律十一：性能预算

服务端 100 实例稳态 <1 ms/tick，单载具物理开销可忽略；客户端模型/纹理按哈希缓存、不每帧重建且有 LOD；网络输入 ≤20 Hz、状态/HUD ≤10 Hz、资产仅 join/reload 差量限速；上线前必须补齐可复核实测数据。

### 铁律十二：许可与文档边界

本项目 **GPL-3.0-only**（复用 IA 代码/模型），发布必须含 `LICENSE`、`NOTICE`、完整对应源码与署名；HiOre **LGPL-3.0-only**：通用预览控件/接口留 HiOre，IA 派生模型解析/渲染留本项目，**严禁反向复制进 HiOre**；打包策略与 `fabric.mod.json`、`NOTICE` 一致；`README.md` 只写安装、使用、兼容与免责声明。

### 铁律十三：使用参考资料或参考项目时立即登记到 REFERENCE.md

- **每次在调研、设计、开发、排障、测试、载具包制作或发布中实际参考资料或项目时，必须立即更新仓库根目录 [REFERENCE.md](REFERENCE.md)，随相关改动一起提交。** 所有后续对话均须主动执行，无需用户提醒，禁止拖到发布前集中补录。
- 在对应章节写明**资料或项目名称、可核验的原始链接、在 FMM 中的具体用途**。优先链接官方文档、原始仓库或论文原文。已有条目就地补充新用途或修正链接，内容相同则不重复登记。
- 区分设计参考、依赖、代码移植和素材复用。涉及代码或素材复用时，注明作者、版本或提交、许可及改动范围，并按需同步 `NOTICE` 和包内署名。
- 遵守保密要求。不可公开的来源仅在本地 `docs/evidence/` 留存允许记录的信息，禁止将私人对话、内部地址、本机路径或凭据写入公开文档。没有公开链接时不得编造。

## 4. 执行流与提交前自检

1. **Context Load**：`PLAN.md` 当前阶段 → `REQUIREMENTS.md` 对应 FR/决策 → GUI 预览 `HIORE_MODEL_PREVIEW.md`。
2. **Pre-check**：不污染 registry、不破模块边界、不违许可红线、协议/schema 版本清晰。
3. **Implement**：只改目标模块；跨层先改契约；废弃逻辑当场清理。
4. **Verify**：单测 + 实机证据（`docs/evidence/`）；失败不得跳过。
5. **Sync & Docs**：用户可见功能/决策变更须同提交更新 `PLAN.md` 与 `REQUIREMENTS.md`；提交前 `docsCheck` 通过。

**提交前自检**：零 registry 污染且未装客户端无 payload；客户端不能直接改状态且路径/大小/频率/权限/归属校验齐全；配置驱动、无具体载具分支且 reload 原子隔离；代理 NoAI/NoGravity/Silent/Invulnerable/noPhysics/持久化；无 raw OpenGL 且 HiOre 通用层未被 GPL/IA 污染；许可/打包/README 边界一致；`PLAN.md` 已同步且 `docsCheck` 通过。

**参考来源自检**：按铁律十三逐项核对本轮使用的参考资料与项目，确认 `REFERENCE.md` 无遗漏，新增或变更的链接指向正确来源，相关更新已纳入本次提交。

## 5. 反模式

| 反模式 | 正确做法 |
| :--- | :--- |
| 注册自定义 `EntityType`/`Item`/`ParticleType` | 原版代理 + 原版粒子 + 配置驱动 |
| 自造物理/动画/相机/碰撞箱替代 IA | 能搬尽搬 IA 26.2（仅解耦实体/网络层） |
| 客户端直接改状态或 GUI 上传载具包 | 服务端裁决 + 仅服主手动投放 |
| 按载具 ID 分支或硬绑单一模型 | 动态定义 ID + 载具包驱动 |
| raw OpenGL 画模型 | `SubmitNodeCollector`/`RenderPipeline` |
| 把 IA/GPL 代码复制进 HiOre | 通用层留 HiOre，模型层留本项目 |

## 6. 远程同步与经验登记

- **GitHub**：远程 `https://github.com/McooServers/FlyMetotheMcoo.git`；推送失败立即切 SSH。每个可验证阶段/非平凡变更后检查 `git status` 与 `.gitignore`，不提交 `.research/`、`build/`、`run/`、`.gradle/`、`.arts/`、`.codeartsdoer/`、`.security/`、日志或密钥。除 `AGENTS.md` 外的内部开发约束与过程文档（`PLAN.md`、`REQUIREMENTS.md`、`GUI_DESIGN_MAPPING.md`、`HIORE_MODEL_PREVIEW.md`、`GEMINI.md`、`docs/archive/`、`docs/evidence/`）仅本地保留、不提交 Git 仓库；再 commit/push 到 `origin` 当前分支。网络不可用时先本地 commit 并在 `PLAN.md` 记录“已提交未推送”。
- **经验登记**：修复构建/API/渲染/网络/持久化/许可/兼容问题须留**现象 / 根因 / 修复 / 验证**四段记录；有 `alioth` 时当次登记，否则写入 `docs/evidence/` 或提交说明。
- **发布流程**：“执行发布流程” = 代码与文档远程同步 + GitHub Release + 更新 Wiki，并核验远端结果。从 `gradle.properties` 读版本并同步 `README.md`/`PLAN.md`/需求规格。打标签前复核 `REFERENCE.md` 的来源链接、分发范围与 `NOTICE`、示例包署名是否一致。通过单测、`docsCheck`、构件校验后提交推送并创建 `v<mod_version>` 标签，从标签构建安装 JAR、API 及源码/Javadoc、完整源码与示例包（**所有示例载具包 ZIP 文件名必须携带与 `manifest.json` 一致的 `_v<version>` 版本号**），校验许可/版本/清单/SHA-256 后发布。
- **测试流程**：“执行测试流程” = 构建或核对当前 `gradle.properties` 版本对应的最新 `standaloneJar`（`flymetothemcoo-adapter-262/build/libs/flymetothemcoo-<mod_version>-standalone.jar`），清理 `.research/live-test-server/mods/` 与 `.research/live-test-client/mods/` 中的旧版 `flymetothemcoo-*.jar`，将最新 `standaloneJar` 复制到双端并重命名为 `flymetothemcoo-<mod_version>.jar`，校验三方 SHA-256 一致（若本轮改动涉及载具包，同时确认测试服 `config/flymetothemcoo/packs/` 已同步新版包），随后结合本轮实际改动给出精炼、可执行的人工实机测试重点清单。
- **本地包同步**：包新增/变更后**必须**及时将新版本载具包放入 `D:\WorkSpace\FlyMetotheMcoo\载具包`（仓库根 `载具包/`，受 `.gitignore` 排除）；**所有新/更新包必须使用 `<包名>_v<version>.zip` 外部文件名（与包内 `manifest.json` 的 `"version"` 严格一致），每次修改载具包无论用户是否提醒、无论是否在新对话均须立即递增版本号、同步放入 `D:\WorkSpace\FlyMetotheMcoo\载具包`、移除旧版本号文件并刷新 `SHA256SUMS.txt` 与 `载具包清单.md`**；包内路径、`pack_id`、定义 ID 遵循规格，现有英文/中文包均可直接加载。

## 7. 版本号规则

格式：`<年份>.<累计功能数>.<累计修复数>+<目标MC版本>`（示例 `26.10.5+26.2`）。唯一事实源为 `gradle.properties` 的 `mod_version`（`fabric.mod.json` 用 `${version}` 展开；`PLAN.md` 引用该值，本文件不硬编码）。累计计数不随发布重置、单调递增不可回退；目标 MC 跨年时年份 +1、功能数 +1（移植计 1 个功能）、修复数不变。平台化阶段每个通过验收的用户可见里程碑功能使功能数 +1，每个非平凡修复使修复数 +1。
