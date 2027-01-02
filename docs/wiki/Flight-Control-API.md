# 飞行附属开发指南 · API 1.13

> API 1.3 起新增地面载具契约（状态/包线查询与 `GroundControlProvider` 输入接管），见[地面载具附属开发指南](Ground-Vehicle-API.md)。飞行契约保持 1.2 行为不变，飞行与地面 Provider 列表相互独立。API 1.4 新增只读引擎喷口遥测与尾焰渲染接管（见下文），API 1.5 的地面漂移驾驶与跟随镜头记录在地面指南，API 1.6 补齐航天器飞控程序、喷口颜色、特技输入与自由视角镜头能力，API 1.7 新增直升机绝对总距通道、旋翼遥测与旋翼镜头偏移（见下文），API 1.9 新增 5 轴航空调教与 `AirTuningAddon` 外部编辑器（见下文），API 1.10 新增外观查询与热切换、外观编辑器 Add-on、调教预设目录、自定义底盘灯/拉烟渲染接管与服务端载具销毁事件（见下文），API 1.11 新增地面四轮反馈与动态漂移失控状态查询（详见地面指南），API 1.12 新增固定翼统一 Simcade 气动遥测 `AeroStatus` 与静态包线 `AeroParams`（见下文）以及航天器惯性滑行通道 `shipCoastAvailable` / `coastSpaceship`，API 1.13 新增固定翼 12 轴高级调校 `AirAdvancedTuning` 并扩展 `AirTuningPreset` 与 `AirTuningContext`（`currentAdvanced` 与三参 `submit`，完全向后兼容 1.9–1.12）。

**从 1.0 或 1.1 迁移时先检查普通飞控的启停逻辑。** API 1.2 取消机库的逐实例「模拟飞行」开关。只要驾驶允许飞控的载具，普通 `FlightSimControlProvider` 就能收到采样。自动驾驶断开时请返回 `false`。若以前依靠机库开关来避免接管，现在需要由附属自行判断。旧接口签名和控制帧保持兼容。

只读仪表不必注册飞控。需要读取驾驶员状态和飞行包线时，请将服务端也更新到 `26.37.68+26.2` 或更高版本。

## 接入

把独立 API JAR 放进附属的 `libs/`，在附属的 Gradle 依赖中加入以下配置。

```groovy
dependencies {
    compileOnly files('libs/flymetothemcoo-api-26.91.168+26.2.jar')
}
```

主模组运行时已提供 API。不要把 API 再打进附属，无需引用 `adapter262` 或 `core`。源码和 Javadoc 构件分别带 `-sources` 和 `-javadoc` 后缀。许可为 GPL-3.0-only。

必需依赖可在 `fabric.mod.json` 约束主模组版本。软依赖应先检查平台是否安装，再调用 `FlyMeApi.apiVersion()` 判断运行时版本，最后加载引用 1.7 类型的适配类。避免在通用入口的静态字段、父类或方法签名里直接引用可选类型。

## 驾驶状态与 HUD

`FlyMeApi.currentVehicleStatus()` 和 `FlyMeApi.vehicleStatus(instanceId)` 返回 `Optional<VehicleStatus>`。只有本机正在驾驶的受管实例才有状态，按 ID 查询也只匹配这架载具。查看附近载具的公开姿态仍可用 `vehicleAttitude(instanceId)`。状态读取与飞控是否注册、是否接管、包是否允许飞控、玩家是否显示面板均无关。

| 方法 | 读数 |
| --- | --- |
| `instanceId()`、`definitionId()` | 实例 UUID 字符串与载具包定义 ID |
| `throttle()`、`engineTarget()` | 同一个服务端目标功率，范围 0–1。航天器返回有符号纵向推进指令的绝对值（前推/反推都取正），纯升降与悬停显示 0；显示百分比时乘 100 |
| `enginePower()` | 平滑后的引擎功率，范围 0 到 1，可能滞后于油门，也可能在断油后短暂残留 |
| `powered()`、`powerAvailable()` | `powered()` 表示引擎正在出力，要求动力可用且同帧引擎功率大于零。`powerAvailable()` 只看服务端燃料和耐久许可，停机待命时也可能为真 |
| `fuel()`、`maxFuel()`、`fuelRatio()` | 燃料、容量和限制在 0–1 的比例。无有效容量时为 `NaN` |
| `health()`、`maxHealth()`、`healthRatio()` | 耐久、最大耐久和限制在 0–1 的比例。未知值为 `NaN` |
| `afterburner()`、`lowFuelAlert()`、`lowHealthAlert()` | 加力生效状态与服务端已按实例偏好过滤的两个告警位 |
| `gearDeployed()`、`lightsOn()`、`autodrive()` | 起落架放下指令、灯光开关、平台开发自动驾驶占用。无对应能力时为 `false` |
| `serverTick()`、`partialTick()` | 本次读取的服务端样本时刻与客户端插值分数。状态随 10 Hz 姿态回放时间选帧，燃料、耐久和开关保留离散读数 |

