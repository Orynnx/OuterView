## StarNap 3D 完整版 · 2026-12-30

导入 [Orynnx-StarNap-3D.mrc](../Orynnx-StarNap-3D.mrc)。下方 Probe 章节为早期独立实验记录。

位置滑杆每格 4 px。左右位置默认 12（范围 0–24），上下位置默认 10（范围 0–14），数值增加向右、向下移动。耳朵、摸头和捏脸触摸区同步平移。低头时会收窄向下的余量，避免下巴出界。息屏线稿跟随 45% 位移，时间保持居中。

默认开启反向陀螺仪，两轴同时反向。关闭回到旧版方向。拖拽、校准基准和灵敏度档位保持独立。

重力跟随共用 20–62 ms 自适应低通滤波和 0.006 g 中心死区。开启「唤醒校准与停稳自动回正」后，输入停稳约 950 ms 开始渐进回正，捏脸时暂停计时。关闭该开关可保留固定基准，灵敏度仍可独立选择低、中、高、关。

按系统预览图拟合的圆心为 (146,147) 和 (146,425)。镜头圈间距 0–4 档对应 148、152、156、160、164 px 半径，默认 2 档。实体保护圈尺寸需以装机效果为准。

3D 层目标 60 帧，使用原生分辨率。移动版将共用材质的网格合批，保留原始眼球、眉毛和眼睑网格。仅在更新基础模型时需要在 mgl 目录运行 `node tools/mobile.mjs <依赖目录>`，依赖目录需包含已安装的 @gltf-transform/core 和 meshoptimizer 1.2.0。

- 在此目录运行 `python -B build_full.py` 与 `python -B verify_avatar.py`。内置预览取自 904×572 原生引擎截图。构建只依赖已入库的分件和本地壁纸资源。
- 网站源文件为 Pounce-Personal 的 `sites/orynnx/public/avatar/orynnx16.glb`、`src/utils/avatar-rig.js`。若更新表情，先用 glTF Transform CLI 的 copy 解开 meshopt，再对解包结果运行 dequantize，最后执行 `python tools/bake_face.py raw.glb`。要求与 parts 中基础网格的顶点顺序相同。重新执行 split_mgl 后也要执行烘焙。
- 眼睑和眉毛使用原始形变的定点压缩数据。虹膜来自原图的 128×128 七色采样，编译为着色器常量表，双眼采用镜像 UV 偏移。网站的弹簧频率和阻尼转为变帧率解析积分，耳发使用分段近似形变。原生编辑器保留四档重力灵敏度，4 档耳发强度对应单位增益。
- Android 36 模拟器使用主机 GPU，通过三次独立冷启动。测试过转头、摸头、捏脸与息屏切换。软件 GPU 上的 ARM 转译库曾在初始化时崩溃，尚未验证新版实机表现和功耗。

# Orynnx16 × MGL2 —— 真机待测的纯 MRC 实时 3D 卡片

**给手机导入的文件：[Orynnx-Live-Probe.mrc](Orynnx-Live-Probe.mrc)**
`930,621 bytes` · SHA-256 `2337BD520CE66263EDFC07778F1755D4FEAF3539D4F5BDB76A223AD485C04835` · 解包 `2,400,619 bytes / 19 entries`。

这是独立实验件，不替换稳定成包 [`Orynnx-StarNap.mrc`](../Orynnx-StarNap.mrc)。它只有实时 3D 角色和可交互的黑底；没有时钟、天气、电量、息屏模式。眼睛、腮红、脸颊形变都由 GLSL 实时计算，不使用角色位图序列、贴图采样、JavaScript 或 WebView。

> **验证状态。** 按用户要求，停止继续在模拟器上耗时间，最终版交给实体手机验收。此前迭代曾在本地 Android 36 模拟器中由真实 arm64 `libmglnative2.so` 画出 3D 头、响应重力/拖拽/轻拍；最终几轮修改后，仅完成下列离线检查，**没有宣称最终包已经在模拟器或手机上成功出图**。真机是新版 OuterView 的情况来自用户确认，Lite 已停维护。

## 这一版具体改了什么

### 1. 毛色：Linear 顶点光 → 标准 sRGB，只编码一次

`COLOR_0` 按 glTF 规范是线性光；MGL 输出到非 sRGB 帧缓冲。旧版直接输出，导致雾蓝灰变深、奶白变灰。现在 [paint.frag](shaders/paint.frag) 的最后调用 `toSrgb(c)`：

- `c <= 0.0031308`：`12.92*c`
- 否则：`1.055*c^(1/2.4)-0.055`

所有毛色调整都在这之前做：点按的暖色提亮是线性空间加法；**常驻腮红是线性空间的乘性吸收** `c *= mix(vec3(1),vec3(1,.64,.68),rosy)`，最低保留红通道、吸收部分 G/B。红晕用原始静姿坐标 `vSkin=aPos` 插值，随网格一起转动/拉伸，不是钉在屏幕上的滤镜。修正依据：原图蓝灰毛中位 `[143,158,192]`，旧 GL 帧 `[71,88,134]`，标准编码后的中间原生帧回到 `[143,158,192]`。

