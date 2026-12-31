# Kei

Kei 是面向 **32 位 Android 智能手表** 的多供应商 AI 聊天客户端：极简深色 UI、流式对话、深度思考、联网搜索、历史记录，以及为手表麦克风优化的语音输入。

已在 **OPPO OWW221（Android 11，armeabi-v7a，378×496）** 真机验证。

![主页](docs/home-v160.png)

## 功能

- 流式聊天、深度思考（DeepSeek 支持 Low / High / Max 强度）、Markdown 渲染
- 多供应商配置档案：可保存多个 DeepSeek、OpenAI、硅基流动、Moonshot、OpenRouter 或自定义 OpenAI-compatible 配置，并一键切换；每个档案独立保存名称、Key、接口地址和模型
- 聊天页顶部可切换模型；全软件列表型菜单统一按触发位置相对屏幕中线调整弹出方向
- LaTeX 数学公式：常见分数、根号、上下标、矩阵、分段函数和多行对齐公式，块级公式居中
- 设置 → 帮助与诊断 → LaTeX 诊断：记录 AI 输出中尚未支持的命令和出现次数，可复制、清空
- 智能联网搜索：先由当前聊天模型判断是否需要实时资料并改写搜索词，再调用 DeepSeek Search API；判断为无需搜索时直接回答，来源编号以小号下标显示
- 语音识别默认使用 DeepSeek 官方 ASR，自动使用 DeepSeek API Key，超过 120 秒自动分段
- 特别版学科模式：自动 / 关闭 / 数学 / 语文 / 地理 / 通用；数学口语自动转符号，按学科热词纠错
- 联网搜索，回答带引用与来源列表
- 按住输入框说话，松手自动发送；上滑取消
- 5 分钟长录音，SenseVoice / TeleSpeechASR / 自定义 ASR
- 首次启动界面缩放适配（50%–130%），适配不同分辨率手表
- 首次启动使用教程，可从设置再次打开
- 外观与交互：界面缩放
- 按需设备上下文：模型可查询当前本地时间、时区和系统缓存的最近位置；不持续跟踪或主动开启 GPS
- 手机网页辅助配置 API Key
- 实验性本机 ADB Agent：手表自身连接无线 ADB，AI 可调用 `adb shell` 命令；不需要电脑或手机桥接
- 本地 SQLite 历史；无统计、无广告

## 截图

| 菜单 | 关于 |
| --- | --- |
| ![菜单](docs/menu-v160.png) | ![关于](docs/about-v170.png) |

![数学公式](docs/math-frac-v170.png)
![学科模式](docs/subject-off-v180.png)


## 目录

```text
watchchat/            源码、资源、构建脚本
  java/               Java 源码
  res/                图标与图片资源
  AndroidManifest.xml
  build.sh            无 Gradle 的构建脚本
out/                  APK
docs/                 README 截图
```

## 构建

项目不使用 Gradle，依赖本地 Android 工具链：

- `android-28/android.jar`
- `aapt2`
- `d8` / `r8.jar`
- `zipalign`
- `apksigner`
- 一个 debug keystore

默认脚本期望工具链位于仓库上一级的 `build/toolchain`：

```bash
bash watchchat/build.sh
```

产物：`watchchat/build/Kei-v1.8.3-special.apk`

如果没有该目录，请按 `watchchat/build.sh` 顶部的变量准备工具链，或修改路径。

## 安装

```bash
adb install out/Kei-v1.8.3-special.apk
```

新版 applicationId 为 `com.jinsimigt.kei`，与旧版不同；Android 会将它作为独立应用安装，旧版应用数据不会自动迁移。

## 配置

API Key 不写入源码。首次打开后在设置中填写：

- DeepSeek API Key
- SiliconFlow / 其它 OpenAI 兼容 ASR Key（可选）
- 识别模型、接口地址

也可以使用“用手机配置”，在手机浏览器里填写。

### 按需时间与位置上下文

默认启用 ETA 风格的 `get_current_context` 工具：模型判断问题涉及现实时间、时区或当前位置时才调用。时间无需权限；位置需要在 **设置 → 设备与权限 → 位置权限** 授权，工具只读系统已有的最近位置（含精度和时间间隔），不主动启动 GPS。位置上下文会发送给当前配置的模型服务；关闭“按需提供时间与位置”可停用。此功能尚未在真机上验证。

### 本机 ADB Agent（实验性）

在手表开发者选项中开启“通过 Wi-Fi 调试”，再到 **设置 → 设备与权限 → 本机 ADB** 测试连接并开启 Agent。首次连接需在手表系统弹窗中授权 ADB 主机密钥。当前连接目标是本机 `127.0.0.1:5555`，依赖手表固件以传统 TCP 模式开放该端口；如果固件只提供新版配对端口或不允许 App 访问本机 ADB，连接会失败。

启用后，模型可自动执行本机 `adb shell` 命令。命令以 Android shell 身份运行，不是 Root；命令及输出会发送到配置的模型服务并保存在对话记录中。关闭“允许 Agent 执行 ADB”即可停用。此能力尚未在小米手表一代真机验证。

## 说明

- 这是非官方客户端，与 DeepSeek / SiliconFlow 无隶属关系。
- 聊天记录与密钥只保存在手表本地。
- 语音识别依赖第三方 ASR 服务，效果受麦克风、噪声和模型影响。
- 更多细节见 [watchchat/README.md](watchchat/README.md)。
