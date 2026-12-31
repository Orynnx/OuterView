<p align="center">
  <img src="branding/outerview-icon.png" width="80" alt="OuterView icon">
</p>

<h1 align="center">OuterView</h1>

<p align="center">An Xposed module for installing local smart apps, assistant cards and wallpapers on Xiaomi’s rear display.</p>

<p align="center">
  <a href="https://github.com/Orynnx/OuterView/releases/download/v4.0.1/OuterView-4.0.1.apk"><strong>Download 4.0.1 APK · 5.27 MB</strong></a>
  &nbsp;·&nbsp; <a href="#install">Install</a>
  &nbsp;·&nbsp; <a href="#sample-packages">Samples</a>
  &nbsp;·&nbsp; <a href="https://github.com/Orynnx/OuterView/releases/tag/v4.0.1">Release notes</a>
  &nbsp;·&nbsp; <a href="README.md">中文</a>
</p>

**Xiaomi 17 Pro / Pro Max, 18 Pro / Pro Max** · Android 16 or later · Root + LSPosed

Choose a local package and confirm the installation. Smart apps appear in Xiaomi’s **My App Cards**. You can preview, customize and apply wallpapers directly in Xiaomi’s rear display settings.

<p align="center">
  <a href="docs/screenshots/my-app-cards.png"><img src="docs/screenshots/my-app-cards.png" width="31%" alt="My App Cards with a locally imported smart app at the bottom"></a>
  <a href="docs/screenshots/rear-settings.png"><img src="docs/screenshots/rear-settings.png" width="31%" alt="Rear display settings with a local wallpaper applied"></a>
  <a href="docs/screenshots/wallpaper-editor.png"><img src="docs/screenshots/wallpaper-editor.png" width="31%" alt="Xiaomi’s wallpaper editor with controls for blinking, outlines and gyroscope sensitivity"></a>
</p>

<p align="center"><sub>Xiaomi 17 Pro · My App Cards, rear display settings and the wallpaper editor</sub></p>

## Install

1. Install the APK and enable OuterView in LSPosed on the phone’s primary user profile.
2. Select the scopes you need and restart the corresponding system apps. Select both for all features.

   | Scope | Features |
   | --- | --- |
   | Themes · `com.android.thememanager` | Smart apps |
   | Rear Screen Center · `com.xiaomi.subscreencenter` | Assistant cards and wallpapers |

3. Open [OuterView](docs/screenshots/outerview-home.png) and tap the status card to check the connections. You can also launch it from **Settings → Rear display → App cards → OuterView**.

If you’re upgrading from 3.0, add the Rear Screen Center scope for assistant cards and wallpapers. Version 4.0.1 uses the same signing certificate as 3.0.0 and 4.0.0. OuterView checks GitHub for updates at startup. You decide whether to download and install them.

## Import and manage

Choose a tab, tap **Import** and select a local package in the system file picker. When installing a smart app or assistant card for the first time, you can rename it and review the permissions and capabilities detected in the package before confirming.

- **Apps · ZIP / MRC** — Tap the pencil icon under **My Apps** in OuterView to rename an app. Open it in **My App Cards** to preview it. If it’s still listed in OuterView but has disappeared from the system list, tap **Restore display**.
- **Cards · MAML ZIP** — Turn on **Show on rear display** in OuterView to enable a card. Turn it off to keep the template and edit its parameters from the card menu.
- **Wallpapers · MRC / ZIP** — Rename, apply or delete wallpapers in OuterView. For editable wallpapers, adjust options such as blinking and gyroscope sensitivity in Xiaomi’s preview, then tap **Apply**.

Only import packages from trusted sources. The installer lists detected declarations. Actual access depends on the system host’s permissions.

<details>
<summary>Smart app editing and compatibility</summary>

Version 4.0.0 adds an editor to the system details page for smart apps imported with OuterView. The package must declare supported controls, such as text fields, switches or sliders, in `var_config.xml`. The editor and **Save settings** button depend on the package and the version of Themes.

Import, system previews, wallpaper application and update checks were tested on a Xiaomi 17 Pro with the 4.0 development build. Saving smart app changes, reopening the app and checking the result on the rear display still need verification on a physical device running the release build.

| Component | Tested version |
| --- | --- |
| HyperOS / Android | `OS4.0.10.0.XBLCNXM` / Android 17 |
| Themes | `11.6.2.2` |
| Rear Screen Center | `RELEASE-1.0.2612101509` |

Compatibility on other devices and system versions depends on the host apps.

</details>

## Sample packages

| Package | Import under | Description |
| --- | --- | --- |
| [Hello Card](demo/hello-card/hello-card.zip) | Cards | Minimal MAML assistant template. [Source](demo/hello-card/) |
| [Credex account dashboard](https://github.com/Orynnx/OuterView/releases/download/v3.0.0/Credex-account-1.1.0.zip) | Apps | Check quotas and balances. Long-press to hide values. [Setup](demo/credex-account/README.md) |
| [StarNap 3D](wallpaper/Orynnx/Orynnx-StarNap-3D.mrc) | Wallpapers | Live wallpaper with adjustable position and motion tracking. [Source and settings](wallpaper/Orynnx/mgl/README.md) |

For Credex, choose an Assistant data source in its rear display settings first. Card and wallpaper packages are updated separately from the APK. Reimport a package to update it.

## Development

Start with the [tap counter](demo/tap-counter/). Package `manifest.xml` and its assets in a ZIP. Add `var_config.xml` to expose options such as editable text and switches in the system editor.

[Package format](docs/CARD_DEVELOPMENT.md) · [System editing and previews](docs/REAR_CARD_EDIT_PREVIEW.md) · [Core API](docs/DEVELOPMENT.md) · [Architecture](docs/ARCHITECTURE.md)

<details>
<summary>Build from source</summary>

Use JDK 21 or later and Android SDK 37.2.

```bash
./gradlew :core:test :app:test :app:assembleDebug
python3 demo/hello-card/build_card.py --check
node --test demo/credex-account/test.js
```

On Windows, use `.\gradlew.bat` and `py -3`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The `:app:assembleRelease` task produces an unsigned APK with R8 and resource shrinking enabled.

</details>

---

[Changelog](CHANGELOG.md) · [Version history](docs/VERSIONS.md) · [Security](SECURITY.md) · [GNU GPL v3.0](LICENSE) · [Third-party notices](LICENSES/NOTICE.md) · [License history](docs/LICENSE_TRANSITION.md)

<sub>OuterView is an independent community project. It is not affiliated with or endorsed by Xiaomi.</sub>