下机、收纳、换世界、断线、协议不可用、超过 10 个客户端 tick 未收到遥测时，本地驾驶的三个 `currentVehicle…` 查询都为空。首次绑定前和旧服务器只发无实例标记的 HUD 时，状态查询也为空。旧服可继续使用已有的姿态、物理参数和原生 HUD。

下面的例子适合在客户端每 tick 更新一次。仪表需要显示时再渲染 `status`。调用 `update(false)` 或 `disable()` 即可恢复面板。鞘翅滑翔和步行时读不到驾驶状态，附属可以继续绘制自己的基础仪表。

```java
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.VehicleStatus;

public final class PilotOverlay {
    private VehicleStatus status;

    public void update(boolean showFlightInstruments) {
        status = showFlightInstruments ? FlyMeApi.currentVehicleStatus().orElse(null) : null;
        FlyMeApi.setVehicleHudPanelVisible(status == null);
    }

    public float throttlePercent() {
        return status == null ? Float.NaN : status.throttle() * 100f;
    }

    public void disable() {
        update(false);
    }
}
```

`setVehicleHudPanelVisible(false)` 仅隐藏当前驾驶会话的角落仪表（含无框仪表和基础文字 HUD），顶部警报、提示音与 MouseFlight 准星保持原有行为。传入 `true` 解除隐藏，仍尊重玩家的 HUD 开关和位置。换车、下机或断线自动释放，无需写配置。同一会话多个附属调用时以最后一次为准。

## 引擎喷口与尾焰（API 1.4）

`FlyMeApi.currentEngineStatus()` 返回本机驾驶载具的引擎视觉遥测；`FlyMeApi.engineStatus(instanceId)` 查询任意已追踪实例；`FlyMeApi.engineNozzles(instanceId)` 只取喷口列表。没有有效驾驶员、旧服或未收到配置时返回空。

`EngineStatus` 提供 `enginePower()`/`engineTarget()`/`boostActive()` 与 `nozzles()`。每个 `Nozzle` 含模型局部 `position()`、世界 `worldPosition()`、向外 `direction()`、正交 `right()`/`up()`、`radiusX()`/`radiusY()`、`afterburnerActive()` 与 `afterburnerIntensity()`。只有 `AFTERBURNING_JET` 喷口可能产生正强度；`afterburnerActive()` 与 `afterburnerIntensity() > 0` 严格一致。API 1.6 起新增 `EngineStatus.Type.SPACESHIP`：它表示独立配色的飞船推进喷口，始终可渲染、不受喷气加力阈值限制；`Nozzle.colorRgb()` 返回 `0xRRGGBB` 配色，旧的 11 参 `Nozzle` 构造器继续兼容并报告白色。

尾焰渲染接管在客户端初始化时注册一次：

```java
AutoCloseable lease = FlyMeApi.registerExhaustRenderer(status -> {
    // 绘制整机尾焰；返回 true 表示本次接管，false 回退内置渲染
    return true;
});
```

关闭 `lease` 即恢复内置渲染；重复注册会抛 `IllegalStateException`。内部每帧通过 `submitExhaust(status)` 提交，附属不要手动调用。`hasExhaustRenderer()` 可用于避免重复注册。

## 飞行包线

通过 `FlyMeApi.currentVehicleFlightParams()` 或 `FlyMeApi.vehicleFlightParams(instanceId)` 读取。新字段由服务端随配置同步。旧服、未知值和不适用的字段返回 `NaN`，使用前请检查 `Float.isFinite` 或 `Double.isFinite`。

| 方法 | 单位和来源 |
| --- | --- |
| `stallSpeed()` | 固定翼包的可选 `limits.stall_speed`，单位 m/s，范围为大于 0 且不超过 55。仅供告警，缺省不推算，不改变升力或失速物理 |
| `maxSpeed()` | AIR 的服务端硬上限 55 m/s。载具实际可达速度取决于动力和阻力 |
| `maxAltitude()` | `altitude.max_y`，绝对世界 Y，单位为格。离地高度另读 `agl()` |
| `maxPitch()`、`maxRoll()` | 普通模式的最大俯仰幅度和自动压坡幅度，单位为度。直升机取速度曲线的上界，独立三轴另看 `currentControlCapabilities()` |
| `collisionSafeSpeed()`、`groundTaxiSpeed()` | 碰撞安全速度和包声明的地面滑行速度，单位 m/s。滑行速度显式配置 0 时返回 0，未配置时返回 `NaN` |

姿态里的速度是格/tick。与上表比较前，把所需方向的速度换算为格/秒（正常服速乘 20）。平台没有逐台引擎的数量、型号和故障数据。

## 普通飞控输入

`VehicleInputSink.set(throttle, steer, pitch, brake)` 的三个浮点轴范围为 `[-1, 1]`。越界会限幅，非有限值归零。以下为默认键位。

