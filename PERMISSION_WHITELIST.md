# 第一阶段权限白名单

## 已开放路径类型

- App 私有目录：`/data/data/<applicationId>/`
- 用户通过 SAF 选择的目录
- 共享存储中的普通文档、下载、代码目录

## 默认允许的文件后缀

- 文本：`.txt`, `.md`, `.json`, `.xml`, `.yaml`, `.yml`, `.properties`, `.ini`, `.conf`
- 代码：`.kt`, `.java`, `.c`, `.cpp`, `.h`, `.py`, `.sh`, `.js`, `.ts`, `.html`, `.css`

## 第一阶段禁止自动写入

- `/boot`, `/recovery`, `/vendor`, `/firmware`
- `/data/adb`
- `/data/system`
- `/proc`, `/sys`
- 其他应用的 `/data/data/<包名>`
- `/sdcard/Android/data/<包名>`
- 数据库、密钥、证书、系统配置文件

## 第二阶段开放条件

- 单独选择包名或目录
- 写入前强制备份
- 展示风险提示
- 保留一键回滚
- 路径穿越校验通过

## Root 权限策略

- SukiSU 只对本 App 授权。
- Helper 只接收固定动作参数，不提供自由 shell。
- 高危动作必须二次确认。
- 未授权 root 时降级为普通存储权限模式。
