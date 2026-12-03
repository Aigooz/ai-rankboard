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

## AI 模型发布日期

- 来源：只读取模型来源页中明确提供的 `releaseDate` 结构化字段；不采用 `datePublished`、`dateModified`、页面抓取时间或首次发现时间。OpenRouter 目录记录只用于发现模型，不生成发布日期。
- 解析边界：日期必须是有效的完整 `YYYY-MM-DD`。一个模型页出现多个互相冲突的日期时不作选择，继续保持未知；来源链接必须使用公开的 HTTPS 或 HTTP 地址，不能含用户凭据或空白字符。
- 配置继承：仅允许 `xhigh`、`high`、`medium`、`low`、`max`、`non-reasoning`、`reasoning` 等明确评测配置的型号继承基础型号日期；基础型号必须存在且所有已知可信日期一致。相似名称、不同代数或无法确认真实身份的型号不会继承。
- 展示：首页 TOP 3、完整榜单、最近发布、模型详情与同榜对比均显示“发布 YYYY-MM-DD”；数据不足时显示“发布日期待核实”，不以零值、抓取日期或估算值占位。
- 覆盖：综合能力（116/116）、代码能力（186/186）、Agent 智能体（212/213）、生成速度（325/325）与性价比（51/51）当前榜单记录均已有发布日期。其余评测榜中的部分历史模型暂时缺少可靠日期，前端会逐条明确待核实，不影响其原始成绩展示。
- 验证示例：Qwen4 Max 及 Qwen4-Max（xHigh）均记录为 `2026-11-16`，出处为 <https://modelsage.cn/model/alibaba-qwen4-max>。

以上仅说明来源与聚合边界；并非本项目自身的开源授权声明。原始许可证副本已随 APK 资产分发，并在网页保留 [Aider 许可证](../web/licenses/Aider-Apache-2.0.txt) 与 [EvalPlus 许可证](../web/licenses/EvalPlus-Apache-2.0.txt)。Apache License 2.0 正文见 <https://www.apache.org/licenses/LICENSE-2.0>。