| 参数 | 行为 |
| --- | --- |
| `throttle` | 正值对应 `Space`，负值对应左 `Shift`。有动力的固定翼每 tick 将目标功率加上 `0.1 × throttle` 并限制在 0–1。零保持，负值还会按幅度减速 |
| `steer` | 正值对应 `A` 向左，负值对应 `D` 向右。普通模式保留自动压坡，四旋翼使用侧移 |
| `pitch` | 正值对应 `W` 低头或前进，负值对应 `S` 抬头或后退。支持地面滑行的剖面用此轴前后移动 |
| `brake` | 固定翼在地面和空中都可全力制动，制动本身不改变目标功率。左 `Shift` 同时收油并刹车。其他剖面忽略此位 |

直升机、旋翼机、飞艇和四旋翼的 `throttle` 用于升降，正升负降。直升机按配置起转，飞艇和四旋翼有动力时目标功率为 1。普通旋翼机未满转时用正 `pitch` 预旋。自动油门应根据剖面和 `engineTarget()` 反馈生成输入。

服务端从 `26.37.70+26.2` 起，普通 `HELICOPTER` 的 `set(...)` 会使用速度辅助。油门输入按比例命令包配置的爬升或下降速度，前后和侧移轴回到零时会根据余速制动。需要直接控制各轴角速度和总距的附属可协商 `setAxes(...)`。

## 自主飞控与镜头示例

在附属客户端初始化时调用一次 `FlyMeApi.registerFlightSimProvider(provider)`。下面的类可以只用 API JAR 编译。附属在每个采样周期前更新自己的开关和摇杆值。示例只在固定翼上申请三轴和镜头，关闭时让出控制权。

```java
import dev.flymetothemcoo.api.*;

public final class DemoControls implements IndependentFlightSimControlProvider {
    public boolean enabled;
    public float throttle, yaw, pitch, roll;
    public boolean brake;
    private CameraOverrideHandle camera;

    @Override
    public boolean isActive(FlightSimContext context) {
        if (!enabled) return false;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        return caps != null && caps.independentAxes()
                && "AIRPLANE".equals(caps.flightProfile());
    }

    @Override
    public boolean sample(FlightSimContext context, VehicleInputSink out) {
        if (!(out instanceof AdvancedVehicleInputSink axes)) return false;
        camera = FlyMeApi.requestCameraOverride(
                "demo", context.instanceId(), CameraFollowOptions.FULL).orElse(null);
        if (camera == null) return false;
        axes.setAxes(throttle, yaw, pitch, roll, brake);
        return true;
    }

    @Override
    public void onControlLost() {
        if (camera != null) camera.close();
        camera = null;
    }
}
```

## 采样和回退

- 注册和注销可跨线程调用。查询、激活、采样、镜头申请与释放都在客户端主线程执行。客户端每个 tick 末尾至多发送一帧控制，通常为 20 Hz。不要在回调中阻塞、保存 Sink 或跨线程写入。
- 必须已通过握手、正在驾驶受管 AIR 载具且包允许 `flight_simulator.supported`。所有 Provider 均需新鲜遥测，自主 Provider 还需要当前实例的真实飞行剖面。平台开发自动驾驶启用时暂停采样。HUD 首包抵达前油量、耐久及上限可能为零。
- 按注册顺序先尝试 `isActive` 返回 true 的自主 Provider，再按注册顺序尝试普通 Provider。无需逐实例开关。每次调用独立暂存，最后一次写入决定输入类型和数值。返回 false、异常、未写入、高级输入含非有限值或帧类型与当前控制通道不匹配时继续尝试后续 Provider。首个提交成功者获得该 tick 的输入、镜头与按键优先权，全部失败时使用原生操控。
- `currentControlCapabilities()` 为空表示当前没有可查询的驾驶会话。若返回 `independentAxes() == false`，例如旧服、未协商新通道、剖面不支持或参数不足，只提供基础 Sink。附属可明确调用 `set`，也可以返回 false 交回平台。平台不会把 Roll 转成 steer。
- 已接管的自主 Provider 落选、关闭、注销、换车、下机、断线或换维度时，平台自动释放镜头并调用一次 `onControlLost()`，可在此清空附属的控制状态。注销使用 `FlyMeApi.unregisterFlightSimProvider(provider)`，注册变化在采样时生效。

## 轴、单位与能力

`setAxes(throttle, yaw, pitch, roll, brake)` 的四个数均为无量纲输入，有限值限幅到 `[-1, 1]`。正 Yaw 向右，正 Pitch 低头，正 Roll 右翼下沉。普通 `set(throttle, steer, pitch, brake)` 的正 steer 向左，并带有自动压坡。位置单位为格，速度为格/tick，姿态单位为度。客户端提交输入，姿态与位置由服务器求解。

