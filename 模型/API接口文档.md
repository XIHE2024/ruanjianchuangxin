# DayLens 文本模型 API v1

文档日期：2026-12-13。面向安卓前端及业务后端，依据当前运行的服务和 OpenAPI 定义编写。

## 1. 地址与鉴权

| 项目 | 值 |
| --- | --- |
| 同机安卓模拟器 Base URL | `http://10.0.2.2:8765/` |
| 电脑本机 Base URL | `http://127.0.0.1:8765/` |
| 编码 | UTF-8 JSON |
| 模型标识 | 业务响应为 `daylens-text`；实际权重名称由 `/health` 返回 |
| 业务 API 鉴权 | `Authorization: Bearer <YOUR_LOCAL_API_KEY>` |
| 可选来源标记 | `X-DayLens-Client: app`；不填写也按 APP / 其他直接调用记录 |

密钥从本机网页控制台「APP 接入」获取，也可由模型部署者从本机私有连接配置中提供。密钥不是 GitHub 登录凭据，不应提交到仓库。

使用项目自定义 HTTP JSON 协议，按本文路径与字段调用。当前返回完整 JSON，前端等待请求结束后展示结果。

## 2. 接口列表

| 方法 | 路径 | 用途 | 需要 Bearer |
| --- | --- | --- | --- |
| GET | `/health` | 检查模型与 GPU 是否就绪 | 否 |
| POST | `/api/v1/chat` | 多轮对话 | 是 |
| POST | `/api/v1/text/process` | 摘要、改写或兼容入口的待办提取 | 是 |
| POST | `/api/v1/task-drafts` | 独立的待办草稿提取 | 是 |

## 3. 通用响应

### 成功响应

以下数字、内容和 UUID 是说明格式的示例，非固定返回值。

```json
{
  "schema_version": "1.0",
  "request_id": "11111111-1111-4111-8111-111111111111",
  "status": "succeeded",
  "model": "daylens-text",
  "data": {
    "message": {"role": "assistant", "content": "你好，我可以帮你处理文字和整理待办。"},
    "usage": {
      "input_tokens": 105,
      "output_tokens": 20,
      "processing_time_ms": 3000,
      "finish_reason": "stop"
    }
  },
  "warnings": []
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `schema_version` | string | 当前为 `1.0` |
| `request_id` | string | 本次请求的 UUID，用于定位监控记录 |
| `status` | string | 成功为 `succeeded`，已处理的业务错误为 `failed` |
| `model` | string | 当前为 `daylens-text` |
| `data` | object / null | 成功数据；错误时为 null |
| `warnings` | string[] | 需要前端展示或处理的提示；通常为空 |
| `error` | object | 仅错误响应出现，见第 8 节 |

`data` 的内容取决于接口。`data.usage`：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `input_tokens` | integer | 包括服务端提示和会话历史的输入 token 数 |
| `output_tokens` | integer | 生成的输出 token 数 |
| `processing_time_ms` | integer | 本次模型处理耗时，毫秒 |
| `finish_reason` | string | 正常结束为 `stop`，达到输出上限为 `length` |

聊天、摘要、改写达到输出上限时，仍可返回 HTTP 200，并在顶层 `warnings` 包含 `OUTPUT_TRUNCATED`。待办需要完整结构，截断时返回 HTTP 502。

正常业务响应带有 `X-Request-ID`，与响应体的 `request_id` 对应。过大请求在早期拒绝等情况下可能没有该响应头，定位时优先读取响应体。

## 4. 健康检查

```http
GET /health
```

此接口不使用业务响应封装。

```json
{
  "status": "ready",
  "model": "Qwen/Qwen3-4B-Instruct-2507",
  "device": "NVIDIA GeForce RTX 4060 Laptop GPU",
  "quantization": "NF4 4-bit",
  "context_tokens": 4096,
  "busy": false,
  "local_only": true,
  "monitoring_enabled": true
}
```

`status=ready` 对应 HTTP 200；已监听但模型不可用时为 HTTP 503、`status=unavailable`。`device` 未就绪时可能为 null。`busy=true` 表示 GPU 正在处理请求。

模型首次载入时端口可能尚未监听，连接会暂时失败。应显示「模型加载中」，隔几秒重试；也可直接从本机控制台查看状态。

## 5. 多轮对话

```http
POST /api/v1/chat
```

### 请求字段

| 字段 | 类型 | 必填 | 限制 / 默认值 |
| --- | --- | --- | --- |
| `messages` | Message[] | 是 | 1～20 条，最后一条必须为 `user` |
| `messages[].role` | string | 是 | `user` 或 `assistant` |
| `messages[].content` | string | 是 | 去除首尾空白后 1～12000 字符 |
| `max_tokens` | integer | 否 | 默认 512，范围 16～1024 |

请求仅接受表内字段。系统提示由服务端管理。输入、历史、系统提示与预留输出的 token 总量不能超过 4096；字符数上限并不意味着一定能放入上下文。

### 单轮请求

```json
{
  "messages": [
    {"role": "user", "content": "我今天只有两小时空闲，帮我安排学习和运动。"}
  ],
  "max_tokens": 256
}
```

### 第二轮请求

每次发送当前会话的历史，成功后把本次 user 消息和 `data.message` 加入历史。新会话清空历史。

```json
{
  "messages": [
    {"role": "user", "content": "我家的猫叫团子。"},
    {"role": "assistant", "content": "记住了，你家的猫叫团子。"},
    {"role": "user", "content": "它叫什么？"}
  ],
  "max_tokens": 128
}
```

### 返回数据

`data.message.role` 为 `assistant`，正文读取 `data.message.content`。服务端不按用户保存对话历史，因此只传最后一句就不能依赖前一轮内容。

## 6. 摘要与改写

```http
POST /api/v1/text/process
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `operation` | string | 是 | `summarize`、`rewrite`、`extract_tasks` |
| `text` | string | 是 | 去除首尾空白后 1～12000 字符 |
| `instruction` | string | 否 | 默认空字符串，最多 500 字符；摘要或改写的要求 |
| `reference_time` | string / null | 否 | 带时区的 ISO 8601 时间，仅提取待办时使用 |
| `timezone` | string | 否 | `Asia/Shanghai` 或 `UTC`，默认前者；仅提取待办时使用 |

