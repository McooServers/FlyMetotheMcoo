# 地面载具附属开发指南 · API 1.13

**从 API 1.2 或更早版本迁移时**：已有的飞行附属接口、类型和方法签名保持源码与二进制兼容；`FlyMeApi.API_VERSION` 现为 `"1.13"`。地面 API 是新增的可选能力，驾驶 AIR 载具时不会触发任何地面 Provider 采样。只读地面查询在旧服、AIR 载具或未收到地面遥测时返回空，附属可继续使用原有飞行接口。API 1.8 的五轴调教与外部编辑器继续可用；1.9 只新增 21 轴高级调教，不改变旧构造器、旧 `submit(...)` 或网络协议 `v4`。API 1.10 新增外观查询/热切换、外观编辑器 Add-on、地面调教预设目录与自定义底盘灯渲染接管，全部保持旧构造器兼容。API 1.11 新增地面四轮反馈类型与只读查询，API 1.12 新增固定翼气动遥测与静态包线，API 1.13 新增固定翼 12 轴高级调校 `AirAdvancedTuning`（详见飞行指南），保持 1.0–1.12 全部签名与线协议不变。

只读仪表不必注册地面 Provider。需要读取驾驶员状态和地面包线时，请将服务端也更新到 `26.80.155+26.2` 或更高版本。

## 接入

把独立 API JAR 放进附属的 `libs/`，在附属的 Gradle 依赖中加入以下配置。

```groovy
dependencies {
    compileOnly files('libs/flymetothemcoo-api-26.91.168+26.2.jar')
}
```

主模组运行时已提供 API。不要把 API 再打进附属，无需引用 `adapter262` 或 `core`。源码和 Javadoc 构件分别带 `-sources` 和 `-javadoc` 后缀。许可为 GPL-3.0-only。

必需依赖可在 `fabric.mod.json` 约束主模组版本。软依赖应先检查平台是否安装，再调用 `FlyMeApi.apiVersion()` 判断运行时版本，最后加载引用最新 API 类型的适配类。避免在通用入口的静态字段、父类或方法签名里直接引用可选类型。

## 只读地面状态

`FlyMeApi.currentGroundStatus()` 返回本机正在驾驶的受管地面载具状态；`FlyMeApi.groundStatus(instanceId)` 还可读取附近任何已追踪并收到 `proxy_ground_telemetry` 的地面实例。AIR、未知实例、旧服、断线或遥测过期时返回 `Optional.empty()`。

状态与 `VehicleAttitude` 使用同一套客户端回放/插值时钟，`partialTick()` 是本次读取的渲染分数。未知或不适用数值为 `NaN`，使用前请检查 `Float.isFinite`。

| 方法 | 读数 |
| --- | --- |
| `instanceId()`、`definitionId()` | 实例 UUID 字符串与载具包定义 ID |
| `serverTick()`、`partialTick()` | 服务端样本时刻与客户端插值分数 |
| `forwardSpeedMps()` | 有符号前进速度 m/s：前进为正、倒车为负 |
| `speedKmh()` | `abs(forwardSpeedMps) * 3.6` 的便捷读数，未知为 `NaN` |
| `wheelSpinDeg()`、`wheelSteerDeg()` | 累计车轮转角与前轮物理转角，单位度 |
| `steeringWheelNorm()` | 方向盘位置 `[-1, 1]`：左为正、右为负 |
| `driftAngleDeg()` | 车身滑移角，单位度 |
| `bodyPitchDynDeg()`、`bodyRollDynDeg()` | 动态车身俯仰/横滚，单位度 |
| `suspensionFl()`、`suspensionFr()`、`suspensionRl()`、`suspensionRr()` | 左前/右前/左后/右后悬挂行程，单位格 |
| `braking()`、`reversing()`、`handbraking()`、`drifting()`、`onGround()` | 服务端权威驾驶状态位 |
| `turnLeft()`、`turnRight()`、`hazard()` | 自动转向灯与低耐久双闪状态 |
| `launchCharge()` | 弹射起步蓄力 `[0, 1]`，未知为 `NaN` |