| 剖面 | Pitch 范围 | Roll 范围 | 油门与刹车 |
| --- | --- | --- | --- |
| AIRPLANE | 基础高级模式 ±75°，协商机身轴后可连续俯仰 | 连续横滚，读数为 [-180°, 180°) | 目标功率每 tick 增加 0.1 × 油门，零保持，负值收油并减速，brake 全刹 |
| HELICOPTER | 基础高级模式 ±48°，协商直升机特技输入后可连续俯仰 | 基础高级模式 ±48°，特技输入可连续横滚 | 有动力时按包配置起转，普通油门为有符号总距，正升负降；协商绝对通道后用 `setCollectiveAxes` 提交 `0–1` 总距，brake 无效 |
| ROTORCRAFT | ±48° | ±48° | 未满转时用正油门预旋，持续满油门约 67 tick 达到目标满转。油门同时控制总距，brake 无效 |
| SPACESHIP | 机身轴连续俯仰 | 机身轴连续横滚 | 独立输入沿世界 Y 轴升降，推进和横移沿机身轴 |
| AIRSHIP、QUADCOPTER | 基础输入 | 基础输入 | 维持原有控制 |
| GROUND、未知剖面 | 无独立三轴 | 无独立三轴 | 不提供高级 Sink |

`yawRate()`、`pitchRate()`、`rollRate()` 分别为载具包的 yawSpeed、pitchSpeed、rollFactor / 10，单位为度/服务端 tick。三者都必须有限且为正。`pitchLimit()`、`rollLimit()` 与 `continuousRoll()` 可用于界面提示。地面保留转向、滑行和接地回正保护，空中零角输入不主动旋转。风、碰撞、动力、燃料、55 m/s 极速和绝对高度上限由服务端处理。

从 `26.40.73+26.2` 起，服务器和客户端可协商空中机身轴。固定翼通过 `setAxes(...)` 提交机身局部角速度，直升机通过 `setRotorAxes(throttle, yaw, pitch, roll, lateral)` 申请特技输入。直升机同时满足 `independentAxes()` 且 `pitchLimit()` 为 180 时可使用该路径。`lateral` 范围为 `[-1, 1]`，正值向航向右侧，工作转速下满输入目标为 6 m/s。基础高级模式的直升机用 `setAxes(...)` 控制限幅姿态。

旋翼总距归零只取消额外升降推力。满功率水平静止、无风时能保持平衡，实际有风或已有速度时仍会漂移。附属可用倾角和总距纠偏，直升机横向推力还受包内 `helicopterStrafeSpeed` 影响。自动悬停与回正由附属实现。

### 直升机绝对总距与旋翼遥测（API 1.7）

协商绝对总距通道后，`FlyMeApi.collectiveAvailable()` 返回 `true`。该标志只表示当前服务器接受 `v4/control_rotor_collective` 帧，不代表当前载具一定是直升机；请同时检查 `currentControlCapabilities()` 的 `flightProfile()` 与 `independentAxes()`。

`AdvancedVehicleInputSink.setCollectiveAxes(collective, yaw, pitch, roll)` 的首轴是 `0–1` 绝对值：`0` 不追加垂直推力，`1` 请求满总距。它与旧的 `setRotorAxes(throttle, yaw, pitch, roll, lateral)` 不同，后者首轴是有符号油门（正升负降），且带独立横移。未协商绝对通道时继续使用 `setRotorAxes`，平台会保留 1.6 行为。

```java
if (FlyMeApi.collectiveAvailable()) {
    axes.setCollectiveAxes(collective, yaw, pitch, roll);
} else {
    axes.setRotorAxes(signedThrottle, yaw, pitch, roll, lateral);
}
```

`FlyMeApi.currentRotorStatus()` 返回本机驾驶实例的最近旋翼样本，`FlyMeApi.rotorStatus(instanceId)` 可查询任意已追踪实例；两者均为 `Optional<RotorStatus>`，无驾驶员、非旋翼剖面或旧服时为空。样本跟随 10 Hz 遥测回放，只用于仪表和动画，不授予控制权。

| `RotorStatus` 字段 | 含义 |
| --- | --- |
| `rotorRpm()` | 旋翼转速，按额定转速归一化 |
| `collective()` | 当前总距指令 |
| `engineLoad()`、`torque()` | 调速器负载与旋翼扭矩估计 |
| `hoverCollective()` | 当前盘面效率下的悬停总距 |
| `translationalLift()`、`groundEffect()` | 平移升力与地效增益 |
| `vortexRing()` | 涡环导致的升力损失 |
| `governorActive()`、`autorotation()` | 调速器启用与断油自转状态 |

所有数值都由构造器归一化到 `0–1`：有限越界值被 clamp，`NaN` 与 `±Infinity` 归零。附属可以直接绘制，无需再次防御非有限值。

`CameraOverrideHandle.setRotorLook(yaw, pitch)` 为直升机/旋翼机提供相对机身的只读观察偏移，正值向右/向下，在完整机体姿态之后合成。它与 `setShipLook` 一样只在该 Provider 的抽样胜出时生效，非有限值被忽略。

### 固定翼气动遥测（API 1.12）

协商成功且服务端支持 `v4/aero_status` 时，`FlyMeApi.aeroAvailable()` 返回 `true`。该标志只代表通道已协商，不代表当前载具是固定翼；请结合 `currentControlCapabilities().flightProfile()` 或 `VehicleAttitude.flightProfile()` 判断。旧服或未协商时保持 `false`，所有气动查询返回 `Optional.empty()`。

