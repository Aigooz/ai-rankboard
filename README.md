# AI 排行榜

[![CI](https://github.com/Aigooz/ai-rankboard/actions/workflows/ci.yml/badge.svg)](https://github.com/Aigooz/ai-rankboard/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/Aigooz/ai-rankboard)](https://github.com/Aigooz/ai-rankboard/releases/latest)

聚合 Artificial Analysis、Arena、LiveBench、BenchLM、BenchLeader、SWE-bench、BFCL、Terminal-Bench 与 OpenRouter 使用趋势的 AI 模型榜单，提供模型档案、发布日期、能力可视化、趋势、选型与对比。Android 离线优先，网页无需安装。

**[下载 Android 安装包](https://github.com/Aigooz/ai-rankboard/releases/latest/download/app-release.apk)** · **[打开网页版](https://aigooz.github.io/ai-rankboard/)** · [全部版本](https://github.com/Aigooz/ai-rankboard/releases) · [更新日志](CHANGELOG.md) · [反馈问题](https://github.com/Aigooz/ai-rankboard/issues)

## 下载与使用

| 平台 | 入口与要求 |
| --- | --- |
| Android | [正式 APK](https://github.com/Aigooz/ai-rankboard/releases/latest/download/app-release.apk)，Android 8.0+；版本见 [Releases](https://github.com/Aigooz/ai-rankboard/releases/latest) |
| 网页 | [GitHub Pages](https://aigooz.github.io/ai-rankboard/)，现代浏览器直接使用 |
| iOS | 提供 [源码](ios/) 和 [构建工作流](https://github.com/Aigooz/ai-rankboard/actions/workflows/ios.yml)，iOS 17+；产物未签名，不是可直接安装的正式版 |

GitHub Release 下载不畅时，可使用更新清单中的镜像地址；网页及下载服务受网络环境影响。

安装时选择 `app-release.apk`，不是 GitHub 自动生成的 **Source code (zip)**。首次安装需要 Android 的“允许安装未知应用”授权。官方新版沿用原签名，可覆盖升级，无需先卸载旧版。

### 最近更新

- **0.23.0**：全面加固快照与更新下载安全，加入 HTTPS/重定向校验、响应大小限制、严格快照结构校验、Room 事务和缓存一致性修复；改进 Web 可访问性与异步竞态、Android 图表与收藏体验、iOS 更新与缓存可靠性，并强化签名 APK 发布门禁。严格 SemVer 从 `0.22.0` 升为 `0.23.0`，对应 `versionCode 23000`。
- **0.22.0**：Android 改为石墨底、玉石绿、琥珀与玫红数据层级，提升卡片和选中态对比；模型详情新增按榜内名次定位的能力地图、百分位位置尺、来源色标与完整分组成绩，价格使用独立琥珀信息块。严格 SemVer 从 `0.21.0` 升为 `0.22.0`，对应 `versionCode 22000`。
- **0.21.0**：真实榜单扩展至 47 张、13 个来源，接入 BenchLM 9 个分类榜与 BenchLeader 指数；移除日期前的“发布”前缀，重做完整模型档案页，并修复筛选、标签和窄屏按键溢出。版本治理改为严格 SemVer，`versionCode` 由版本常量强制计算为 `21000`。
- **0.20.36**：Android 重做冷灰、石墨、钴蓝与暖琥珀视觉体系，重绘桌面图标、启动页和深色主题；移除旧墨绿色块，并完成亮色、暗色和 320dp 窄屏布局验收。

- **0.20.35**：Android 本地快照索引改为按榜单懒加载，首页只构建当前榜数据，模型搜索索引独立按需建立；修复首次启动扫描全部榜单和模型造成的卡顿。

- **0.20.34**：应用回归纯 AI 模型排行，移除手机、芯片、设备目录与新品雷达；首页、榜单、选型、详情和对比统一展示可追溯发布日期，缺失时明确显示“发布日期待核实”，不拿抓取时间冒充。

- **0.20.33**：重做 Android 手机端五等分底栏、榜单切换、筛选区和操作按钮，修复窄屏与大字体下的控件错位。

- **0.20.32**：移除 LiveBench 2.0 模型名称后的重复版本标记，并清理快照中的历史显示值；榜单标题与评测版本仍保留。

- **0.20.31**：优化 Web 搜索、榜单详情索引与数字格式化；Android 本地索引复用并将榜单分页/详情计算移到后台；后端在同一刷新轮次复用 LiveBench、SWE-bench、EvalPlus 的相同源数据。各榜数据与原名次、评测口径保持独立。

- **0.20.30**：使用趋势移至独立“趋势”页；搜索兼容 `GPT6.2`、`GPT-6.2` 与全角输入。接入 LiveBench 2.0 当前题集的 8 个榜单，1.0 明确标记为历史题集；快照目标频率提升为每 30 分钟，成功榜独立更新，并修复快照成功后网页未自动部署的问题。抓取频率不等于上游发布频率，不承诺实时。

- **0.20.29**：退休固定历史版本的 Stanford HELM Classic，改用 OpenRouter 官方近期周 token 使用趋势；新增“使用趋势”专用视图，展示周使用量、量条、周环比与上游更新日期，并明确它不代表模型能力、质量、市场份额或全球调用量。同步清理旧数据库中的 HELM 数据，严格拒绝超过 7 天的上游页面。

- **0.20.26**：榜单同步先校验再下载，未变化时跳过整份快照下载；官方源改用 GitHub 原始地址并自动切换镜像，连接超时缩短，失败可重试。

- **0.20.25**：修复中转站 401 后无法读取公开模型列表，兼容 New API 定价目录，无需访问密钥。

- **0.20.24**：详情突出主要成绩，次要资料折叠；首页完整显示快照日期，趋势实际内容优先，历史说明默认折叠。

- **0.20.23**：完善模型详情规格、逐榜真实成绩、价格记录与同厂商跳转；支持暂无成绩的模型资料页，雷达默认折叠。

- **0.20.22**：移除过时的 HLE 评分榜，保留 HLE 测评说明与公开示例入口。
- **0.20.21**：修复更新下载被"过慢"误打断的问题；HLE 首页直达入口与推理榜优先排序。
- **0.20.20**：新增 HLE（Humanity's Last Exam）测评，官网公开的原版 9 条与 HLE-Diamond 8 条成绩，附测评说明与官方公开示例题。
- **0.20.19**：行业资讯应用内原生阅读，不再依赖 WebView/iframe；正文随快照抓取，最新 6 篇可原生阅读，其余显示未获取并可打开原文。
- **0.20.18**：说明默认精简为一行、点击展开；修复来源筛选；新增 Aider Polyglot、EvalPlus HumanEval+ 和 MBPP+ 三张真实榜单，网页排名优先显示。

- **0.20.17**：Android 完善榜单来源、指标、版本、过期与失败状态及历史观测；网页新增收藏和独立对比；后端保留真实抓取历史。

- **0.20.16**：更新中心默认连接官方源，无需填写地址；榜单同步与应用升级分别设置提醒，完善检查状态、通知权限及安装授权流程。
- **0.20.15**：Android 新增国内/国外模型筛选，可与搜索、厂商、许可等条件组合。
- **0.20.14**：更新 Android 自适应及单色启动图标。
- **0.20.13**：接入 LiveBench 八类榜单，网页增加多维能力矩阵。

完整历史见 [CHANGELOG](CHANGELOG.md)。

## 功能与平台

Android 的「纪年」从 2024 年起按月浏览模型，可按年份、来源筛选，或搜索模型与供应商。榜单档案展示各版本评测、排名和采集日期，保留日期待核实的记录。随包 Models.dev 目录提供平台模型及以美元计的输入、输出报价。同一模型可有多个供应商条目，报价日期表示采集时间。旧榜单仅保留已存的历史记录，每榜最多 12 期、每期最多 100 条。新采集也保存当期可用报价。

维护目录数据可运行 `node scripts/refresh_chronicle_catalog.mjs`。目录来源见 [Models.dev](https://models.dev/)，许可随 Android 安装包提供。

| 功能 | Android | 网页 |
| --- | --- | --- |
| 多维榜单、搜索与筛选 | 支持，含国内/国外归属筛选 | 支持，具体筛选项与 Android 有差异 |
| 模型详情、成绩与价格 | 支持 | 支持 |
| 模型发布日期 | 首页、榜单、选型与详情展示可靠发布日期；缺失时显示“发布日期待核实” | 榜单、全量模型、选型与详情展示发布日期及出处，绝不以抓取时间补位 |
| 能力雷达、分数可视化 | 支持 | 支持，含 LiveBench 能力矩阵 |
| 趋势与选型 | 支持 | 支持 |
| 独立模型对比、收藏 | 支持 | 支持本机收藏与最多 4 个模型逐榜对比；浏览器存储不可用时仅本次会话有效 |
| 离线缓存 | 支持 | 页面及快照仍需联网加载；收藏不等于离线缓存 |
| 榜单解释与数据状态 | 支持来源徽标、指标、版本和抓取状态 | 当前榜上下文固定展示来源、单位、版本、记录数和抓取时效，详细来源与历史可展开 |
| 中转站地址历史 | 支持下拉选择，不保存访问密钥 | 暂未提供 |
| 后台数据检查、应用升级 | 支持 | 无 APK 安装流程 |

各平台独立实现，并非所有设置完全一致。不同评测的分数尺度、版本和时间不同，不应直接把跨榜分数当成同一标准。

## 数据与更新

当前后端注册 **47 个榜单**、**13 个来源**：Artificial Analysis 5 个、Arena 7 个、LiveBench 2.0 当前题集 8 个及 1.0 历史题集 8 个、BenchLM 综合与 8 个分类、BenchLeader 1 个、SWE-bench 3 个、Aider Polyglot 1 个、EvalPlus 2 个、BFCL 1 个、Terminal-Bench 4.1 1 个、OpenRouter 使用趋势 1 个；另保留 Humanity's Last Exam（HLE）参考资料源。AA/Arena 当前经 ModelSage 镜像读取，界面会同时标明上游身份与镜像关系。LiveBench 2.0 每轮从官网发现当前 release，使用该版本官方权重；未知结构不会切回旧题集冒充新数据。OpenRouter 仅在“趋势”展示平台周 token 用量，不代表模型能力、质量、市场份额或全球调用量。各来源不混合分数生成统一排名。本站不是评测机构官方客户端；商用前请确认上游条款。

模型发布日期仅采用上游模型页明确提供的 `releaseDate` 或可核验的同一来源证据。同一基础型号的多个推理配置只有在所有已知日期一致时才安全继承；来源冲突、只有目录发现时间或日期无法确认时保持“发布日期待核实”。例如 Qwen4 Max 及其 xHigh 配置均显示 `2026-11-16`，出处保留在模型详情。抓取时间、首次发现时间和发布日期是三个独立概念，前端不会用前两者冒充发布日期。详细边界见 [数据来源说明](docs/DATA_SOURCES.md)。

**榜单数据更新**与**应用版本升级**是两条独立通道：

- 主仓库的 `leaderboards.json` 为官方快照，并同时发布轻量 manifest、状态文件和 SHA-256 校验文件。网页、Android、iOS 先探测 manifest，仅在 revision 更新或数据哈希变化时下载主快照；业务内容未变化时复用原快照字节，避免无意义的整包传输和客户端重载。
- [快照工作流](https://github.com/Aigooz/ai-rankboard/actions/workflows/snapshot.yml)计划每小时第 17、47 分钟抓取，也支持 `repository_dispatch` 的 `refresh-snapshot` 外部即时触发。GitHub 调度可能延迟，上游未必有新数据，不保证 30 分钟级 SLA；外部触发入口已经具备，但目前尚未接入固定的触发方。
- 不同来源并行抓取，同一来源的多个榜单复用一次下载并顺序写入；刷新锁会拒绝重叠的管理请求，并跳过重叠的定时任务。快照成功后显式触发网页重新部署，因为机器人使用 `GITHUB_TOKEN` 推送不会自动触发普通 `push` 工作流。
- 每轮发布在榜单、资讯与模型目录刷新后，执行最多 12 条缺失发布日期补全，避免全量回填拖慢常规时效任务；手动运行可显式跳过该维护。补全失败不影响已有成绩发布，缺失日期仍保持未知。
- OpenRouter 公共模型目录会提前纳入尚无榜单成绩的模型，保留首次发现时间，并明确标记其目录来源和“无成绩”状态；目录发现不是能力评分，也不会伪造发布时间或分数。目录抓取失败只影响新模型发现，回退到已有目录后仍可发布成绩榜。
- Android 更新中心已内置官方地址。可立即同步榜单、检查应用版本，分别管理数据提醒和应用升级提醒，不需要手动填写 URL。网页、Android 和 iOS 回到前台时最多每 15 分钟检查一次远端 revision，检查节流不把文件生成时间当成上游评测更新时间。
- 后台任务受系统省电、强行停止、网络等限制，**不是服务器实时推送**。当前没有 APNs/FCM 服务端推送；系统通知需要通知权限，关闭提醒仍可手动检查。
- 下载快照会校验 SHA-256 和结构，并拒绝 revision 或生成时间更旧的镜像；APK 会校验哈希、包名和版本，并交给 Android 系统安装器确认。网络或数据校验失败时保留可用缓存，不以失败内容替换它。

“快照生成时间”“某榜单抓取时间”“上游评测版本”不是同一个概念。抓取成功不意味着上游成绩刚刚发布，不能保证榜单实时变化。

### 如何阅读榜单与变化

- 分数只在同一榜单、同一评测版本下比较，不将 Arena 分、LiveBench 分与其他能力指数相加生成“统一总分”；缺失成绩显示为未知，而不是 0 分。
- 网页版榜单以当前来源和当前榜单为第一展示语境，先显示来源、指标单位、评测版本、榜单记录数与最近成功抓取时间，再按该榜原始名次列出模型；来源筛选下的概览统计也只基于当前榜，避免混入其他榜的成绩。
- 榜单页默认仅显示紧凑的来源、抓取日期和必要状态；完整说明通过网页展开入口或 Android“详情”打开，不再常驻占据榜单首屏。说明中保留原始来源、指标含义和评测版本。未采集到的上游更新时间或版本明确显示为未知；LiveBench 的配置版本不是本站抓取日期。
- 榜单按“当前榜单一语境”展示：先选择来源，再显示该来源的榜单、指标单位、评测版本、记录数和成功抓取时间；不会把不同来源按名次做统一总榜。OpenRouter 使用趋势单独展示上游页面日期；它没有能力评测版本，也不会把抓取时间当作上游日期。
- 抓取数据超过 48 小时会提示可能陈旧，含义是本站缓存年龄，不代表上游 48 小时没有更新。成功榜独立更新；失败榜保留原成功时间、版本和分数，并标注失败/过期，整份数据状态为 degraded。全榜失败，或任一当前注册榜既无成功数据也无可用缓存时，拒绝替换整份快照；不会将缺失数据冒充空榜或最新结果。
- 新版导出快照带有可选健康信息和成功抓取历史。历史从实际采集开始积累，每榜最多保留 12 次、每次前 100 个模型；旧快照没有历史时不推算历史，首次采集不显示升降。
- 历史名次变化只比较同榜且相同已知评测版本；版本未知或发生切换时仅展示抓取记录，不推断能力提升。大幅模型数或名次变化属于复核提示，不等同于数据错误。
- 网页收藏及对比选择仅存储于当前浏览器，不上传、不跨设备同步；清除网站数据会移除记录。中转站工具仍为 Android 独有；iOS 同步调整榜单、趋势与搜索，仍需自行签名安装。


## 常见问题

**为什么以前在 GitHub 找不到安装包？** 之前安装包只放在独立更新通道，主仓库没有正式 Release。现在产品源码、更新清单和正式 APK 统一由本仓库 [Releases](https://github.com/Aigooz/ai-rankboard/releases) 提供；Actions 的未签名测试产物不作为正式安装包。

**为什么没有更新通知？** 先在更新中心手动检查，确认通知总开关及分类权限；系统禁止后台运行或强行停止应用时，定时检查可能延后。关闭提醒不会关闭手动检查。已安装最新版时不会提示新版本。

**数据日期没变化怎么办？** 查看来源和检查结果，手动同步后仍旧，可能是上游尚未更新或抓取失败。反馈时请提供版本、榜单名称、数据时间和来源链接。

**iOS 的 IPA 能直接安装吗？** 不能。当前工作流输出未签名开发产物，需要自行完成 Apple 签名与分发，不是 App Store/TestFlight 发行版。

## 开发

```text
android/              Kotlin + Jetpack Compose / Room / WorkManager
ios/                  iOS 客户端与 XcodeGen 配置
web/                  无需构建的静态网页
backend/              FastAPI、来源解析、SQLite 与快照导出
scripts/              正式发布准备与校验
.github/workflows/    CI、网页部署、快照同步、iOS 构建、Android 发布
docs/RELEASING.md     签名、兼容升级与正式发版说明
```

### Android

用 Android Studio 打开 `android/`。需要 JDK 17、Android SDK 35；包名 `com.ai.rankboard`，minSdk 26。

```powershell
cd android
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

没有本地发布密钥时构建的是未签名 release，不能拿它覆盖正式版。正式发布必须沿用原密钥，详见 [发布指南](docs/RELEASING.md)。Windows 中文路径出现测试 worker 异常时，复制到纯 ASCII 路径构建。

### 网页

```powershell
npx --yes http-server web -p 8080 -c-1
```

访问 `http://127.0.0.1:8080`。也可使用能正确返回 JavaScript MIME 的其他静态服务器；部分 Windows 的 Python 静态服务器会将 `.js` 返回为 `text/plain`。推送 `main` 后由 [Deploy Web](https://github.com/Aigooz/ai-rankboard/actions/workflows/pages.yml) 自动部署。

### 后端

```powershell
cd backend
python -m pip install -r requirements.txt
python -m unittest discover -s tests -t .
python run.py
```

本地 API 地址 `http://127.0.0.1:8000`，接口文档 `/docs`。主要接口为 `/v1/meta`、`/v1/leaderboards`、`/v1/models`。对外部署前设置 `ADMIN_TOKEN`，管理刷新请求使用 `X-Admin-Token`，不要把默认空令牌配置暴露在公网。

导出快照：在 `backend/` 执行 `python -m app.snapshot ../leaderboards.json`，同时生成主数据、状态和 manifest 的 SHA-256 文件。发布脚本会先做身份冲突审计并保留旧快照，自动发布逻辑见 `.github/workflows/snapshot.yml`。

## 维护

[贡献指南](CONTRIBUTING.md) · [安全说明](SECURITY.md) · [正式发布与验证](docs/RELEASING.md) · [Actions 状态](https://github.com/Aigooz/ai-rankboard/actions)

仓库未提供开源许可证授权声明；公开可见不等于自动获得任意复制或商用授权。第三方榜单数据权利归相应来源所有。