## 地面包线

`FlyMeApi.currentGroundParams()` 读取本机驾驶的地面包线参数；`FlyMeApi.groundParams(instanceId)` 读取附近已追踪实例。参数通过独立的可选 `proxy_ground_config` 通道同步，AIR 载具与旧客户端不会收到。

| 方法 | 单位和来源 |
| --- | --- |
| `groundProfile()` | `STREET` / `RACE` / `OFFROAD`，未知为 `""` |
| `maxForwardSpeed()`、`maxReverseSpeed()` | 前进/倒车速度上限，单位 m/s |
| `stepHeight()` | 最大可跨越台阶高度，单位格（可为 `0`） |
| `wheelRadius()`、`wheelbase()`、`trackWidth()` | 轮径、轴距、左右轮距，单位格 |
| `collisionSafeSpeed()` | 碰撞伤害阈值，单位 m/s |
| `launchControlEnabled()`、`launchChargeSeconds()`、`launchSpeedRatio()` | 弹射起步开关、蓄力时长与释放速度比 |
| `revSoundSupported()` | 该包是否配置了 `sound.loop_profile.rev` |

姿态里的速度是格/tick。与上表比较前，把所需方向的速度换算为格/秒（正常服速乘 20）。

## 赛车仪表盘与 HUD 隐藏

内置地面 HUD 在玩家选择的一角显示车速、油量、耐久和驾驶状态。无框仪表以 km/h 为主，第二行保留 m/s。赛车仪表盘可以用
`FlyMeApi.setVehicleHudPanelVisible(false)` 隐藏这些角落数值，同时保留顶部的低燃料/低耐久告警条。传入 `true` 恢复；换车、下机或断线会自动释放本次会话的隐藏状态，不写入玩家配置。

```java
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.GroundVehicleStatus;

public final class GroundDashboard {
    private GroundVehicleStatus status;

    public void update() {
        status = FlyMeApi.currentGroundStatus().orElse(null);
        boolean drivingGround = status != null;
        FlyMeApi.setVehicleHudPanelVisible(!drivingGround);
    }

    public float speedKmh() {
        return status == null ? Float.NaN : status.speedKmh();
    }

    public float steeringWheel() {
        return status == null ? Float.NaN : status.steeringWheelNorm();
    }

    public void disable() {
        status = null;
        FlyMeApi.setVehicleHudPanelVisible(true);
    }
}
```

同一会话多个附属调用时以最后一次为准。顶部告警横幅、告警音与原生驾驶键位不受影响。

## 外设 / 辅助驾驶 GroundControlProvider

实现 `GroundControlProvider` 并在客户端初始化时注册一次。平台只在握手通过、本地玩家驾驶受管 `GROUND` 载具且遥测新鲜时采样；`sample` 最多每客户端 tick 调用一次（约 20 Hz）。

```java
import dev.flymetothemcoo.api.*;

public final class DemoGroundControls implements GroundControlProvider {
    public boolean enabled;
    public float throttle;
    public float steer;
    public boolean brake;
    public boolean handbrake;
    private CameraOverrideHandle camera;

    @Override
    public boolean isActive(GroundControlContext context) {
        return enabled;
    }

    @Override
    public boolean sample(GroundControlContext context, GroundInputSink out) {
        if (!enabled) {
            return false;
        }
        // 仅在采样回调内申请；同一实例与选项的重复申请返回原句柄。
        camera = FlyMeApi.requestCameraOverride(
                "demo-ground", context.instanceId(), CameraFollowOptions.FULL).orElse(null);
        out.set(throttle, steer, brake, handbrake);
        if (hornButtonPressed()) {
            out.triggerHorn();
        }
        out.setRevving(revButtonHeld());
        return true;
    }

    @Override
    public void onControlLost() {
        if (camera != null) {
            camera.close();
            camera = null;
        }
    }

    @Override
    public java.util.List<String> priorityKeyMappings() {
        return java.util.List.of("key.flymetothemcoo.throttle_up",
                "key.flymetothemcoo.throttle_down");
    }

    private boolean hornButtonPressed() {
        return false; // 读取外设按钮的上升沿
    }

    private boolean revButtonHeld() {
        return false; // 读取外设轰油门按钮
    }
}
```