`FlyMeApi.currentAeroStatus()` 返回本机驾驶实例的最新固定翼样本；`FlyMeApi.aeroStatus(instanceId)` 可查询任意已追踪固定翼实例。两者均为 `Optional<AeroStatus>`，未驾驶、非 `AIRPLANE`、未连接或遥测过期时为空。样本与姿态共用 10 Hz 回放节奏，仅用于仪表/动画，不授予控制权。接地停放或滑跑时仍会同步真实空速，但角速度、过载与失速状态清零且 `aeroActive()` 为 `false`，便于 HUD 平滑过渡；服务端在 tracking 建立时立即补发首帧，并在切换为非固定翼或退出追踪时发送清除帧。

| `AeroStatus` 字段 | 含义 |
| --- | --- |
| `airspeed()` | 真空速，m/s，`0–200` |
| `aoaDeg()`、`sideslipDeg()` | 有符号迎角/侧滑角，度，`-180–180` |
| `yawRateDeg()`、`pitchRateDeg()`、`rollRateDeg()` | 机体角速度，度/秒，`-720–720`。俯仰正值低头，滚转正值右压坡，符号约定与 `VehicleAttitude` 一致 |
| `loadFactorG()` | 有符号法向过载，G，`-20–20`；正飞平飞约 `1.0`，倒飞为负 |
| `stallFactor()` | 渐进失速进度，`0–1` |
| `stalling()` | 是否超过临界迎角 |
| `aeroActive()` | 当前是否处于空中 Simcade 气动阶段 |

所有数值都由规范构造器消毒：有限越界值被 clamp，`NaN` 与 `±Infinity` 归零。附属可以直接绘制，无需再次防御非有限值。HUD 与翼尖涡流已消费同一份数据：当 `stalling()` 为真或 `stallFactor() >= 0.45` 时显示失速标签；当 `|loadFactorG()| >= 2.2` 或 `stallFactor() >= 0.25` 时增强原版翼尖凝结尾迹，不新增自定义粒子或渲染通道。

#### 固定翼静态包线 `AeroParams`（API 1.12）

`FlyMeApi.currentAeroParams()` 返回本机驾驶固定翼实例的静态包线快照，`FlyMeApi.aeroParams(instanceId)` 可查询任意已追踪固定翼实例；两者均为 `Optional<AeroParams>`，非 `AIRPLANE`、未追踪、遥测过期或旧服时为空。该快照由服务端 `v4/proxy_aero_params` 通道按事件同步：tracking 首帧、`reload`/配置重播，以及改装工坊保存 5 轴航空调教后的即时广播；退出追踪或切换为非固定翼时服务端发送清除帧。它返回**当前生效值**（已叠加 5 轴调教投影），不是包内原始基线，适合绘制 G 值/失速包线刻度与仪表红区。

| `AeroParams` 字段 | 含义与单位 |
| --- | --- |
| `instanceId()`、`definitionId()` | 实例 UUID 与包定义 ID |
| `referenceSpeed()` | 气动参考速度，m/s，`0–200` |
| `stallSpeed()` | 失速速度，m/s，`0–200` |
| `cornerSpeed()` | 最佳盘旋速度，m/s，`0–200` |
| `cl0()` | 零迎角升力系数，`0–2` |
| `liftSlope()` | 升力线斜率，`0–0.5`（每弧度） |
| `invertedLiftRatio()` | 倒飞升力比例，`0–1.5` |
| `maxLiftG()` | 结构升力上限，G，`0–15` |
| `stallAoaDeg()` | 临界迎角，度，`0–45` |
| `postStallLiftFloor()` | 失速后保留升力比例，`0–1` |
| `stallNoseDrop()` | 失速低头权限，`0–2` |
| `inducedDrag()` | 诱导阻力系数，`0–0.5` |
| `sideForceGain()` | 侧向力增益，`0–2` |
| `knifeEdgeLift()` | 刀锋飞行升力比例，`0–2` |
| `highSpeedAuthority()` | 高速控制权限保留比例，`0–1` |
| `rollResponse()`、`pitchResponse()`、`yawResponse()` | 三轴角速度响应增益，`0–2` |
| `angularDamping()` | 角速度阻尼，`0–1.5` |

所有数值在规范构造器内消毒：有限越界值 clamp 到上述区间，`NaN` 与 `±Infinity` 归零，`null` 标识符归一为空串。使用示例：

```java
FlyMeApi.currentAeroParams().ifPresent(params -> {
    float stall = params.stallSpeed();       // m/s
    float corner = params.cornerSpeed();     // m/s
    float maxG = params.maxLiftG();          // G
    // 包线刻度位置 = 当前空速 / params.referenceSpeed()
});

FlyMeApi.aeroParams(instanceId).ifPresent(params -> renderWingEnvelope(params));
```

**高级独立轴契约**：固定翼统一 Simcade 气动在高级独立轴模式（`FlightControlCapabilities.independentAxes()`）下默认关闭服务端自动回正/配平（assist），由附属或驾驶员直接给出三轴指令；`AeroStatus` 只读反馈用于观察模型输出，不会改变该开关。需要自动配平时请退出高级模式或在附属内自行闭环。该契约直接对接 Issue #14 / Jagger 的固定翼统一气动需求。

