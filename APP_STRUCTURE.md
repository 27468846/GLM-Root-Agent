# 工程结构说明

```text
glm-root-agent/
├── app/
│   ├── src/main/java/com/example/glmrootagent/
│   │   ├── MainActivity.kt
│   │   ├── core/
│   │   │   ├── agent/        # 工具解析、路径策略、风险分级
│   │   │   ├── glm/          # GLM OpenAI 兼容 Client
│   │   │   ├── file/         # 文件服务、备份、写入、回滚
│   │   │   └── root/         # Root helper 接口与 SukiSU 原型
│   │   ├── data/local/       # Room DAO 与实体
│   │   └── ui/               # 页面状态与 Compose 屏幕
│   └── src/main/AndroidManifest.xml
├── root-helper/
│   ├── src/main/cpp/         # 后续原生 helper
│   └── src/main/java/...
├── PROTOCOL.md
├── PERMISSION_WHITELIST.md
└── README.md
```

## 第一版待实现缺口

1. 真实 OkHttp SSE 解析需要按 GLM 返回字段联调。
2. `SukiSuRootHelper` 当前是原型；生产版替换为 native bridge。
3. Diff 生成器需要补逐行对比。
4. SAF 目录选择与持久化 URI 授权需要接入。
5. Room Database 实例和依赖注入尚未装配。
6. 图标、Compose 完整布局和悬浮宠物动画属于第二阶段。