注册：

```java
FlyMeApi.registerGroundControlProvider(new DemoGroundControls());
```

注销：

```java
FlyMeApi.unregisterGroundControlProvider(provider);
```

`registerGroundControlProvider(provider, ProviderMetadata.of("my_mod", "My Ground Controls", "1.0.0"))`
可附带仅用于诊断的元数据。重复注册同一实例是幂等的。

## 地面性能调教 API（API 1.8 / 1.9）

API 1.8 开放 Phase 7B 地面调教值对象与外部附属编辑器扩展；API 1.9 继续开放 Phase 7 Step 2 的
21 轴高级调教。所有类型均为 JDK-only 不可变值对象；平台仍通过 `v4/apply_ground_tuning` 走服务端
权威校验，附属不能绕过 owner、停稳/接地、包边界或 drivetrain 约束。

| 类型 | 用途 |
| --- | --- |
| `GroundTuning(gearRatio, driftBalance, brakeBias, suspension, steeringRatio)` | 5 轴调教草稿，每轴 `[-1, 1]`；`STOCK` 为全零，`sanitize(...)` 修复导入数据，`clampTo(bounds)` 预览钳制 |
| `GroundAdvancedTuning` | 21 轴高级调教草稿；`downforceFront` / `downforceRear` / `lsdPreload` 为 `[0, 1]`，其余 18 轴为 `[-1, 1]`；提供 `STOCK`、`sanitize(...)`、`fromArray(...)`、`toArray()`、`hasValidAxes()`、`isStock()` |
| `GroundTuningBounds` | 包授权区间（5 轴 min/max），`FULL` / `LOCKED`；`clamp(tuning)` 返回钳制后的草稿 |
| `Differential(split, accel, coast)` | `stock(...)` 为绝对原厂值（`[0, 1]`），`offset(...)` 为相对调教偏移（`[-1, 1]`） |
| `GroundTuningAddon` | 外部调教编辑器扩展：`overridesNativeEditor`、`disabledReasonKey`、`openEditor` |
| `GroundTuningContext` | 只读上下文：实例/定义/显示名、当前 5 轴调教、`currentAdvancedTuning()`、bounds、`drivetrainType`、原厂差速器与当前偏移、3 参 / 4 参 `submit(...)` 回调 |

21 轴顺序固定为：`tirePressureFront`、`tirePressureRear`、`lowEndTorque`、`camberFront`、
`camberRear`、`toeFront`、`toeRear`、`arbFront`、`arbRear`、`springFront`、`springRear`、
`bumpFront`、`bumpRear`、`reboundFront`、`reboundRear`、`rideHeight`、`downforceFront`、
`downforceRear`、`brakeFrontBias`、`brakePressure`、`lsdPreload`。引擎与平台使用同一顺序，
`toArray()` / `fromArray(float[], int)` 可安全跨附属传递。

`GroundVehicleParams` 在 API 1.8 新增 `tuningBounds()`（旧构造器默认 `GroundTuningBounds.LOCKED`）
与 `drivetrainType()`（默认 `""`），现有构造器与所有旧访问器保持二进制兼容。

### 1.9 全 29 轴提交

1.9 附属在编辑器内保留 `context.currentAdvancedTuning()`，提交时使用 4 参重载：

```java
context.submit(baseDraft, differentialOffset, advancedDraft, "Track A");
```