### 航空性能调教与外部编辑器（API 1.9）

API 1.9 开放 5 轴航空调教与 `AirTuningAddon`。所有类型均为 JDK-only 不可变值对象，提交仍走服务端权威的 `v4/apply_ground_tuning` 通道，并重新校验 owner、停稳/接地、剖面与包授权边界。

| 类型 | 用途 |
| --- | --- |
| `AirTuning(cruise, agility, braking, damping, power)` | 5 轴草稿，每轴 `[-1, 1]`；`STOCK` 全零，`sanitize(...)` 修复导入数据，`hasValidAxes()` 防御非法值 |
| `AirTuningBounds` | 剖面/包授权区间，`FULL` / `LOCKED`，`clamp(tuning)` 与 `tunable()` |
| `AirTuningContext` | 实例/定义/显示名、`flightProfile()`、当前调教、bounds、预设名与 `submit(tuning, presetName)` |
| `AirTuningAddon` | 外部航空调教编辑器：`overridesNativeEditor`、`disabledReasonKey`、`openEditor` |

同一组轴在三种剖面下语义不同：

| 轴 | AIRPLANE | HELICOPTER / ROTORCRAFT | SPACESHIP |
| --- | --- | --- | --- |
| `cruise` | 高速低阻巡航 ↔ 短场升力/滑翔 | 爬升权限 ↔ 前飞增益 | 极速 ↔ 加速 |
| `agility` | 滚转/偏航敏捷 ↔ 稳定巡航 | 倾转响应 ↔ 姿态阻尼 | 三轴敏捷 |
| `braking` | 强烈俯仰/制动 ↔ 柔和滑行 | 横移/制动权限 | 制动/反推 |
| `damping` | 飞控阻尼 | 偏航权限 ↔ 旋转阻尼 | 横移/升降权限 |
| `power` | 动力响应/油耗 | 动力响应/油耗 | 动力响应/油耗 |

注册示例：

```java
public final class MyAirTuningAddon implements AirTuningAddon {
    @Override
    public boolean overridesNativeEditor(AirTuningContext context) {
        return context.flightProfile().equals("AIRPLANE");
    }

    @Override
    public void openEditor(AirTuningContext context) {
        AirTuning draft = context.currentTuning();
        AirTuningBounds bounds = context.bounds();
        // 打开附属界面；提交必须走平台回调：
        context.submit(bounds.clamp(draft), "Cruise A");
    }
}

FlyMeApi.registerAirTuningAddon(new MyAirTuningAddon());
FlyMeApi.unregisterAirTuningAddon(addon);
```

平台在点击右侧悬浮栏的独立改装入口或原生工坊入口时评估一次 `airTuningAddonSnapshot()`；所有回调均以 `try-catch (Throwable)` 隔离，异常或崩溃自动回退原生航空工坊。空中的载具必须先停稳/接地才会应用调教。

### 外观、自定义渲染与销毁事件（API 1.10）

API 1.10 将外观（外观查询、热切换、编辑器 Add-on）、调教预设目录、客户端 VFX 渲染接管与服务端销毁事件一并开放，全部保持 1.0–1.9 的源码与二进制兼容。

**外观值对象**：`VehicleAppearance` 是 JDK-only 不可变快照，字段为 `primaryLightRgb()`、`accentLightRgb()`（`-1` 表示沿用载具包颜色）、`ambientEnabled()`、`ambientMode()`、`ambientPrimaryRgb()`、`ambientSecondaryRgb()`、`ambientCycleSeconds()`、`smokeEnabled()` 与 `smokeRgb()`。`sanitize(airborne)` 按车型裁剪能力：`GROUND` 关闭表演拉烟、`AIR` 关闭底盘氛围灯。`resolveAmbientRgb(timeSeconds)` / `resolveAmbientAlpha(timeSeconds)` 与平台原生渲染严格同步，附属 HUD 或自定义渲染不需要复刻颜色数学。`AmbientLightMode` 为 `OFF` / `STATIC` / `BREATHING` / `RAINBOW` / `DUAL_ALTERNATE`；`ambientCycleSeconds()` 自动落在 `2.0–8.0` 秒。

```java
FlyMeApi.currentVehicleAppearance().ifPresent(a -> {
    int rgb = a.resolveAmbientRgb(level.getGameTime() / 20.0);
    float alpha = a.resolveAmbientAlpha(level.getGameTime() / 20.0);
    // 绘制自定义 HUD / 仪表
});
FlyMeApi.vehicleAppearance(instanceId);      // 任意已追踪实例
boolean hidden = FlyMeApi.otherCustomLightsHidden();
boolean ambientSent = FlyMeApi.toggleCurrentAmbientLight(); // 仅 GROUND
boolean smokeSent = FlyMeApi.toggleCurrentSmokeTrail();     // 仅 AIR
```

