# Batch Renamer / 批量重命名

一个轻量、离线、原生 Android 批量文件重命名工具。通过 Android 官方存储访问框架（SAF）读取用户主动选择的文件夹，按自增编号规则重命名文件，并在写入前提供完整的预览与冲突检查。

## 功能

- **选择文件夹**：调用 Android 系统文件选择器，只获取用户所选择文件夹的访问授权。
- **文件列表**：显示文件名、扩展名和文件大小，支持手动刷新。
- **三种命名模式**：
  - 纯数字：`1.jpg`、`2.jpg`、`3.jpg`
  - 自定义前缀：`Chapter_1.jpg`、`Chapter_2.jpg`
  - 固定数字位数：`001.jpg`、`002.jpg`
- **自定义参数**：前缀、起始数字、递增步长、补零位数、是否保留原扩展名。
- **自然排序**：名称升序/降序均按自然数比较，例如 `5_1 → 5_2 → 5_10 → 5_100`，不会出现逐字符排序的错误结果。另支持原始顺序。
- **预览确认**：执行前列出每一条“原文件名 → 新文件名”的对应关系。
- **安全拦截**：目标名称与文件夹内已有项目冲突时，整批禁止执行，不会覆盖任何文件。
- **原子式执行**：先将整批文件改为临时名称，再改为目标名称；任一步失败自动回滚，不会产生半完成状态。
- **执行结果**：显示成功与失败数量，并在当前会话内提供“撤销上一次重命名”。
- **中文 Material 3 界面**，适配浅色与深色模式，支持手机竖屏。

## 使用说明

1. 安装 `release/BatchRenamer.apk`。
2. 打开应用，点击“选择文件夹”，在系统选择器中进入目标文件夹并点击“使用此文件夹”。
3. 按需选择命名模式，填写前缀、起始数字、递增步长和数字位数。
4. 选择排序方式。
5. 点击“预览重命名”，核对原名称与新名称。
6. 点击“执行重命名”，在确认对话框中确认。
7. 执行完成后可点击“撤销本次”恢复原名称；也可以之后使用页面底部的“撤销上一次重命名”按钮。

> 撤销记录仅保留当前应用会话中的最近一次批量操作，关闭应用后不会持久化。

## 安全机制说明

- 目标名称已存在于所选文件夹时会显示为冲突，并禁用执行按钮。
- 同一批文件互换名称、A→B 且 B→A 等正常场景会通过临时名称分两阶段完成，不视为冲突。
- 仅在预览生成后、用户再次点击执行并在确认对话框中确认后才会写入文件。
- 重命名失败时保留原始文件，并尝试回滚已完成的步骤。
- 不申请 `MANAGE_EXTERNAL_STORAGE`，不声明网络权限，不收集、不上传任何数据。

## 隐私与权限

应用没有联网能力，没有账号系统，也不包含分析或广告 SDK。文件访问完全依赖 SAF 的逐文件夹授权；卸载应用或撤销授权后，应用将无法继续访问对应文件夹。

## 构建项目

### 环境要求

- Android Studio（Ladybug 或更新版本）
- JDK 17（本项目使用 JDK 17.0.2 构建）
- Android SDK Platform 35、Build Tools 36.0.0
- Gradle 8.9（仓库已包含 Gradle Wrapper）

### 命令行构建

Windows：

```bat
set JAVA_HOME=D:\SoftwareDevelopment\.tools\jdk17\jdk-17.0.2
set ANDROID_HOME=D:\Android\Sdk
gradlew.bat :app:assembleRelease
```

macOS / Linux：

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :app:assembleRelease
```

构建产物位于：

```text
app/build/outputs/apk/release/app-release.apk
```

将其复制为 `release/BatchRenamer.apk` 即可分发。项目已配置 `keystore/release.jks` 作为开发签名；正式上架应用商店前应替换为自己的发布密钥，并妥善保管。

### 运行测试

```bat
gradlew.bat :app:testDebugUnitTest
```

测试覆盖自然排序、三种命名模式、冲突规划、大小写冲突、文件互换、两阶段提交、回滚与撤销等核心逻辑。

## 项目结构

```text
BatchRenamer/
├── app/
│   ├── src/main/java/com/batchrenamer/app/
│   │   ├── data/          # SAF 文件夹读取、两阶段重命名引擎
│   │   ├── domain/        # 命名规划、自然排序、数据模型
│   │   ├── ui/            # Jetpack Compose 界面与 ViewModel
│   │   └── MainActivity.kt
│   ├── src/main/res/      # 主题、图标、字符串
│   └── src/test/          # JVM 单元测试
├── gradle/wrapper/
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

## 已知限制

- 仅处理所选文件夹第一层的文件，不递归处理子文件夹；文件夹本身不会出现在文件列表中。
- 不同文件提供方对重命名的支持程度不同；若 DocumentsProvider 拒绝操作，应用会显示失败原因并回滚本批修改。
- 前缀限制 80 个字符，数字位数限制 0–12 位，文件名 UTF-8 长度限制 240 字节。
- 撤销只保留最近一次批量操作，且仅在当前会话中可用。

## 技术栈

Kotlin 2.0.21、Jetpack Compose（Material 3）、AndroidX Lifecycle/ViewModel、Kotlin Coroutines、Storage Access Framework。最低 API 26，编译与目标 API 35。
