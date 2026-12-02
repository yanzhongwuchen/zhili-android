# 智理

智理是一款 Android 对话整理与提醒应用。把聊天、计划或灵感发给助手，它会提取待办、日程、笔记、课程、习惯和清单。确认整理卡后，事项按分类进入归档，带时间的事项可触发系统提醒。

## 安装

在仓库的 **Releases** 中下载 `zhili-1.1.1.apk`。支持 Android 8.0 及以上及常用 ARM、x86 架构。已有同签名的「智理」或「拾语」可以覆盖安装。对话与看板使用 Android System WebView。

## 使用

- 在「对话」输入安排，查看提取结果。点卡片标题可修改字段，点「存入」后出现在归档。可以搜索、按分类筛选并回看原话。
- 在「设置」配置兼容 OpenAI Chat Completions 的文本或视觉模型。未配置模型时，明确的速记可使用本机规则。
- 在「设置 → 管理课表」导入或新建课表。支持周视图、日视图、多份课表、单次调停课、自定义作息、课前提醒和桌面课程组件。课表可从教务网页、Excel、PDF、图片、WakeUp、CSV 或 van课表备份导入。
- 在课表设置中打开 AI 课表助手，可以问课、整理通知、核对调课建议或按空档安排复习。模型配置与智理对话共用。

## 数据与联网

聊天、事项和课表保存在设备上，模型密钥由 Android Keystore 加密。启用模型后，请求由手机直接发给所配置的提供商。普通对话可包含近期对话和相关归档内容，视觉附件可包含所选图片或 PDF 页面。课表问答的七天课程摘要由用户勾选后附上。

从「管理课表」导入文件时，Excel、PDF 和图片 OCR 在手机本机处理。打开教务网页会连接所选学校网站，添加网页资料会读取所填网址。导出与分享通过 Android 系统的文件选择器或分享面板进行。

## 从源码构建

使用 JDK 21、Android 编译 SDK 37 和仓库自带的 Gradle Wrapper。Windows 运行以下命令，macOS 或 Linux 使用 `./gradlew`。

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :core:domain:test
```

调试 APK 位于 `app/build/outputs/apk/debug/`。公开源码可自行构建，官方签名安装包见 Releases。自行签名的包需要使用自己的证书进行后续升级。

## 项目来源

课表模块集成自 van课表 0.5.32。课表领域模型、原生界面、OCR、桌面组件和柔光玻璃材质保留对应的上游署名与许可。第三方组件的许可文本位于模块内。[van课表](https://github.com/vanvan-program/van-schedule) · [第三方声明](timetable/THIRD_PARTY_NOTICES.md) · [许可文本](timetable/app/src/main/assets/licenses/)
