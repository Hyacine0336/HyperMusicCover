# Changelog / 更新日志

## v0.9.62.1-Pearl (2026-12-26)

> **HyperOS 4 音乐锁屏模块 · 平板增强分支** | **HyperOS 4 Lock Screen Music Module · Tablet Enhanced Fork**
>
> 基于 `v0.9.62-Castorice` 的锁屏相机专项修复版本。以下为本版本更新日志（中 / EN）。

---

## 🇨🇳 更新日志（中文）

### 🐛 问题修复（Bug Fixes）

- **重写平板锁屏相机启动链路（有密码 / 无密码双通道）**：新增 `LockScreenCamera`，对齐 AOSP Android 15+ 与 HyperOS 4 锁屏相机标准流程，移除旧版易在平板端静默短路或吞错的宽泛反射调用。
  - **有密码锁屏（安全锁定态）**：优先通过 `KeyguardStateController.isMethodSecure() && !canDismissLockScreen()`（兜底 `KeyguardManager.isDeviceLocked`）精准识别安全锁定状态；构造 `INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE` 并补齐 HyperOS 必需标志（`ShowCameraWhenLocked`、`StartActivityWhenLocked`、`isSecure`、`camera_launch_source`）与解析后的显式组件名，优先经 `ActivityTaskManager.startActivityAsUser` + `ActivityOptions`（允许后台启动、禁用画中画、无缝旋转）直接覆盖锁屏启动；多相机无默认时自动转交 `ActivityStarter` 先解锁再选择。
  - **无密码 / 已信任免密锁屏**：改走 `INTENT_ACTION_STILL_IMAGE_CAMERA` 并优先通过 `ActivityStarter.startActivity(intent, false)`（兼容 `postStartActivityDismissingKeyguard` 与 `IWindowManager.dismissKeyguard` 兜底）解除锁屏后拉起普通相机，解决此前相机被锁屏窗口遮挡在后台无法显现的问题。
  - 新增 600ms 连点防抖、运行时动态拼接宿主类名（避免 R8 混淆失效），并在 `op corners` 探针中补充 `starter` / `ksc` / `atm` 依赖诊断输出与配套 JVM 单元测试（`LockScreenCameraTest`）。

### 🔧 构建与发布（Build & Release）

- `release.yml` 支持四段式热修版本标签（`vMAJOR.MINOR.PATCH.HOTFIX[-NAME]`）并自动递增 `versionCode`。

---

## 🇺🇸 Changelog (English)

### 🐛 Bug Fixes

- **Rewrote Tablet Lock-Screen Camera Launch Flow (Secure / Insecure Dual Path)**: Added `LockScreenCamera` aligned with AOSP Android 15+ and HyperOS 4 lock-screen camera flows, replacing the old broad reflection calls that could silently no-op or swallow failures on tablets.
  - **Secure Lock Screen**: Detects secure locked state via `KeyguardStateController.isMethodSecure() && !canDismissLockScreen()` (falling back to `KeyguardManager.isDeviceLocked`), builds `INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE` with HyperOS extras (`ShowCameraWhenLocked`, `StartActivityWhenLocked`, `isSecure`, `camera_launch_source`) and an explicit resolved component, and launches over the keyguard via `ActivityTaskManager.startActivityAsUser` + `ActivityOptions` (BAL allowed, no PiP, seamless rotation). When multiple cameras resolve to a chooser, hands off to `ActivityStarter` so the user unlocks first.
  - **Insecure / Trust-Dismissible Lock Screen**: Uses `INTENT_ACTION_STILL_IMAGE_CAMERA` and launches through `ActivityStarter.startActivity(intent, false)` (with `postStartActivityDismissingKeyguard` and `IWindowManager.dismissKeyguard` fallbacks) to dismiss the keyguard instead of leaving the camera hidden behind it.
  - Added 600ms tap debounce, runtime-assembled host class names for R8 safety, `starter` / `ksc` / `atm` diagnostics in `op corners`, and JVM unit tests (`LockScreenCameraTest`).

### 🔧 Build & Release

- Updated `release.yml` to accept 4-segment hotfix tags (`vMAJOR.MINOR.PATCH.HOTFIX[-NAME]`) and increment `versionCode` automatically.

---

## v0.9.62-Castorice (2026-12-26)