`toggleCurrentAmbientLight()` / `toggleCurrentSmokeTrail()` 只在端坐于自己的受管代理、握手可用、车型匹配且 `v4` `ActuatorActionPayload` 可发送时返回 `true`；服务端仍独立校验归属、车型、状态与频率。全部查询在无本机驾驶、旧服或未收到下行时返回 `Optional.empty()` / `false`，不会抛出。

**外观编辑器 Add-on**：与 `GroundTuningAddon` 同构。注册后平台在打开外观工坊时评估一次（绝不逐帧），回调全部以 `try-catch (Throwable)` 隔离。

| 类型 | 用途 |
| --- | --- |
| `VehicleAppearance` | 完整外观快照；`DEFAULT` / `STOCK_COLOR`，`sanitize(airborne)` 与同步颜色数学 |
| `AppearancePreset` | 官方或包作者预设：id、名称/描述 key + fallback、完整外观 |
| `AppearanceContext` | 实例/定义/显示名、`airborne()`、`currentAppearance()`、`presets()`、`packAuthoredPresets()`、`submit(appearance)` |
| `AppearanceAddon` | `overridesNativeEditor`、`disabledReasonKey`、`openEditor` |

```java
public final class MyAppearanceEditor implements AppearanceAddon {
    @Override public boolean overridesNativeEditor(AppearanceContext context) { return true; }
    @Override public void openEditor(AppearanceContext context) {
        VehicleAppearance draft = context.currentAppearance()
                .withSmoke(true, 0x66CCFF);
        context.submit(draft); // 自动 sanitize，服务端最终裁决
    }
}
FlyMeApi.registerAppearanceAddon(new MyAppearanceEditor());
```

**航空调教预设**：`AirTuningContext.presets()` 返回 `List<AirTuningPreset>`，`packAuthoredPresets()` 标明来源是载具包还是官方目录。旧 8 参 `AirTuningContext` 构造器保留，新建实例时预设为空。

**自定义世界 VFX 渲染**：与 API 1.4 的 `registerExhaustRenderer` 同一单例 + `AutoCloseable` 模式。

| 方法 | 用途 |
| --- | --- |
| `registerUnderglowRenderer(Predicate<UnderglowSnapshot>)` | 接管底盘氛围灯整帧；`UnderglowSnapshot` 含实例/定义、`localPlayerPiloting()`、`onGround()`、`resolvedRgb()`/`resolvedAlpha()`、`appearance()`、世界坐标/`yawDeg()`/`visualHeave()`、足迹与双侧灯带几何 |
| `registerSmokeRenderer(Predicate<SmokeTrailSnapshot>)` | 接管表演拉烟整帧；`SmokeTrailSnapshot` 含 `smokeActive()`、`smokeRgb()`、位姿、`speedMps()` 与 `emitters()`（每个 `Emitter` 含模型局部与世界坐标） |

```java
AutoCloseable handle = FlyMeApi.registerSmokeRenderer(snapshot -> {
    for (SmokeTrailSnapshot.Emitter emitter : snapshot.emitters()) {
        // 用 emitter.worldX/Y/Z() 生成自定义烟雾
    }
    return true; // 返回 true 表示完全接管本帧，平台跳过默认烟团
});
handle.close();
```

只有注册了渲染器时才构造快照；未注册时零额外分配。渲染器抛 `RuntimeException`/`LinkageError` 时该帧回退平台默认效果，不会中断整帧渲染。

**服务端载具销毁事件**：

```java
FlyMeApi.registerVehicleDestroyedListener(event -> {
    // event.instanceId()/definitionId()/vehicleName()
    // event.ownerUuid()/pilotUuid()/pilotName()
    // event.underwater()
});
```

事件在载具耐久从 >1% 跌破 ≤1% 且有人驾驶时触发一次；进水损毁（`underwater() == true`）同样触发。事件派发与聊天广播开关**完全解耦**：`ServerConfig.broadcastVehicleDestroyed()` 只控制聊天公告，不抑制 `VehicleDestroyedListener`。每个监听器都包裹 `try-catch (Throwable)`，坏附属不会阻塞其他监听器或服务端 tick。监听器运行在服务端线程，应快速返回。

### 航天器

使用航天器 API 1.6 能力的附属应在 Fabric 依赖中声明 FlyMe `26.62.125+26.2` 或更新版本。软依赖需先检查运行时模组版本，因为较旧的 API 缺少这些方法。

协商扩展通道后，`currentControlCapabilities()` 返回 `flightProfile()` 为 `SPACESHIP` 且 `independentAxes()` 为 true。调用 `setSpaceshipAxes(vertical, yaw, pitch, roll, longitudinal, strafe)` 提交机身轴输入，六轴范围均为 `[-1, 1]`。正升降沿世界 Y 轴向上，正推进向机头，正横移向机身右侧。基础 Sink 仍可用 `set` 请求升降、偏航和前后推进。

`setSpaceshipAxes` 之后还可调用三个 API 1.6 默认方法：`boostSpaceship()` 请求本帧临时加力（仍受载具包与燃料限制）；`retainShipFlight()` 请求擦地时仅制动穿地分量并保持飞行；`setShipProgram(ShipProgram)` 上报本帧视觉起降程序，服务端随遥测下发给其他客户端。它们都是可选的默认方法，不实现时行为与旧版一致。