平台会先按 `bounds` 钳制 5 轴草稿，再交给服务端重新校验 21 轴高级范围、车型能力与停稳/接地条件。

**1.8 兼容保证**：只使用 3 参 `submit(tuning, differential, presetName)` 的旧附属仍然可用；
平台的提交回调会把该实例原有 `currentAdvancedTuning()` 合并回核心调教，因此旧编辑器修改五轴时
不会把玩家已经调好的高级轴悄悄清零。10 参 `GroundTuningContext` 构造器也继续存在，并把高级轴
填充为 `GroundAdvancedTuning.STOCK`。

### 注册外部调教编辑器

```java
import dev.flymetothemcoo.api.*;

public final class JaggerTuningAddon implements GroundTuningAddon {
    @Override
    public boolean overridesNativeEditor(GroundTuningContext context) {
        return context.drivetrainType().equals("AWD");
    }

    @Override
    public String disabledReasonKey(GroundTuningContext context) {
        return null; // 返回语言键表示当前车型不可用
    }

    @Override
    public void openEditor(GroundTuningContext context) {
        // 打开附属自己的调教界面。提交必须走平台回调：
        GroundTuning draft = context.currentTuning();
        Differential offset = context.currentDifferentialOffset();
        context.submit(draft, offset, context.presetName());
    }
}
```

```java
FlyMeApi.registerGroundTuningAddon(new JaggerTuningAddon());
// 卸载：
FlyMeApi.unregisterGroundTuningAddon(addon);
```

平台只在维护弹窗打开或切换选中载具时评估外部附属，**不会在 GUI tick 每帧轮询**；每次回调均包裹
`try-catch (Throwable)`，异常或崩溃回退到原生 L2 编辑器。`GroundTuningContext.submit(...)` 会在本地
按当前 `bounds` 钳制后发送，服务端仍会重新校验并可能拒绝（例如载具未停稳或空中）。

### 地面调教预设与外观 API（API 1.10）

`GroundTuningContext` 新增 `presets()`（`List<GroundTuningPreset>`）与 `packAuthoredPresets()`。预设来自载具包同名目录时 `packAuthoredPresets()` 为 `true`，否则平台使用官方地面目录。每个 `GroundTuningPreset` 同时携带 5 轴 `tuning()`、21 轴 `advancedTuning()` 与 `differentialOffset()`，可直接预览或一键填充草稿；提交仍走原来的 3/4 参 `submit(...)`。旧 10 参与 11 参 `GroundTuningContext` 构造器保留，新建实例时预设为空、`packAuthoredPresets()` 为 `false`。

```java
for (GroundTuningPreset preset : context.presets()) {
    // preset.name() / preset.description() / preset.tuning() ...
}
context.submit(preset.tuning(), preset.differentialOffset(),
        preset.advancedTuning(), preset.name());
```

**外观查询与热切换**（与飞行指南共用同一组 `VehicleAppearance` API）：`FlyMeApi.currentVehicleAppearance()` / `vehicleAppearance(instanceId)` 返回按车型裁剪后的外观（`GROUND` 永远没有拉烟、`AIR` 永远没有底盘灯）；`otherCustomLightsHidden()` 返回本地“隐藏他人自定义灯光”偏好；`toggleCurrentAmbientLight()` 仅在本地驾驶自己的 GROUND 受管代理且 `v4` 动作通道可用时返回 `true`，`toggleCurrentSmokeTrail()` 对应 AIR。服务端仍独立校验 owner、车型、状态与频率。

**自定义底盘灯渲染**：`FlyMeApi.registerUnderglowRenderer(Predicate<UnderglowSnapshot>)` 与尾焰渲染器同构——返回 `true` 表示整帧接管，平台跳过默认双侧灯带；`UnderglowSnapshot` 提供已解析的 `resolvedRgb()`、`resolvedAlpha()`、`appearance()`、世界坐标/`yawDeg()`/`visualHeave()`、`footprint*()` 与 `strip*()` 几何，附属无需重复颜色数学或足迹计算。未注册渲染器时零额外分配；渲染器抛出 `RuntimeException`/`LinkageError` 时该帧回退默认灯带，不影响整帧渲染。

