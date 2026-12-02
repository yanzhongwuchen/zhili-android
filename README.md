<div align="center">

# 智理 (Zhili)

**Android 本地优先的 AI 对话整理、分类归档、课表管理与系统提醒应用**

[![Release](https://img.shields.io/github/v/release/yanzhongwuchen/zhili-android?label=Release&color=2563eb)](https://github.com/yanzhongwuchen/zhili-android/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)](https://github.com/yanzhongwuchen/zhili-android/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Android-7f52ff?logo=kotlin&logoColor=white)](#从源码构建)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg)](LICENSE)

[下载安装包](https://github.com/yanzhongwuchen/zhili-android/releases/latest) · [核心功能](#核心功能) · [隐私与数据](#隐私与数据) · [从源码构建](#从源码构建)

</div>

---

把日常聊天、计划安排或突发灵感直接发给智理，它会自动提取**待办、日程、笔记、课程、习惯与清单**并生成可编辑的整理卡。确认存入后，事项按分类进入归档并保留原话溯源，带时间的安排自动触发 Android 系统本地提醒。

## 界面预览

| 今日看板 | AI 对话整理 | 归档与分类 | 日历与课表 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/today.png" alt="今日看板" width="210" /> | <img src="docs/screenshots/chat.png" alt="AI 对话整理" width="210" /> | <img src="docs/screenshots/archive.png" alt="归档与分类" width="210" /> | <img src="docs/screenshots/timetable.png" alt="日历与课表" width="210" /> |

## 核心功能

- **AI 对话整理与本地提醒**
  - 支持自然语言录入、粘贴外部聊天记录、图片/PDF 视觉解析以及网页正文提取。
  - 自动拆解为结构化整理卡，点击卡片即可编辑字段；支持「一键整理」批量勾选入库，未配置模型时也可用本机规则处理明确速记。
  - 带提醒时刻的事项自动安排系统通知，支持在通知栏快捷完成、推迟 30 分钟或带着该条事项继续对话。
  - 模型回复里有个别无效事项时，会保留其余有效卡片。只有日期的提醒可在卡片里补上时刻。整份回复格式异常时，智理最多向同一模型再请求一次，只附上本轮输入和上次可见回复的节选。两次都只返回文字时，对话页保留答复。
- **今日看板、归档与复盘**
  - 今日看板集中展示逾期自动滚入项、当日待办/日程、今日课程与习惯打卡，支持浅色 / 深色模式切换。
  - 归档支持自定义分类、分页滚动加载、全文搜索与 AI 归档问答，每条记录均可一键「溯源」跳回原始对话。
  - 内置每日 / 工作日习惯打卡、清单勾选、定时晚间复盘（支持免打扰时段），并支持导出 Markdown / CSV 或导入系统日历。
- **多渠道课表与 AI 课表助手**
  - 支持多份课表、独立学期与节次作息、单双周 / 自选周、周视图与日视图切换、单次调停课、节假日补课及课前提醒。
  - 支持从**教务网页、Excel（XLS/XLSX）、PDF、图片（本机 OCR）、WakeUp、CSV 及 van课表备份**导入，并可导出备份或周课表图片。
  - 内置 AI 课表助手（与主对话共用模型配置），可问课、整理课程通知、核对调课建议并按空档规划复习。
- **桌面小组件**
  - 从设置或桌面可添加「今日提醒」「待办清单」「习惯打卡」「快捷记录」。组件随桌面尺寸调整内容，支持直接打卡和发起对话。
  - 「今日课程」「今日与明日」「下一节课程」可分别绑定课表。内置课表保留日常查看、导入、调课和提醒。

## 安装与升级

1. 前往 [**Releases**](https://github.com/yanzhongwuchen/zhili-android/releases/latest) 下载最新版 APK，同目录附带 `SHA256SUMS` 可供校验。
2. 系统要求：**Android 8.0 及以上**（支持 `arm64-v8a` / `armeabi-v7a` / `x86` / `x86_64`），对话与看板依赖系统组件 **Android System WebView**。
3. 已有同签名的「智理」或「拾语」可直接覆盖安装，保留原有数据、配置与密钥。

4. 从 1.1.4 起，可在「设置 → 检查更新」选择版本查询源和下载源。查询支持 GitHub 与 gh-proxy.com，下载还支持 ghfast.top。选择镜像优先时，下载失败或持续过慢会尝试备用源。安装前校验 APK 大小、SHA-256、包名、版本和签名。选择「仅 GitHub」可关闭对应的镜像访问。

## 快速上手

1. **对话录入**：在「AI 对话」输入安排（例如 *"明天下午三点提醒我交实验报告"*），确认整理卡后点击「存入」即可归档并安排提醒。
2. **配置模型（BYOK）**：点对话页顶部的模型标签，选择 DeepSeek、阿里云百炼（北京）、OpenAI 或自定义兼容接口，输入 API Key 后可获取模型列表，或手填模型 ID。测试并启用后，普通对话与课表问答共用文本模型，视觉模型可单独配置。
3. **导入课表**：前往「设置 → 管理课表」新建或通过教务网页 / Excel / PDF / 图片导入课表，按需开启课前提醒与 AI 课表助手。

## 隐私与数据

- **本地优先存储**：对话记录、归档事项与课表均保存在设备应用私有目录中，模型 API Key 由 **Android Keystore** 加密存储。
- **按需直连请求**：启用模型后，请求由手机直接发往用户自行配置的模型提供商，无第三方中转服务器；普通对话附带近期对话与相关归档上下文，视觉附件仅发送所选图片或 PDF 页面，课表问答的七天课程摘要需用户手动勾选后才会附上。
- **本机离线解析**：从「管理课表」导入 Excel、PDF 及图片 OCR 均在手机本机完成；仅在打开教务网页或主动添加网页资料时访问对应网址。

## 从源码构建

### 环境要求

- **JDK 21**
- **Android Compile SDK 37**
- 使用仓库自带的 Gradle Wrapper（Windows 使用 `.\gradlew.bat`，macOS / Linux 使用 `./gradlew`）

### 构建与测试

```powershell
# 构建调试版 APK（输出位于 app/build/outputs/apk/debug/）
.\gradlew.bat :app:assembleDebug

# 运行课表领域单元测试
.\gradlew.bat :core:domain:test
```

> 公开源码可自行编译调试；官方签名安装包请从 [Releases](https://github.com/yanzhongwuchen/zhili-android/releases/latest) 获取，自行签名的包需使用同一证书进行后续覆盖升级。

### 目录结构

```text
zhili-android/
├── app/                # 智理主应用模块（对话整理、看板、归档、提醒、WebView 桥接）
├── timetable/          # 集成的原生课表模块（领域模型、数据层、OCR、桌面组件、柔光玻璃）
└── docs/screenshots/   # README 界面预览截图
```

## 开源协议与致谢

- 本仓库基于 **[GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE)** 开源。
- 课表模块集成自 [van课表](https://github.com/vanvan-program/van-schedule)（`0.5.32`，GPL-3.0），其中视觉、交互与桌面组件增强部分移植自 [NexioSchedule](https://github.com/HaoZai000/NexioSchedule)（AGPL-3.0）并集成了 [softglass](https://github.com/HaoZai000/softglass)（Apache-2.0）。
- 完整的第三方组件署名与许可文本见 [第三方声明](timetable/THIRD_PARTY_NOTICES.md) 与 [许可文本目录](timetable/app/src/main/assets/licenses/)。
