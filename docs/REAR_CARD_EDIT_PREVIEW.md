# 背屏卡片的编辑和预览

## 结论

在这台小米 17 Pro 上，**个人助理的应用卡详情页支持系统编辑行**。该页面从模板中读取 `Intent` 声明，由系统创建入口，点击后跳转到提供方的配置页面。OuterView 3.0 导入的是智能应用，点击后系统会把它交给另一个详情页。应用卡详情、智能应用详情、智能助手和壁纸各自有独立的显示逻辑。

| 界面 | 系统输入 | 为什么会看不到预期画面或控件 |
| --- | --- | --- |
| 背屏中心 → 我的应用卡 | `type=7`，智能应用的 `appCardType=2`。预览用 `previewLightPath`、`previewDarkPath`，图标另读 `appIconPath` | OuterView 3.0 读单层包时忽略包内图片。没有可用图片时写入名称占位图，系统不会替它生成真图 |
| 个人助理 → 应用卡详情 | `type=7`，`appCardType=1`。读应用卡资源目录里的静态预览和内层 `var_config.xml` | 只有 `IntentConfig` 会变成可点击的编辑行。智能应用和通知助手均未进入此页 |
| 主题壁纸 → 智能应用详情 | 有本地 MAML 包就动态加载，找不到本地包时才考虑静态图 | 文件存在但渲染失败时，详情页可能仍然空白。仅补一张 PNG 不能修复这个分支 |
| 智能助手 | `type=2` 的通知卡片，用业务名、模板和通知参数渲染 | 这个入口没有向「我的应用卡」登记资源，也没有复用壁纸编辑器 |
| 主题壁纸 → 背屏壁纸详情 | 资源包内的 `var_config.xml` 声明控件，运行时 `editConfig` 保存值。应用壁纸时按可编辑标记决定截图策略 | 原壁纸导入逻辑只写了精简元数据，预览路径为空，可编辑标记固定为假，也没有接入配置文件 |

## 取证范围

2026-12-29，实机为小米 17 Pro（`pandora`），HyperOS `OS4.0.8.0.XBLCNXM`、API 37。背屏中心 `RELEASE-1.0.2612101509`，主题壁纸 `11.6.2.2`，个人助理 `25.41.91.00-11202016`，原装 OuterView `3.0.0`（13）。对照仓库 `v3.0.0` 和恢复助手、壁纸功能的 4.0 开发工作树，以下缺口描述修复前的行为。

换包前，用户 0 的 `/data/system/theme_magic/users/0/` 下有 9 条壁纸运行记录，其中 5 条标为可编辑。存在 `editable=true` 且 `isThirdParties=true` 的记录。没有 `rearScreenAiApp_Theme/` 和 `subscreencenter/config/appInfo.json`，助手目录中只看到系统模板。因此基线没有可供对比的已导入 OuterView 智能应用。启动「我的应用卡」后设备已锁屏，基线未取得可用的对比截图。下面区分了实机文件、宿主代码读法和待测的交互结果。

系统类名与行号来自该机安装包，供本次复核。临时目录 `build/astra/` 下的 `sub/sources` 对应背屏中心，`theme/sources/com/rearScreen` 对应主题壁纸背屏功能。`initdetail.txt` 是智能应用详情初始化协程的指令记录。混淆后的名字和行号可能随版本变化，不应硬编码进应用。

## 个人助理应用卡的系统编辑行

下面的类位于临时目录 `build/astra/assistant/sources`，详情页相对包名为 `com.miui.personalassistant.backscreen.detail`。此处的个人助理与背屏通知形式的智能助手不同。