### 摘要请求

```json
{
  "operation": "summarize",
  "text": "我们四个人周五晚上七点在人民广场聚餐，人均预算100元，我负责提前联系餐厅。",
  "instruction": "用一句话概括关键信息"
}
```

### 改写请求

```json
{
  "operation": "rewrite",
  "text": "周五晚上七点四个人吃饭，你们有位置吗？",
  "instruction": "改写成发给餐厅的礼貌询问，只给出消息正文"
}
```

### 摘要 / 改写返回示例

```json
{
  "schema_version": "1.0",
  "request_id": "22222222-2222-4222-8222-222222222222",
  "status": "succeeded",
  "model": "daylens-text",
  "data": {
    "text": "您好，请问周五晚上七点还有四人餐位吗？",
    "operation": "rewrite",
    "usage": {"input_tokens": 150, "output_tokens": 25, "processing_time_ms": 7000, "finish_reason": "stop"}
  },
  "warnings": []
}
```

当 `operation=extract_tasks` 时，`data` 改为下一节的待办数据结构，`instruction` 不参与待办提取。安卓示例中的 `process()` 返回类型只覆盖摘要和改写；提取待办请使用类型明确的 `taskDrafts()`。

## 7. 待办草稿

```http
POST /api/v1/task-drafts
```

### 请求字段

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `source` | object | 是 | 文本来源 |
| `source.kind` | string | 否 | 固定为 `text`，默认也是 `text` |
| `source.text` | string | 是 | 去除首尾空白后 1～12000 字符 |
| `reference_time` | string / null | 否 | 原消息对应时间，带时区，例如 `2026-12-13T10:00:00+08:00` |
| `timezone` | string | 否 | `Asia/Shanghai` 或 `UTC`，默认 `Asia/Shanghai` |

`reference_time` 用于解释「明天」「下周」等表达。分析历史聊天时，应传原消息时间，不能统一用当前时间。没有日期参考时，服务会保留行动草稿、将不确定日期置空，并提示补充信息。

```json
{
  "source": {
    "kind": "text",
    "text": "2026年12月18日19点，我要和朋友四个人在人民广场聚餐，人均预算100元。"
  },
  "reference_time": "2026-12-13T10:00:00+08:00",
  "timezone": "Asia/Shanghai"
}
```

### 返回示例

```json
{
  "schema_version": "1.0",
  "request_id": "33333333-3333-4333-8333-333333333333",
  "status": "succeeded",
  "model": "daylens-text",
  "data": {
    "drafts": [
      {
        "title": "人民广场聚餐",
        "detail": "和朋友四人聚餐，人均预算100元。",
        "assignee": "self",
        "starts_at": "2026-12-18T19:00:00+08:00",
        "due_at": null,
        "location": "人民广场",
        "party_size": 4,
        "budget_per_person_cny": 100.0,
        "commitment": "explicit",
        "evidence": [
          {"field": "starts_at", "quote": "2026年12月18日19点"},
          {"field": "party_size", "quote": "四个人"}
        ],
        "missing_fields": [],
        "draft_id": "44444444-4444-4444-8444-444444444444",
        "timezone": "Asia/Shanghai",
        "requires_confirmation": true
      }
    ],
    "reference_time": "2026-12-13T10:00:00+08:00",
    "timezone": "Asia/Shanghai",
    "usage": {"input_tokens": 800, "output_tokens": 200, "processing_time_ms": 50000, "finish_reason": "stop"}
  },
  "warnings": []
}
```

