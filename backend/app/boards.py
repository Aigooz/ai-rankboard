"""Registry of leaderboard pages aggregated from public sources."""

AA = "aa_index"
ARENA = "arena_elo"
LIVEBENCH = "livebench"
SWE_BENCH = "swe_bench"
BENCHLM = "benchlm_index"
BENCHLEADER = "benchleader_index"

BOARDS = [
    {"slug": "overall", "name": "综合能力", "dimension": "overall", "score_type": AA, "path": "/leaderboards/overall"},
    {"slug": "coding", "name": "代码能力", "dimension": "coding", "score_type": AA, "path": "/leaderboards/coding"},
    {"slug": "agent", "name": "Agent 智能体", "dimension": "agent", "score_type": AA, "path": "/leaderboards/agent"},
    {"slug": "speed", "name": "生成速度", "dimension": "speed", "score_type": AA, "path": "/leaderboards/speed"},
    {"slug": "value", "name": "性价比", "dimension": "value", "score_type": AA, "path": "/leaderboards/value"},
    {"slug": "arena-text", "name": "Arena 写作盲测", "dimension": "writing", "score_type": ARENA, "path": "/leaderboards/arena/text/overall"},
    {"slug": "arena-code", "name": "Arena 代码盲测", "dimension": "coding", "score_type": ARENA, "path": "/leaderboards/arena/code/overall"},
    {"slug": "arena-agent", "name": "Arena 智能体盲测", "dimension": "agent", "score_type": ARENA, "path": "/leaderboards/arena/agent"},
    {"slug": "arena-vision", "name": "Arena 视觉理解", "dimension": "multimodal", "score_type": ARENA, "path": "/leaderboards/arena/vision/overall"},
    {"slug": "arena-search", "name": "Arena 搜索", "dimension": "search", "score_type": ARENA, "path": "/leaderboards/arena/search/overall"},
    {"slug": "arena-image", "name": "Arena 图像生成", "dimension": "multimodal", "score_type": ARENA, "path": "/leaderboards/arena/text-to-image/overall"},
    {"slug": "arena-video", "name": "Arena 视频生成", "dimension": "multimodal", "score_type": ARENA, "path": "/leaderboards/arena/text-to-video/overall"},
    {"slug": "livebench-overall", "name": "LiveBench 综合", "dimension": "overall", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "*", "release": "2026-06-25"},
    {"slug": "livebench-reasoning", "name": "LiveBench 推理", "dimension": "reasoning", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "Reasoning", "release": "2026-06-25"},
    {"slug": "livebench-coding", "name": "LiveBench 代码", "dimension": "coding", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "Coding", "release": "2026-06-25"},
    {"slug": "livebench-agentic-coding", "name": "LiveBench 智能体代码", "dimension": "coding", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "Agentic Coding", "release": "2026-06-25"},
    {"slug": "livebench-writing", "name": "LiveBench 语言", "dimension": "writing", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "Language", "release": "2026-06-25"},
    {"slug": "livebench-instruction-following", "name": "LiveBench 指令遵循", "dimension": "instruction", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "IF", "release": "2026-06-25"},
    {"slug": "livebench-math", "name": "LiveBench 数学", "dimension": "math", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "Mathematics", "release": "2026-06-25"},
    {"slug": "livebench-data-analysis", "name": "LiveBench 数据分析", "dimension": "analysis", "score_type": LIVEBENCH, "kind": LIVEBENCH, "category": "Data Analysis", "release": "2026-06-25"},
    {"slug": "swe-bench-verified", "name": "SWE-bench Verified", "dimension": "coding", "score_type": SWE_BENCH, "kind": SWE_BENCH, "swe_board": "Verified"},
    {"slug": "swe-bench-multilingual", "name": "SWE-bench 多语言", "dimension": "coding", "score_type": SWE_BENCH, "kind": SWE_BENCH, "swe_board": "Multilingual"},
    {"slug": "swe-bench-multimodal", "name": "SWE-bench Multimodal", "dimension": "multimodal", "score_type": SWE_BENCH, "kind": SWE_BENCH, "swe_board": "Multimodal"},
]

