<div align="center">

# HyperMusicCover

<img src="./screenshot/logo.png" width="120px" />

### "一个 HyperOS 4 音乐锁屏模块"

[![Android](https://img.shields.io/badge/Android-17-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![License](https://img.shields.io/badge/License-AGPL--3.0-orange)](./LICENSE)
[![Downloads](https://img.shields.io/github/downloads/Hyacine0336/HyperMusicCover/total?label=Downloads&logo=github&logoColor=green&cacheSeconds=3600)](https://github.com/Hyacine0336/HyperMusicCover/releases)
[![Stars](https://img.shields.io/github/stars/Hyacine0336/HyperMusicCover?label=Stars&logo=github&logoColor=yellow&cacheSeconds=3600)](https://github.com/Hyacine0336/HyperMusicCover/stargazers)

</div>

---

## 简介

HyperMusicCover 是一个**澎湃 OS 4（HyperOS 4）** 的音乐锁屏模块，尝试把系统锁屏变成沉浸式的音乐播放页面，同时把通知、音乐和导航统一收进锁屏超级岛。


- **封面即壁纸**：全屏专辑封面替换锁屏壁纸纹理，媒体卡和通知卡的模糊、时钟的玻璃折射都采样同一张图
- **时钟让位**：跟随媒体卡片收缩，液态玻璃连续过渡成实心，颜色跟着封面走
- **锁屏歌词**：逐字动画、翻译、罗马音，支持对齐和 HDR 高光
- **锁屏超级岛**：音乐、通知、导航，一个岛装下

> 非官方应用，与小米、Apple 均无关联。本模块不提供、不内置任何音乐或歌词内容，播放与取词均来自你设备上已有的应用和服务。

## 本分支

这是 [zyl6932/HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) 的一个 fork，合并了 [XGMRXXC/HyperMusicCover](https://github.com/XGMRXXC/HyperMusicCover) 的 Pad 横屏分支，并在其之上做了下列改动：

- **平板横屏锁屏角落快捷按钮**：左下角与右下角各一块圆形玻璃圆盘，可设为相机或手电筒。锁屏播放音乐时跟随分栏，位于时钟/通知半屏的左右下角；下拉通知中心或控制中心时回到整屏的左右下角。
- **歌词源精简为 SuperLyric > Lyricon > session**：移除了歌词文件通道与全部在线通道（网易云 / QQ / 酷我 / 网页 / TTML），「在线歌词补充」开关随之移除。
- **HyperLight SFG API 只使用柔光玻璃模式**，并修正了受管视图、息屏逐帧混色与观察者注销。
- **移除「Pad 横屏适配」开关**：平板横屏分栏改为按屏幕尺寸自动判定，折叠屏沿用上游行为。

下载见 [Releases](https://github.com/Hyacine0336/HyperMusicCover/releases)，版本号与上游保持同一线。

## 功能概览

- **三种封面形态**：全屏封面、方形卡片、保留壁纸（只推时钟与歌词）
- **动态封面**：支持 Apple Music 的动态专辑封面，以及视频壁纸
- **锁屏歌词**：逐字扫光、翻译、罗马音、左中右对齐、HDR 高光、播放时常亮
- **媒体卡片**：点击歌名暂停、方形卡片、滑动淡出，以及原生媒体卡与迷你播放器之间的形变
- **锁屏超级岛**：并排 / 堆叠两种排列，普通通知按应用合并，支持高德导航、公交地铁逐站提醒和 AOD 显示
- **通知与指纹**：隐藏锁屏指纹图案与动画、通知避让、通知下沉
- **平板横屏**：歌词与时钟/通知各占半屏的分栏布局、三指左右滑动互换半屏及其联动动画、锁屏角落快捷按钮

> 功能仍在持续调整中，实际可用功能会随版本产生变化。

## 兼容性与已知问题

- **仅支持 HyperOS 4**。HyperOS 3 及其他 ROM 未适配
- 平板横屏相关功能（分栏、角落快捷按钮、三指切边）**仅在平板横屏生效**，手机端不受影响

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
- [Lewewe/HyperMusicCover-Enhanced](https://github.com/Lewewe/HyperMusicCover-Enhanced) — 参考了其实现，未移植代码
- [KiminonawaResa/HyperLight](https://github.com/KiminonawaResa/HyperLight) — SFG / 柔光玻璃 API 的接入依据
- Pad Link（`com.padlockshortcuts`）— 平板角落快捷按钮的思路参考；图标已改为照手机锁屏重画，不再取其矢量路径

---

<p align="center">Made with LSPosed & Jetpack Compose · HyperMusicCover</p>