### 草稿字段

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `draft_id` | string | 本次生成的 UUID；同一原文重复提取会产生新 ID |
| `title` | string | 1～80 字符 |
| `detail` | string | 最多 180 字符，保留事项说明或改期、取消等意向 |
| `assignee` | string | `self` 本人、`other` 他人、`unknown` 未知 |
| `starts_at` | string / null | 发生时间，完整 ISO 8601 且带时区；未知为 null |
| `due_at` | string / null | 截止时间，完整 ISO 8601 且带时区；未知为 null |
| `location` | string / null | 地点 |
| `party_size` | integer / null | 人数，存在时为 1～100 |
| `budget_per_person_cny` | number / null | 人均人民币预算，存在时不小于 0 |
| `commitment` | string | `explicit` 明确、`tentative` 暂定、`unknown` 未知 |
| `evidence` | object[] | 最多 8 条，每条含 `field` 与 `quote` |
| `evidence[].field` | string | 对应信息的描述，当前不限定为固定枚举 |
| `evidence[].quote` | string | 1～200 字符的原文片段；服务会移除不匹配原文的证据并提示 |
| `missing_fields` | string[] | 缺失信息名；可能包括 `reference_time`、`starts_at` 等 |
| `timezone` | string | 该次提取使用的时区 |
| `requires_confirmation` | boolean | 当前固定为 true |

`data.drafts` 最多 3 项，没有识别到待办时为空数组；事项较多时按原消息分批提交。`data.reference_time` 回显时间参考，没有传入时为 null。

前端应先展示可编辑草稿、原文依据、缺失信息与顶层提示，用户确认后再保存到 Room 或业务数据库。暂定事项、他人的事项、改期和取消需要用户核对。模型输出不等于已预约、已发送消息或已创建提醒。

## 8. 错误处理

已处理的业务错误：

```json
{
  "schema_version": "1.0",
  "request_id": "55555555-5555-4555-8555-555555555555",
  "status": "failed",
  "model": "daylens-text",
  "data": null,
  "warnings": [],
  "error": {
    "code": "INVALID_REQUEST",
    "message": "Check request fields.",
    "fields": ["body.operation"]
  }
}
```

`error.fields` 仅在字段校验错误等场景出现。前端按 `error.code` 映射提示，保留 `request_id` 以便在控制台查找；错误响应不回显提交的聊天正文。

| HTTP 状态 | `error.code` | 前端建议 |
| --- | --- | --- |
| 401 | `UNAUTHORIZED` | 核对密钥与 Bearer 请求头 |
| 413 | `REQUEST_TOO_LARGE` | 请求体超过 64 KiB，缩短内容 |
| 413 | `CONTEXT_TOO_LONG` | 输入、历史与预留输出超过 4096 tokens，减少内容或新开会话 |
| 422 | `INVALID_REQUEST` | 检查必填项、类型、枚举值、长度和多余字段 |
| 422 | `LAST_MESSAGE_MUST_BE_USER` | 把当前用户消息放在最后 |
| 429 | `MODEL_BUSY` | 当前只能同时执行一个推理请求，稍后重试；响应带 `Retry-After: 5` |
| 502 | `INCOMPLETE_RESULT` | 待办结构被截断，减少事项数量 |
| 502 | `INVALID_MODEL_RESULT` | 模型结果未通过结构校验，保留原文供重新提取或手动编辑 |
| 503 | `MODEL_NOT_READY` | 等待模型就绪或检查控制台 |
| 503 | `INFERENCE_FAILED` | 查看模型运行日志 |
| 504 | `MODEL_TIMEOUT` | 本次生成超时，缩短文本或输出要求 |

请求体 JSON 格式错误会按 422 处理。连接失败没有 HTTP 响应；反向代理或未处理的服务器错误也可能返回非 JSON，因此前端不能对所有失败响应都强制按成功数据类解析。

## 9. 前端状态与重试

1. 发送期间禁用重复发送，显示加载状态；服务端不提供幂等键，重试会产生新的推理请求与统计记录。
2. 连接建议为 10 秒连接超时、150 秒读取超时、180 秒总调用超时。模型生成预算约 120 秒，GPU 队列等待最多 3 秒。
3. 429 可根据 `Retry-After` 提示稍后重试。503 先检查健康状态；401、413、422 应先修正请求。
4. 网络中断或超时后，不假定模型一定没有执行完成；由用户决定是否重新发送，避免自动重复请求。
5. 对话失败时保留用户输入；仅成功后向历史追加 user / assistant 对。收到 `OUTPUT_TRUNCATED` 时提示回答可能未完整。
6. 单机服务适合项目开发与演示。内容正确性仍需业务评估，待办始终经过人工确认。

## 10. 监控与协议文件

业务接口调用会计入本机控制台：请求 ID、接口、来源、状态、耗时、Token 及错误码。健康检查与网页刷新不计入业务请求数。正常 APP 调用不需要额外接入统计接口。

OpenAPI 文件见 [openapi.json](openapi.json)。该快照来自运行服务，并补充自定义异常处理器实际返回的错误封装；运行时默认 OpenAPI 的自动 422 描述可能仍显示框架的默认结构，以本文和仓库快照为准。健康响应及控制台管理接口分别见本节前文和 [控制台接口文档](控制台接口文档.md)。
