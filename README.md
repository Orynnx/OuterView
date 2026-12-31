<p align="center">
  <img src="branding/outerview-icon.png" width="80" alt="OuterView 图标">
</p>

<h1 align="center">OuterView</h1>

<p align="center">给小米背屏安装本地智能应用、助手卡片和壁纸的 Xposed 模块。</p>

<p align="center">
  <a href="https://github.com/Orynnx/OuterView/releases/download/v4.0.1/OuterView-4.0.1.apk"><strong>下载 4.0.1 APK · 5.27 MB</strong></a>
  &nbsp;·&nbsp; <a href="#安装">安装</a>
  &nbsp;·&nbsp; <a href="#示例包">示例包</a>
  &nbsp;·&nbsp; <a href="https://github.com/Orynnx/OuterView/releases/tag/v4.0.1">发布说明</a>
  &nbsp;·&nbsp; <a href="README_EN.md">English</a>
</p>

**小米 17 Pro / Pro Max、18 Pro / Pro Max** · Android 16 及以上 · Root + LSPosed

选中本地文件，确认安装。智能应用会出现在小米的「我的应用卡」里，壁纸可以直接在「妙享背屏」里预览、调整和应用。

<p align="center">
  <a href="docs/screenshots/my-app-cards.png"><img src="docs/screenshots/my-app-cards.png" width="31%" alt="我的应用卡列表，最后一项为本地导入的智能应用"></a>
  <a href="docs/screenshots/rear-settings.png"><img src="docs/screenshots/rear-settings.png" width="31%" alt="妙享背屏设置页，显示已应用的本地壁纸"></a>
  <a href="docs/screenshots/wallpaper-editor.png"><img src="docs/screenshots/wallpaper-editor.png" width="31%" alt="小米原生壁纸编辑页，可调自动眨眼、轮廓和陀螺仪灵敏度"></a>
</p>

<p align="center"><sub>小米 17 Pro 实机截图 · 我的应用卡、妙享背屏、壁纸编辑页</sub></p>

## 安装

1. 安装 APK，在手机主用户空间的 LSPosed 中启用 OuterView。
2. 按需勾选作用域，重启对应系统应用。使用全部功能时勾选两项。

   | 作用域 | 功能 |
   | --- | --- |
   | 主题壁纸 · `com.android.thememanager` | 智能应用 |
   | 小米背屏中心 · `com.xiaomi.subscreencenter` | 助手卡片、背屏壁纸 |

3. 打开 [OuterView 首页](docs/screenshots/outerview-home.png)，点状态卡检查连接。也可以从「设置 → 妙享背屏 → 应用卡 → OuterView」进入。

从 3.0 升级时，使用助手卡片或壁纸需补选「小米背屏中心」。4.0.1 沿用 3.0.0 和 4.0.0 的签名证书。启动时自动检查 GitHub 更新，下载和安装由你确认。

## 导入和管理

在底栏选择对应入口，点「导入」，从系统文件选择器打开资源包。首次安装智能应用或助手卡片时，可以改名，查看 OuterView 从包里识别出的权限与功能，再决定是否安装。

- **应用 · ZIP / MRC** — 点 OuterView「我的应用」中的铅笔图标改名，在系统「我的应用卡」里点开预览。如果应用还在 OuterView 里，却从系统列表中消失了，点「恢复显示」。
- **卡片 · MAML ZIP** — 在 OuterView 里打开「显示到背屏」即可启用。关闭后保留模板，此时可在卡片菜单里改「参数设置」。
- **壁纸 · MRC / ZIP** — 在 OuterView 里重命名、应用或删除。支持编辑的壁纸可以在小米的预览页调节选项，例如自动眨眼或陀螺仪灵敏度，调好后点「应用」。

只导入可信来源的资源包。安装页列出检测到的声明，实际访问范围取决于系统宿主的权限。

<details>
<summary>智能应用编辑与兼容性</summary>

4.0.0 为 OuterView 导入的智能应用提供详情页编辑功能。包内的 `var_config.xml` 需要声明受支持的控件，例如文字、开关或滑块。编辑区和「保存配置」按钮取决于卡片内容和主题壁纸版本。

小米 17 Pro 上已用 4.0 开发版验证导入、系统预览、壁纸应用和更新检查。智能应用修改后保存、重新打开及背屏生效的完整流程仍待正式版真机验证。

| 组件 | 实测版本 |
| --- | --- |
| HyperOS / Android | `OS4.0.10.0.XBLCNXM` / Android 17 |
| 主题壁纸 | `11.6.2.2` |
| 背屏中心 | `RELEASE-1.0.2612101509` |

其他机型和系统版本的兼容性取决于宿主接口。

</details>

## 示例包

| 示例 | 导入入口 | 说明 |
| --- | --- | --- |
| [Hello Card](demo/hello-card/hello-card.zip) | 卡片 | 最小的 MAML 助手模板。[源码](demo/hello-card/) |
| [Credex 账户速览](https://github.com/Orynnx/OuterView/releases/download/v3.0.0/Credex-account-1.1.0.zip) | 应用 | 查看余额和额度，长按隐藏数值。[设置方法](demo/credex-account/README.md) |
| [StarNap 3D](wallpaper/Orynnx/Orynnx-StarNap-3D.mrc) | 壁纸 | 可调节位置和重力跟随的动态壁纸。[源码和配置](wallpaper/Orynnx/mgl/README.md) |

Credex 需要先在「设置 → 背屏配置」里选好 Assistant 数据源。卡片和壁纸独立于 APK 更新，新版资源包需要重新导入。

## 开发

从 [轻触计数器](demo/tap-counter/) 开始。把 `manifest.xml` 和素材打进 ZIP，导入后就能在系统里预览。要让用户改文字或切换开关，可以在包里加入 `var_config.xml`。

[应用包格式](docs/CARD_DEVELOPMENT.md) · [系统编辑与预览](docs/REAR_CARD_EDIT_PREVIEW.md) · [Core API](docs/DEVELOPMENT.md) · [架构](docs/ARCHITECTURE.md)

<details>
<summary>从源码构建</summary>

使用 JDK 21 或更高版本和 Android SDK 37.2。

```bash
./gradlew :core:test :app:test :app:assembleDebug
python3 demo/hello-card/build_card.py --check
node --test demo/credex-account/test.js
```

Windows 使用 `.\gradlew.bat` 和 `py -3`。调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。运行 `:app:assembleRelease` 可生成经过 R8 和资源压缩的未签名 APK。

</details>

---

[更新记录](CHANGELOG.md) · [版本演变](docs/VERSIONS.md) · [安全策略](SECURITY.md) · [GNU GPL v3.0](LICENSE) · [第三方声明](LICENSES/NOTICE.md) · [许可证历史](docs/LICENSE_TRANSITION.md)

<sub>OuterView 是独立社区项目，与小米公司无隶属或背书关系。</sub>
