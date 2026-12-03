# 新增公开榜单数据来源声明

本项目是独立聚合客户端，与以下评测项目无隶属关系。成绩、名称和配置来自对应项目的公开仓库；未提供的模型许可、API 价格及上游发布时间不作推断。

## Aider Polyglot

- 项目与归属：Aider / Aider-AI；完整著作权及条款以原仓库许可证为准。
- 榜单：<https://aider.chat/docs/leaderboards/>
- 原始数据：<https://github.com/Aider-AI/aider/blob/main/aider/website/_data/polyglot_leaderboard.yml>
- 许可证：Apache License 2.0；原文：<https://github.com/Aider-AI/aider/blob/main/LICENSE.txt>
- 聚合处理：读取 `pass_rate_2` 百分比，保留模型推理配置和编辑方式；不将整次评测成本视作 API token 单价。相同分数按显示名称稳定排列，序号不表示有统计显著差距。

## EvalPlus

- 项目与归属：EvalPlus / evalplus；完整著作权及条款以原仓库许可证为准。
- 榜单：<https://evalplus.github.io/leaderboard.html>
- 原始数据：<https://github.com/evalplus/evalplus.github.io/blob/master/results.json>
- 许可证：Apache License 2.0；原文：<https://github.com/evalplus/evalplus.github.io/blob/master/LICENSE>
- 聚合处理：分别读取 HumanEval+、MBPP+ 的 `pass@1` 百分比，缺失成绩不补零。评测版本依据榜单公开说明，不把抓取时间作为上游更新时间。

以上仅说明新增来源；并非本项目自身的开源授权声明。原始许可证副本已随 APK 资产分发，并在网页保留 [Aider 许可证](../web/licenses/Aider-Apache-2.0.txt) 与 [EvalPlus 许可证](../web/licenses/EvalPlus-Apache-2.0.txt)。Apache License 2.0 正文见 <https://www.apache.org/licenses/LICENSE-2.0>。

## BFCL V4

- 项目与归属：UC Berkeley Gorilla / BFCL；完整著作权及条款以原仓库许可证为准。
- 榜单：<https://gorilla.cs.berkeley.edu/leaderboard.html>
- 原始数据：<https://gorilla.cs.berkeley.edu/data_overall.csv>
- 许可证：Apache License 2.0；原文：<https://github.com/ShishirPatil/gorilla/blob/main/LICENSE>
- 聚合处理：读取官方 CSV 的 `Overall Acc`，保留 FC、Prompt、thinking 等调用配置和同名并列名次；调用配置不同则视为不同成绩记录，不取模型在多种配置中的最好值。

## Terminal-Bench 4.1

- 项目与归属：Terminal-Bench / Laude Institute；完整著作权及条款以原仓库许可证为准。
- 榜单：<https://hub.harborframework.com/datasets/terminal-bench/terminal-bench/latest?tab=leaderboard&leaderboard=4-1-0>
- 原始数据：Harbor 官方 GitHub 仓库 `leaderboard/submissions/` 中的公开 JSON submissions。
- 许可证：Apache License 2.0；原文：<https://github.com/laude-institute/terminal-bench/blob/main/LICENSE>
- 聚合处理：保留 Agent、模型、推理档位和官方 95% 置信区间；缺少任一配置字段时拒绝整榜更新，不把 Agent 成绩写成模型独立能力。页面结构变化会让该来源失败并保留旧数据。

## OpenRouter 近期使用趋势

- 项目与归属：OpenRouter；完整著作权及条款以原始站点说明为准。
- 官方入口：<https://openrouter.ai/rankings>
- 数据范围：官方页面当前展示的使用周 Top 10，按处理的 tokens 降序排列；页面同时提供周环比。
- 聚合处理：同时读取页面卡片与 JSON-LD 排名，要求名次、模型名及顺序完全一致；只接受最近一周页面，严格拒绝未来日期、超过 7 天、数值异常或结构变化的数据。无法确认身份时不猜测。
- 口径：仅反映 OpenRouter 聚合网关内的 token 使用变化，**不代表模型能力、质量、市场份额或全球调用量**；不与能力榜分数混合，也不用于生成跨榜综合排名。

## OpenRouter 公共模型目录

- 项目与归属：OpenRouter；完整著作权及条款以原始站点说明为准。
- 官方目录：<https://openrouter.ai/api/v1/models>
- 聚合处理：读取公开目录中的模型标识、显示名称、厂商前缀、上下文长度和描述，用于发现尚未出现在能力榜中的模型；目录记录不生成成绩、名次或发布日期。
- 边界：目录出现只代表该模型已被 OpenRouter 公开索引，不代表它已进入任何能力评测，也不代表官方发布、可用地区或质量结论。目录抓取失败时保留已发现的目录记录，并继续发布已有成绩榜。
- 刷新：随快照轮次抓取；同一 canonical 模型归并为一个目录身份，同名目录项出现多个 upstream id 时保留确定性首项，不据此推断模型发布或质量。首次发现时间单独保留，不能当作模型发布日期。