> **HyperOS 4 音乐锁屏模块 · 平板增强分支** | **HyperOS 4 Lock Screen Music Module · Tablet Enhanced Fork**
>
> 基于上游 [zyl6932/HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) `v0.9.62` 并整合平板横屏分栏分支构建。以下为本版本汇总的完整更新日志（中 / EN）。

---

## 🇨🇳 更新日志（中文）

### ✨ 新增功能（New Features）

- **平板端锁屏超级岛（横竖屏通用）**
  - 解除手机原生底部快捷按钮依赖，在平板上通过 `KeyguardBottomAreaInjector.updateIcons` 以无原生快捷按钮模式挂载，完整支持横屏与竖屏锁屏超级岛。
  - 竖屏及横屏未分栏（未播放音乐）时，锁屏岛自动在屏幕底部水平居中显示；横屏分栏（播放音乐）时，居中于时钟/通知半屏底部并与三指切边平滑联动。
- **平板锁屏角落快捷按钮（相机 / 手电筒）**
  - 在屏幕左下角与右下角提供独立圆形玻璃圆盘快捷按钮，分别可配置为「无 / 相机 / 手电筒」，采用重绘矢量图标（支持真实镂空与玻璃折射）。
  - 严格限制仅在平板锁屏界面显示与响应：解锁、息屏/AOD、下拉通知中心/控制中心、密码盘、锁屏编辑及安全相机遮挡锁屏时自动隐藏并停止轮询。
- **锁屏岛与角落按钮 1:1 实时同步动画**
  - 媒体卡片收起为锁屏岛时，主岛直接向屏幕底部居中（`0.5W`）形变，两个角落按钮与底栏岛通过连续 `splitProgress` 插值（`0f` 全屏底角 ↔ `1f` 分栏半屏）逐帧 1:1 同步滑动，完整支持点击触发与跟手拖拽双向联动。
- **官方 Miuix `0.9.5-rc06` 平板自适应设置界面**
  - 全面对齐上游 `compose-miuix-ui/miuix` `0.9.5-rc06` 规范，宽屏设备在 OS4 模式下采用官方可展开液态玻璃悬浮侧栏 `GlassNavigationRail`（收起后平滑变形为顶部居中玻璃胶囊），OS3 模式下采用官方 `NavigationRail`。
  - 统一采用单个 `NavDisplay`，完整保留原生页面过渡动画与互动式侧滑返回；侧栏跳转采用 `InstantNavTransition` 避免双重滑入滑出。
- **手机与折叠屏端自动隐藏平板专属选项**
  - 新增方向无关的物理屏幕判定（`PadLayout.isTabletScreen` / `DeviceUtils.isTabletDevice`），结合铰链传感器特征自动排除折叠屏；手机与折叠屏端自动隐藏「平板」设置标签页，保持上游体验不变。

### ⚡ 优化与改进（Improvements）

- **平板宽屏布局与滚动体验**
  - 移植上游 `AppPageInsets`、`TopLayer`/`TopLayerHost`、`AdaptiveUtils`、`keepConstraintsWhile` 与 `springAnimateToPage` 规范，统一全应用状态栏/导航栏/挖孔安全区与侧栏动态避让。
  - 为各设置页与关于/许可证页补齐官方 `VerticalScrollBar` 与 `isContentScrolled` 联动；宽屏下消除 `MainScreen` 冗余三层 `layerBackdrop` 录制。
  - 限制平板端锁屏岛「自适应宽度」上限，防止主胶囊被拉成整屏长条；新增侧栏短标签 `通控中心`（移除冗长的「（实验性功能）」后缀避免省略号截断）。
- **HyperLight 柔光玻璃统一桥接**
  - 升级 `HyperLightBridge` 为按宿主去重的多监听回调表，支持锁屏超级岛与角落快捷按钮共享同一柔光玻璃客户端且互不覆盖；未开启锁屏岛时角落按钮亦可独立渲染柔光玻璃。
- **歌词源精简**
  - 歌词源精简为 `SuperLyric > Lyricon > session`，移除本地文件与全部在线取词通道及冗余开关。

### 🐛 问题修复（Bug Fixes）