### 2. 眼睛：平涂色块，不是渐变

[eye.frag](shaders/eye.frag) 重新按官方眼睛 atlas 的**七个纯色**做硬边色块，不再使用宽 `smoothstep` 色彩渐变：

| 区域 | 官方 sRGB 色（0–255） |
| --- | --- |
| 上眼白底色 | `[216,215,229]` |
| 下眼白底色 | `[255,253,252]` |
| 虹膜上格（橙棕） | `[182,120,41]` |
| 虹膜下格（亮金） | `[255,212,84]` |
| 外轮廓深棕 | `[118,71,33]` |
| 竖瞳深棕 | `[116,67,29]` |
| 奶白高光 | `[255,254,247]` |

虹膜的上下分界是硬水平线，外环、竖瞳、高光都是独立平涂椭圆；`step` 直接选色，不插值。只有少量轮廓抗锯齿由光栅产生。它在 768×768 官方 atlas 测得；其中橙棕、亮金各是一整格纯色。眼球仍用官方 UV 和 MGL 实读顶点位置。因为色表本来就是按显示 sRGB 取样，它直接输出 sRGB，**不经过** `paint.frag` 的 `toSrgb`，避免二次 gamma 过曝。重力只让这套虹膜/瞳孔/高光轻移几像素。

### 3. 捏脸：只拉被捏那侧的脸颊毛，不再拉眼球

uniform 改成明确分量，不再含糊地把 signed grip 当一切：

| uniform | 分量 |
| --- | --- |
| `uMotion` | `gravX, gravY, faceDX, faceDY` |
| `uTouch` | `side` (-1 左 / +1 右), `pull` (带符号的 `grip`), `tapWave`, `time_s` |
| `uRot` | `cos(yaw), sin(yaw), cos(pitch), sin(pitch)`，由 MAML 每帧算好 |
| `uJoy` | `#active`，仅眼睛用 |

- [eye.vert](shaders/eye.vert) **完全移除了脸颊高斯**。眼球只跟随整个头的轻压扁、重力/拖拽偏航和俯仰，不再被拉歪。
- [paint.frag](shaders/paint.frag) 的局部红晕也按 `vSkin.x * side` 只对被抓的一侧加深。
- [paint.vert](shaders/paint.vert) 用 `m = max(0, sign(p.x) * side) * pull` 严格隔离一侧，只有被抓侧的顶点获得脸颊高斯。原来两侧同时算同一个 `sign(p.x)`，会让整张脸一起偏；现在另一侧的毛不参与该位移。
- **中心与半径**：中心从每侧 `(±1.39,-.80,1.06)` 移低并外移至 `(±1.46,-.98,1.12)`；σ 从约 `(.68,.50,.72)` 收窄到 `(.48,.36,.54)`（代码用 σ²：`.2304,.1296,.2916`）。外拉幅度系数增到 `.086`（原 `.074`），另有少量 z 外鼓、y 下延；大部分位移集中在被拽一侧的下脸颊软肉。
- **整头朝拖拽方向的偏航**：`yaw = gravX*.244346 + side*pull*.012`。重力横向仍最大约 14°；外拉最大 `pull=5` 再额外朝同侧约 **3.44°** 偏航，松手的 `pull` 衰减/过零会自然回正略回调。
- **轻眯眼**：不再变形网格，[eye.frag](shaders/eye.frag) 在 `abs(pull)` 增大时从上方硬裁掉一点眼球 UV 区域，裁切阈值从静止的约 0.18 升至满拉时的约 0.28，露出底下的眼睑/毛色。`uJoy>.05` 时仍完全隐藏睁眼，显示官方顶点色的闭眼笑弧。两者都不用渐变。

### 4. 重新取景，不再切掉下半张脸

- 模型中心从 `(669,394)` 改为 `(669,340)`，整体上移；比例从 `93.6 px/单位` 微调到 `88 px/单位`，避免只上移十几像素仍切到下巴。
- 中间原生帧实测完整可见 bbox：**(462,132)–(875,549)**，下边留 **22 px**、上边留 **132 px**；不再碰底边 572。旧版 bbox 是 `(449,173)–(888,571)`，底边被裁。
- 高斯中心下移后下脸颊的体积集中在新可见区内，闪电与粉腮红全部在画内；边缘仍有空间吸收拉脸时向下的几像素。

## 原生 MGL2 事实（模拟器阶段确认，仍适用于真机排查）