**外观编辑器 Add-on**：`FlyMeApi.registerAppearanceAddon(...)` 接受与 `GroundTuningAddon` 同构的 `AppearanceAddon`（`overridesNativeEditor` / `disabledReasonKey` / `openEditor`）。打开外观工坊时评估一次；`AppearanceContext` 携带 `currentAppearance()`、`presets()`、`packAuthoredPresets()` 与 `submit(appearance)`。所有回调以 `try-catch (Throwable)` 隔离，异常自动回退原生外观编辑器。`AppearanceContext.submit(...)` 会先按 `airborne()` 清洗外观再走服务端权威的 `v4/apply_appearance`。

**服务端销毁事件**：`FlyMeApi.registerVehicleDestroyedListener(...)` 同样适用于地面载具。地面耐久跌破 1% 或进水损毁（`event.underwater() == true`）时触发一次，与聊天广播开关无关。

## 地面四轮反馈与失控状态（API 1.11）

仅当载具包声明 `ground.drivetrain` 且本地驾驶员请求动态驾驶（漂移）时，平台才向驾驶员发送固定四轮反馈。API 全部为只读：

| 方法 / 类型 | 说明 |
| --- | --- |
| `FlyMeApi.getGroundWheelTelemetry(int entityId, float partialTick)` | 查询指定代理实体的最近完整四轮采样；仅本地驾驶员、`partialTick` 有限时有效，否则返回 `Optional.empty()` |
| `GroundWheelTelemetry` | 不可变帧：`entityId()`、`physicsTick()`、`spinning()`、`yawRateDegPerSec()`、`wheels()`；`wheels()` 固定 FL、FR、RL、RR 四项 |
| `WheelTelemetry` | 单轮：`grounded()`、`driven()`、`locked()`、`slipRatio()`；`slipRatio` 恒在 `[-1, 1]`，正为空转、负为制动 |

**`physicsTick` 纪元**：该字段是服务端世界 `gameTime`，与 `GroundVehicleStatus.serverTick()` 使用的 server tick 计数不是同一纪元，只应在本通道内部做单调性与帧间隔比较，不能跨通道相减。

**发送与过期**：服务端复用现有 HUD 节拍，最高 10 Hz，仅向支持 `pilot_wheel_feedback` 通道的当前 owner 驾驶员单播。客户端 6 tick 内未收到新帧、实例不符、本地玩家不是第一乘客（驾驶员）或常规遥测已过期时，查询返回空。`spinning` 直接读取服务端失控状态；`driven` 表示驱动布局的传动连接位，离地时仍可为 `true`，但离地时 `locked` 必为 `false` 且 `slipRatio` 必为 `0`。

**制动与转向**：反向踏板在停稳前与脚刹使用同一制动力；松油与未抱死制动保留随路面和速度变化的转向响应；按接地前轮抱死比例降低有效舵角，双前轮全部抱死时保留 20%，解除抱死即恢复。

**失控状态**：地面动态漂移在速度超过 8 m/s、持续手刹或大油门且未反打时可能突破原有侧滑上限；侧滑达到 78° 且仍向外旋转时进入惯性滑行。失控期间逐轮按支撑、路面、载荷与抓地上限分配牵引力，持续给油可从倒滑过零重新前进，轮缘超速低于 0.1 m/s 且车身稳定即可在行驶中恢复操控；脚刹可加快滑停。服主可通过 `server.json` 的 `driftSpin`（缺省 `true`，显式 `false` 或非布尔值禁用）关闭，支持 `/flymetothemcoo reload` 热重载；只影响动态漂移失控，不影响普通驾驶与单独轮式转向。

