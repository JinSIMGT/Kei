# Kei

Kei 是面向 **32 位 Android 智能手表** 的多供应商 AI 聊天客户端：极简深色 UI、流式对话、深度思考、联网搜索、历史记录，以及为手表麦克风优化的语音输入。

## 功能

- 流式聊天、深度思考（DeepSeek 支持 Low / High / Max 强度）、Markdown 渲染
- 多供应商配置档案：可保存多个 DeepSeek、OpenAI、硅基流动、Moonshot、OpenRouter 或自定义 OpenAI-compatible 配置，并一键切换；每个档案独立保存名称、Key、接口地址和模型
- 聊天页顶部可切换模型；全软件列表型菜单统一按触发位置相对屏幕中线调整弹出方向
- LaTeX 数学公式：常见分数、根号、上下标、矩阵、分段函数和多行对齐公式，块级公式居中
- 设置 → 帮助与诊断 → LaTeX 诊断：记录 AI 输出中尚未支持的命令和出现次数，可复制、清空
- 智能联网搜索：先由当前聊天模型判断是否需要实时资料并改写搜索词，再调用 DeepSeek Search API；判断为无需搜索时直接回答，来源编号以小号下标显示
- 语音识别默认使用 DeepSeek 官方 ASR，自动使用 DeepSeek API Key，超过 120 秒自动分段
- 多套语音识别配置档案：接口、模型与 Key 独立保存并一键切换，语音服务可与聊天供应商属于不同厂商；旧的单项语音设置会自动迁移为首个档案
- 自定义系统提示词：设置里直接显示内置原文并可就地改写，改回原文即恢复默认
- 学科模式：自动 / 关闭 / 数学 / 语文 / 地理 / 通用；数学口语自动转符号，按学科热词纠错
- 联网搜索，回答带引用与来源列表
- 按住输入框说话，松手自动发送；上滑取消
- 5 分钟长录音，SenseVoice / TeleSpeechASR / 自定义 ASR
- 首次启动界面缩放适配（50%–130%），适配不同分辨率手表
- 首次启动使用教程，可从设置再次打开
- 外观与交互：界面缩放
- 真实上下文剩余：模型切换列表底部动作行左侧云端拉取（长按手动填模型 ID）、中央显示上下文剩余（如 `剩 214.4K`）、右侧余额；点按剩余查看 prompt、生成、合计、上限与占比。数字取自服务端 usage，不按字符估算
- 按需设备上下文：模型可查询当前本地时间、时区和系统缓存的最近位置；不持续跟踪或主动开启 GPS
- 手机网页辅助配置 API Key
- 实验性本机 ADB Agent：手表自身连接无线 ADB，AI 可调用 `adb shell` 命令；不需要电脑或手机桥接
- 本地 SQLite 历史；无统计、无广告

## 目录

```text
watchchat/            源码、资源、构建脚本
  java/               Java 源码
  res/                图标与图片资源
  AndroidManifest.xml
  build.sh            无 Gradle 的构建脚本
out/                  构建产物 APK（不入库，由 Release 提供下载）
setup-toolchain.sh    恢复本地工具链（下载 + 自检，工具链本身不入库）
zipalign.py           跨架构的 zipalign 实现（build.sh 会用到）
```

## 构建

项目不使用 Gradle，依赖本地 Android 工具链：

- `android-28/android.jar`
- `aapt2`
- `d8.jar`（或 `r8.jar` / `dx`）
- `zipalign`（脚本内置 `zipalign.py`，避免平台二进制架构不匹配）
- `apksigner`
- 发布签名 keystore

一条命令构建：

```bash
bash watchchat/build.sh
```

工具链不在仓库里（约 62MB），新环境先跑一次恢复脚本：

```bash
bash setup-toolchain.sh          # 下载并自检
bash setup-toolchain.sh --force  # 忽略已有文件，全部重下
```

脚本从 Google 官方源拉 build-tools r36.0.0（取 `d8.jar` / `apksigner.jar`）与 SDK Platform 28（取 `android.jar`，带 SHA-1 校验），再从仓库根目录复制 `zipalign.py`，并探测本机可用的 `aapt2`。重复运行是幂等的，已有的文件不会重下。

> **aapt2 是本项目唯一没有公开下载来源的组件**：官方 build-tools 里的 `aapt2` 是 x86-64 ELF，在 aarch64 Linux（例如手机上跑的 Linux 容器）上会 `Exec format error`。`setup-toolchain.sh` 会按 `AAPT2` → `PATH` → 常见路径依次探测一个**能真正执行**的 `aapt2`（`<cmd> version` 能跑通才算），找到就复制进 `build/toolchain/`，找不到会明确提示需要手动提供。x86-64 机器直接从 build-tools 包里取 `aapt2` 即可。

脚本按以下顺序查找工具链：仓库内 `build/toolchain/` → 仓库上一级 `build/toolchain/` → `PATH`。任一必需工具缺失都会**明确报错并给出修复方式**，不会静默回退。

也可用环境变量覆盖：`TC`（工具链目录）、`AAPT2`、`ANDROID_JAR`、`ZIPALIGN`、`APKSIGNER`、`D8JAR`、`KS`（keystore 路径）。

发版只需修改 `watchchat/build.sh` 顶部的 `VERSION_CODE` / `VERSION_NAME` / `APP_NAME` 三行，产物名、aapt 参数与 `out/` 拷贝会自动跟随。

> 签名 keystore 沿用历史文件名 `Kai-debug.keystore`，**不要改名或重新生成**，否则签名变更会导致老用户无法覆盖升级。

产物：`watchchat/build/Kei-v2.1.0.apk`，同时复制到 `out/`。

## 安装

```bash
adb install out/Kei-v2.1.0.apk
```

2.0.0 起 applicationId 为 `com.jinsimigt.kei`，与更早的 `com.wrist.deepseek` 包不同，Android 会作为独立应用安装，旧版数据不会自动迁移。2.1.0 相对 2.0.0 是正常覆盖升级，直接安装即可，聊天记录与设置都会保留。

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
