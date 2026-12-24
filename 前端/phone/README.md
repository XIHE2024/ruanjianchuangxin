# 忆瞳 Android 独立版 1.0

交付文件为工作区根目录的《忆瞳-安卓独立版-1.0.apk》。包名 com.xihe.yitong。支持 Android 8.1 及以上的 64 位 ARM 或 x86_64 系统。建议预留 2 GB 存储空间。独立版与原有网页版、联调包使用不同的账号和数据。

## 安装和开启

1. 在手机文件管理器里打开签名 APK。首次运行点「创建账号」，设置本机密码。卸载或清除应用数据将删除本地账号、草稿、待办。
2. 进入「微信收件箱 → 前往授权」。系统通知使用权涵盖所有应用，代码只处理微信 com.tencent.mm 的新通知。仅在信任安装包时允许。返回收件箱点「绑定本机」，并在微信中允许新消息通知和通知详情。
3. 允许忆瞳在后台运行。先用「聊天文本 → 试试示例 → 用本机模型整理」检查离线推理，首次运行需释放约 397 MB 模型文件。标题栏显示「Qwen 离线可用」表示模型推理成功。出现「本地规则模式」时请检查存储和内存。
4. 收到含行动安排的通知后，打开收件箱核对并确认，或忽略。退出登录后仍会接收。停用时点「关闭接收」，也可撤销系统权限。不会读微信历史数据库、发送消息或上传云端。通知正文隐藏、静音、被合并、系统限制后台活动时会漏收。候选字段和原文节选在本机存储，过期项在下次打开收件箱或保存建议时清理。请勿在共用设备上绑定。

## 模型和运行方式

- 页面使用同级 yitong 项目的构建产物，通过 Android WebView 加载包内资源和本地接口。无互联网权限，无需桌面模型服务。
- 端侧模型来自 [Qwen3-0.6B 的 Unsloth Q4_K_M GGUF 量化版](https://huggingface.co/unsloth/Qwen3-0.6B-GGUF)。模型对候选片段做行动分类，明确的日程关键词或时间可以补充模型判断。日期、地点、标题来自中文解析规则。模型输入截取每段前 170 个字符，最多分析 8 段并返回 3 条。日期采用上海时区。模型与规则均可能误判。
- [llama.cpp](https://github.com/ggml-org/llama.cpp/tree/b6180) 编译为本地推理库。PP-OCRv4 ONNX 识别清晰的横排图片文字和视频关键帧，不做语音转写、动作识别或通用图片问答。
- APK 签名通过 v2、v3 验证。模拟器已实测注册、模型推理、确认保存、时间列表、图片和视频识字、通知设置跳转。尚未实测真实微信接收和 ARM 手机。

## 开发说明

在本工作区，独立版项目在 前端/phone。依赖资源和签名材料不进入 Git。网页修改后在 前端/yitong 执行 `npm.cmd run build -- --outDir ../phone/app/src/main/assets/web --emptyOutDir`。不使用电脑的 8768 端口。

本次使用 Android SDK 36、NDK 29、JDK 17 与 Gradle 8.13。外部模型和本地库保留在本机 DayLensLab/phone-tools。构建 APK 需在 app/libs 放置 ONNX Runtime Android 1.22.0 的 ort.aar，在 app/src/main/assets 放置 qwen.gguf、RapidOCR 目录下 ch_PP-OCRv4 的 det 与 rec ONNX 文件及相应许可证。qwen.gguf 的 SHA-256 为 ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a。native 目录用 Android NDK 的 CMake 工具链构建，LLAMA_SOURCE 指向 llama.cpp b6180，ANDROID_STL 设为 c++_static。将两个架构的 libyitong.so 放到 app/src/main/jniLibs 对应子目录。执行 Gradle 的 :app:assembleRelease，用 apksigner 签名并验证。升级需使用同一签名密钥。
