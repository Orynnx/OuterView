# 本地导入背屏壁纸的「应用」与在线 DRM

## 结论

主题壁纸 `11.6.2.2` 的详情页在应用壁纸前会走在线资源的 DRM 检查。OuterView 导入的本地 MRC 没有线上 `productId` 和商店签发的 `.mra` 权益文件，因此原本会在写入 `editConfig` 之前发出 `theme/null.mra` 的下载请求并失败。

修复位于 `ThemeLocalWallpaperRightsHook`（注册于 `FunCardHookEntry`）：只对 OuterView 自己导入的 `outerview_wallpaper_*` 资源，在 `DrmService` 的两处入口给出「本机权益已通过」的结果，并隐藏宿主在后半段合成的无效权益路径引用；不伪造 `.mra`，不改变系统内置或商店壁纸的 DRM 判断。

相关纯 Java/Kotlin 判据在 [ManagedRearWallpaperRightsPolicy.kt](../core/src/main/java/org/orynnx/outerview/core/internal/ManagedRearWallpaperRightsPolicy.kt)，单测在 [ManagedRearWallpaperRightsPolicyTest.kt](../core/src/test/java/org/orynnx/outerview/core/internal/ManagedRearWallpaperRightsPolicyTest.kt)。

## 实机失败证据（修复前）

测试环境：

- 主题壁纸 `com.android.thememanager 11.6.2.2`，`uid=6101 system_theme`
- 背屏中心 `com.xiaomi.subscreencenter RELEASE-1.0.2612101509`，`uid=10213 u0_a213`
- 模块 `org.orynnx.outerview 4.0.0-dev`，`feature/outerview-4 @ cd9755e`
- `/data/system/theme_magic/users/0/rearScreen/` 及子项 `u:object_r:theme_data_file:s0:c512,c768`

已排除目录权限（0777）、`runtime.json` 权限（0666）和字段缺失；`runtime.json` 已含 `mamlEditConfigPath`，`var_config.xml` 与 `metadata.mrm` 可被原生详情页解析。点击「应用」后实机日志为：

```text
OnlineResourceDetailPre: result is: DRM_ERROR_RIGHT_FILE_NOT_EXISTS
ThemeManagerTag: downloadRights: id=null, applyType=1, productType=REARSCREEN, hasGetServiceToken=true
NetworkHelper: requestFile, error code:400
DrmRights: [DOWNLOAD] productId=null title=Orynnx applyType=1 result=100002 serverCode=400
dest=/storage/emulated/0/Android/data/com.android.thememanager/files/MIUI/theme/.data/rights/theme/null.mra
```

## 宿主代码路径（反编译自该机安装包）

以下类位于主题壁纸安装包；混淆名和行号随版本可能变化，Hook 通过 API 形状匹配 `DrmService` 的公开入口。

1. `ResourceRightsHelper.zy(1, …)` 创建 `DownloadRightsTask`；其 `doInBackground()` 调用 `DrmService.k(resource, applyType, productType, hasGetServiceToken)`。
2. `DrmService.k(...)` 取得 `ResourceResolver.getRightsPath()`，在本机资源 `productId=null` 时得到 `.data/rights/theme/null.mra`，随后调用 `OnlineService.y2(...)` 请求在线权益并 `NetworkHelper.f7l8(...)`；HTTP 非 0 时返回失败，`productType` 为 `REARSCREEN`。
3. 回调 `OnlineResourceDetailPresenter` 的下载回调先判断 `result.n() != 100000` 就调用 `m4(...)` 报错并 `kx3(0)` 结束；只有 `100000` 才继续 `dr(...)` → 再次检查 → 原生应用确认。
4. 另一个入口 `DrmService.q(Resource)` 是本地权益检查：`rightsPath` 非空但文件不存在时经 `DrmManager.isLegal(...)` 返回 `DRM_ERROR_RIGHT_FILE_NOT_EXISTS`，这正是详情页首次显示的结果。
5. 原生应用落地最终由 `RearScreenResOperationHelper` 的 `apply` 协程完成：它会读取 `mamlEditConfigPath`、调用 `MAMLCacheHelper.d(...)`、复制运行时资源/元数据并更新背屏数据库。在线 DRM 失败发生在这之前，所以现象是「不生效、也不生成 `editConfig`」。

## 修复行为

`ThemeLocalWallpaperRightsHook` 在 `com.android.thememanager` 进程内只拦截 OuterView 管理的资源：

