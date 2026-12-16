<div align="center">
  <img src="assets/icon.jpg" width="180" alt="PlasticFrame 可塑帧 图标" />

  # PlasticFrame | 可塑帧

  **相册整理工具 / Local-first Photo &amp; Video Organizer**

  *可塑性 + 每一帧回忆 —— 把回忆，塑成你想要的样子。*

  [![CI/CD](https://github.com/xyblue135/PlasticFrame/actions/workflows/ci.yml/badge.svg)](https://github.com/xyblue135/PlasticFrame/actions/workflows/ci.yml)
</div>

---

### 📥 [点击下载最新 APK (Download Latest APK)](../../releases/latest)

> 当前版本：**v1.1.4**（整理记录即时落盘、重启后已处理照片排到未处理之后；备份条目新增头尾 64KB 内容指纹 `print`，改名/换位置也能还原对上；移除冗余 `status`/`durationMs`；删除时显示「正在存入回收站 x / N」进度遮罩；相似页条件栏自动换行；仓库按平台整理为 `android/` 与 `windows/`；GitHub CI/CD 构建 Android APK 与 Windows 绿色便携包）
>
> Windows 电脑版：GitHub Release 提供免安装绿色便携包 `PlasticFrame-1.1.4-windows-x64.zip`（解压后运行 `PlasticFrame.exe`，无需安装）

---

## 名字的由来 (Why PlasticFrame)

**Plastic** 是可塑性。一张照片的去留，不该被一次匆忙的决定钉死；每一张都可以被重新翻看、重新评价、重新归类。
**Frame** 是画面，也是帧。它和照片、视频紧紧绑在一起——照片是定格的帧，视频是流动的帧。

**PlasticFrame（可塑帧）** 留给每一帧回忆一点「可塑性」：把整理相册，变回一件轻松、顺手、甚至有点上瘾的小事。

---

## 软件简介 (Introduction)

相册里的照片和视频越攒越多，想整理却无从下手？每次打开系统相册，看到密密麻麻的缩略图就感到焦虑？

**PlasticFrame（可塑帧）** 正是为解决这个问题而生。它采用卡片式交互设计，把整理照片变得像刷短视频一样简单：左右滑动保留、下滑也算保留、上滑放进待删除——所有操作单手就能完成，碎片时间就能顺手整理一批。

它也是一款 **100% 本地处理** 的影像整理软件：没有广告、没有账号、不联网、不上传任何数据。你的回忆只留在你自己的设备里，代码公开透明，欢迎个人学习与研究。

开发 PlasticFrame 的初衷很简单：给每一帧回忆一次被重新安放的机会。

---

## 截图 (Screenshots)

> 截图里的照片是程序生成的示例插画，不来自真实相册。

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01-roam.jpg" width="230" alt="卡片式漫游整理" /><br/><sub><b>漫游整理</b><br/>类型 / 月份 / 相册复合筛选，<br/>左右滑、下滑保留，上滑待删除</sub></td>
    <td align="center"><img src="docs/screenshots/02-compress.jpg" width="230" alt="压缩腾空间" /><br/><sub><b>压缩腾空间</b><br/>最多选 9 张生成小副本，<br/>原件不覆盖不删除</sub></td>
    <td align="center"><img src="docs/screenshots/03-export.jpg" width="230" alt="导出备份" /><br/><sub><b>导出备份</b><br/>完整备份（含照片）或<br/>只导出整理记录（仅元数据）</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/04-restore.jpg" width="230" alt="从备份还原" /><br/><sub><b>从备份还原</b><br/>先预览匹配数量与记录，<br/>再选合并或替换</sub></td>
    <td align="center"><img src="docs/screenshots/05-me.jpg" width="230" alt="我的" /><br/><sub><b>我的</b><br/>整理统计、回收站与<br/>外观 / 手势灵敏度设置</sub></td>
  </tr>
</table>

---

## 功能介绍 (Features)

- **卡片式整理**：Tinder 风格的卡片交互，左右滑、下滑 = 保留，上滑 = 待删除，单手即可操作
- **隐私遮挡**：每次打开应用，漫游页第一张先显示遮挡提示（不渲染照片），轻点一下解除，避免误把隐私照片展示给旁边的人
- **复合筛选面板**：点「可塑帧」标题旁的「范围」按钮，可同时勾选 图片 / 视频（默认全选）、月份（全部月份，可逐月勾选或用起止月份选一段 / 全选 / 全不选）、相册（全部相册，逐相册勾选），面板底部实时显示符合条件的张数，支持重置
- **漫游顺序**：默认按拍摄时间倒序（最新在前），可随时切换 倒序 / 随机 / 正序，已看过的在随机模式下排在后面
- **待办清单**：只有「待删除」和「已完成」两个列表，最近操作的排最前；已完成还能改回待删除
- **安全回收站**：删除前先把原文件完整复制进应用内回收站并校验大小，系统删除后仍可恢复到原目录、原文件名、原拍摄时间
- **相似图分组**：本地 dHash 感知哈希（9×8 灰度 → 64 位指纹，按汉明距离分组）把连拍和相似照片放在一起，批量决定去留；每组可一键「全选本组 / 取消本组」或「全部删除」整组，底部支持全选 / 全不选；页面内有「怎么比较的？」说明技术与优缺点，切去漫游再回来结果和勾选都保留
- **看大图**：双指捏合放大（以指间为中心，最大 5 倍）、放大后拖动查看、双击在 1x / 2.5x 间切换，只缩放图片不动按钮文字
- **预览放大按钮**：漫游卡片右上角和相似图每张缩略图右上角都有独立的「预览放大」按钮，点开进入同一套可缩放 / 拖动 / 双击还原的大图预览页（相似图里只预览，不改变勾选）
- **照片位置**：漫游卡片底部、看大图页顶部、相似图每张缩略图下方都显示本机路径（如 `/storage/emulated/0/Pictures/...`）；一行放不下时会自动缓慢循环滚动，完整路径都能看到
- **图片压缩**：可选最长边 2560 / 1920 / 1280，压缩副本另存，不覆盖原图
- **备份导出与还原**：把全部或已完成的照片原样打包成 zip，包内附带 `MANIFEST.json` 元数据；重装或换签名后可从备份还原整理记录
- **只导出整理记录**：可选择「只导出整理记录（仅元数据，不含照片）」——zip 里只有一份 `MANIFEST.json`，逐张记下文件名、拍摄时间、大小和整理状态（待删除 / 已完成 / 已看 / 未整理），体积极小，方便知道哪些照片整理过、哪些没有
- **换位置自动接回**：备份里记了每张照片的文件名、拍摄时间和大小；换了图册文件夹、整盘搬家或相册编号变了，还原时会按这些信息重新对上照片，把记录接回去（电脑版扫描时也会按文件名 + 大小沿用旧编号）
- **实况照片**：解析 Motion Photo 里内嵌的视频，点一下即可播放，原文件不改动
- **今日回忆**：按「N 年前的今天」分组浏览，三列网格
- **外观**：浅色 / 深色 / 跟随系统，5 种强调色
- **滑动灵敏度**：低 / 默认 / 高 / 很高 四档可调，默认手感保持不变

---

## 一些坚持 (What We Care About)

- **本地优先**：不申请网络权限，所有处理都在设备上完成，回忆不会被上传
- **不丢照片**：任何「删除」都先进入回收站，给后悔留一条后路
- **克制**：没有开屏广告、没有信息流、没有会员，只做整理这件事

---

## 仓库结构 (Repository Layout)

```
PlasticFrame/
├── android/          # Android 端源码（Kotlin + Jetpack Compose），Gradle 模块 :android
├── windows/          # Windows 电脑端源码（Kotlin + Compose Multiplatform），Gradle 模块 :windows
├── docs/             # README 截图
├── assets/           # 图标等素材
├── dist/             # 本地打包产物（不提交）：dist/android/ 放 APK，dist/windows/ 放绿色便携 zip
└── .github/          # GitHub Actions CI/CD
```

---

## 开发与发布 (Development)

- **技术栈**：Android 端 Kotlin + Jetpack Compose（最低支持 Android 11 / API 30）；Windows 电脑端 Kotlin + Compose Multiplatform（JDK 17），与手机端同一套 UI 与备份格式（zip 互通）。
- **本地构建（Android）**：`./gradlew :android:testDebugUnitTest` 跑 82 个单元测试（含导航回归、隐私遮挡 / 顺序 / 复合筛选 / 预览与相似图整组操作、内容指纹还原匹配与记录持久化），`./gradlew :android:assembleRelease` 打 release 包（输出在 `android/build/outputs/apk/release/`）。
- **本地构建（Windows 电脑版）**：`./gradlew :windows:run` 直接运行；`./gradlew :windows:test` 跑 8 个桌面端测试（扫描/换目录沿用编号、仅元数据导出与还原、UI 冒烟）；`./gradlew :windows:createDistributable` 生成免安装绿色程序目录（`windows/build/compose/binaries/main/app/PlasticFrame/PlasticFrame.exe`），打包成 zip 即绿色版；Windows 端只发布绿色版，不再构建 exe / msi 安装包。
  - 电脑版数据目录：`%APPDATA%\PlasticFrame`（整理记录、`media_index.tsv` 索引）；备份文件默认存到 `下载/可塑帧`，压缩副本存到 `图片/可塑帧`。
  - 电脑版首次启动会让你选一个照片文件夹（默认推荐系统「图片」），之后可在「我的 → 照片文件夹」里换目录；换目录后记录按文件名 + 大小自动接回。
- **CI/CD**：`.github/workflows/ci.yml` —— 推送 `main` 自动跑 Android 与 Windows 两端单元测试；推送 `v*` 标签时自动构建 Android release APK（用仓库 Secrets 里的 release key 签名）与 Windows 绿色便携 zip，并一起挂到 GitHub Release。

---

## 赞助与支持 (Support)

> **目前这个项目没有赞助，也没有别的支持渠道。开发者只有我一个人，全部凭兴趣在做——代码的大头由 AI 完成。**

- 暂未开通微信 / 支付宝 / 爱发电等任何赞助或捐赠渠道
- 没有交流群，没有客服，也没有商业合作
- 如果它帮到了你，点一个 **Star**、报一个 Bug、提一个想法，就是最好的支持

---

## 联系与反馈 (Contact & Feedback)

这个项目目前由我一个人开发和维护。使用中遇到 Bug，或者有新的功能建议，欢迎在 [Issues](../../issues) 里告诉我：

- 反馈 Bug 时请尽量写清：手机型号、系统版本、应用版本、复现步骤
- 功能建议可以写清你的使用场景

---

## 开源协议 (License)

本项目采用自定义开源协议，详见 [LICENSE](LICENSE)：

✅ **允许：**

- 个人学习和研究使用
- Fork 和查看源代码
- 提出问题和改进建议

⚠️ **限制：**

- 二次创作和修改版本必须在显著位置标明原项目来源
- 禁止将本项目或其二次创作用于任何商业用途
- 禁止对本项目的修改版本进行收费或盈利行为

如需商业合作，请通过 Issues 联系作者。

---

**PlasticFrame · 可塑帧** —— 可塑的每一帧回忆。

欢迎你的加入。