- **修复系统软重启后 SystemUI 反复崩溃循环**：为挂载到 `keyguard_root_view`（`ConstraintLayout`）的 `CornerShortcuts` 覆盖层分配唯一 `View.generateViewId()`，避免 `ConstraintSet.clone()` 抛出异常；同时对 Hook、附着、预绘制与 `HyperLightBridge` 链路补充独立异常隔离。
- **修复平板角落按钮全时段仅点击才出现（且仅显示一侧）**：修复 `Disc` 与内部材质视图尺寸未就绪（`0×0`）时提前绑定材质的问题，补充 `clipToOutline`、`onSizeChanged`/`onLayout` 延迟渲染、`GlyphView` 尺寸刷新以及 `IslandMaterial` / AOD 恢复通知。
- **修复平板角落按钮点击无响应与相机/手电筒触发异常**：
  - 将角落按钮触控路由提升至 `NotificationShadeWindowView.dispatchTouchEvent`（`LockTaps.java`），解决点击被锁屏上层拦截的问题，且快速连按不会误触双击息屏；修复本地按压缩放与 `MiniSqueeze` 冲突。
  - 相机启动收紧反射匹配规则（仅匹配 `void` 启动方法，排除查询/回调误命中），按 `mCameraGestureHelper` → `KeyguardBottomAreaInjector` → `mKeyguardBottomAreaView` → `NotificationPanelViewController` 优先级调用，并保留安全/普通相机 `Intent`（`startActivityAsUser(CURRENT)`）兜底。
  - 手电筒改为放置时预注册 `CameraManager.TorchCallback` 并优先匹配后置闪光灯，解决首次点击延迟及与控制中心状态不同步的问题。
- **修复分栏动画交接与布局细节**：
  - 修复 `CornerShortcuts.rebuild()` 在实时形变交接时可能停留在中间位置的问题，并在 `ClockCollapse.EXIT` 中补齐全宽状态守卫。
  - 修复横屏分栏时歌词半屏底边误受时钟半屏锁屏岛高度影响的问题；修复 `pageContentWindowInsets` 使用 `.add()` 导致安全区重复累加、关于/许可证页双倍挖孔边距及 RTL 方向错误；将主页重启下拉菜单提升至 `TopLayer` 避免被悬浮侧栏遮挡。

### 📌 兼容性与说明（Compatibility & Notes）

- **系统要求**：仅支持 **HyperOS 4**（Android 15+ / `libxposed` API 102），HyperOS 3 及其他 ROM 未适配。
- **推荐作用域**：`com.android.systemui`、`com.miui.miwallpaper`、`com.miui.aod`（按需勾选音乐/导航/负一屏等应用）。
- **升级提示**：更新安装包后请在 LSPosed 管理器中确认模块已启用，并重启系统界面（SystemUI）使锁屏改动生效。

---

## 🇺🇸 Changelog (English)

### ✨ New Features

- **Lock Screen Super Island for Tablets (Portrait & Landscape)**
  - Removed dependency on phone-only bottom shortcut views by mounting through `KeyguardBottomAreaInjector.updateIcons` in shortcut-less mode on tablets while keeping phone behavior untouched.
  - Centers the island at the bottom of the screen in portrait and non-split landscape (idle), and aligns it within the clock/notification half in split landscape with synchronized three-finger side-swap motion.
- **Tablet Lock Screen Corner Shortcuts (Camera / Torch)**
  - Added independent circular glass shortcut discs at the bottom-left and bottom-right corners (configurable as None / Camera / Torch) with custom vector glyphs rendered over glass.
  - Strictly gated to active tablet lock screen only: automatically hides and stops polling when unlocked, during AOD/screen-off, shade/control center expansion, bouncer, lock screen editor, or occluded activities.
- **1:1 Synchronized Island & Corner Button Morph Animation**
  - When collapsing the media card into the lock screen island, the island travels directly to bottom-center (`0.5W`) while both corner buttons glide continuously via `splitProgress` (`0f` full-screen corners ↔ `1f` split clock half) in 1:1 frame lockstep with `MiniCardMorph` and `ClockCollapse`, supporting both tap transitions and interactive finger drags.
- **Official Miuix `0.9.5-rc06` Adaptive Tablet Settings Shell**
  - Fully aligned with upstream `compose-miuix-ui/miuix` `0.9.5-rc06` architecture: OS4 wide-screen uses the official expandable `GlassNavigationRail` (morphing smoothly into a top-centered floating glass capsule when collapsed), and OS3 wide-screen uses the official `NavigationRail`.
  - Unified under a single `NavDisplay` with native Miuix page transitions, interactive swipe-back, and `InstantNavTransition` for clean sidebar switching.