1. `com.xiaomi.subscreencenter.service.Widget` 定义 `APP_CARD_TYPE_PERSONAL_ASSISTANT=1`、`APP_CARD_TYPE_AI=2` 和 `APP_CARD_TYPE_NATIVE=3`。`q5/a.java:27–41` 创建第一种，登记资源 ID、名称、绑定应用、图标及两张预览路径。
2. 「我的应用卡」点击个人助理应用卡时，背屏中心 `Y3/c.java:44–72` 传 `extra_entry_source=source_my_card`、`extra_resource_id`、`extra_is_preset` 以及存在的模板文件父目录 `extra_unzip_dir_path`。`viewmodel/BackScreenDetailViewModel.java:495–511` 对预装卡按资源 ID 加载，对普通本地卡按解包目录加载。缺目录时展示空状态。
3. `BackScreenDetailViewModel$loadFromLocalPath$1.java:69–100` 经过 `ParseMamlResource.generateMamlWidget` 读取目录中的 `meta.json`。没有有效元数据会返回空列表。随后 `r5/a.java:93–155,177–184` 找到文件名恰为 `rearscreen` 的内层 ZIP，`ZipVarConfigModel.java:148–178` 读取其根目录 `var_config.xml`，将解析结果传给详情页。
4. `view/o.java:38–143` 在列表为空时隐藏配置容器。列表非空时，仅把 `IntentConfig` 加载为系统布局 `pa_backscreen_edit_intent`。标题依次使用当前语言翻译、`displayTitle` 和 `name`。开关、颜色和文本等其他类型在该页面被跳过。此处未见通过单独的 `canEdit` 布尔值生成控件的逻辑。
5. 点击后先检查绑定应用安装情况和最低版本，见 `view/BackScreenDetailFragment.java:442–501`。URI 非空且末尾恰为 `localId=` 时，系统才将资源 ID 拼接进去，否则原样使用。最终调用 `startActivity(Intent(action, uri))`，没有回传配置值的步骤。提供方要实现对应入口、保存设置并刷新自己的卡片。

以下是说明格式的独立示例。该 URI 没有在 OuterView 注册，不能据此认定跳转已跑通。

```xml
<WidgetConfig version="1">
    <Intent name="preferences" displayTitle="编辑配置"
            action="android.intent.action.VIEW"
            uri="outerview-sample://card/preferences?localId=" />
</WidgetConfig>
```

**个人助理详情页使用静态图。** `view/m.java:35–45` 在夜间优先读深色图，非空路径交给图片加载器。`o5/a.java:232–296` 在已解包的公共目录读取 `rearscreen`、`app/app_icon.png`，并从 `preview/` 选择文件名以 `preview_rearscreen_` 开头的浅、深色图片，按是否包含 `dark` 区分。`ParseMamlResource.java:74–106,488–555` 查找名称包含内层文件名的图片。因此 `preview/preview_rearscreen_0.png` 和 `preview/preview_rearscreen_dark_0.png` 可同时满足这两处匹配。

本机没有已解包的 `back_screen_card/` 目录。以上为宿主代码支持的格式。仅将智能应用的 `appCardType` 改为 1 仍然缺少对应的目录、元数据和配置入口，且可能使原来的增删流程失配。若要接入该页，应把个人助理应用卡作为独立的导入类型验证。

本次在 `build/astra/OuterView-AppCard-Fixtures.zip` 准备了两份已解包的本地样本。解压后进入 `appcard-fixtures/`，执行 `python -X utf8 generate.py --check` 可检查资源目录、PNG、内层 ZIP 和 XML。两组的 `editable` 均为真，一组声明 `Intent`，另一组只声明 `OnOff`，按照此版本的详情页代码，预期分别生成 1 行和 0 行。两份都通过本地格式校验。样本包含静态测试图，未安装到手机，「我的应用卡」的交互复测留待系统升级后进行。

## 智能应用

### 列表缩略图

