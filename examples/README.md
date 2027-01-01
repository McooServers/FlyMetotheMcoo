# 示例目录

`examples/` 是仓库内的源码化示例目录，不随 Mod JAR 分发：

- `droplet/`：完整示例包的源码（见下节），可自行打包为 `水滴_v1.0.5.zip`。
- `vehicle.example.jsonc`：对照 `schema/vehicle.schema.json` 的完整地面载具模板。
- 其余示例包与本地测试包（如 `载具包/` 下的地面包）通过 GitHub Release 附件或本地
  `载具包/` 分发，不以二进制 ZIP 随仓库提交。

## 水滴航天器样例

将 `droplet` 目录内的文件打包为 `水滴_v1.0.5.zip`，确保 `manifest.json` 和 `vehicle.json` 位于压缩包根目录。将 ZIP 放入服务器的 `config/flymetothemcoo/packs/`。水滴的载具 ID 为 `aerobatics:droplet`，可在末地召唤。中文 ZIP 名需 FlyMe `26.44.83+26.2` 或更新版本。

机库名称读取 `vehicle.json` 的 `display.name`，当前值为「Droplet / 水滴」。要设置固定简介，可填写 `display.description`。要区分游戏语言，可在包内添加 `lang/zh_cn.json` 和 `lang/en_us.json`，再配置 `display.name_key` 和 `display.description_key`。

Fly 客户端提供普通飞行、机身模型和尾部效果。独立的 Mcoo Aerobatics 客户端附属可提供三轴特技操纵和 Controlify 映射。

## 地面载具完整定义示例

`vehicle.example.jsonc` 是一辆可对照 `schema/vehicle.schema.json` 的完整 `GROUND` 载具定义，
包含三剖面（`STREET`/`RACE`/`OFFROAD`）说明、地面键位、四轮位置、灯光锚点、
`model.yaw_offset`/`origin_offset`、`animation.name`/`speed`、经济与燃料字段。

`schema/vehicle.schema.json` 为 Draft 2020-12 JSON Schema，覆盖 `AIR` 与 `GROUND` 的
`ground`、`model`、`animation`、`hitbox`、`camera`、`fuel_system`、`research`/`craft`/`repair`/`limits`
等核心字段。要试驾地面示例，请从[发行附件](https://github.com/McooServers/FlyMetotheMcoo/releases)的
`public-example-packs.zip` 中取出福特野马 65 的独立 ZIP，原样放入服务器
`config/flymetothemcoo/packs/`。模型、纹理与引擎录音的来源见[公开示例包](../REFERENCE.md#公开示例包)。