| 宿主入口 | 原行为（本地壁纸） | 修复后（仅 `outerview_wallpaper_*`） |
| --- | --- | --- |
| `DrmService.q(Resource)` 返回 `DrmManager.DrmResult` | `DRM_ERROR_RIGHT_FILE_NOT_EXISTS` | 返回 `DRM_SUCCESS`，跳过在线下载分支 |
| `DrmService.k(Resource, int, String, boolean)` 返回 `GettingRightsResponse` | 请求 `theme/null.mra`，HTTP 400 / result 100002 | 直接返回 `GettingRightsResponse(100000)` 成功对象，不发起网络请求 |
| `RearScreenListItemBean.getRightPath()` | 用户确认后宿主重新构造 bean，从 `productId=null` 合成 `/storage/.../rights/theme/null.mra`；随后 `RearScreenResOperationHelper` 复制该不存在的文件并返回 `right_copy_fail` | 仅对自有 `outerview_wallpaper_*` 隐藏这个合成的非空引用（返回 null），原生代码走已有的无权益分支 `runtimeDirWithAuthWhite`，不再尝试复制 `rearscreen_null.mra` |

第二阶段是实机复测才暴露的：第一版只修 `DrmService` 后，日志已显示 `DRM_SUCCESS`、`writeConfigToFile success`，并生成 279 字节 `editConfig` 与 `rearScreenScreenshot`（JPEG，1043×659）；但随后：

```text
ThemeManager:rear:RearScreenResOperationHelper: apply step1: resId=outerview_wallpaper_..., editConfigPath=.../editConfig
ThemeManager:rear:RearScreenResOperationHelper: writeConfigToFile success
ThemeManager:rear:RearScreenResOperationHelper: copy right :
 right path is /storage/emulated/0/Android/data/com.android.thememanager/files/MIUI/theme/.data/rights/theme/null.mra
 destPath is /data/system/theme/rights/rearscreen_null.mra
 copy result is false
ThemeManager:rear:RearScreenResOperationHelper: right file copy fail
```

这说明在线下载请求虽已绕过，但 `RearScreenResOperationHelper.apply` 仍把合成路径当成已购权益。OuterView 写入 `runtime.json` 与 `rearScreen.db` 的记录本身没有 `rightPath`（数据库实查为 NULL）；该值只存在于宿主根据 `Resource` 重建的 bean 上，因此在 bean getter 出口统一归一化，而不是改系统权益目录或伪造 `.mra`。

资源归属判据同时接受宿主 `Resource.getLocalId()` 或解析后的 `Resource.getContentPath()`：

- 资源 ID 必须形如 `outerview_wallpaper_[a-z0-9_]{1,96}`；
- 或内容路径必须形如 `/data/system/theme_magic/users/<数字>/rearScreen/outerview_wallpaper_<...>/wallpaper.mrc`。

系统内置、商店在线、其他第三方资源不匹配，继续走原始 DRM 代码。Hook 只返回内存中的成功结果，不向 `.data/rights/` 写任何文件，也不修改原始 APK、主题数据库或 SELinux 标签。

## 维护与验证

- 安装重新编译并启用后的模块；确认 LSPosed 中 `com.android.thememanager` 作用域仍启用，冷启动主题壁纸或重启设备。
- 打开 OuterView 导入的可编辑壁纸详情，修改开关/滑块，点「应用」。预期：不再出现 `downloadRights id=null` / `requestFile error code:400`；出现系统正常应用确认后，原生流程继续；`/data/system/theme_magic/users/0/rearScreen/<resId>_<applyId>/editConfig` 生成；副屏切换为该壁纸并反映修改值。
- 通过 `adb logcat` 过滤 `OuterView-LocalRights` 可看到 `accepted local wallpaper rights check id=outerview_wallpaper_...`、`suppressed synthesized store licence path for local wallpaper id=... path=.../theme/null.mra`（或 `granted local wallpaper without online DRM ...`）。若只看到 `hook ... unavailable`，说明宿主版本改了类/方法形状，需要按新安装包重新核对，而不是放宽到所有资源。
- 回归：普通在线主题/背屏壁纸仍能正常走 DRM；非 OuterView 的本地壁纸行为不变；删除/重命名壁纸不涉及本 Hook。
- 本仓库已通过 `ManagedRearWallpaperRightsPolicyTest`（5 项）与应用 debug 编译/打包。
- **2026-12-30 11:22 实机验收通过**：在小米 17 Pro（pandora，Android 17，主题壁纸 11.6.2.2）安装第二版后重新进入详情页点击「应用」，用户确认应用成功。第一阶段证据：Hook 放行后写入 `editConfig`、生成 `rearScreenScreenshot`；第二阶段修复后不再出现 `right file copy fail`。`apply step1` 的 `editConfigPath` 正确指向 OuterView 目录。
