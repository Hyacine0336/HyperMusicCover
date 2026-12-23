<div align="center">

# HyperMusicCover

<img src="./screenshot/logo.png" width="120px" />

### "一个 HyperOS 4 音乐锁屏模块（平板增强分支）"

[![Android](https://img.shields.io/badge/Android-17-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![License](https://img.shields.io/badge/License-AGPL--3.0-orange)](./LICENSE)
[![Downloads](https://img.shields.io/github/downloads/Hyacine0336/HyperMusicCover/total?label=Downloads&logo=github&logoColor=green&cacheSeconds=3600)](https://github.com/Hyacine0336/HyperMusicCover/releases)
[![Stars](https://img.shields.io/github/stars/Hyacine0336/HyperMusicCover?label=Stars&logo=github&logoColor=yellow&cacheSeconds=3600)](https://github.com/Hyacine0336/HyperMusicCover/stargazers)

</div>

---

## 简介

HyperMusicCover 是一个**澎湃 OS 4（HyperOS 4）** 的音乐锁屏模块（LSPosed / libxposed API 102），尝试把系统锁屏变成沉浸式的音乐播放页面，同时把通知、音乐和导航统一收进锁屏超级岛。

- **封面即壁纸**：全屏专辑封面替换锁屏壁纸纹理，媒体卡和通知卡的模糊、时钟的玻璃折射都采样同一张图
- **时钟让位**：跟随媒体卡片收缩，液态玻璃连续过渡成实心，颜色跟着封面走
- **锁屏歌词**：逐字动画、翻译、罗马音，支持对齐和 HDR 高光
- **锁屏超级岛**：音乐、通知、导航，一个岛装下（本分支已补齐平板横竖屏适配）

> 非官方应用，与小米、Apple 均无关联。本模块不提供、不内置任何音乐或歌词内容，播放与取词均来自你设备上已有的应用和服务。

## 本分支改动

这是 [zyl6932/HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) 的个人维护分支，合并了 [XGMRXXC/HyperMusicCover](https://github.com/XGMRXXC/HyperMusicCover) 的平板横屏分栏分支，并在其之上完成了以下改动：

### 1. 平板端锁屏超级岛（横竖屏通用）
- **解除手机原生快捷按钮依赖**：在平板上通过 `KeyguardBottomAreaInjector.updateIcons` 挂载无原生快捷按钮模式（`mKeyguardBottomAreaView`），手机端原有挂载与交互路径保持不变。
- **横竖屏与分栏自适应**：
  - 平板**竖屏**以及**横屏未分栏（未播放音乐）**时，锁屏岛在屏幕底部水平居中显示，并与角落快捷按钮保持同一垂直基线（适配底部导航栏/手势条安全区）。
  - 平板**横屏分栏（播放音乐）**时，锁屏岛自动居中在时钟/通知半屏底部，并避让两侧角落快捷按钮；三指左右滑动互换半屏时，锁屏岛与时钟、通知、角落按钮同步跟手平移。
- **细节与布局修复**：
  - 限制平板上的「自适应宽度」上限，防止主胶囊在宽屏上被拉伸成整屏长条。
  - 修复横屏分栏时 `lyricHalfFloorOnScreen` 将时钟半屏的锁屏岛/通知高度误当成歌词半屏底边而裁剪歌词与方形封面的问题。
  - 通知栈测量时保留已收进岛中的不可见 `MediaHeader`，消除展开媒体卡形变动画时的首帧横跳。
  - 平板端跳过 `ShortcutDiscs` 重复绘制双层玻璃圆盘，改为将角落快捷按钮的圆盘区域与点击透传给触摸判断与挤压动效（`MiniSqueeze`）。

### 2. 平板锁屏角落快捷按钮（横竖屏通用 · 仅锁屏生效）
- **独立玻璃圆盘**：左下与右下各一块圆形玻璃圆盘，可分别设为无 / 相机 / 手电筒，使用照手机锁屏重画的矢量图标（绘制于玻璃之上并缓存 `Path`）。
- **仅在平板锁屏显示与响应**：挂入 `keyguard_root_view`（位于通知中心、控制中心和密码盘之下），并接入严格门控（展示与点击双重校验）。解锁、息屏/AOD、下拉通知中心或控制中心、打开密码盘、进入锁屏编辑，以及安全相机遮挡锁屏时自动隐藏并停止轮询。
- **横竖屏与安全区适配**：去除仅横屏限制，竖屏位于整屏底角，横屏分栏时跟手跟随至时钟/通知半屏底角，并适配底部导航栏/手势条安全区。
- **相机与手电筒修复**：
  - **相机**：优先探测并调用 SystemUI 锁屏相机启动方法（`NotificationPanelViewController` / `mCameraGestureHelper` / `KeyguardBottomAreaInjector` / `mKeyguardBottomAreaView`），兜底改用 `INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE`（锁屏有密码时）/ `INTENT_ACTION_STILL_IMAGE_CAMERA` 并通过 `Context.startActivityAsUser(..., UserHandle.CURRENT)` 拉起。
  - **手电筒**：改用 `CameraManager.TorchCallback` 同步系统真实开关状态（优先匹配后置闪光灯），解决从控制中心开关手电筒后状态不同步的问题。
- **开关解耦与热重载**：角落快捷按钮开关不再依赖封面模式总开关，并已接入 `SystemUiRetire` 热重载清理。

### 3. 手机与折叠屏端自动隐藏平板选项
- 新增方向无关的平板屏幕判定 `PadLayout.isTabletScreen` 与 `DeviceUtils.isTabletDevice`：结合硬件铰链特征（`FEATURE_SENSOR_HINGE_ANGLE`）排除折叠屏，并通过 `WindowManager.maximumWindowMetrics` 读取完整物理屏尺寸（不受小窗/分屏影响）。
- 手机与折叠屏上自动隐藏设置页的「平板」标签页；移除手动「Pad 横屏适配」开关，横屏分栏按平板尺寸与宽高比自动判定，折叠屏保持上游行为。

### 4. HyperLight 柔光玻璃统一桥接
- HyperLight SFG API 仅使用柔光玻璃模式，并将 `HyperLightBridge` 改为按宿主去重的多监听回调表（`LinkedHashMap`），支持锁屏超级岛与角落快捷按钮共享同一客户端且互不覆盖回调。
- 修正受管视图、息屏逐帧混色与观察者注销，并允许在未开启锁屏岛时角落按钮独立使用 HyperLight 柔光玻璃。

### 5. 歌词源精简
- 歌词源精简为 **`SuperLyric > Lyricon > session`**。
- 移除了歌词文件通道、全部在线取词通道（网易云 / QQ / 酷我 / 网页 / TTML）以及对应的「在线歌词补充」开关与诊断项。

下载见 [Releases](https://github.com/Hyacine0336/HyperMusicCover/releases)，版本号与上游保持同一线。

## 功能概览

- **三种封面形态**：全屏封面、方形卡片、保留壁纸（只推时钟与歌词）
- **动态封面**：支持 Apple Music 的动态专辑封面，以及视频壁纸
- **锁屏歌词**：逐字扫光、翻译、罗马音、左中右对齐、HDR 高光、播放时常亮
- **媒体卡片**：点击歌名暂停、方形卡片、滑动淡出，以及原生媒体卡与迷你播放器之间的形变
- **锁屏超级岛**：并排 / 堆叠两种排列，普通通知按应用合并，支持高德导航、公交地铁逐站提醒和 AOD 显示
- **通知与指纹**：隐藏锁屏指纹图案与动画、通知避让、通知下沉
- **平板适配**：
  - 平板横屏分栏（歌词与时钟/通知各占半屏）及三指左右滑动互换半屏联动动画；
  - 平板横竖屏通用的锁屏超级岛与角落快捷按钮（相机 / 手电筒）。

> 功能仍在持续调整中，实际可用功能会随版本产生变化。

## 兼容性与已知问题

- **仅支持 HyperOS 4**。HyperOS 3 及其他 ROM 未适配。
- 平板**横屏分栏**与**三指切边**仅在平板横屏生效；平板**锁屏超级岛**与**角落快捷按钮**在平板横屏与竖屏均生效。
- 手机端与折叠屏不受影响，设置界面会自动隐藏平板专属选项。

<h2 align="center">软件界面预览</h2>

<p align="center"><em>截图取自 HyperOS 4 实机，不同机型、主题和壁纸下效果可能不同。</em></p>

<h3 align="center">锁屏封面</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="screenshot/cover-full.png"><img src="screenshot/cover-full.png" width="200px" alt="全屏封面"></a><br><sub><span style="color:#8a8a8a">全屏封面</span></sub></td>
    <td align="center"><a href="screenshot/cover-card.png"><img src="screenshot/cover-card.png" width="200px" alt="方形封面"></a><br><sub><span style="color:#8a8a8a">方形封面</span></sub></td>
    <td align="center"><a href="screenshot/cover-video.gif"><img src="screenshot/cover-video.gif" width="200px" alt="视频封面"></a><br><sub><span style="color:#8a8a8a">视频封面</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">时钟与歌词</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="screenshot/lyrics-aod.gif"><img src="screenshot/lyrics-aod.gif" width="200px" alt="AOD 歌词"></a><br><sub><span style="color:#8a8a8a">AOD 歌词</span></sub></td>
    <td align="center"><a href="screenshot/lyrics-word.gif"><img src="screenshot/lyrics-word.gif" width="200px" alt="逐字歌词"></a><br><sub><span style="color:#8a8a8a">逐字歌词</span></sub></td>
    <td align="center"><a href="screenshot/lyrics-cover-switch.gif"><img src="screenshot/lyrics-cover-switch.gif" width="200px" alt="歌词与封面的切换动画"></a><br><sub><span style="color:#8a8a8a">歌词与封面的切换动画</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">锁屏超级岛</h3>

<div align="center">
<table>
  <tr>
    <td align="center" width="25%"><a href="screenshot/island-row.gif"><img src="screenshot/island-row.gif" width="180px" alt="并排"></a><br><sub><span style="color:#8a8a8a">并排</span></sub></td>
    <td align="center" width="25%"><a href="screenshot/island-stack.gif"><img src="screenshot/island-stack.gif" width="180px" alt="堆叠"></a><br><sub><span style="color:#8a8a8a">堆叠</span></sub></td>
    <td align="center" width="25%"><a href="screenshot/island-media.gif"><img src="screenshot/island-media.gif" width="180px" alt="音乐岛"></a><br><sub><span style="color:#8a8a8a">音乐岛</span></sub></td>
    <td align="center" width="25%"><a href="screenshot/island-nav.png"><img src="screenshot/island-nav.png" width="180px" alt="导航岛"></a><br><sub><span style="color:#8a8a8a">导航岛</span></sub></td>
  </tr>
</table>
</div>

## 免责声明

本模块仅供学习、研究与个人使用。使用本模块即表示你理解并接受：

- 模块会修改系统界面进程的行为，可能导致锁屏显示异常、耗电增加或系统不稳定，请自行承担风险
- 请遵守你所在地区的法律法规，以及所使用音乐服务与内容平台的服务条款和版权规定
- 本项目不提供任何音乐、歌词或视频资源，也不对第三方来源的可用性、准确性负责
- 因使用本模块造成的设备故障、数据丢失问题，作者不承担责任
- 如你认为本项目侵犯了你的权益或违反许可证，请通过 [Issues](https://github.com/Hyacine0336/HyperMusicCover/issues) 联系

## 许可证与第三方声明

本项目的自有代码以 **GNU Affero General Public License v3.0（AGPL-3.0）** 发布，全文见 [LICENSE](./LICENSE)。

- 基于或改编自第三方项目的文件，仍保留其原有许可证，具体范围见 [NOTICE](./NOTICE)
- 第三方组件包括 GPL-3.0（KernelSU、HyperLyrics Enhanced 部分文件）、Apache-2.0（HyperNavBar、miuix、AndroidLiquidGlass、HyperChanger、HyperLyrics Enhanced 部分文件）以及作为依赖使用的 accompanist-lyrics-core
- 按 AGPL-3.0 的要求，分发本模块或其修改版时，必须同时提供完整的对应源代码
- 应用内「关于 → 第三方许可证」列出了随包使用的全部开源项目与许可证文本

## 开源致谢

这个模块是站在下面这些项目的肩膀上做出来的。完整名单见应用内「关于 → 致谢」。

- [HyperNavBar](https://github.com/HyperNavBar/HyperNavBar) — 界面骨架、主题
- [miuix](https://github.com/compose-miuix-ui/miuix) — 设置界面使用的全部 Compose 组件与动效参数
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) — 液态玻璃组件库
- [HyperChanger](https://github.com/ColdP/HyperChanger) — 景深限制解除、锁屏搭配数量上限与时钟冒号
- [HyperLyrics Enhanced](https://github.com/juren233/HyperLyrics-Enhanced) — Lyricon 订阅键冲突的排查参考；原先的 QQ 音乐取词与解密、TTML Hub 目录、歌曲匹配规则已在本分支移除
- [accompanist-lyrics-core](https://github.com/6xingyv/accompanist-lyrics-core) — TTML、LRC、YRC、KRC 解析
- [InstallerX Revived](https://github.com/wxxsfxyzm/InstallerX-Revived) — 更新交给系统安装器、隐藏图标与拨号密令的做法
- [ColorOS Live Lyrics Bridge](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge) — 动态封面的思路：从 Apple Music 页面取视频并在锁屏播放
- [AMLL](https://github.com/amll-dev/applemusic-like-lyrics) / [amll-ttml-db](https://github.com/amll-dev/amll-ttml-db) — 歌词动画手感与逐字歌词数据
- [AutoPickupIsland](https://github.com/Maga-King/AutoPickupIsland) — 取餐码的整套做法：ColorOS PCR 插件、云端品牌规则与卡片素材

### 本分支开发中用到的项目

- [zyl6932/HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) — 上游，本分支的基础
- [XGMRXXC/HyperMusicCover](https://github.com/XGMRXXC/HyperMusicCover) — Pad 横屏分支，已合并
- [KiminonawaResa/HyperLight](https://github.com/KiminonawaResa/HyperLight) — SFG / 柔光玻璃 API 的接入依据

---

<p align="center">Made with LSPosed & Jetpack Compose · HyperMusicCover</p>