1. [AiPackageParser.kt](../core/src/main/java/org/orynnx/outerview/core/ai/AiPackageParser.kt) 的原版单层分支见 33–37 行。根有 `manifest.xml` 就直接返回空图标和预览。外层主题包分支见 55–62 行，读取 `app/app_icon.png`，从 `preview/` 选择一张图。原版 [ThemeAiBridge.kt](../app/src/main/java/org/orynnx/outerview/hook/ThemeAiBridge.kt) 在导入阶段写入 `rearScreen.mrc`、`app/app_icon.png` 和 `preview/preview.png`。图像为空时只画名称前两个字，预览尺寸为 452 × 488。
2. 宿主 `aiapp/impl/RearScreenAiAppResourceProviderImpl.java:58–75,108–127` 要求目录 `preview/` 存在，只复制枚举出的第一个文件至运行目录的 `preview.png`。目录不存在时失败，目录为空时返回空路径。宿主不在这里截取 MAML。运行目录为 `rearScreenAiApp_Theme/<productId>/`，同级索引是 `runtimeAiApp.json`。
3. `aiapp/impl/RearScreenAiAppWidgetBridgeImpl.java:68–86` 将 `getPreviewImagePath()` 同时用于浅色和深色。该版本 SDK 的 `Widget.c` 是 `previewDarkPath`，创建应用卡时写 `previewLightPath`。背屏中心 `p031f2/k.java:27–55` 转换字段，`p031f2/j.java:42–60` 写入 `subscreencenter/config/appInfo.json`。
4. `miui.intent.action.REAR_APP_MINE` 对应 `AppCardListActivity`，中文资源为「我的应用卡」。`p061l2/C0375f.java:175–214` 用 Glide 读取浅色图，夜间优先非空深色路径，再单独加载图标。预览框约为设备背屏宽高各乘 0.375。这里没有把 MAML 转换成缩略图的逻辑。

现成对照样本见 [Credex 示例构建脚本](../demo/credex-account/build.py) 的 86–94 行。外包可带 904 × 572 的预览图，单独的 MRC 只有同一份 `manifest.xml`。该样本用于检查封装差异，预览不能包含用户真实账户内容。

### 点击后的动态画面

背屏中心 `Y3/c.java:44–72` 对 `appCardType=2` 发送 `miui.intent.action.rearscreen_ai_app_detail` 和 `extra_resource_id`。其余应用卡在国内版走个人助理的 `BackScreenDetailActivity`，不能据此推断两个详情页的能力相同。

主题壁纸读取 `extra_resource_id`、`extra_preview_hint`、`extra_source`、`extra_resource_source`。按 `RearScreenAiAppDetailViewModel$initDetail$1.invokeSuspend` 的实际分支，先查 Applied。

- 当 `extra_source=from_added_list` 且有 Applied 时，直接用已添加记录。详见指令偏移 `0x19a–0x1c4` 和 `aiapp/viewModel/RearScreenAiAppDetailViewModel.java:979–997`。
- 其他入口查 Generated。查不到但有 Applied 时，在内存中调用 `toGenerateBean()`，保留 `resLocalPath`、`previewImagePath` 和 `previewImageUrl`。详见 `0x1d2–0x226` 和 `aiapp/bean/RearScreenAiAddItemBean.java:403–415`。单独缺少 Generated 行不会阻断本地预览，不需要伪造一条生成记录。
- 两张表都没有记录时，宿主仍会尝试 `.ai_app/<productId>_extracted/` 中的 `rearscreen`，还可使用传入的预览提示，见 `aiapp/manager/RearScreenAiAppMtzHelper.java:506–514` 和详情 ViewModel 的 579–627 行。该入口还会尝试获取产品详情，不能指望纯本地 ID 能得到线上封面。

`aiapp/fragment/RearScreenAiAppDetailFragment.java:1122–1146` 先检查本地文件是否存在。缺失时，静态图按记录的 URL、本地图片路径、入口提示依次取首个非 null 值。若 URL 已写成空字符串，它可能挡住后面的本地图片。文件存在时，走 510–522、1345–1350 行，在容器完成测量后启动 `aiapp/widget/RearScreenAiAppMamlView.java:103–132`。加载顺序为 `ZipResourceLoader` → `ScreenElementRoot.load()` → 初始化视图 → 恢复渲染 → 发送 `resume`。加载失败会记录 `loadMtz: failed to load` 并返回。应检查 MRC 根入口、脚本实际绘制、容器尺寸和渲染日志。

### 「重新编辑」的含义

`RearScreenAiAppDetailFragment.java:287–328,973–978` 等详情初始化完成后决定显隐。精选来源 `featured` 看 `canReEdit`，用户分享来源 `user_shared` 看 `isSelfShare`，其余来源通过来源判断。分享状态 1、3、4 会隐藏入口。点击后把编辑数据交给 `RearScreenAiAppEditActivity`，进入 AI 提示词与生成流程。显示按钮不能证明离线 ZIP 可以重新生成，也不会自动出现模板变量表单。

