<p align="center">
  <img src="branding/outerview-icon.png" width="128" alt="OuterView icon" />
</p>

# OuterView

**4.0.0** 是面向小米 17 Pro、17 Pro Max、18 Pro 和 18 Pro Max 背屏的 Xposed 模块。首页显示框架激活信号与两个宿主的连接状态。点击状态卡查看作用域及分项检测结果。宿主未响应时，先打开对应系统应用，再返回检测。

桌面图标、LSPosed 模块设置和系统背屏设置的 OuterView 入口共用首页。长按桌面图标可直接进入智能应用、助手卡片或背屏壁纸。

需要 Android 16 或更高版本。

| 功能 | 所需环境 |
|---|---|
| 智能应用 | LSPosed 勾选主题壁纸 `com.android.thememanager` |
| 助手卡片、壁纸 | LSPosed 勾选小米背屏中心 `com.xiaomi.subscreencenter` |

修改作用域后重启对应宿主。助手卡片可试用 [Hello Card](demo/hello-card/hello-card.zip)。三类资源分别管理，无需转换旧包。宿主兼容性取决于 HyperOS 和对应应用版本。4.0.0 正式包沿用 3.0.0 的签名证书。其他签名的安装包无法直接覆盖，请保留原应用数据。

[下载 OuterView 4.0.0 APK](https://github.com/Orynnx/OuterView/releases/download/v4.0.0/OuterView-4.0.0.apk) · [历史正式版 3.0 APK](https://github.com/Orynnx/OuterView/releases/download/v3.0.0/OuterView-3.0.0.apk) · [下载 Credex 背屏应用](https://github.com/Orynnx/OuterView/releases/download/v3.0.0/Credex-account-1.1.0.zip) · [English](README_EN.md)

## 智能应用

1. 安装 APK，在 LSPosed 中启用 OuterView，作用域选择 **主题壁纸 `com.android.thememanager`**。
2. 重启主题壁纸，在系统设置 → 背屏 → 应用卡中点击 **OuterView**，选择「智能应用」。也可以直接从桌面进入。
3. 选择可信的 ZIP/MRC，在安装页查看应用名称和所需能力，选择「取消」或「安装」。包内声明的能力会列出，实际权限由系统宿主决定。
4. 对“未在背屏登记”的应用，可确认“恢复显示”以保留原 ID 和资源恢复登记；也可确认移除，或打开“系统智能应用”继续管理。原生应用与本地导入应用均通过系统管理流程处理。

“已在背屏登记”表示持久化登记存在，不等于当前正在背屏上渲染。操作结果未确认或导入失败时，请先刷新列表或到系统智能应用中核对结果，暂勿重复导入；恢复、移除失败后，可从提示框刷新列表，再重新选择应用。

可从 [Credex 账户速览](demo/credex-account/README.md) 开始学习。支持 `ContentProviderBinder`、数据绑定和原生命令。系统预览和编辑入口取决于资源类型，详见[背屏卡片编辑与预览](docs/REAR_CARD_EDIT_PREVIEW.md)。

## Credex 背屏应用

在 Credex「设置 → 背屏配置」选择 Assistant 展示源，导入 3.0.0 Release 的 `Credex-account-1.1.0.zip`。

- Codex 显示 5 小时与每周额度，支持已用／剩余切换及窗口详情。
- 其他服务显示自己的余额或额度、状态和完整分页详情，保留 Credex 的数值含义。
- 左右滑动翻页、长按隐藏数值与详情、点击读取最新展示数据。

卡片读取和交互本身无需 Root；通过当前 OuterView 导入系统宿主仍需 LSPosed。卡片不自动更新，新版需要重新导入。

![Credex 账户速览演示数据](demo/credex-account/preview.png)

## 应用更新

启动 OuterView 时会在后台检查本仓库最新的 GitHub 正式版。发现新版后，首页「关于与更新」会显示版本号。进入「关于」可以重新检查、下载和验证安装包，再打开系统安装器。本地 `-dev` 版本可以识别同版本号的正式版，发布附件使用 `OuterView-X.Y.Z.apk`，升级保持相同签名。

4.0 重新接入 2.4.1 的助手和壁纸接口，保留 3.0 的智能应用流程。参见[版本演变](docs/VERSIONS.md)。

## 构建

使用 JDK 21 或更高版本和 Android SDK 37.2 构建。

```bash
./gradlew :core:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
python3 demo/tap-counter/build_example.py
node --test demo/credex-account/test.js
```

Windows 使用 `.\gradlew.bat` 和 `py -3`。Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。`assembleRelease` 生成经过 R8 和资源压缩的未签名 APK，需要用既有签名密钥签名后发布。

管理入口已在 Xiaomi 17 Pro 获用户确认；Credex 卡片完成逻辑、浏览器和包解析验证，原生运行待实测。构建和单元测试不能代替对应系统版本的设备验证。

## 文档

- [应用包与示例开发](docs/CARD_DEVELOPMENT.md)
- [Core API 与构建](docs/DEVELOPMENT.md)
- [原生接入架构](docs/ARCHITECTURE.md)
- [安全边界](SECURITY.md) · [变更记录](CHANGELOG.md)

源码按 [GNU GPL v3.0](LICENSE) 分发；历史许可证转换说明见 [LICENSE_TRANSITION.md](docs/LICENSE_TRANSITION.md)，第三方通知见 [LICENSES/NOTICE.md](LICENSES/NOTICE.md)。

OuterView 是独立社区项目，与小米公司无隶属或背书关系。小米、HyperOS、MAML 等相关权利归各自权利人所有。
