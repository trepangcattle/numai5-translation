# numAi5 项目说明

面向 Android 5.0+（`minSdk 21`、`targetSdk 28`、`compileSdk 34`）的多供应商 AI 聊天与绘图客户端，纯 Java 17（配合 `coreLibraryDesugaring`）+ XML。

## 常用命令

- **构建 Release APK**（需 JDK 17 + Android SDK 34）：
  - Linux / macOS：`./gradlew assembleRelease`
  - Windows：`gradlew.bat assembleRelease`
  - 产物路径：`app/build/outputs/apk/release/numAi5-<versionName>-*.apk`
  - 签名：若存在 `app/release.keystore` 且设置了环境变量 `RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`，自动签名；否则产出未签名包。
- **构建 Debug APK**：`./gradlew assembleDebug`（Windows：`gradlew.bat assembleDebug`）
- **测试与检查**：仓库当前**无**自动化测试目录（`src/test` / `src/androidTest`）及独立格式化脚本；CI 构建见 `.github/workflows/build.yml`。

## 整体架构

- **UI 与状态机（`MainActivity` / `ui/`）**：
  - `MainActivity` 维护四变量模型状态机：`defaultModel`（持久化默认）→ `pendingModel` / `pendingLevel`（待发送临时选择）→ `lockedModel` / `lockedLevel`（发送瞬间锁定，回合结束解锁，临时切换不改默认）。
  - 独立页面：`SettingsActivity`（供应商与参数配置）、`ImageGenActivity`（独立 AI 绘图，不混入聊天记录）、`TuneActivity`（全局界面缩放与边距调整）、`ImagePreviewActivity`（大图预览）。
- **流式会话与后台任务**：
  - 聊天流式请求由进程级单例 `data/StreamSession` 托管：Activity 旋转重建后不断流并恢复轮询；进程被杀后不伪装仍在生成。`MainActivity` 通过定时轮询 `Message` 内容变化刷新列表。
  - AI 绘图由前台服务 `ImageGenService`（`foregroundServiceType="dataSync"`）在后台执行。
- **API 与协议层（`api/`、`api/protocol/`、`thinking/`）**：
  - `ApiService` 负责上下文裁剪、SSE 流式读取、400 自愈与历史图片占位替换。
  - `Protocols.of(provider, apiClient)` 按供应商分派协议：默认 `OpenAiProtocol`（OpenAI 兼容中转），魔搭走 `ModelScopeProtocol`。
  - `ThinkingMapper` 将统一四档思考等级（Low / Default / High / MAX）按标准模式或 NewAPI 方言映射为请求参数。
- **模型能力推断（`provider/`）**：
  - `/models` 返回的模型 ID 剥离前缀去重后，由声明式分词匹配引擎 `ModelRegistry` 推断能力位（思考、视觉、绘图、工具、历史回传 reasoning、max_completion_tokens、纯推理等）；用户手动勾选的标签永远优先于推断结果。
- **持久化与全局初始化（`data/`、`vision/`、`NumAi5App`）**：
  - `ChatManager` 使用 `AtomicFile` 原子写入聊天记录；`ContextTrimmer` 保留 system + 最近 12 个完整回合 + 字符预算裁剪；图片经 `ImagePicker` / `ImageCompressor` 压缩存至 `filesDir/images/`。
  - `NumAi5App` 在启动时后台预热 `MathRenderer`（LaTeX 字体），并捕获全局未处理异常写入 `filesDir/last_crash.txt`（供「关于」页查看）。

## 约定与坑

### 构建与混淆
- **`targetSdk 28` 与 Lint**：`lintVitalRelease` 会因 `targetSdk < 33` 报 `ExpiredTargetSdkVersion` 致命错误，`app/build.gradle` 已显式 `disable 'ExpiredTargetSdkVersion'`，不要移除。
- **R8 / Gson / LaTeX**：Release 开启 `minifyEnabled true` 和 `shrinkResources true`。被 Gson 反射读写的数据类须放在 `model` / `provider` / `data` 包下（或在 `app/proguard-rules.pro` 显式保留字段与无参构造）；`jlatexmath` 通过反射加载字体，必须整包 keep。
- **CI 环境**：GitHub Actions 不要使用 `android-actions/setup-android@v3`，直接用 ubuntu runner 自带的 `sdkmanager` 安装 `platforms;android-34` 和 `build-tools;34.0.0`。

### API 与模型兼容硬约束（详见 `DEVELOPMENT_CONSTRAINTS.md`）
- **`reasoning_content` 回传**：仅白名单模型（`ModelDef.keepReasoningInHistory`）在历史消息中回传，其余模型回传会 400；命中含 `reasoning_content` 的 400 时翻转开关重试一次。
- **思考等级映射**：`ThinkingLevel.DEFAULT` 必须显式发 `medium`（GPT-5.x 不发会默认 `none`）；标准模式 MAX→`high`，NewAPI 方言 MAX→`max`。
- **`max_tokens` 与 `temperature`**：o 系 / gpt-5 使用 `max_completion_tokens`；纯推理模型不发 `temperature`。
- **历史图片占位化**：仅当前回合 user 消息带 base64（必须用 `android.util.Base64.NO_WRAP`），更早历史替换为 `[图片]` 占位，持久化只存 `filesDir/images/` 下的文件名。
- **双通道思考去重**：`reasoning_content` 非空时跳过正文中思考标签解析，避免思考内容显示两遍。
- **其它协议细节**：`system` 消息永远为纯字符串 `content`；工具调用字段名为 `tool_call_id` 与 `delta.tool_calls`；`readTimeout` 保持 300s（推理首字节慢）。

### Android 5+ 兼容与 UI 适配
- **全局缩放与边距**：除 `TuneActivity`（自身固定 1.0 倍以防调坏无法恢复）外，新增 Activity 需接入 `UiSettings`：`attachBaseContext` 调 `UiSettings.wrap(base)`、`onPostCreate` 调 `UiSettings.applyMargins(this)`、`onResume` 调 `UiSettings.checkGeneration(this)`。
- **存储与安全**：`SharedPreferences` 一律用 `apply()` 不用 `commit()`；保持 `allowBackup="false"`；日志严禁打印 API Key。
- **权限与 TLS**：运行时权限按设备系统版本而非 `targetSdk` 处理（`ACTION_PICK` 的 `content://` 无需存储权限，`CAMERA` 在 Android 6+ 动态申请，导出走 SAF / `MediaStore.Downloads`）。Android 5.0–7.0 不信任 Let's Encrypt 的 ISRG Root X1；明文与用户 CA 兼容配置在 `res/xml/network_security_config.xml`。