1. 官方现成资产是 <https://www.orynnx.org/avatar/orynnx16.glb>，原文件 853,664 bytes、SHA-256 `E23F43358DEADEB6461FB2EC1B14AD17FCBA47C7B2461D536CEEB41F12EFB595`，`gltfpack 1.3` 生成，142,896 三角形、21 个单 primitive mesh、4 材质、1 skin、0 animation。Toon 主要靠顶点 `COLOR_0`，眼睛靠 `TEXCOORD_0` 与 7 色 atlas。
2. `<Primitive glb="file">` 每标签新建 parser，只调用一次 `popPrimitive`。一个多 mesh GLB **不会**自动画全部；本件把需要的官方部件拆成 12 个 Toon + 2 个眼球，共 14 个单 primitive GLB / **118,298 面**，在 MAML 里分别写 14 个 `<Primitive>`，同一 RenderPass 引用 14 个 `<Painter>`。资产共 2,373,440 bytes。
3. `COLOR_0` 映射到 GLSL vertex attribute **location 5**，`TEXCOORD_0` 是 location 3。glTF Transform 必须用 `VertexLayout.SEPARATE` 写非交错 buffer，否则 native 读出乱色；`JOINTS_0/WEIGHTS_0` 会报 `Unrecognized vertex semantic`，所以 skin 流已剥离，眼球 rest translation 显式传入 `uOffset`。没有蒙皮/骨骼动画；形变全部是本项目自定义 GLSL。
4. 不使用 `<Texture2D>` 采样官方 atlas：此前在模拟器的 native 路径遇 `std::bad_alloc`。最终眼图是上述七色的解析平涂近似，观感接近官方而非纹理逐像素一致。
5. vertex stage 不要放 active 的标量 `float` uniform（模拟器 ARM translation 上曾直接 bad_alloc/SIGSEGV）。全部向量打包，只有 fragment 的 `uJoy` 是标量。
6. MAML 多个 `valueExp` 用逗号分隔时，首项表达式需要完整括号；`(#side*2-1)` 在桌面解析实测正确，去掉括号的写法表现异常。现在所有三角计算也移到 MAML `uRot`，vertex 只做线性运算，减小编译器压力。
7. 模拟器里反复 `force-stop` 重启新顶点程序曾出现 native `bad_alloc/SIGSEGV` 的间歇性不稳定；基线极简 probe 可连续运行，说明不是模拟器完全坏掉。最终版把三角函数移出 vertex 后，按用户指示**不再在模拟器上追这个问题，直接交真机测**。若真机也出现驱动/着色器问题，请回报手机型号、OuterView 版本和 logcat 的 `mgl_native` 行。

## 已做的离线检查 / 真机验收点

- `build_probe.py` 重建成功；ZIP CRC 全通过，19 entries。
- 本地新版 OuterView `RearWallpaperPackageValidator`：**exit 0**，`compressedBytes=930621, expandedBytes=2400619, entryCount=19, descriptorName=manifest.xml, rootElement=Widget`；唯一 finding 为 `SensorBinder`，没有拒绝 GLScene。校验器接受不等于真机成功。
- 桌面模拟表达式解析：静止 `uTouch=[-1,0,0,t]`、`uRot=[1,0,.99992,.01257]`；右拉 `gravX=.8,grip=5,side=1` → `uTouch=[1,5,0,t]`、`uRot=[.96754,.25271,1,0]`；左拉 `gravX=-.78,side=0,grip=5` → `uTouch=[-1,5,0,t]`、`uRot=[.96877,-.24798,1,.00314]`。这些是 MAML 表达式求值，不是实体机验证。
- 模拟器阶段已亲见的前代结果（仅作行为参照，**不是最终包截帧**）：真实 GLB 顶点与顶点色能出图、重力左右转能重投影、前代拉脸/轻拍有效；太亮/渐变的旧预览已删除，避免当成最终效果。

**请在真机按顺序试：**

1. 导入 [Orynnx-Live-Probe.mrc](Orynnx-Live-Probe.mrc)。应看到右侧黑底上一只完整的浅雾蓝灰、奶白毛、双颊淡粉、金黄色平涂眼睛的 Orynnx；不应再是深蓝灰。
2. 左右倾斜手机：整颗头立体转动，眼睛随头动且仍是硬边色块。
3. 右拉右脸颊：只有画面右侧脸颊/闪电那团肉向外鼓并被轻拉长，头略向右转；左半脸不应一起被高斯拉歪，**眼珠不能被拉成椭圆或挤扁**。两眼球最多通过 fragment 轻微眯起。左拉应镜像。松手回弹。
4. 轻拍额头/耳朵/脸颊：`#active` 触发笑眼——睁眼的平涂色块消失，露出闭眼弧线；仍是明亮修正后的毛色。

## 重建

从任意目录运行 `python wallpaper/Orynnx/mgl/build_probe.py`。脚本复用稳定包 `behaviour.timeline()/controls()` 的 MAML 手势和重力表达式，只把实时值写进 MGL uniforms。`shaders/*.frag|vert` 保留可读注释；`compact_glsl()` 去注释、空白并打包成 ASCII 送到 native loader，四个节目前的解包大小是 paint.vert 885 / paint.frag 765 / eye.vert 647 / eye.frag 950 bytes。官方 GLB 的离线拆件器见 [tools/split_mgl.mjs](tools/split_mgl.mjs)（glTF Transform 4.5.1，运行时不需要 Node）。不会重建或修改稳定壁纸文件。