本机的 `aiapp/manager/ApplyParams.java` 有 15 项主构造参数，末尾新增非空 `source`，默认值 `generated`。OuterView 3.0 的 `paramsConstructor()` 只接受 14 项。旧桥在这个版本可能先因结构不匹配停止导入。排查空列表时应先确认导入成功，再检查缩略图。

## 智能助手

[CustomRearCardHook.kt](../app/src/main/java/org/orynnx/outerview/hook/CustomRearCardHook.kt) 的 940–972 行传入 `business`、`notification_id`、`miui.rear.param`、`miui.focus.param`。模板放在 `subscreencenter/smart_assistant/`。背屏中心 `V1/C0123p0.java:592` 构造通知组件，`r2/n.java:34,179–194` 读取实时参数，`V1/C0097c0.java:36–52` 对应 `subscreencenter/notification/notification_widget.json`。

这条流程没有登记 `appInfo.json`，也没有进入主题壁纸的编辑控件工厂。把 `previewLightPath` 塞进通知参数并不能让「我的应用卡」多出一项。助手若需预览，应在 OuterView 中用示例参数展示模板，或提供由宿主渲染的缩略图。若打算把同一作品另做成常驻应用卡，需要独立的应用卡资源和登记流程。

## 壁纸

### 真机预装模板对照

从 `/system/media/rearscreen/template/default/rearScreen.json` 取出 4 组 `resLocalPath` 和 `metaPath`，逐个校验 MRC 根条目和 MRM 元数据。

| 模板 | 清单 resType | MRM subResourceType | 清单 editable / MRM isRearScreenEditable | MRC 中的 var_config.xml |
| --- | --- | --- | --- | --- |
| 渐层 | cmf | watch | true / true | CustomColor、OnOff |
| 蝴蝶鲤 | nature | nature | false / false | 无 |
| 延伸 | bigNumber | bigNumber | true / true | CustomColor |
| 小盖 | cutePet | cutePet | false / false | 无 |

### 编辑控件怎样出现

1. `maml/customView/MAMLViewRearContainer.java:498–542,1029–1037` 在 MAML 视图初始化后接收变量列表，缺少列表时从包读取。`maml/MAMLHelper.java:249–273` 读取根条目 `var_config.xml`，交给 `com.miui.maml.widget.edit.ParseEditMamlConfig.parseVarXml`。根节点必须为 `WidgetConfig`。
2. `MAMLHelper.java:153–210` 过滤保留变量 `isDisplayDefaultBg` 和 `isDeep`，跳过隐藏项。随后 `MAMLConfigViewFactory.java:67–170` 按已解析类型创建文本、颜色、开关、滑块和图片等控件，绑定 MAML 视图与配置缓存，再按组和顺序显示。
3. 包内可选的 `oneConfig` 和运行时的 `editConfig` 是保存值的 JSON，`var_config.xml` 定义可编辑字段。运行记录的 `mamlEditConfigPath` 指向已保存值。详见 `MAMLHelper.java:290–322`、`maml/MAMLCacheHelper.java:566,1104–1114`、`fragment/RearScreenDetailFragment.java:2207–2229`。

下面是一项独立的开关示例。模板还要在 `manifest.xml` 中使用同名变量控制实际图层，才能看到切换效果。

```xml
<WidgetConfig version="1">
    <OnOff name="showCaption" displayTitle="显示说明" default="1" />
</WidgetConfig>
```

`ParseEditMamlConfig.java:1225–1256` 用字符串 `1` 表示开。保存后对应 `OneConfig.onOffConfig` 中的布尔值，例如 `{"onOffConfig":{"showCaption":false}}`。这段示例按系统解析器整理，尚未在真机应用。

### 元数据、截图与重新打开