`IndependentFlightSimControlProvider.onShipThrottleCut(boolean forward)` 会在服务端确认航天器水平撞墙并切断推进时回调，`forward` 表示被切断的是前推还是反推。附属应清除对应方向的锁存输入；该回调只对已接管的自主 Provider 触发。

附属可通过 `priorityKeyMappings()` 声明注册键位 ID，接管后这些键位会优先分发。允许飞行附属时，普通驾驶也可通过可选的 `spaceshipTravelInput()` 读取控制器升降、偏航和前后推进。该方法按此顺序返回三个归一化轴，无有效输入时返回 `null`。

### 航天器飞控程序（API 1.6）

`FlyMeApi.currentShipProgram()` 返回本机驾驶航天器的视觉飞控程序；`FlyMeApi.shipProgram(instanceId)` 查询任意已追踪实例。两者返回 `Optional<ShipProgram>`，在没有本机驾驶、非航天器、旧服或未收到可选下行时为空。状态只用于动画和仪表，不授予控制权。

| `ShipProgram.Phase` | 序号 | 含义 |
| --- | --- | --- |
| `IDLE` | 0 | 停机，进度恒为 0 |
| `TAKEOFF_CONFIRM` | 1 | 起飞确认 |
| `LIFT_OFF` | 2 | 自动升空 |
| `LANDING_CONFIRM` | 3 | 降落确认 |
| `LEVELING` | 4 | 减速调平 |
| `HOLDING` | 5 | 稳定悬停 |
| `DESCENDING` | 6 | 缓降 |
| `CRUISE` | 7 | 巡航/空中悬停 |

`ShipProgram.phase()` 返回当前阶段，`progress()` 为整段程序的 0–1 进度；`isTakingOff()`、`isLanding()`、`takeoffProgress()`/`landingProgress()` 与 `resolved(onGround)` 提供便捷分类。`ShipProgram.decode(phase, percent)` 解码服务端的阶段序号和百分比，非法值返回 `ShipProgram.IDLE`。普通飞控可通过 `AdvancedVehicleInputSink.setShipProgram(...)` 上报自己的程序快照。

## 临时 Camera

只允许在 `sample` 中以当前 `context.instanceId()` 申请。所有权由实际 Provider 和实例共同决定，`ownerId` 为非空附属标识。同一 Provider 重复申请相同选项返回原句柄，冲突返回空。更改选项前先 `close()`。新申请在该次输入获胜后生效，落选尝试不会影响其他 Provider。关闭过期句柄不会撤销后续申请。

`CameraFollowOptions.FULL` 打开全部八项。也可依次指定 `threeAxisFreeCamera`、`firstPersonAttitudeFollow`、`thirdPersonAttitudeFollow`、`followYaw`、`followPitch`、`followRoll`、`cameraAttitudeSync`、`thirdPersonRollSync`。后两项沿用第一、第三人称的 FA 同步规则，需要彻底禁用 Roll 时也应关闭对应同步项。

`CameraOverrideHandle` 可以暂存三种调整，随胜出的输入生效：`setThirdPersonOffset(right, up, distance)` 以格为单位偏移第三人称位置，合成位移参与碰撞检测。`setViewPitchOffset(down)` 以度为单位改变视线，正值低头。启用 `followPitch` 后可用 `setViewPitchLocked(true)` 将相对机身俯仰锁为 0°，水平环顾仍可用。调用返回 `true` 表示客户端接受了该项暂存请求。

API 1.6 起航天器还可调用 `setShipLook(yaw, pitch)`：以度为单位设置相对机身的自由观察偏移，正值向右/向下，在完整机身姿态之后合成，因此第三人称 Alt 环顾仍保持机身横滚语义。非航天器 Provider 或非当前抽样窗口的调用会被忽略。航天器 `setThirdPersonOffset` 的距离上限提高至 21 格（基础 16 格之外额外 5 格），用于速度/加力动态后拉；距离按渲染帧插值，避免遥测跳变。

生效期间平台暂停 MouseFlight，保留自由观察语义。释放时采用玩家最新的基础偏好和鼠标开关，不写 `client.json`。镜头和 HUD 共用原有 Camera 旋转、方向向量、碰撞与视锥路径。已经读取 `Camera.getViewRotationMatrix()` 的水平仪无需再次叠加横滚。

### 航天器惯性滑行（26.77.152）

先检查 `FlyMeApi.shipCoastAvailable()`。在每个需要滑行的输入帧调用
`setSpaceshipAxes(0, yaw, pitch, roll, 0, 0)` 后调用 `coastSpaceship()`。
仅对有动力、离地的机体系航天器生效。服务端保留世界速度，继续处理旋转、碰撞、燃料及高度限制。
不与加力、非零平移或起降程序叠加。停止请求后按载具包加减速度重新跟踪目标速度。
旧服务端没有该通道，附属应保留原有巡航输入。客户端每 tick 仍仅发送一帧。