BOARDS.extend([
    {"slug": "aider-polyglot", "name": "Aider Polyglot", "dimension": "coding",
     "score_type": "aider_polyglot", "kind": "aider_polyglot", "source_id": "aider",
     "url": "https://aider.chat/docs/leaderboards/"},
    {"slug": "evalplus-humaneval-plus", "name": "EvalPlus HumanEval+", "dimension": "coding",
     "score_type": "evalplus", "kind": "evalplus", "source_id": "evalplus", "category": "humaneval+", "release": "HumanEval+ 0.1.10",
     "url": "https://evalplus.github.io/leaderboard.html"},
    {"slug": "evalplus-mbpp-plus", "name": "EvalPlus MBPP+", "dimension": "coding",
     "score_type": "evalplus", "kind": "evalplus", "source_id": "evalplus", "category": "mbpp+", "release": "MBPP+ 0.2.0",
     "url": "https://evalplus.github.io/leaderboard.html"},
    {"slug": "bfcl-v4", "name": "BFCL V4 函数调用", "dimension": "agent",
     "score_type": "bfcl", "kind": "bfcl", "source_id": "bfcl", "release": "bfcl-eval 2025.12.17",
     "url": "https://gorilla.cs.berkeley.edu/leaderboard.html"},
    {"slug": "terminal-bench-4-1", "name": "Terminal-Bench 4.1", "dimension": "agent",
     "score_type": "terminal_bench", "kind": "terminal_bench", "source_id": "terminal_bench",
     "release": "Terminal-Bench 4.1",
     "url": "https://hub.harborframework.com/datasets/terminal-bench/terminal-bench/latest"
            "?tab=leaderboard&leaderboard=4-1-0"},
    {"slug": "openrouter-weekly-usage", "name": "OpenRouter 近期使用趋势", "dimension": "usage",
     "score_type": "openrouter_usage", "kind": "openrouter_usage", "source_id": "openrouter",
     "url": "https://openrouter.ai/rankings"},
])

BOARDS.extend([
    {"slug": "benchleader-index", "name": "BenchLeader 模型指数", "dimension": "overall",
     "score_type": BENCHLEADER, "kind": "benchleader_index", "source_id": "benchleader",
     "url": "https://www.benchleader.com/"},
    {"slug": "benchlm-overall", "name": "BenchLM 综合指数", "dimension": "overall",
     "score_type": BENCHLM, "kind": "benchlm_index", "source_id": "benchlm",
     "category": "overall", "url": "https://benchlm.ai/"},
    *[
        {
            "slug": "benchlm-" + slug,
            "name": "BenchLM · " + name,
            "dimension": dimension,
            "score_type": BENCHLM,
            "kind": "benchlm_index",
            "source_id": "benchlm",
            "category": slug,
            "url": "https://benchlm.ai/",
        }
        for slug, name, dimension in [
            ("agentic", "Agentic", "agent"),
            ("coding", "Coding", "coding"),
            ("reasoning", "Reasoning", "reasoning"),
            ("multimodal", "Multimodal", "multimodal"),
            ("knowledge", "Knowledge", "knowledge"),
            ("multilingual", "Multilingual", "knowledge"),
            ("instruction", "Instruction Following", "instruction"),
            ("math", "Math", "math"),
        ]
    ],
])

for board in BOARDS:
    if board.get("kind") == LIVEBENCH:
        board["name"] = board["name"].replace("LiveBench ", "LiveBench 1.0 历史 · ")
        board["historical"] = True
        board["url"] = "https://livebench.ai/#/release/2026-06-25"

for board in BOARDS:
    if board.get("score_type") == AA:
        board["url"] = "https://artificialanalysis.ai/"
        board["retrieval_via"] = "ModelSage"
    elif board.get("score_type") == ARENA:
        board["url"] = "https://arena.ai/"
        board["retrieval_via"] = "ModelSage"

for slug, name, dimension, category in [
    ("overall", "综合", "overall", "*"),
    ("agent", "长期 Agent", "agent", "Long Agentic"),
    ("reasoning", "推理", "reasoning", "Reasoning"),
    ("coding", "代码", "coding", "Coding"),
    ("browser", "浏览器", "agent", "Browser"),
    ("data-analysis", "数据分析", "analysis", "Data Analysis"),
    ("research", "研究", "search", "Research"),
    ("design", "设计", "multimodal", "Design"),
]:
    BOARDS.append({"slug": "livebench-v2-" + slug, "name": "LiveBench 2.0 " + name,
                   "dimension": dimension, "score_type": "livebench_v2", "kind": "livebench_v2",
                   "source_id": "livebench", "category": category, "url": "https://livebench.ai/"})

BOARD_BY_SLUG = {b["slug"]: b for b in BOARDS}

_SOURCE_BY_KIND = {
    "livebench": "livebench",
    "livebench_v2": "livebench",
    "swe_bench": "swebench",
    "aider_polyglot": "aider",
    "evalplus": "evalplus",
    "bfcl": "bfcl",
    "terminal_bench": "terminal_bench",
    "openrouter_usage": "openrouter",
    "benchlm_index": "benchlm",
    "benchleader_index": "benchleader",
}
_SOURCE_BY_SCORE_TYPE = {
    "aa_index": "artificial-analysis",
    "arena_elo": "arena",
    "benchlm_index": "benchlm",
    "benchleader_index": "benchleader",
}


def source_id_for_board(board: dict) -> str:
    """Resolve one board's upstream identity without relying on call order."""
    source_id = board.get("source_id")
    if source_id:
        return str(source_id)
    kind = board.get("kind")
    if kind in _SOURCE_BY_KIND:
        return _SOURCE_BY_KIND[kind]
    score_type = board.get("score_type")
    if score_type in _SOURCE_BY_SCORE_TYPE:
        return _SOURCE_BY_SCORE_TYPE[score_type]
    return str(score_type or "unknown")