- `bean/RearScreenListItemBean.java:442–465,490–505,701–733` 先找存在的 `metaPath`，再找 `metaSnapshotPath`。若读到了有效 MRM，以其中的本地资源信息为准。无法取得资源对象时才根据运行记录构造。内容路径优先 `resLocalPath`，再用 `resSnapshotPath`。只改运行时的 `editable` 可能仍读到旧的 MRM。
- MRM 的可编辑字段为 `isRearScreenEditable`，分类为 `subResourceType`，内置预览是 `builtInPreviews`，实机例子为 `{"fallback":["preview_rearscreen_0.png","preview_rearscreen_dark_0.png"]}`。主题导入清单的 `editable` 由 `ManifestManager` 读取，MRM 由 `LocalJSONDataParser.java:535–541,639–643,740–763` 读写。
- `fragment/RearScreenDetailFragment.java:2680–2682,3697–3741` 显示，`isRearScreenEditable` 控制应用时的预览来源。为真时生成当前画面的截图，为假时取内置预览。配置控件的创建仍取决于上面的变量声明。未观察到 `resType` 或 `isThirdParties` 对所有编辑项的一刀切限制。`maml/editView/MAMLBackgroundModeView.java:248–254` 会为第三方资源省去 AI 背景选项，应保留真实来源标记。
- 背屏中心 `R1/d.java:303–332` 从 `rearScreen/runtime.json` 构造 `type=0` 的壁纸，读取 `snapshotPreviewPath` 为 `snapshotPath`，读取 `mamlEditConfigPath` 为 `configPath`。主题列表的内置预览、背屏中心的截图路径、配置文件路径需要分别检查。

修复前，[RearWallpaperHostHook.kt](../app/src/main/java/org/orynnx/outerview/hook/RearWallpaperHostHook.kt) 的 499–515 行仅写 `resId`、`resName` 到 `metadata.mrm`，记录的预览路径传入 null。[RearWallpaperRuntimeCodec.kt](../core/src/main/java/org/orynnx/outerview/core/internal/RearWallpaperRuntimeCodec.kt) 的 44–59 行因此写出空的 `resPreviewPath` 和 `snapshotPreviewPath`，固定 `editable=false`，不写 `mamlEditConfigPath`。仓库样例 `wallpaper/Orynnx/Orynnx-StarNap.mrc` 的 121 个条目中没有 `var_config.xml` 或预览图，旁边的 `preview.png` 不在包内。

## 历史版本对照

只读查阅 [公开仓库的应用卡预览流程](https://github.com/killerprojecte/REAREye/blob/75c4fee3c8b07e09d30dcb8bd28053657fd62d4a/app/src/main/java/hk/uwu/reareye/hook/scopes/subscreencenter/modules/rearwidget/RearAppHook.kt#L1019-L1056)。该版本通过背屏宿主离屏生成图片，再[将预览路径登记到应用卡](https://github.com/killerprojecte/REAREye/blob/75c4fee3c8b07e09d30dcb8bd28053657fd62d4a/app/src/main/java/hk/uwu/reareye/hook/scopes/subscreencenter/modules/rearwidget/RearAppHook.kt#L726-L753)。它也有[自己的模板字段解析与配置界面](https://github.com/killerprojecte/REAREye/blob/75c4fee3c8b07e09d30dcb8bd28053657fd62d4a/app/src/main/java/hk/uwu/reareye/repository/widgettemplate/WidgetTemplateConfigRepository.kt#L136-L174)。这解释了为什么该模块能提供额外预览和编辑体验。上述系统字段与条件均另行核对实机，未引入参考项目的源码、依赖或资源。

## 回归验收

1. 使用相同测试画面的单层包和完整外包。检查两者图标及预览是否可解码、比例是否匹配背屏。生成图片时使用示例数据。单层包若无图片，区分真实渲染、用户指定封面和临时占位图。
2. 核对每个测试 ID 的 Applied 行、`runtimeAiApp.json`、`appInfo.json` 与实际文件，再打开「我的应用卡」。对比缩略图和独立图标。点击该行观察动态内容是否变化，区分 `rearAiApp:AiAppMamlView` 中加载成功、加载失败和加载成功但未绘制三种情况。
3. 选择只有 Applied 记录的本地测试卡，分别验证普通入口和 `extra_source=from_added_list` 的表现。不要为了测试向 Generated 表写记录。检查「重新编辑」是否出现即可，避免提交生成请求。
4. 对智能助手测试卡验证业务参数驱动的背屏内容及 OuterView 内的预览。对壁纸使用两份独立测试包，一份含有效开关声明，一份不含。检查系统控件显隐、修改后画面、保存后重开值和列表缩略图。涉及写入时仅操作独立测试资源，保留原有记录。
