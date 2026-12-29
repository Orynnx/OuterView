# 原生数据与运动接口

成包 [Orynnx-StarNap.mrc](../Orynnx-StarNap.mrc) 内置 `SensorBinder name="gravitySource" type="gravity"`，不依赖额外配置文件，还内置电池广播、天气和步数/目标三个数据源。所有读数由小米背屏宿主提供；壁纸自身不请求网络，也不保存读数。

## 本地重力传感器

`VariableBinders` 的第一项是 `gravitySource`，类型 `gravity`、采样率 `1`（游戏级）、阈值 `0.02 m/s²`。三个数值变量直接来自 Android `SensorManager` 的默认 `TYPE_GRAVITY`：

| 变量 | index | 含义 | 壁纸中的用途 |
| --- | --- | --- | --- |
| `ovGravityX` | 0 | x 轴，设备右侧为正，m/s² | 横向多层视差和玻璃受光方向 |
| `ovGravityY` | 1 | y 轴，设备上方为正，m/s² | 仅用于判定传感器是否已上报；不直接参与位移 |
| `ovGravityZ` | 2 | z 轴，向屏幕外为正，m/s² | 前后倾的纵向视差；竖持时约为 0，正负都可响应 |

`gravOn` 在任一轴绝对值之和超过 0.04 时成立；三轴全零时 `gravX=gravY=0`，退回静态排版。非零时 `gravX=clamp(x/9.81,-1,1)`、`gravY=clamp(z/9.81,-1,1)`。`enterAod` 发送原生 `SensorCommand turnOff` 注销监听，`exitAod` 发送 `turnOn`；宿主 `pause/resume` 仍由 `SensorBinder` 自身管理。因此息屏不会因为看重力而持续唤醒 GPU 或重画，亮屏才实时响应。

原生引擎验证：[motion.txt](../validation/motion.txt) 记录了真实虚拟重力事件驱动下的读数、画面位移、触摸反馈、息屏停止更新和唤醒恢复；[parallax-posx.png](../validation/parallax-posx.png)、[parallax-negx.png](../validation/parallax-negx.png)、[parallax-posz.png](../validation/parallax-posz.png) 等为 904 × 572 引擎截帧。这里的“原生”是模拟器内真实小米 MAML 引擎，不是实体手机实测。

## 外部读数

| 来源 | 读取字段 | 使用方式 |
| --- | --- | --- |
| `android.intent.action.BATTERY_CHANGED` | 整型 `status` | 2 表示充电，5 表示充满。亮屏时进入充电状态，触发一次扫光和表情反馈 |
| `content://weather/actualWeatherData/2` | 第 0 行 `temperature`、`description` | 声明刷新间隔为 900 秒。温度需带单位，例如 `14℃`。天气描述超过 5 个字符时仅显示温度 |
| `content://com.mi.health.provider.main/activity/steps/brief` | 第 0 行 `steps`、`goal` | 声明刷新间隔为 180 秒。亮屏显示步数，有正数目标时下方弧线显示完成比例，最多 100% |

电量百分比与上方弧线来自 MAML 的 `Battery` 更新器。天气、步数缺少有效数据时会分别隐藏。真实刷新时机还受宿主生命周期及系统权限影响。两个内容接口都只读取返回的第一行。

旧版 OuterView 的 Lite 兼容包已停止维护并移除；当前只交付新版宿主使用的完整绑定版本。`bindings.py` 仍保留仅供实验 MGL 原型使用的 `portable_bindings()`，它不是另一个交付包。

## 触摸实时响应

点按脉冲和拖拽跟随不是数据源，而是 `manifest.xml` 里的普通 `Button` 与 `Var` 表达式：`down` 记录 `liveAt/liveX`，`grip/pull/pressure` 直接来自 `#touch_x/#touch_begin_x/#time_sys`，再写入角色 `Image` 的 `rotation/scaleX/scaleY` 和位置。它们不需要新权限或宿主改动。清屏或息屏时 `air` 归零，实时形变也归零。详见[壁纸说明](../README.md#重力视差与实时触摸)。

## 实机边界

在本地 Android 36 模拟器中，真实 MAML 引擎已收到虚拟重力事件、触摸按压/拖动/抬起事件、充电广播和两个内容查询；读取数值与截图见 [motion.txt](../validation/motion.txt)、[full-final.txt](../validation/full-final.txt)。测试程序用本地数据源返回示例天气和步数，用模拟器电源事件模拟插拔电。用户已确认实机运行的是新版 OuterView，因此不再维护旧版 Lite 路径；本轮没有直接读取实机版本，也没有替换手机上的壁纸或在实体机验证真实传感器噪声/功耗、实际数据提供方、触摸路由或实体保护圈。
