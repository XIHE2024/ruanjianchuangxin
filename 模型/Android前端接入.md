# Android Studio 前端接入

使用同一台电脑上的 Android Studio 模拟器，模型服务已在该电脑运行。先在 [本机控制台](http://127.0.0.1:8766/) 启动服务，等待「已就绪」。

## 1. 添加网络客户端

在 APP 模块 `build.gradle.kts` 中加入，已有相同依赖时复用：

```kotlin
implementation("com.squareup.retrofit2:retrofit:2.11.0")
implementation("com.squareup.retrofit2:converter-gson:2.11.0")
implementation("com.squareup.okhttp3:okhttp:4.12.0")
```

复制 [DayLensTextApi.kt](DayLensTextApi.kt) 到 `前端/app/src/main/java/com/xihe/daylens/network/DayLensTextApi.kt`。示例包名为 `com.xihe.daylens.network`，与当前项目命名空间匹配；文件包含网络客户端、三个挂起接口及完整数据类。

以下路径均相对于仓库的 `前端/` 目录。把 [AndroidManifest.debug.xml](AndroidManifest.debug.xml) 内容合并到 `app/src/debug/AndroidManifest.xml`；将 [network_security_config.xml](network_security_config.xml) 放到 `app/src/debug/res/xml/network_security_config.xml`。若已存在网络配置，合并 `10.0.2.2` 规则。配置声明 INTERNET 权限，并仅在调试构建中允许该本机 HTTP 地址。

参考：[Android 网络安全配置](https://developer.android.com/privacy-and-security/security-config)、[模拟器地址说明](https://developer.android.com/studio/run/emulator-networking-address)。

## 2. 创建客户端

```kotlin
val api = DayLensTextClient.create(
    apiKey = installationApiKey,
    baseUrl = "http://10.0.2.2:8765/",
)
```

`installationApiKey` 为部署者在本机控制台「APP 接入」复制的原始 `api_key`，不包含 `Bearer ` 前缀。通过本地调试设置或不提交仓库的配置注入。

示例客户端会添加 Bearer 请求头，并对本机连接直连，避免普通代理干扰。Base URL 末尾需要 `/`。原生 Android 调用不需要浏览器 CORS 设置。

## 3. 在 ViewModel 调用多轮对话

将以下逻辑合并进现有 ViewModel；`loading`、`errorMessage`、`answer` 用项目已有的状态容器实现。

```kotlin
private val history = mutableListOf<Message>()

fun sendChat(input: String) {
    val text = input.trim()
    if (text.isEmpty() || loading) return

    viewModelScope.launch {
        loading = true
        errorMessage = null
        try {
            val userMessage = Message("user", text)
            val result = api.chat(ChatRequest(
                messages = history.toList() + userMessage,
                maxTokens = 256,
            ))
            history += userMessage
            history += result.data.message
            answer = result.data.message.content
            // 同时处理 result.warnings，例如 OUTPUT_TRUNCATED。
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: HttpException) {
            errorMessage = when (error.code()) {
                401 -> "接口密钥不正确，请检查配置"
                413 -> "内容或对话历史过长，请缩短后重试"
                422 -> "请求格式不正确"
                429 -> "模型正在忙，请稍后再试"
                502 -> "生成结果需要重试，请保留原文"
                503 -> "模型暂时不可用，请检查电脑上的服务"
                504 -> "处理超时，请缩短内容"
                else -> "请求未完成，请稍后重试"
            }
        } catch (error: IOException) {
            errorMessage = "无法连接电脑，请检查模型服务和模拟器地址"
        } finally {
            loading = false
        }
    }
}
```

示例需要相应导入 `viewModelScope`、`launch`、`CancellationException`、`HttpException`、`IOException`，以及 `com.xihe.daylens.network` 中的客户端与数据类。这是合并到现有状态管理的示意，不是完整 Activity。

前端维护历史，新会话清空。最多 20 条消息且受 4096-token 总窗口限制；不能只按字符数保证可发送。历史过长时提示用户另开会话，不隐式修改用户的历史内容。

## 4. 摘要与改写

在 `viewModelScope.launch` 的 `try/catch` 中调用：

```kotlin
val summary = api.process(ProcessRequest(
    operation = "summarize",
    text = selectedText,
    instruction = "提炼三条重点",
)).data.text

val rewritten = api.process(ProcessRequest(
    operation = "rewrite",
    text = selectedText,
    instruction = "改为礼貌的询问语气",
)).data.text
```

这两个操作使用 `data.text`。不要把 `extract_tasks` 传给该 Kotlin `process()` 方法，因为待办结果的类型不同。

## 5. 待办草稿与任务保存

```kotlin
val result = api.taskDrafts(TaskDraftRequest(
    source = TextSource(text = selectedText),
    referenceTime = originalMessageTimeIso8601,
    timezone = "Asia/Shanghai",
))
val drafts = result.data.drafts
```

`originalMessageTimeIso8601` 是原消息的时间，如 `2026-12-13T10:00:00+08:00`；没有可靠时间可传 null。

当前 `DayLensViewModel.prepareDraft()` 使用首行预填标题，是同步手动草稿流程。接入模型后，需要改为协程请求，并在成功拿到草稿后更新状态、进入确认界面；不能继续把同步 Boolean 返回值当成模型已经完成的信号。保留 `confirmDraft()` 确认后才写入 Room 的行为。

前端处理流程：

1. 发送用户选中的文本，保留原文，展示加载状态。
2. 空数组提示没有识别到待办；多项草稿供用户选择或逐项确认。
3. 展示 `title`、`detail`、`startsAt` / `dueAt`、地点、人数、预算，并展示 `missingFields`、证据和顶层 `warnings`。
4. 用户编辑并确认后，调用现有保存函数写入 Room；不能在接口成功回调中直接认定所有事项已确认。

如果当前任务实体只有 `title`、`detail`、`sourceText`、`referenceTime` 等字段，先把已确认的信息映射进去。输入的 `reference_time` 是消息解析参考，不能直接作为任务发生时间；任务时间应取用户确认后的 `starts_at` 或 `due_at`。需要可靠提醒时，应增加独立的开始 / 截止时间持久化字段。

## 6. 联调清单

1. 电脑访问 [health](http://127.0.0.1:8765/health)，确认 `ready`。
2. 模拟器浏览器访问 `http://10.0.2.2:8765/health`。
3. APP 加入密钥，发送一句问候，读取 `data.message.content`。
4. 发送两轮包含关联信息的聊天，确认客户端传回历史。
5. 测试摘要、改写、缺少参考日期的待办，以及 401 / 413 / 429 的页面提示。
6. 在控制台查看对应请求 ID、Token 和耗时；应用请求不需要再向监控页面上报聊天正文。

同机短文本通常需要几秒；待办提取可能需要几十秒。示例配置为 10 秒连接、150 秒读取、180 秒总超时，并关闭连接失败后的自动重复请求。
