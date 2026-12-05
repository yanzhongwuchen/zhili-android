<div align="center">

# 智理 (Zhili)

**Android 本地优先的 AI 对话整理、分类归档、统一日程与系统提醒应用**

[![Release](https://img.shields.io/github/v/release/vanvan-program/zhili-android?label=Release&color=2563eb)](https://github.com/vanvan-program/zhili-android/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)](https://github.com/vanvan-program/zhili-android/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Android-7f52ff?logo=kotlin&logoColor=white)](#从源码构建)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg)](LICENSE)

[下载安装包](https://github.com/vanvan-program/zhili-android/releases/latest) · [核心功能](#核心功能) · [隐私与数据](#隐私与数据) · [从源码构建](#从源码构建)

</div>

---

把日常聊天、计划安排或突发灵感直接发给智理，它会自动提取**待办、日程、笔记、课程、习惯与清单**并生成可编辑的整理卡。确认存入后，事项按分类进入归档并保留原话溯源，带时间的安排自动触发 Android 系统本地提醒。

## 界面预览（1.2.16）

| 今日 | 日程 | 对话 | 归档 | 设置 |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/today.png" alt="今日" width="185" /> | <img src="docs/screenshots/timetable.png" alt="周课表" width="185" /> | <img src="docs/screenshots/chat.png" alt="对话整理" width="185" /> | <img src="docs/screenshots/archive.png" alt="归档" width="185" /> | <img src="docs/screenshots/settings.png" alt="设置" width="185" /> |

## 核心功能

- **AI 对话整理与本地提醒**
  - 输入框左侧的附件按钮可粘贴聊天记录、选择图片或 PDF、导入文本和添加网页链接。对话页顶部可随时查看日程共享状态。
  - 自动拆解为结构化整理卡，点击卡片即可编辑字段；在右上角「更多 → 一键整理」默认勾选本会话，可打开「查看全部待确认」手动加入以前的卡片，未配置模型时也可用本机规则处理明确速记。
  - 带提醒时刻的事项自动安排系统通知，支持在通知栏快捷完成、推迟 30 分钟或带着该条事项继续对话。
  - 模型回复里有个别无效事项时，会保留其余有效卡片。整份回复格式异常时，智理向同一模型请求格式修正，附上本轮输入和上次可见回复的节选。已开启日程摘要且输入涉及节次时，还会附上对应的作息换算。对于用户明确输入的单条提醒，智理也能按原消息时间在本机补出待确认卡。
  - 对话变长后会自动开始新会话。通过「更多 → 历史会话 → 搜索正文」可以跨会话定位到原消息。过往会话可一直查阅，直到自行删除。
  - 每轮优先保留本轮输入、点名事项和查询日期。服务商明确提示上下文超限时，会精简附加资料重试一次。本轮材料本身过长时会提示分段。
  - 换机后，在原消息补选已复制的附件即可恢复关联。之前失败的消息可以补选并重试，成功的消息只恢复文件关联。
- **今日看板、归档与复盘**
  - 今日看板显示下一节课或待办、完成进度与待确认整理卡。可顺延逾期事项、折叠已完成事项，并在下方查看课程和打卡习惯。
  - AI 与本机速记共用自定义分类，新建的空分类也可使用，改名后新整理卡会沿用新名称。归档通过 SQLite 组合筛选关键词、分类、类型和标签，每批 40 条，支持 AI 归档问答和原话溯源。
  - 内置每日 / 工作日习惯打卡、清单勾选、定时晚间复盘（支持免打扰时段），并支持导出 Markdown / CSV 或导入系统日历。
- **统一日程与课程工具**
  - 周课表按节次排列，有周末课程时自动显示周末列。本周截止与日程位于课表下方，亦可按天查看。支持跨日活动、仅日期的截止以及提前提醒。「日程 → 课程工具」提供课程管理、导入和调课。
  - 周安排仅在查看其他周时显示「回到本周」，单日安排仅在查看其他日期时显示「回到本日」。「日程 → 待办」可按本周、本月或自选起止日期查看未完成事项，点标题看详情，勾选即完成。
  - 在普通对话中问「明天下午五六节是几点」，手机会按当天生效的节次作息离线回答。点对话页顶部的「日程」，开启「对话附上日程和课表」后，还可以问「下周三下午五六节有课吗？和我的日程冲突吗？」
  - 可以直接问「明年春节放假几天」或「下一个工作日是哪天」。智理离线收录中国大陆 2025 至 2027 年的全国放假与调休补班日期，学校课程按自己的校历和调停课安排计算。
  - 支持多份课表、独立学期与节次作息、单双周 / 自选周、周视图与日视图切换、单次调停课、节假日补课及课前提醒。
  - 支持从**教务网页、Excel（XLS/XLSX）、PDF、图片（本机 OCR）、WakeUp、CSV 及 van课表备份**导入，并可导出备份或周课表图片。
  - 在主对话中可以问「下周末有什么安排」或查询跨年范围，回答会显示实际查询日期。
- **桌面小组件**
  - 从设置或桌面可添加「今日提醒」「待办清单」「习惯打卡」「快捷记录」。组件随桌面尺寸调整内容，支持直接打卡和发起对话。
  - 「今日课程」「今日与明日」「下一节课程」可分别绑定课表。内置课表保留日常查看、导入、调课和提醒。

## 安装与升级

从 1.2.15 升级时，可从发布页下载新版并覆盖安装。1.2.16 已适配迁移后的 GitHub 仓库地址。

1. 前往 [**Releases**](https://github.com/vanvan-program/zhili-android/releases/latest) 下载最新版 APK。64 位 ARM 手机可选较小的 ARM64 包，不确定机型时选通用包。两个包均含中英文离线 OCR，发布页附带 `SHA256SUMS` 可供校验。
2. 系统要求：**Android 8.0 及以上**（支持 `arm64-v8a` / `armeabi-v7a` / `x86` / `x86_64`），对话与看板依赖系统组件 **Android System WebView**。
3. 已有同签名的「智理」或「拾语」可直接覆盖安装，保留原有数据、配置与密钥。

4. 从 1.2.15 起，「设置 → 检查更新」默认自动检测查询源。GitHub、gh-proxy.com、cdn.gh-proxy.org 和 hk.gh-proxy.org 支持查询与下载，下载也可使用 ghfast.top。点「立即更新」后会测速选源，下载失败或持续过慢时自动换源。智理核对文件大小、SHA-256、包名、版本和签名后打开系统安装器。首次允许智理安装应用后，返回即可继续，在系统提示中确认更新。需要指定线路时可手动选择首选源或「仅 GitHub」。
5. 「设置 → 本版更新」可离线查看 Markdown 公告。「检查更新」也支持正式版公告中的标题、列表、表格与链接。

## 快速上手

1. **对话录入**：在「AI 对话」输入安排（例如 *"明天下午三点提醒我交实验报告"*），确认整理卡后点击「存入」即可归档并安排提醒。
2. **配置模型（BYOK）**：点对话页右上角「更多 → 文本模型」，选择 DeepSeek、阿里云百炼（北京）、OpenAI 或自定义兼容接口，输入 API Key 后可获取模型列表，或手填模型 ID。测试并启用后，普通对话与课表问答共用文本模型，视觉模型可单独配置。
3. **导入课表**：前往「日程 → 课程工具」新建或通过教务网页 / Excel / PDF / 图片导入课表，按需开启课前提醒，在主对话中查看课程安排。

## 换机备份

旧手机打开「设置 → 换机备份」保存 ZIP。新手机打开「设置 → 恢复换机备份」，核对预览数量后确认替换。对话、归档、待确认卡、习惯打卡、课表及课程关联可一同迁移。备份为未加密文件，请妥善保管。新设备需重新填写模型密钥，授权通知与准时提醒，外部附件原件和自选壁纸需另行复制。

## 隐私与数据

- **本地优先存储**：对话记录、归档事项与课表均保存在设备应用私有目录中，模型 API Key 由 **Android Keystore** 加密存储。
- **按需直连请求**：启用模型后，请求由手机直接发往用户自行配置的模型提供商，无第三方中转服务器；普通对话附带近期对话与相关归档上下文，视觉附件仅发送所选图片或 PDF 页面，课表问答的七天课程摘要需用户手动勾选后才会附上。
- **本机离线解析**：从「管理课表」导入 Excel、PDF 及图片 OCR 均在手机本机完成；仅在打开教务网页或主动添加网页资料时访问对应网址。
- 普通对话的附加日程摘要默认关闭。开启后，手机会向本轮使用的模型服务商发送相关日期的节次作息、实际课程和地点，以及未完成日程、待办和清单的标题与时间。未指定日期时默认取今天起七天。可从对话页或设置关闭，换机恢复后需重新开启。
- 手机日历单独授权，默认关闭。勾选「同时附上手机日历」并允许系统读取后，每轮最多附上所问日期的 24 条可见日历事件，仅含标题和时间，支持全天、跨日和重复事件。

## 从源码构建

### 环境要求

- **JDK 21**
- **Android Compile SDK 37**
- 使用仓库自带的 Gradle Wrapper（Windows 使用 `.\gradlew.bat`，macOS / Linux 使用 `./gradlew`）

### 构建与测试

```powershell
# 构建调试版 APK（输出位于 app/build/outputs/apk/debug/）
.\gradlew.bat :app:assembleDebug

# 运行课表领域和主应用单元测试
.\gradlew.bat :core:domain:test :app:testReleaseUnitTest
```

> 公开源码可自行编译调试；官方签名安装包请从 [Releases](https://github.com/vanvan-program/zhili-android/releases/latest) 获取，自行签名的包需使用同一证书进行后续覆盖升级。

### 目录结构

```text
zhili-android/
├── app/                # 智理主应用模块（对话整理、看板、归档、提醒、WebView 桥接）
├── core/               # 课程领域逻辑与数据层
├── softglass/          # 课程与桌面组件使用的柔光玻璃效果
└── docs/screenshots/   # README 界面预览截图
```

## 开源协议与致谢

- 本仓库基于 **[GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE)** 开源。
- 课表模块集成自 [van课表](https://github.com/vanvan-program/van-schedule)（`0.5.32`，GPL-3.0），其中视觉、交互与桌面组件增强部分移植自 [NexioSchedule](https://github.com/HaoZai000/NexioSchedule)（AGPL-3.0）并集成了 [softglass](https://github.com/HaoZai000/softglass)（Apache-2.0）。
- 完整的第三方组件署名与许可文本见 [第三方声明](licenses/course/THIRD_PARTY_NOTICES.md) 与 [许可文本目录](app/src/main/assets/licenses/)。
