# Fly Me to the Mcoo 参考资料与致谢

[本体来源](#本体来源) · [公开示例包](#公开示例包) · [飞行控制](#飞行控制) · [地面驾驶](#地面驾驶) · [机库与渲染](#机库与渲染) · [驾驶 HUD](#驾驶-hud-设计参考) · [附属与联调](#附属与联调) · [开发文档](#开发文档) · [发布核对](#发布核对)

本体与公开 API 采用 [GPL-3.0-only](LICENSE)，第三方声明见 [NOTICE](NOTICE)。前两节分别列出主 Mod 和独立载具包使用的代码与素材。后续章节按操控、渲染和附属开发列出设计参考与测试入口。安装与使用请看 [README](README.md) 和 [FMM Wiki](https://github.com/McooServers/FlyMetotheMcoo/wiki)。

## 本体来源

### Immersive Aircraft

感谢 Luke100000 和[社区贡献者](https://github.com/Luke100000/ImmersiveAircraft/graphs/contributors)开发 [Immersive Aircraft（IA）](https://github.com/Luke100000/ImmersiveAircraft)。FMM 从 IA 移植飞行物理、动画、相机、碰撞箱和渲染逻辑，用原版代理实体承载载具，服务端负责物理与状态。玩家无需安装 IA。

源码链接固定到 [26.2 对照快照 ca215f5](https://github.com/Luke100000/ImmersiveAircraft/tree/ca215f55562127761b108766e3ddb791aed67756)（[上游许可](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/LICENSE)）。比较后续改动可看 [26.2 分支](https://github.com/Luke100000/ImmersiveAircraft/tree/26.2)。早期调研也查过 [1.21.1](https://github.com/Luke100000/ImmersiveAircraft/tree/1.21.1)，渲染接口以 26.2 为准。

| 查什么 | IA 上游 | FMM 对应实现 |
| --- | --- | --- |
| 引擎、推力、飞行剖面 | [EngineVehicle](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/EngineVehicle.java) · [AircraftEntity](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/AircraftEntity.java) · [Rotorcraft](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/Rotorcraft.java) | [AirPhysicsSolver](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/AirPhysicsSolver.java) · [VehicleStat](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/ia/VehicleStat.java) |
| 载具属性、座位、碰撞箱 | [VehicleProperties](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/misc/VehicleProperties.java) · [乘员位置](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/misc/PassengerPositionDescriptor.java) · [碰撞箱](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/misc/BoundingBoxDescriptor.java) | [属性和坐标描述](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/ia/) · [代理控制](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/server/ProxyEntityController.java) |
| 鼠标飞行与驾驶舱视角 | [MouseFlight](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/client/MouseFlight.java) · [VehicleCameraTransform](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/client/VehicleCameraTransform.java) · [CameraMixin](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/mixin/client/CameraMixin.java) | [相机计算](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/camera/) · [相机接入](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/mixin/CameraMixin.java) |
| 模型、骨骼与关键帧 | [BBModel](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/resources/bbmodel/BBModel.java) · [BBAnimationVariables](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/resources/bbmodel/BBAnimationVariables.java) | [模型和动画](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/render/bbmodel/) · [动画变量](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/client/render/bbmodel/BBAnimationVariables.java) |
| 几何提交与尾迹 | [BBModelRenderer](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/client/render/entity/renderer/utils/BBModelRenderer.java) · [DeferredRenderBuffer](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/client/render/entity/renderer/utils/DeferredRenderBuffer.java) · [Trail](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/entity/misc/Trail.java) · [TrailRenderer](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/java/immersive_aircraft/client/render/entity/renderer/TrailRenderer.java) | [模型渲染](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/render/bbmodel/BBModelRenderer.java) · [翼尖轨迹](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/render/WingWake.java) · [带面渲染](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/render/WingWakeRenderer.java) |

更多类与字段的对应关系见[载具包规格](VEHICLE_PACK_SPEC.md)第 8 节。

### 机载音效与表达式解析

- 安装包内的 [9 个引擎与气流音效文件](flymetothemcoo-mod/src/main/resources/assets/flymetothemcoo/sounds/) 与 [IA 同名文件](https://github.com/Luke100000/ImmersiveAircraft/tree/ca215f55562127761b108766e3ddb791aed67756/common/src/main/resources/assets/immersive_aircraft/sounds/) 逐字节一致，包括三段启动音、四段螺旋桨音、`warship.ogg` 和 `woosh.ogg`。播放配置见 [sounds.json](flymetothemcoo-mod/src/main/resources/assets/flymetothemcoo/sounds.json)。
- IA 的 [sources.txt](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/resources/assets/immersive_aircraft/sounds/sources.txt) 列出 YellowJacketStudios 的 [Ford LTL 9000 启动与怠速](https://freesound.org/people/YellowJacketStudios/sounds/435656/) 和 kyles 的 [舷外机录音](https://freesound.org/people/kyles/sounds/637202/)，两者均标为 [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)。这份清单与两段战舰音效在[同一次提交](https://github.com/Luke100000/ImmersiveAircraft/commit/6bae5b9ec65b9f1e89e012a4b0eddb5f88240080)中加入。上游没有标明每段录音对应哪个成品文件。
- Mariusz Gromada 的 [MathParser.org-mXparser 5.2.1](https://central.sonatype.com/artifact/org.mariuszgromada.math/MathParser.org-mXparser/5.2.1) 随主 Mod 以 Jar-in-Jar 分发，用于动画求值。[初始化代码](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/client/render/bbmodel/BBAnimationVariables.java)调用 `License.iConfirmNonCommercialUse`。[该版本](https://github.com/mariuszgromada/MathParser.org-mXparser/tree/v.5.2.1)有商业和非商业两套条款，分发前请核对[版本对应的双许可协议](https://github.com/mariuszgromada/MathParser.org-mXparser/blob/v.5.2.1/LICENSE.txt)与嵌套 JAR 的 `META-INF/LICENSE`。

## 公开示例包

以 [v26.90.168+26.2 发行附件](https://github.com/McooServers/FlyMetotheMcoo/releases/tag/v26.90.168%2B26.2) 的 `public-example-packs.zip` 为核对基准。四个 ZIP 都由服主独立投放。主 Mod JAR 不含这些载具模型和贴图。

| 示例包 | 作者与原始文件 | 许可与改动 |
| --- | --- | --- |
| `双翼机_v1.1.0.zip` | McooServers / Immersive Aircraft · [Biplane 模型](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/resources/assets/immersive_aircraft/objects/biplane.bbmodel) · [贴图](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/resources/assets/immersive_aircraft/textures/entity/biplane.png) | GPL-3.0-only，改为单车定义与外置贴图，附包内 `LICENSE` |
| `竹跃机_v1.1.0.zip` | McooServers / Immersive Aircraft · [Bamboo Hopper 模型](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/resources/assets/immersive_aircraft/objects/bamboo_hopper.bbmodel) · [贴图](https://github.com/Luke100000/ImmersiveAircraft/blob/ca215f55562127761b108766e3ddb791aed67756/common/src/main/resources/assets/immersive_aircraft/textures/entity/bamboo_hopper.png) | GPL-3.0-only，适配载具包结构、物理和语言文件，附包内 `LICENSE` |
| `水滴_v1.0.5.zip` | Mcoo Aerobatics · [可编辑源码](examples/droplet/) · [RSEGordon 的原始贡献](https://github.com/McooServers/FlyMetotheMcoo/pull/1) | GPL-3.0-only，航天器模型、喷口与灯光示例，附 `LICENSE` 和 `NOTICE` |
| `福特野马65_v1.1.1.zip` | @9greenworks · [Ford Mustang ’65 – ’69](https://blockbenchworkshop.com/model/9greenworks/ford-mustang-65-69) | 模型与贴图采用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)。移除驾驶员几何，校正前向和轮胎接地面，拆分转向骨骼，增加动画、车灯与引擎声。详见包内 `CREDITS.txt` |

野马的引擎录音来自 Flechazo 的 [Polaris-Vehicle](https://github.com/Flechazo098/Polaris-Vehicle)。街道版使用 [`rally_car` 分转速录音](https://github.com/Flechazo098/Polaris-Vehicle/tree/32ead9230c10e4705dbee9298687de32260cfe63/src/main/resources/assets/polaris_vehicle/sounds/vehicle/engine)，经重采样、交叉淡化和变调生成启动、循环与轰油门音效。包内保留 [MIT 许可](https://github.com/Flechazo098/Polaris-Vehicle/blob/32ead9230c10e4705dbee9298687de32260cfe63/LICENSE)与署名。可对照上游[第三方声明](https://github.com/Flechazo098/Polaris-Vehicle/blob/32ead9230c10e4705dbee9298687de32260cfe63/src/main/resources/META-INF/THIRD-PARTY-NOTICES.txt)、[采样清单](tools/fetch_polaris_audio.py)、[音频处理](tools/generate_ground_engine_audio.py)和[打包脚本](tools/rebuild_ground_packs.py)。

### 其他适配样本

[改装版 Mustang](https://blockbenchworkshop.com/model/9greenworks/ford-mustang-65-69-modified) 和 [Jurassic Park Jeep](https://blockbenchworkshop.com/model/9greenworks/jurassic-park-jeep) 同出自 @9greenworks，用于验证不同轮组与骨骼。Mr.Mulle / VellEagle 的 [Civilian Aviation](https://modrinth.com/mod/civilian-aviation) 用于对照灯光、座舱音量和动画变量。可查 [LightEvaluator](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/render/LightEvaluator.java)、[车灯渲染](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/render/VehicleLightRenderer.java)与[循环音效配置](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/ia/LoopSoundProfile.java)。这些样本均未列入上述公开附件。Civilian Aviation 的资产标注为 All Rights Reserved。

## 飞行控制

飞行手册用来解释现象，游戏和模拟器用来比较操控感。FMM 的参数按每秒 20 次物理更新调试，载具包字段见[规格](VEHICLE_PACK_SPEC.md)第 4.5.11–4.5.14 节。

### 固定翼与翼尖尾流

- [固定翼提案 #14](https://github.com/McooServers/FlyMetotheMcoo/issues/14) 给出了平飞、侧飞和倒飞的对比条件。[NASA Glenn 的坡度转弯图解](https://www1.grc.nasa.gov/beginners-guide-to-aeronautics/banking-turns/)解释升力方向，[微软模拟飞行 SDK](https://docs.flightsimulator.com/html/Developer_Mode/Aircraft_Editor/Tabs/The_Flight_Model_Tab.htm) 可查空速与舵面响应。对应 [FixedWingAeroModel](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/FixedWingAeroModel.java)、[气动测试](flymetothemcoo-core/src/test/java/dev/flymetothemcoo/core/physics/FixedWingAeroModelTest.java)和 [AeroStatus](flymetothemcoo-api/src/main/java/dev/flymetothemcoo/api/AeroStatus.java)。
- [机种预设](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/FixedWingAeroProfile.java) 以《[皇牌空战](https://www.bandainamcoent.com/games/ace-combat-7)》和《[飙酷车神 2](https://www.ubisoft.com/en-us/game/the-crew/the-crew-2)》的操控感为目标。配平与响应调研还参考了 [X-Plane 12 手册](https://www.x-plane.com/manuals/desktop/)和 [IL-2](https://il2sturmovik.com/)。滑跑、制动和调校字段见[物理示例](https://github.com/McooServers/FlyMetotheMcoo/wiki/Physics-and-Examples)。
- [FAA 尾流资料](https://www.faa.gov/air_traffic/publications/atpubs/aip_html/chap7_section_4.html) 与 [NASA Glenn 下洗图解](https://www1.grc.nasa.gov/beginners-guide-to-aeronautics/downwash-effects-on-lift/)解释反向旋转的涡对和下沉。可对照 [NASA 流场图像](https://www.nasa.gov/image-article/prandtl-d-flow-visualization-using-laser-light-sheet/)与 [WingWakeTest](flymetothemcoo-adapter-262/src/test/java/dev/flymetothemcoo/adapter262/client/render/WingWakeTest.java)。画面中高速时尾迹变长，主要因为同一段时间内飞过的距离更远。

### 直升机与航天器

| 关注点 | 参考资料 | 在 FMM 中观察什么 |
| --- | --- | --- |
| 松杆后制动、回平与悬停 | FAA《直升机飞行手册》[第 2 章](https://www.faa.gov/sites/faa.gov/files/regulations_policies/handbooks_manuals/aviation/helicopter_flying_handbook/hfh_ch02.pdf)和[第 9 章](https://www.faa.gov/sites/faa.gov/files/regulations_policies/handbooks_manuals/aviation/helicopter_flying_handbook/hfh_ch09.pdf#page=19) · [Malpica 等，2012，倾转旋翼机低速平移控制](https://rotorcraft.arc.nasa.gov/Publications/files/Malpica_AHS2012_r2_937.pdf) | [HelicopterAssist](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/HelicopterAssist.java) 如何根据余速反倾，接近悬停时如何收平 |
| 快速反打时限制姿态突变 | ArduPilot [姿态控制](https://ardupilot.org/copter/docs/traditional-helicopter-control-system.html)和[输入整形](https://ardupilot.org/copter/docs/input-shaping.html) · [AC_AttitudeControl](https://github.com/ArduPilot/ardupilot/blob/master/libraries/AC_AttitudeControl/AC_AttitudeControl.cpp) · [PX4 AttitudeControl](https://github.com/PX4/PX4-Autopilot/blob/main/src/modules/mc_att_control/AttitudeControl/AttitudeControl.cpp) | [姿态回放测试](flymetothemcoo-core/src/test/java/dev/flymetothemcoo/core/HelicopterAssistTest.java)中的角速度、角加速度和松键回摆 |
| 旋翼模型与驾驶辅助 | [JSBSim FGRotor](https://github.com/JSBSim-Team/jsbsim/blob/master/src/models/propulsion/FGRotor.cpp) · [微软模拟飞行直升机模型](https://docs.flightsimulator.com/html/Content_Configuration/SimObjects/Aircraft_SimO/flight_model/helicopter.htm)和[辅助选项](https://www.flightsimulator.com/accessibility-msfs-2024/) | 区分[旋翼动力](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/RotorDrive.java)、总距输入与自动增稳，见 [PR #7](https://github.com/McooServers/FlyMetotheMcoo/pull/7) |
| 增稳与悬停接管 | [DCS Ka-50 中文手册，第 145 页](https://www.digitalcombatsimulator.com/upload/iblock/0a4/yhhndabzh6j7gqwpjdxcfwcullinxq22/DCS_BS2_Flight_Manual_CN.pdf#page=145) · [英文手册，第 117 页](https://www.digitalcombatsimulator.com/upload/iblock/dfc/DCS%20BS2%20Flight%20Manual%20EN.pdf#page=117) · [Nuclear Option 社区操作说明](https://nuclearoption.wiki.gg/wiki/SAH-46_Chicane) | [联调资料 #16](https://github.com/McooServers/FlyMetotheMcoo/issues/16) 提议分开记录机体回平、水平减速和定点悬停的时刻 |
| 转动船头时保留惯性 | 《无人深空》[Atlas Rises 1.37](https://www.nomanssky.com/2017/09/atlas-rises-patch-1-37/) 和 [Endurance](https://www.nomanssky.com/endurance-update/) | 分开观察输入方向与世界速度，比较[喷口与飞控](https://github.com/McooServers/FlyMetotheMcoo/pull/6)、[起降确认](https://github.com/McooServers/FlyMetotheMcoo/pull/8)和[惯性滑行](https://github.com/McooServers/FlyMetotheMcoo/pull/15) |

## 地面驾驶

### 转向与工坊

[Forza Horizon 5 方向盘调校指南](https://support.forza.net/hc/en-us/articles/4409761195923-FH5-Wheel-Setup-and-Tuning) 提供了转向行程与快速反打的对照。FMM 的键盘及轮式转向可从 [GroundSteeringRack](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/GroundSteeringRack.java)、[WheelMotion](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/WheelMotion.java) 和 [Jagger 转向回放](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/main/tools/simulation/SteeringReplay.java) 追踪。调整过程见 [#2](https://github.com/McooServers/FlyMetotheMcoo/pull/2)、[#3](https://github.com/McooServers/FlyMetotheMcoo/pull/3)、[#4](https://github.com/McooServers/FlyMetotheMcoo/pull/4) 和 [#5](https://github.com/McooServers/FlyMetotheMcoo/pull/5)。

工坊的调校分组、单位和读数参考了 [Gran Turismo 7 车辆设置](https://www.gran-turismo.com/sg/gt7/manual/carsettings/02)、[Assetto Corsa](https://assettocorsa.gg/assetto-corsa/) 和 [BeamNG.drive](https://documentation.beamng.com/modding/vehicle/sections/wheels/)。从[调校参数](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/GroundAdvancedTuningSpec.java)到[曲线模拟](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/TuningTelemetrySimulator.java)，可核对每项设置如何影响读数。[调校 #9](https://github.com/McooServers/FlyMetotheMcoo/pull/9) 与 [驱动和限滑差速器 #10](https://github.com/McooServers/FlyMetotheMcoo/pull/10) 的物理部分由 [24b59a4](https://github.com/McooServers/FlyMetotheMcoo/commit/24b59a407eb6f126c65de9041671ace8cc23dbe1) 整合。

### 制动、漂移与失控恢复

以下论文与实现由 RSEGordon 在 [FMM #16](https://github.com/McooServers/FlyMetotheMcoo/issues/16) 和 [Jagger 参考文献](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/main/REFERENCE.md) 中整理，供联调和复测时对照。它们不随 FMM 安装。

| 问题 | 论文或对照实现 | 本仓库的检查入口 |
| --- | --- | --- |
| 车头转过 90°，车还在向哪里滑？ | Goh、Goel、Gerdes（2018），[自动漂移轨迹控制](https://ddl.stanford.edu/publications/conference-proceeding/controller-automated-drifting-along-complex-trajectories) · [论文全文](https://ddl.stanford.edu/sites/g/files/sbiybj25996/files/media/file/marty_avec2018_fullpaper_0.pdf) | [DriftDynamics](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/DriftDynamics.java) 将速度方向与车身横摆分开处理 |
| 踩刹车时轮胎还能转向吗？ | Brach 与 Brach（2000），[制动与转向的合力](https://doi.org/10.4271/2000-01-0357) · [Kuruma 接地点速度](https://github.com/jdmmc/kuruma/blob/7a24f9105e2de6d62dfec5b7a9d40ff21d826b27/core/src/main/java/com/jdmmc/kurumamod/physics/CarPhysics.java#L1867-L1906)与[合力限制](https://github.com/jdmmc/kuruma/blob/7a24f9105e2de6d62dfec5b7a9d40ff21d826b27/core/src/main/java/com/jdmmc/kurumamod/physics/CarPhysics.java#L1788-L1823) · [NSGo vehicle3d](https://nsgo.dev/game/docs/vehicle3d/) | [WheelFeedback](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/WheelFeedback.java) 与[制动、差速和锁止测试](flymetothemcoo-core/src/test/java/dev/flymetothemcoo/core/physics/GroundPhysicsSolverDrivetrainTest.java) |
| 加速和侧向抓地如何相互影响？ | Serban 等（2019），[Chrono::Vehicle 论文](https://projectchrono.org/assets/white_papers/chronoVehicle_IJVP.pdf) · [Chrono 8.0 Fiala 模型](https://api.projectchrono.org/8.0.0/wheeled_tire.html) · [BeamNG Pressure Wheels](https://documentation.beamng.com/modding/vehicle/sections/wheels/) | [AxleGrip](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/AxleGrip.java) 与 [GroundLongitudinalModel](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/GroundLongitudinalModel.java) |
| 低速时前后轮为何不同时恢复？ | Bernard 与 Clover（1995），[低速和高速轮胎建模](https://doi.org/10.4271/950311) · Oversteer [轮向投影](https://github.com/AnshKaushal/oversteer/blob/7a5b33672332c6d2d4e0c4cbbb22b9bcffaf0d78/src/mainview/physics/vehicle/WheelSolver.ts#L319-L337)与[接地斑松弛](https://github.com/AnshKaushal/oversteer/blob/7a5b33672332c6d2d4e0c4cbbb22b9bcffaf0d78/src/mainview/physics/vehicle/components/TireRelaxation.ts#L20-L35) · [PhysX 5.4.1 低速轮胎约束](https://nvidia-omniverse.github.io/PhysX/physx/5.4.1/docs/Vehicles.html) | [GroundAxleDynamics](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/physics/GroundAxleDynamics.java) 与[失控恢复测试](flymetothemcoo-core/src/test/java/dev/flymetothemcoo/core/physics/GroundSpinRecoveryTest.java) |

复测时固定车辆、路面、初速和输入，分别比较[松散路面阻力](https://github.com/McooServers/FlyMetotheMcoo/pull/11)、[惯性滑停](https://github.com/McooServers/FlyMetotheMcoo/pull/12)与[四轮受力修正](https://github.com/McooServers/FlyMetotheMcoo/pull/13)。读取 [GroundWheelTelemetry](flymetothemcoo-api/src/main/java/dev/flymetothemcoo/api/GroundWheelTelemetry.java) 时，`spinning` 表示整车进入失控阶段，单轮空转看 `slipRatio`。回放方法见 [Jagger 实验说明](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/main/tools/probe/FLYME-LAB.md)与 [GripReplay](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/1d77c0c611a079da734c6ad72c84d18e335106ac/tools/probe/java/lab/GripReplay.java)。

## 机库与渲染

### HiOre 与 Vue

[HiOre](https://github.com/McooServers/HiOre) 是独立的 [LGPL-3.0-only](https://www.gnu.org/licenses/lgpl-3.0.html) 客户端库。机库和双工坊使用 [26.98.119+26.2](https://github.com/McooServers/HiOre/releases/tag/v26.98.119%2B26.2) 的公开接口，专用服务器无需安装。通用预览控件由 HiOre 提供，IA 派生的模型解析与渲染保留在 FMM。

| 要改的部分 | 先查文档 | FMM 示例 |
| --- | --- | --- |
| 界面挂载、导航与返回 | [安装](https://github.com/McooServers/HiOre/wiki/Installation) · [入门](https://github.com/McooServers/HiOre/wiki/Getting-Started) · [导航](https://github.com/McooServers/HiOre/wiki/Components-Navigation) · [模组中心](https://github.com/McooServers/HiOre/wiki/Mod-Hub) | [VehicleGarageScreen](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/gui/VehicleGarageScreen.java) |
| 页面布局与弹窗 | [HiOre Vue AOT](https://github.com/McooServers/HiOre/wiki/Vue-AOT) · [Vue 单文件组件](https://vuejs.org/guide/scaling-up/sfc.html) · [控件索引](https://github.com/McooServers/HiOre/wiki/Components) · [弹窗与覆盖层](https://github.com/McooServers/HiOre/wiki/Components-Overlays) | [Vue 页面](flymetothemcoo-adapter-262/src/client/vue/) · [布局测试](flymetothemcoo-adapter-262/src/test/java/dev/flymetothemcoo/adapter262/client/gui/GarageLayoutTest.java) |
| 字体、圆角、图标与反光 | [基础组件](https://github.com/McooServers/HiOre/wiki/Components-Basic) · [主题与字体](https://github.com/McooServers/HiOre/wiki/Theming-Fonts) · [自定义绘制](https://github.com/McooServers/HiOre/wiki/Custom-Rendering) | [GarageWidget](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/gui/GarageWidget.java) · [GarageIcons](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/gui/GarageIcons.java) |
| 三维预览、裁剪和相机 | [HiOre 源码基线](https://github.com/McooServers/HiOre/tree/v26.98.119%2B26.2) · [版本约定](https://github.com/McooServers/HiOre/wiki/Versioning) · [Fabric GUI 绘制](https://docs.fabricmc.net/26.2/develop/rendering/gui-graphics) | [预览句柄、渲染器与画中画](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/gui/preview/) |

本次构建用到 [Vue compiler-sfc 3.5.22](https://github.com/vuejs/core/tree/v3.5.22/packages/compiler-sfc)。界面代码只使用 [HiOre Wiki](https://github.com/McooServers/HiOre/wiki) 列出的 Vue 和 CSS 子集。修改布局后可在仓库根目录运行 `./gradlew :flymetothemcoo-adapter-262:hioreValidateVue`，再检查不同窗口比例下模型、控件与点击区域是否对齐。

### 材质与界面层级

- Apple [visionOS 设计指南](https://developer.apple.com/design/human-interface-guidelines/designing-for-visionos)、[材质指南](https://developer.apple.com/design/human-interface-guidelines/materials)和 [WWDC25 · Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/) 用于观察同心圆角、半透明层次和局部反光。
- Microsoft [Acrylic](https://learn.microsoft.com/en-us/windows/apps/design/style/acrylic) 与 [Linear 界面改版记录](https://linear.app/now/how-we-redesigned-the-linear-ui) 用于比较背景透度、文字对比度和主次操作层级。
- [Clair de Mcoo 的 Vision 面板](https://github.com/RSEGordon/Clair-de-Mcoo/releases/tag/v6.0.11)是机库玻璃效果的视觉参照。FMM 用 HiOre 绘制自己的面板和图标。车辆与光影联动可继续查阅 [Clair 光照与渲染参考文献](https://github.com/RSEGordon/Clair-de-Mcoo/blob/main/REFERENCE.md)。

排查透明界面打开时的首帧闪黑，可对照 [Mcoo Lights Client 的修复记录](https://github.com/RSDPolarbear/Mcoo-Lights-Addition/releases/tag/v27.1.8)。FMM 的[机库入口](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/hiore/HiOreScreens.java)使用 `Gui.setScreen`，可重点检查这一帧是否仍绘制世界。

### 驾驶 HUD 设计参考

以下资料用于评估四角仪表的布局、信息层级和可读性。具体遥测字段以 [VehicleHud](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/hud/VehicleHud.java) 和[飞行](docs/wiki/Flight-Control-API.md)、[地面](docs/wiki/Ground-Vehicle-API.md)接口为准。

| 设计问题 | 参考资料 | 在 FMM 中的用途 |
| --- | --- | --- |
| 飞行时先读什么 | [FlyByWire A32NX 主飞行显示器](https://docs.flybywiresim.com/pilots-corner/a32nx/a32nx-briefing/flight-deck/front/pfd/) · [微软模拟飞行 2024 外部 HUD 配置](https://docs.flightsimulator.com/msfs2024/retail/content-configuration/cfg-files/cockpit.cfg/) | 并列速度与高度，按机型显示垂直速度、总距或迎角。沿用 FMM 的 m/s 与世界 Y 坐标。 |
| 驾驶时如何区分主次 | 《Gran Turismo 7》[比赛画面](https://www.gran-turismo.com/us/gt7/manual/race/02)与[多功能显示器](https://www.gran-turismo.com/us/gt7/manual/race/04) | 车速保持固定位置，驾驶状态与临时提示使用独立区域。 |
| 四角与缩放 | [iRacing 组件编辑器](https://www.iracing.com/iracing-development-update-november-2025/) · [Forza Motorsport 视觉辅助](https://support.forza.net/hc/en-us/articles/46524064744851-Forza-Motorsport-Accessibility-Support) | 分开处理锚点、内缩、字号和底板对比度，切换角落时保持阅读顺序。 |
| 动态背景下的辨识度 | Xbox 无障碍指南 [101 文字](https://docs.xbox.com/build/game-principles/accessibility/xag-deep-dives/xag-101-text-display) · [102 对比度](https://docs.xbox.com/zh-CN/build/game-principles/accessibility/xag-deep-dives/xag-102-contrast) · [117 动效](https://docs.xbox.com/build/game-principles/accessibility/xag-deep-dives/xag-117-visual-distractions-motion) | 在亮天、雪地和暗景检查普通文字与底板的对比度，目标至少 4.5∶1。告警保留符号和文字，并允许关闭闪动。 |
| HUD 挂载与坐标 | HiOre [宿主架构](https://github.com/McooServers/HiOre/wiki/Architecture) · [六锚点布局](https://github.com/McooServers/HiOre/wiki/Components-Scrolling-Layout) · [26.98.119 宿主源码](https://github.com/McooServers/HiOre/blob/21e4cf0c832632ca541efb48e6a9e56f19fa8da2/hiore-adapter-262/src/main/java/dev/hiore/adapter262/HiOreHost.java) | 核对 `mountHud` 的绘制顺序、视口缩放、局部字体和卸载时机。 |
| 画布边缘与窗口边缘 | [HudLayout](https://github.com/McooServers/HiOre/blob/21e4cf0c832632ca541efb48e6a9e56f19fa8da2/hiore-components/src/main/java/dev/hiore/components/layout/HudLayout.java) · [场景布局](https://github.com/McooServers/HiOre/blob/21e4cf0c832632ca541efb48e6a9e56f19fa8da2/hiore-adapter-262/src/main/java/dev/hiore/adapter262/SceneTickDriver.java) · [OreGuiScale](https://github.com/McooServers/HiOre/blob/21e4cf0c832632ca541efb48e6a9e56f19fa8da2/hiore-adapter-262/src/main/java/dev/hiore/adapter262/OreGuiScale.java) · [Fabric 挂载顺序](https://github.com/McooServers/HiOre/blob/21e4cf0c832632ca541efb48e6a9e56f19fa8da2/hiore-adapter-262/src/main/java/dev/hiore/adapter262/HiOreClientInit.java) | 区分画布锚点与实际视口。对照原版 HUD 占用区域，验证窗口缩放与聊天层遮挡。 |

## 附属与联调

感谢 RSEGordon、RSDPolarbear 等贡献者提供飞控、遥测、驾驶与灯光需求，以及可反复运行的测试场景。安装附属时请核对各自的版本要求。服务端负责运动和状态，客户端通过 [FlyMeApi](flymetothemcoo-api/src/main/java/dev/flymetothemcoo/api/FlyMeApi.java) 读遥测、提交输入或接管画面。

| 项目 | 对接范围与参考入口 |
| --- | --- |
| [Mcoo Like Jagger](https://github.com/RSEGordon/Mcoo-Like-Jagger)，原 Mcoo Aerobatics | 特技飞行、手柄、高级驾驶与调校。见[早期飞行记录](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/main/AEROBATICS-DEVLOG.md)、[地面接口草案](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/main/FLYME_GROUND_API.md)、[回放记录](https://github.com/RSEGordon/Mcoo-Like-Jagger/blob/main/TESTING.md)和 [Controlify](https://github.com/isXander/Controlify)。 |
| [Mcoo Flight Simulator](https://github.com/RSDPolarbear/Mcoo-Flight-Simulator) | 飞行仪表、告警、自动驾驶与相机姿态。见[用户手册](https://github.com/RSDPolarbear/Mcoo-Flight-Simulator/blob/main/client/source/docs/用户手册.md)、[FlightAssistant Continued](https://github.com/Henner4746/FlightAssistant)、[附属的整合说明](https://github.com/RSDPolarbear/Mcoo-Flight-Simulator/blob/main/client/source/vendor/flightassistant/FORK.md)和 [FMM 飞控桥接](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/client/compat/McooFlightSimCompat.java)。 |
| [Clair de Mcoo](https://github.com/RSEGordon/Clair-de-Mcoo) 与 [Sillage](https://github.com/RSEGordon/Clair-de-Mcoo-Sillage) | 对照车灯、尾迹与喷口效果，参见 [Sillage 载具配置](https://github.com/RSEGordon/Clair-de-Mcoo-Sillage/blob/main/docs/settings.md)和[飞行渲染接口](docs/wiki/Flight-Control-API.md)。 |
| [Sodium](https://github.com/CaffeineMC/sodium) 与 [Iris](https://github.com/IrisShaders/Iris) | 客户端兼容测试覆盖世界模型、远距离细节层级和机库预览。排查差异时先固定游戏与模组版本，再分别开关光影。 |

## 开发文档

### 载具作者与附属开发者

| 读者 | 文档 | 可以直接对照的文件 |
| --- | --- | --- |
| 服主与玩家 | [安装部署](https://github.com/McooServers/FlyMetotheMcoo/wiki/Installation-and-Deployment) · [操控指南](https://github.com/McooServers/FlyMetotheMcoo/wiki/Controls-and-Gameplay) · [命令与排错](https://github.com/McooServers/FlyMetotheMcoo/wiki/Commands-and-FAQ) | [安装说明](README.md) · [模组元数据](flymetothemcoo-adapter-262/src/main/resources/fabric.mod.json) |
| 载具包作者 | [制作入门](https://github.com/McooServers/FlyMetotheMcoo/wiki/Vehicle-Pack-Quickstart) · [清单](https://github.com/McooServers/FlyMetotheMcoo/wiki/Manifest-Reference) · [载具字段](https://github.com/McooServers/FlyMetotheMcoo/wiki/Vehicle-Config-Reference) · [模型与动画](https://github.com/McooServers/FlyMetotheMcoo/wiki/Model-and-Animation-Guide) · [物理示例](https://github.com/McooServers/FlyMetotheMcoo/wiki/Physics-and-Examples) | [完整规格](VEHICLE_PACK_SPEC.md) · [JSON Schema](schema/vehicle.schema.json) · [地面模板](examples/vehicle.example.jsonc) · [示例说明](examples/README.md) |
| 附属作者 | [开发者接入](https://github.com/McooServers/FlyMetotheMcoo/wiki/Mod-Developer-Guide) · [飞行 API](https://github.com/McooServers/FlyMetotheMcoo/wiki/Flight-Control-API) · [地面 API](https://github.com/McooServers/FlyMetotheMcoo/wiki/Ground-Vehicle-API) | [API 源码](flymetothemcoo-api/src/main/java/dev/flymetothemcoo/api/) · [飞行接口文档](docs/wiki/Flight-Control-API.md) · [地面接口文档](docs/wiki/Ground-Vehicle-API.md) |

模型格式见 [Blockbench 的 .bbmodel 说明](https://blockbench.net/wiki/docs/bbmodel/)。FMM 支持的子集与大小限制见 [PackModelValidator](flymetothemcoo-core/src/main/java/dev/flymetothemcoo/core/pack/PackModelValidator.java)。制作地面包可对照[模型整理](tools/prepare_ground_bbmodel.py)、[坐标校验](tools/verify_ground_bbmodel_math.py)和[灯位检查](tools/inspect_ground_lamps.py)。工具使用 [Python](https://docs.python.org/3/)、[Pillow](https://pillow.readthedocs.io/en/stable/)、[NumPy](https://numpy.org/doc/stable/) 与 [SoundFile](https://python-soundfile.readthedocs.io/en/latest/)。定义文件的模式采用 [JSON Schema 2020-12](https://json-schema.org/draft/2020-12)。

### 平台与构建

版本以 [gradle.properties](gradle.properties)、[Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) 和 [适配器构建脚本](flymetothemcoo-adapter-262/build.gradle)为准。Fabric API 的本体安装下限为 `0.153.0+26.2`，构建及 HiOre 联测使用 `0.161.0+26.2`。

- **游戏和工具链**　[Minecraft Java 26.2](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-2) · [Java 25](https://docs.oracle.com/en/java/javase/25/docs/api/) · [Gradle 9.8.2](https://docs.gradle.org/9.8.2/userguide/gradle_wrapper.html) · [Fabric Loader](https://docs.fabricmc.net/26.2/develop/loader/) · [Loom](https://docs.fabricmc.net/26.2/develop/loom/) · [Fabric API 26.2 源码](https://github.com/FabricMC/fabric-api/tree/26.2) · [Fabric API Javadoc](https://maven.fabricmc.net/docs/fabric-api-0.161.0+26.2/) · [Mixin](https://github.com/SpongePowered/Mixin/wiki) · [JetBrains 注解](https://github.com/JetBrains/java-annotations)。
- **数据与通信**　[Fabric 联网指南](https://docs.fabricmc.net/26.2/develop/networking) · [ServerPlayNetworking](https://maven.fabricmc.net/docs/fabric-api-0.161.0+26.2/net/fabricmc/fabric/api/networking/v1/ServerPlayNetworking.html) · [PayloadTypeRegistry](https://maven.fabricmc.net/docs/fabric-api-0.161.0+26.2/net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry.html) · [Netty 缓冲区](https://netty.io/4.1/api/io/netty/buffer/ByteBuf.html) · [Brigadier](https://github.com/Mojang/brigadier) · [DataFixerUpper](https://github.com/Mojang/DataFixerUpper) · [Gson](https://github.com/google/gson)。对应[通信注册](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/VehicleNetworking.java)、[定义热加载](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/definition/DefinitionManager.java)和[世界存档](flymetothemcoo-adapter-262/src/main/java/dev/flymetothemcoo/adapter262/store/VehicleStore.java)。
- **图形与输入**　[Fabric 渲染基础](https://docs.fabricmc.net/26.2/develop/rendering/basic-concepts) · [HUD 指南](https://docs.fabricmc.net/26.2/develop/rendering/hud) · [HudElementRegistry](https://maven.fabricmc.net/docs/fabric-api-0.161.0+26.2/net/fabricmc/fabric/api/client/rendering/v1/hud/HudElementRegistry.html) · [JOML](https://github.com/JOML-CI/JOML) · [LWJGL](https://www.lwjgl.org/guide) · [GLFW 输入](https://www.glfw.org/docs/latest/input_guide.html)。矩阵计算示例见 [CameraAttitudeMath](flymetothemcoo-adapter-262/src/client/java/dev/flymetothemcoo/adapter262/client/camera/CameraAttitudeMath.java)。
- **测试与性能**　[JUnit 5.14.4](https://docs.junit.org/5.14.4/overview.html) · [SLF4J](https://www.slf4j.org/manual.html) · [Java Flight Recorder](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jfr.html) 和 [JFR 性能诊断](https://docs.oracle.com/en/java/javase/25/troubleshoot/troubleshoot-performance-issues-using-jfr.html) · [PresentMon 帧时间采集](https://github.com/GameTechDev/PresentMon) · [物理回归测试](flymetothemcoo-core/src/test/java/dev/flymetothemcoo/core/physics/) · [适配器测试](flymetothemcoo-adapter-262/src/test/java/dev/flymetothemcoo/adapter262/)。测试任务与独立性能测试的配置见[根构建脚本](build.gradle)。

## 发布核对

1. 在[发行页](https://github.com/McooServers/FlyMetotheMcoo/releases)对齐版本标签、安装 JAR、API、源码、Javadoc、示例包和 `SHA256SUMS.txt`。源码归档应能打开本页、[LICENSE](LICENSE) 与 [NOTICE](NOTICE)。发布接口见 [GitHub Releases 文档](https://docs.github.com/en/rest/releases/releases)。
2. 运行 `./gradlew test docsCheck :flymetothemcoo-adapter-262:verifyReleaseJar :flymetothemcoo-api:verifyApiJar`。核对主包内的 core、API、mXparser 和许可文件，确认 HiOre、第三方载具模型及其贴图保持独立分发。
3. 逐个读取示例包的 `manifest.json`，核对文件名中的版本、作者、许可、来源和改动说明。新素材要单独核对署名与分发范围。游戏品牌与宣传素材另见 [Minecraft 使用准则](https://www.minecraft.net/en-us/usage-guidelines)。