## 漂移驾驶与跟随镜头（API 1.5）

获胜的地面 Provider 可以在同一次 `sample` 中请求动态抓地：

- `sink.requestDrift()`：本帧走漂移分支；旧服或未协商时返回 `false`。
- `sink.setBrakePressure(pressure)`：暂存 `[0, 1]` 脚刹深度，非有限值被拒绝。压力只在同一次采样也请求漂移时发送；先调刹车再调 `requestDrift()` 或相反顺序结果一致。

平台仅在 `v4/control_drift` 可发送时把 `canDrift` 置为 true，普通驾驶帧与旧客户端完全不受影响。

`FlyMeApi.requestCameraOverride(...)` 返回的 `CameraOverrideHandle` 在 API 1.5 还可调整地面跟随镜头：

| 方法 | 作用 |
| --- | --- |
| `setGroundLook(yaw, pitch)` | 相对车身航向的绝对观察角，正值向右、向下，随获胜样本插值 |
| `setThirdPersonYawOffset(degrees)` | 绕车身的水平跟随偏角，正值沿 Minecraft yaw 增大方向 |

镜头调整随获胜样本生效；换车、下机、断线或失权时自动释放，不需要额外清理。

## 轴方向与回退规则

`GroundInputSink.set(throttle, steer, brake, handbrake)` 的轴均为无量纲输入：

| 参数 | 范围与方向 |
| --- | --- |
| `throttle` | `[-1, 1]`：正值为前进油门，负值为刹车/倒车；越界限幅，非有限归零 |
| `steer` | `[-1, 1]`：正值为左转（`A`），负值为右转（`D`） |
| `brake` | 脚刹踏板 |
| `handbrake` | 漂移手刹（`Left Shift`）；与油门组合时进入动态漂移，收油时用于锁尾减速 |

- 平台按注册顺序遍历 Provider，首个 `isActive` 返回 `true` 且 `sample` 返回 `true` 并至少调用一次 `set(...)` 的 Provider 赢得该 tick。
- 返回 `false`、抛异常、未写入或写入后异常都会隔离并继续尝试下一个 Provider。
- 所有 Provider 都未接管时，无缝回退原生键盘 `GroundControlMapper`：`W` 前进油门、`S` 刹车/倒车、`Space` 专用脚刹（平稳刹停、不倒车）、`A`/`D` 转向、`Left Shift` 专用漂移手刹、`W+Space` / `W+Shift` 弹射起步、`G` 喇叭、`L` 车灯、`R` 下车。原生键盘按住 `Shift` 时也会发送 v4 漂移请求，因此不安装漂移附属也能进入动态后轴模型。
- 上一 tick 赢家与本 tick 不同、换车、下机、断线、注销或本 tick 无赢家时，平台释放其相机租约并精确调用一次 `onControlLost()`。
- `triggerHorn()` 仍受服务端 8 tick 冷却与驾驶员校验；包的 `sound.loop_profile.rev` 会由客户端 `GroundAutoRevLogic` 在起步、Kickdown、漂移出弯与中段加速时自动调度，短轰/中长轰使用不同时长与冷却。`GroundControlProvider#setRevving(true)` 仍拥有最高优先级；该 provider 抽中时自动调度器让位，并仍经过 `GroundRevTrigger` 的包络。
- `FlyMeApi.requestCameraOverride(...)` 只在 `sample` 内、且 `instanceId` 与当前上下文一致时有效；落选或失权自动释放，不需要在 `onControlLost()` 之外额外清理。

## 线程与生命周期

注册、注销可跨线程调用；查询、激活、采样、镜头申请与释放都在客户端主线程执行。不要在回调中阻塞、保存 Sink 或跨线程写入。离开驾驶位、换车、换维度或断线后平台清空当前地面 Provider 赢家并调用一次 `onControlLost()`；查询随之返回空。重新上车后按注册顺序重新开始采样。
