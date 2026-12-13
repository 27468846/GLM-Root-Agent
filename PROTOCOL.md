# Root Helper 协议

## 请求

```json
{
  "request_id": "uuid",
  "action": "read_file|backup_file|write_file|restore_backup|check_root",
  "arguments": {
    "path": "/sdcard/workspace/demo.txt",
    "content": "可选",
    "backup_id": "可选",
    "confirm_token": "可选"
  }
}
```

## 响应

```json
{
  "success": true,
  "code": "OK",
  "message": "",
  "payload": {
    "backup_id": "可选",
    "backup_path": "可选",
    "before_hash": "可选",
    "after_hash": "可选",
    "permission": "可选"
  }
}
```

## 写入约束

1. `write_file` 必须携带有效 `backup_id` 和 `confirm_token`。
2. 先写临时文件，校验成功后再原子替换。
3. 写入失败不得覆盖原文件。
4. 路径必须规范化，拒绝 `..` 越界。
5. 禁止通过 arguments 拼接 shell 命令。

## 错误码

- `OK`：成功
- `NOT_AUTHORIZED`：SukiSU 未授权
- `PATH_BLOCKED`：命中黑名单
- `PATH_OUTSIDE_ROOT`：不在授权目录内
- `BACKUP_MISSING`：缺少备份
- `INVALID_CONFIRM_TOKEN`：确认令牌无效
- `WRITE_FAILED`：写入或校验失败
- `UNSUPPORTED_ACTION`：动作未实现
