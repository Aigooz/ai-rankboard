# Android 正式发布

## 三种产物不要混淆

| 位置 | 用途 |
| --- | --- |
| [主仓库 Releases](https://github.com/Aigooz/ai-rankboard/releases) | 用户下载、客户端检查更新和镜像回退的正式入口 |
| [旧签名暂存仓](https://github.com/Aigooz/ai-rankboard-updates) | 只用于迁移期的签名 APK 暂存，不再作为产品更新入口 |
| Actions 构建产物 | CI 的未签名 APK，仅用于开发验证，不作为正式安装包 |

Android 包名是 `com.ai.rankboard`。正式包必须继续使用原来的发布密钥，不能重新生成密钥替换；否则已有用户无法覆盖升级。私钥、密码、`keystore.properties` 不得提交 Git。现有正式签名证书的 SHA-256：

```text
47093e6d34cce8f3ee449637cb36083f0bb205b0f36d4d156b3286469035942c
```

## 版本规则

Android 公开版本只使用稳定 SemVer `MAJOR.MINOR.PATCH`，不带 `v`、前导零或预发布后缀。唯一版本源是 `android/app/build.gradle.kts` 顶部写死的三个常量：

```kotlin
val appVersionMajor = 0
val appVersionMinor = 24
val appVersionPatch = 4
```

每次公开版本只能按兼容性递增一个分量，不能跳号、回退或复用：

- 不兼容变更：`MAJOR + 1`，`MINOR` 和 `PATCH` 归零。
- 向后兼容的功能、数据来源或页面能力新增：`MINOR + 1`，`PATCH` 归零。
- 向后兼容的缺陷修复：仅 `PATCH + 1`。

`versionName` 和 `versionCode` 不得手写。构建脚本按以下公式生成，并限制各分量范围：

```text
versionName = MAJOR.MINOR.PATCH
versionCode = MAJOR * 1,000,000 + MINOR * 1,000 + PATCH
```

当前 `0.24.4` 对应 `24004`。`MAJOR` 最大为 `2099`，`MINOR` 与 `PATCH` 必须为 `0..999`；`0.0.0` 不允许发布，因为 Android 要求正的 `versionCode`。

这些规则被写死在软件里、无法绕过：Android 构建注册了 `verifySemanticVersion` 任务，`check` 和每个构建的 `preBuild` 都依赖它，版本不是严格 `MAJOR.MINOR.PATCH` 或公式不符时直接让构建失败；`scripts/prepare_release.py` 会严格解析版本、拒绝带 `v`、前导零或预发布后缀的写法，并检查 `CHANGELOG.md` 顶部版本与源码一致、顶部版本相对上一条记录恰好完成一次合法递增；发布工作流还会对照 GitHub 当前最新正式版再次校验递增。

iOS 的 `ios/project.yml` 是构建时版本镜像：`MARKETING_VERSION` 必须与 Android SemVer 相同，`CURRENT_PROJECT_VERSION` 必须与 Android `versionCode` 相同。当前即 `0.24.4 / 24004`；`scripts/prepare_release.py` 会同时校验 Android、iOS 和 `CHANGELOG.md`，任一处漂移都会阻止发布。

## 1. 准备源代码和签名包

1. 按上述规则只修改 `android/app/build.gradle.kts` 的三个版本常量，并在 `CHANGELOG.md` 顶部添加同版本记录。
2. 使用 JDK 17、Android SDK 35 和原发布密钥构建。`android/keystore.properties` 的字段为 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`，该文件仅保存在本地。
3. 执行验证并构建：

```powershell
cd android
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

Windows 中文路径可能导致测试 worker 类路径异常。此时把 `android/` 复制到纯 ASCII 路径构建，不要只建立路径联接。不要把签名文件上传到 Actions 日志或构建产物。

单测和 lint 不能代替安装验收：在可用的 Android 设备上验证从上一正式版覆盖安装，收藏/设置保留，榜单、详情、数据同步和更新中心可用。无法使用设备时必须在发布说明中注明未完成真机验收。

## 2. 迁移期签名暂存

把签名后的 `app-release.apk` 与更新后的 `app-update.json` 放入旧签名暂存仓，**在同一个提交中上传**。清单的 `versionName`、`versionCode`、`sha256`、`sizeBytes` 必须对应 APK，保留已有 iOS 字段。

这个仓库只承担一次兼容桥接：已安装的旧版客户端仍会读取这里的固定清单；新版客户端改读产品仓的 `releases/latest/download/app-update.json`。发布脚本会在验证暂存包后，把清单中的 APK 地址改写为产品仓 Release 资源。等旧版用户完成升级后，旧暂存仓即可归档。

```text
https://github.com/Aigooz/ai-rankboard/releases/latest/download/app-update.json
https://github.com/Aigooz/ai-rankboard/releases/latest/download/app-release.apk
```

主仓库的 `leaderboards.json` 才是当前官方榜单数据通道，和应用安装包分开更新。

## 3. 发布主仓库 Release

源代码和更新通道提交后，在主仓库 **Actions → Publish Android Release → Run workflow**，选择 `main` 直接运行。工作流不再接受手填版本号，而是从源码常量读取；发布工作流不接收私钥，它复用更新通道已经签名的正式包。

流程会：

1. 从源码读取 `MAJOR.MINOR.PATCH` 并计算 `versionCode`。
2. 对照 GitHub 当前最新正式版验证版本严格递增，运行发布脚本单测（含 Android、iOS、CHANGELOG 一致性检查）、Android 单测和 lint。
3. 从旧签名暂存仓下载清单及 APK，限制响应大小，比对源码版本、文件大小和 SHA-256，再把清单中的下载地址改写到产品仓 Release。
4. 用 Android SDK 校验 APK 包名、版本、原发布证书、zipalign、非 debuggable/testOnly，以及 min SDK 26 / target SDK 35。
5. 构建 job 以只读权限上传已验证资产；独立发布 job 才获取 `contents: write` 和 `GH_TOKEN`。
6. 创建指向本次源码提交的 `v<版本>` 标签和草稿 Release。
7. 上传 `app-release.apk`、`SHA256SUMS`、`app-update.json`，全部成功后公开 Release。

已经公开的同版本 Release 不会被覆盖；草稿可在修复失败原因后重跑。已存在但指向其他提交的标签会阻止发布，避免安装包和源代码错配。发布期间应避免并行修改更新通道中的 APK 和清单。

本地也可以执行准备和校验：

```powershell
python -m unittest discover -s scripts/tests
python scripts/prepare_release.py --print-version
python scripts/prepare_release.py --output dist/release
```

本地准备默认不再要求手填版本。签名、包名与对齐校验由工作流中的 SDK 工具完成。`dist/` 已忽略，不要把安装包提交主仓库历史。

## 4. 发布后验收

- 确认 [latest](https://github.com/Aigooz/ai-rankboard/releases/latest) 显示正确版本且 Assets 包含 APK。
- 从 Release 实际下载 APK，比对 `SHA256SUMS`，再次执行 `apksigner verify --verbose --print-certs`。
- 核对应用内清单仍可访问，且版本和哈希与 Release 相同。
- 检查 CI、网页部署、数据快照工作流，不把“工作流已触发”当成“已成功发布”。

失败时先保留上一正式版下载入口，不发布未完成的草稿，不通过更换密钥或关闭完整性校验来绕过错误。

## 数据快照发布

榜单数据不跟随 APK 版本发布，使用仓库根目录的 `leaderboards.json` 作为官方数据快照。一次发布同时写出六件套：

```text
leaderboards.json
leaderboards.json.sha256
leaderboards.manifest.json
leaderboards.manifest.json.sha256
leaderboards.status.json
leaderboards.status.json.sha256
```

发布前先校验榜单完整性，再执行模型身份审计；任一当前注册榜无可用数据、来源缺数据或存在阻断性身份冲突时，不替换上一份快照。业务指纹不变时复用主快照字节、revision 和生成时间；有业务变化或身份审计变化时递增 revision。状态、健康信息和首次发现时间不会为了制造“更新”而伪造上游发布时间。

`.github/workflows/snapshot.yml` 以 30 分钟为目标频率，在每小时第 17、47 分钟运行，并接受 `repository_dispatch` 的 `refresh-snapshot` 事件。每轮默认在榜单、资讯与模型目录刷新后执行一次有界发布日期维护，单轮最多处理 12 条缺失记录，避免把全量回填拖进时效刷新；手动运行可选择 `skip_release_dates` 跳过这一步。GitHub cron 不保证准时，外部事件也需要仓库外的触发方持有合适令牌；当前仓库配置了入口，但尚未接入固定触发服务。上线后应实际检查一次运行、目标目录同步、机器人的提交和 Pages 的 `workflow_run` 部署，不能只看到任务进入队列就判定成功。

网页、Android、iOS 先探测 manifest，再按 SHA-256 下载变化的快照；三端回到前台最多每 15 分钟检查一次。以上是前台检查与增量分发，不是 APNs/FCM 推送。后台 WorkManager 与系统省电策略仍可能导致延迟，不能承诺实时。
