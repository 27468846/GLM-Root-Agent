# 架构与数据流

这份文档描述「一个请求从按下发送到手机真的动了」的完整路径，以及每个模块的边界。
和 dsh-go 那种三端 + Node 运行时的结构不同，这里只有一台 Android 设备、一个 Kotlin 进程。

## 1. 分层

```
ui/             Compose 页面与 ViewModel（每个 tab 一份状态）
core/glm/       模型协议客户端：OpenAI 兼容 / Anthropic / Gemini
core/agent/     模型输出里的工具 JSON 解析、文件工具执行
core/tool/      工具声明（ToolSpec）、执行层（AgentToolExecutor）、审批、shell 运行器
core/mcp/       MCP HTTP 客户端、服务器配置、工具目录缓存
core/terminal/  常驻 sh/su 会话
core/schedule/  定时任务存储、AlarmManager 调度、后台单轮生成、通知
core/usage/     本地用量账本
core/skill/     技能仓库（md + frontmatter + 启用开关）
core/memory/    长期记忆
core/settings/  设置、会话存储
```

规则：`core/` 不依赖 `ui/`；`ui/` 只通过 ViewModel 读写 `core/`。
所有「会改设备」的动作都必须经过 `AgentToolExecutor`，页面不允许自己起 shell 改系统。

## 2. 一轮对话

```
用户输入
  → ChatViewModel.sendMessage()
     → 组装 system prompt：用户提示词 + ToolRegistry.instructions() + 记忆 + 技能目录
     → GlmClient.chat(messages) 流式返回 TextDelta / ToolCallReady / Done / Error
     → 文本增量写入气泡，边写边持久化会话
     → 解析到工具 JSON：
          ApprovalPolicy.check() → 危险动作先弹审批
          AgentToolExecutor.execute() → 真实执行
          结果作为 user 消息回填（"工具执行结果"），模型继续
     → 达到步数上限时强制一轮「不要再调工具，直接回答」
     → UsageStore.append() 记一条用量
```

关键不变量：

- 工具结果只能来自真实执行。执行失败就回填失败文本，不允许模型编造。
- 需要 root 的工具在无 root 时同时被「提示词标注」和「执行层」拦两次。
- 一次只允许一个工具调用，避免并行执行时互相踩状态。

## 3. 工具声明与执行的一致性

`ToolSpec` 是唯一事实源：

- 名字、简介、参数签名拼进系统提示词；
- 同一个名字在 `AgentToolExecutor` 里有对应分支；
- `ToolInvocationParser` 只接受 `ToolRegistry.byName()` 能解析的名字，防止模型自造工具。

外部工具（MCP）通过 `ToolRegistry.dynamicProvider` 注入，语义上和自己写的工具完全一样，
只是执行时转发到 `McpManager`。

## 4. MCP

```
McpManager（单例）
  ├─ servers()        用户配置，存 SharedPreferences
  ├─ refresh()        initialize → tools/list，聚合所有启用服务器的工具，落盘缓存
  ├─ toolSpecs()      转成 ToolSpec，拼进提示词
  └─ callTool()       initialize → tools/call，把 content[] 拼成纯文本返回
```

- 传输只支持 HTTP（Streamable HTTP），stdio 服务器需要外面套一层网关。
- 响应既可能是 `application/json`，也可能是 `text/event-stream`，两种都在 `McpClient` 里解析。
- 服务器返回 `Mcp-Session-Id` 时后续请求带上。
- 工具缓存落盘，冷启动即可拼提示词；目录为空时 App 启动会自动补一次。
- 所有 `mcp_*` 调用都走审批，因为远端行为不受本机控制。

## 5. 终端

`ShellSession` 起一个常驻进程（`sh` 或 `su`），stdin 写命令，stdout 按行读：

- 每条命令后自动追加 `echo __AGENT_DONE__$?`；
- 读到哨兵说明这条命令结束，同时拿到真实退出码；
- 没有 PTY，所以 `top`、`vi` 这类全屏程序不可用；
- 输出剥离 ANSI、按 400 字符聚合、最多保留 800 行；
- 历史与收藏片段存 SharedPreferences，重启不丢。

## 6. 定时任务

```
ScheduleStore（JSON 文件）
  → ScheduleScheduler.schedule()  AlarmManager.setAndAllowWhileIdle（次日同一时刻）
  → 触发时 ScheduleReceiver：goAsync + 协程
      → HeadlessAgent.run()：系统提示词 + 记忆 + 技能，单轮流式生成（不带工具）
      → 写回 lastRun / lastResult，发通知
      → 重新挂下一天的闹钟
  → 重启后 BootReceiver 重新挂全部
```

不申请 `SCHEDULE_EXACT_ALARM`，Doze 下允许几分钟漂移；这不是「准点闹钟」，是「每天跑一次」。

## 7. 用量

`UsageStore` 一行一条 JSONL（最多保留 3000 条）：

- token 数是字符估算（中文 1.6 字/token、英文 4 字符/token），不是服务端账单；
- 对话每轮、定时任务每次都会写；
- 页面按天聚合、按模型聚合，画最近 7 天柱状图。

## 8. 已知边界

| 能力 | 现状 |
|---|---|
| 本地 GGUF 推理 | 只有配置骨架，`PlaceholderLocalEngine` 直接返回「未集成」 |
| 写文件 | `write` / `patch` 已开放，带 `.bak` 备份与审批；跨 SELinux 域仍可能需要 root |
| 终端 PTY | 无，交互式全屏程序不可用 |
| 模型写文件 | 未开放，文件工具只读；写操作只能靠终端 |
| MCP | 只支持 HTTP 传输，无 stdio |
| 定时任务 | 单轮文本，不带工具 |
| 真机验证 | 终端 su、root 工具、通知权限需在真机上确认 |