- **Automatic Tablet Option Hiding on Phones & Foldables**
  - Added orientation-independent tablet screen detection (`PadLayout.isTabletScreen` / `DeviceUtils.isTabletDevice`) that excludes hinge foldables via `FEATURE_SENSOR_HINGE_ANGLE` and hides the Pad settings tab on phones and foldables.

### ⚡ Improvements

- **Upstream Miuix Layout, Insets & Scrolling Parity**
  - Ported upstream `AppPageInsets`, `TopLayer`/`TopLayerHost`, `AdaptiveUtils`, `keepConstraintsWhile`, and `springAnimateToPage` contracts for unified system-bar/cutout/sidebar inset handling.
  - Added `VerticalScrollBar` and `isContentScrolled` coordination across `PageScaffold`, `AboutPage`, and `LicensePage`; eliminated redundant nested `layerBackdrop` recording on wide screens.
  - Capped tablet adaptive pill width so the island does not over-stretch on wide displays; added a concise sidebar label (`Control centre` / `通控中心`) without the experimental suffix to prevent ellipsis truncation.
- **Unified HyperLight Soft-Glass Bridge**
  - Refactored `HyperLightBridge` to an owner-keyed listener map so the lock screen island and corner shortcuts safely share the soft-glass client without overwriting callbacks, and corner buttons can use HyperLight independently even when the island is disabled.
- **Streamlined Lyric Sources**
  - Simplified lyric providers to `SuperLyric > Lyricon > session`, removing local file and online lyric fetchers along with unused settings.

### 🐛 Bug Fixes

- **Fixed SystemUI Soft-Reboot Crash Loop**: Assigned a unique `View.generateViewId()` to the `CornerShortcuts` overlay mounted inside `keyguard_root_view` (`ConstraintLayout`) to prevent `ConstraintSet.clone()` failures, and isolated exceptions across hook, attach, pre-draw, and HyperLight paths.
- **Fixed Tablet Corner Buttons Only Appearing on Tap (One Side at a Time)**: Deferred `Disc` material dressing until both the disc and its child `MaterialElement` have non-zero layout bounds (`onSizeChanged`/`onLayout`), enabled `clipToOutline`, invalidated `GlyphView` on resize, and wired `IslandMaterial` & AOD dim restoration callbacks.
- **Fixed Tablet Corner Button Touch Delivery & Camera/Torch Actions**:
  - Routed corner button taps directly through `NotificationShadeWindowView.dispatchTouchEvent` (`LockTaps.java`) so touches are no longer swallowed above `keyguard_root_view` and rapid taps do not trigger double-tap-to-sleep; prevented local press scale from colliding with `MiniSqueeze`.
  - Tightened camera reflection matching to `void` launcher methods only (prioritizing `mCameraGestureHelper` → `KeyguardBottomAreaInjector` → `mKeyguardBottomAreaView` → `NotificationPanelViewController`) with secure/standard camera `Intent` fallback via `startActivityAsUser(CURRENT)`.
  - Eagerly registered `CameraManager.TorchCallback` on placement (preferring rear flash) to eliminate first-tap delay and keep state synced with Control Center.
- **Fixed Morph Handoff, Insets & Layering Bugs**:
  - Fixed `CornerShortcuts.rebuild()` stalling mid-transition after live morph handoffs and added full-width guards during `ClockCollapse.EXIT`.
  - Fixed split-landscape `lyricHalfFloorOnScreen` clipping; switched `pageContentWindowInsets` from `.add()` to `.union()`; removed duplicate cutout padding and hardcoded LTR offsets in `AboutPage`/`LicensePage`; lifted `HomePage`'s glass restart dropdown into `TopLayer` above `GlassNavigationRail`.

### 📌 Compatibility & Notes

- **Requirement**: **HyperOS 4** only (Android 15+ / `libxposed` API 102). HyperOS 3 and other ROMs are not supported.
- **Recommended Scope**: `com.android.systemui`, `com.miui.miwallpaper`, `com.miui.aod` (plus music/navigation/assistant apps as needed).
- **Upgrade Note**: After installing, verify the module is enabled in LSPosed Manager and restart SystemUI for lock screen changes to take effect.
