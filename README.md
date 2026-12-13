# GLM Root Agent

一台手机上的 Agent 客户端：对话、终端、文件、技能、MCP、定时任务都在同一台设备里跑，不依赖服务器。

包名 `com.example.glmrootagent`，minSdk 26 / targetSdk 35 / compileSdk 35，Kotlin + Jetpack Compose。

## 现在能做什么

**对话**
- 三种协议：OpenAI 兼容（含 GLM）、Anthropic Messages、Gemini generateContent，设置里切协议即可。
- 流式/非流式双通道：默认非流式最稳，设置里可开「流式输出」；流式零字节失败会自动降级重试一次。
- 工具调用气泡、中断、重新生成、插话排队、上下文 token 估算。
- 多会话：新建 / 重命名 / 删除 / 搜索 / 导出当前对话 / 导出全部对话（Markdown 分享）。
- 危险操作审批：涉及 root 的执行先弹确认。

**工具（模型可以真的动手）**
- 文件：list / read / stat / find，读不到时回落 su。
- 写文件：write（覆盖/追加，512KB 上限）、patch（按原文片段精确替换，可全量）。两者都先备份 `.bak.<时间戳>`，失败改走 su，仍失败就明说没改。写操作一律弹审批。
- 终端：shell（有 root 走 root，没有走普通用户）。
- 设备：设备信息、截屏、剪贴板读写、音量、媒体控制、Wi-Fi / 蓝牙开关。
- 应用：列表、启动、强停、启用禁用、包详情。
- 系统：闹钟、倒计时、打开设置页。
- 网络：fetch_url（HTML 转纯文本）、open_uri。
- 记忆与技能：memory_read / write / append，skill_list / skill_read。
- 子 Agent：把互不依赖的子任务并行派发，各自独立上下文。
- 外部 MCP：接入 HTTP MCP 服务器后，服务器暴露的工具以 `mcp_<服务器>_<工具>` 形式进入同一套工具协议。

**终端**
- 常驻 sh；切 root 时以 `su` 进程方式起一个新的交互 shell（不是 `su -c`）。
- 命令末尾自动追加哨兵，读到哨兵才判定本条结束，能显示真实退出码。
- 剥离 ANSI 转义、大段输出聚合、上限 800 行；历史命令与收藏片段落盘。

**文件**
- 目录浏览、快捷入口、按名称/时间/大小排序、隐藏文件开关、递归按名搜索。
- 文本编辑保存前备份 `.bak`；图片预览按最长边 1600px 采样；新建文件/文件夹、长按删除。
- 读不到 `/sdcard` 时一键跳系统「所有文件访问权限」。

**技能**
- 一个 md 一个技能，带 frontmatter（name / description）；内置手机排错、应用包分析、日志深挖、网络诊断。
- 在线编辑、模板新建、从链接导入；每个技能有开关，关掉的不进提示词。

**自动化**
- 每天固定时间跑一条 prompt，结果写通知并保留在任务卡片里；支持立即运行、开关、编辑、删除。
- 用 AlarmManager 的 setAndAllowWhileIdle，不申请精确闹钟权限；重启后自动重新挂上。

**备份与迁移**
- 设置 →「数据备份」：对话、技能、模板、记忆、定时任务、用量账本打成一个 zip；恢复前二次确认，旧数据自动另存一份。不包含 API Key。

**模板库**
- 「能力 → 模板」：常用整段指令存本机，点击复制；预置崩溃定位、APK 体检、批量改名、设备巡检、开机脚本、代码解释 6 条。

**用量与体检**
- 本地账本记录每次调用的模型、估算 token、耗时、成功与否，近 7 天柱状图 + 按模型汇总。
- 体检页实测 root、存储权限、通知权限、网络、模型配置、MCP、shell，逐项标 OK / 提醒 / 失败。

## 明确没做的

- 本地 GGUF 推理只有配置骨架，`PlaceholderLocalEngine` 会直接返回「未集成」，要用本地模型必须先编译原生推理库。
- 写文件默认走 App 权限，写不进去会尝试 su 一次；`/data` 这类目录没有 root 时仍然写不了。
- 后台定时任务不带工具，只做单轮文本生成。
- 终端没有 PTY，`top`、`vi` 这类全屏交互程序不可用。

## 构建

本地：

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug     # 产物 app/build/outputs/apk/debug/app-debug.apk
```

> 仓库带 gradle wrapper（Gradle 8.9），`./gradlew assembleDebug` 直接可用；Linux/macOS 上如果提示没有执行权限先 `chmod +x gradlew`。

CI：`.github/workflows/android.yml` 用 Gradle 8.9 + JDK 17 + Android SDK 构建 debug APK；
推 `v*` tag 时自动把 APK 挂到 Release。

## 目录

```
app/src/main/java/com/example/glmrootagent/
├── core/
│   ├── agent/      工具协议解析、文件工具执行
│   ├── glm/        三种协议的客户端、模型列表、流式结果
│   ├── mcp/        MCP HTTP 客户端与管理器
│   ├── schedule/   定时任务存储、调度、后台生成、通知
│   ├── terminal/   常驻 shell 会话
│   ├── tool/       工具声明、执行层、审批策略、shell 运行器
│   ├── usage/      本地用量账本
│   ├── skill/      技能仓库
│   ├── memory/     长期记忆
│   └── settings/   设置、会话存储
└── ui/             对话 / 终端 / 文件 / 能力(技能·MCP·用量·体检) / 自动化 / 设置
```

## 文档

- `docs/ARCHITECTURE.md`：一轮对话、工具、MCP、终端、定时任务、用量的数据流与不变量
- `docs/CHANGELOG.md`：0.1.0 → 0.5.0 的变更记录

## 协议与安全边界

- 工具调用走 JSON 协议，见 `PROTOCOL.md`；模型只发请求，执行永远在 App 侧。
- 工具目录与真实执行共用同一份声明，不允许「提示词里有、执行层没有」。
- 需要 root 的工具在无 root 时会在提示词里标注不可用，执行层再拦一次。
- MCP token 只存本地 SharedPreferences，请求只发往用户填写的地址。

## License

MIT