## 手机与芯片硬件目录

- 官方规格：Apple、华为、OPPO、vivo、荣耀、Samsung、Xiaomi、Qualcomm、MediaTek 的公开产品页。参数只在页面明确披露时录入，保留来源链接与核验日期；缺失值保持“未获取”，不以常识、爆料或零售页补齐。
- 冲突处理：同一字段出现不同官方主值时，目录将该字段标记为冲突并暂不采用主值，同时保留每条来源；不以较多链接或较新抓取时间猜测正确值。
- 电商入口：京东、淘宝只提供按机型名称搜索的购买入口，`price` 保持为空；本项目不绕过登录、验证码或反爬，不以商品标题、详情页或比价结果推断官方规格。
- 第三方入口：安兔兔、DXOMARK、SOCPK、极客湾只保留原页链接和核验日期，不镜像其名次、分数或受限制数据，也不将这些结果改写成官方参数或 AI 模型能力分。
- 刷新口径：硬件目录随快照轮次做本地目录校验和幂等写入，但官方规格本身是人工核验目录，不是实时自动采集。上游改版、反自动化限制或网络失败时保留上次已核验数据。

## 手机与芯片新品雷达

- 在途线索来源：Apple Newsroom、Samsung Newsroom、Google Pixel Blog、MediaTek Press Room 四个厂商公开 RSS，以及 9to5Mac、9to5Google、Android Authority、GSMArena、SamMobile、GizmoChina、TechPowerUp 七个专业媒体 RSS。
- 证据分级：`rumor` 为传闻，最长保留 14 天；`reported` 为媒体明确报道，最长 21 天；`teased` 为厂商官方预热，最长 45 天；`announced` 为厂商官方发布，最长 45 天。过期线索不再作为当前新品显示。
- 产品识别：标题必须同时出现明确手机/芯片型号与发布、预热或报道意图；软件更新、固件、停更、复盘、评测、购买优惠、教程和假设性“如果/是否”标题会被排除。摘要只用于补充品牌、产品名和原文已公开的预期窗口，不能单独把普通新闻拉入雷达。
- 证据边界：新闻线索只生成 `hardware.upcomingSignals`。传闻、媒体报道和厂商预热不会回填手机或芯片规格、价格、上市日期，也不会生成发布日期；页面没有公开时间时明确显示“官方未公布”。
- 时效与降级：每次抓取并行访问各来源并保留逐源健康状态；来源全部成功为 `live`，部分失败为 `degraded`，缓存线索仍在有效期内但来源失败为 `stale`，没有通过校验的线索为 `empty`，无可用缓存为 `unavailable` 且不伪造新鲜度。GitHub Actions 以 30 分钟为调度目标，但仍然只是目标调度，不构成实时 SLA。
- 去重与引用：同一标题优先采用厂商官方来源；同型号发布层按证据等级、来源层级、是否带公开窗口和发布时间保留最强一条，数据库仍保留各来源原文记录。每条线索保留原始文章链接、来源主页、发布时间、抓取时间和到期时间。没有来源或无法回到原文的标题不会展示。
- 电商和第三方榜单边界：京东、淘宝只用于按型号搜索购买入口，绝不从商品页或排名补齐参数；极客湾、安兔兔、DXOMARK、SOCPK 为第三方评测入口，新品雷达不会将媒体推测或第三方测试结果改写为厂商参数。
- 目录范围：当前包含 8 台手机、3 颗芯片、222 条官方核验参数、9 个官方来源、6 个仅链接来源，以及 16 个京东/淘宝搜索入口。产品覆盖不是市场全量，新增产品必须带有可追溯的官方规格链接。
- 查询入口：某型号尚无官方参数或尚未进入当前线索时，可从手机目录发起京东、淘宝搜索；入口只带机型名称，不带价格、销量或其他未核验条件，也不把搜索结果写入设备目录。

以上仅说明来源与聚合边界；并非本项目自身的开源授权声明。原始许可证副本已随 APK 资产分发，并在网页保留 [Aider 许可证](../web/licenses/Aider-Apache-2.0.txt) 与 [EvalPlus 许可证](../web/licenses/EvalPlus-Apache-2.0.txt)。Apache License 2.0 正文见 <https://www.apache.org/licenses/LICENSE-2.0>。
