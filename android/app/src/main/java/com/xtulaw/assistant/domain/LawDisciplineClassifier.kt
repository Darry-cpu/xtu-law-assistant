package com.xtulaw.assistant.domain

/**
 * 中国法学 12 大标准学科加权分类与 AI 幻觉纠偏引擎（与云端 src/parsers/cfp-yuanbao.ts、桌面端 lawDisciplineClassifier.ts 100% 同步）：
 * - 标题与主办方命中权重 +5，正文/征稿要求命中权重 +1；
 * - 专门防范大模型照抄提示词模板无脑输出「民商法」：仅当文本确实出现民商法要素时才采信 AI 的「民商法」标签。
 */
object LawDisciplineClassifier {

    val STANDARD_DISCIPLINES: List<String> = listOf(
        "宪法行政法",
        "民商法",
        "刑法",
        "诉讼法",
        "数字法",
        "经济法",
        "知识产权",
        "国际法",
        "环境资源法",
        "社会法",
        "法理法史",
        "法学综合"
    )

    private val RULES: List<Pair<String, List<String>>> = listOf(
        "宪法行政法" to listOf(
            "宪法", "行政法", "行政诉讼", "行政复议", "行政处罚", "行政许可", "行政协议",
            "法治政府", "政府治理", "依法行政", "司法行政", "国家治理", "监察法", "纪检监察",
            "人权", "立法法", "地方立法", "基层治理", "社会治理", "国家赔偿", "政务公开", "公法", "行政执法"
        ),
        "民商法" to listOf(
            "民法", "商法", "民商", "民法典", "合同法", "合同编", "侵权责任", "侵权法",
            "公司法", "公司治理", "破产法", "破产重整", "婚姻家庭", "继承法", "物权",
            "担保法", "人格权", "信托法", "票据法", "保险法", "证券法", "股权", "债权", "商事"
        ),
        "刑法" to listOf(
            "刑法", "犯罪", "刑事", "量刑", "认罪认罚", "监狱法", "刑罚",
            "国家安全", "反腐", "受贿", "渎职", "涉黑", "禁毒", "死刑", "正当防卫", "刑民交叉"
        ),
        "诉讼法" to listOf(
            "诉讼法", "民事诉讼", "刑事诉讼", "行政诉讼", "民诉", "刑诉", "行诉",
            "仲裁", "证据法", "执行法", "强制执行", "调解", "司法制度", "司法改革",
            "检察", "审判", "法律监督", "侦查监督", "枫桥经验", "公证", "法律适用", "律师制度"
        ),
        "数字法" to listOf(
            "人工智能", "AI", "大模型", "生成式", "数据法", "数据治理", "数据权益", "数据安全",
            "数字法", "数智", "算法", "网络法", "网络安全", "平台治理", "隐私", "个人信息",
            "区块链", "自动驾驶", "法律科技", "智慧司法", "科技法", "信息法", "数字经济"
        ),
        "经济法" to listOf(
            "经济法", "反垄断", "反不正当竞争", "竞争法", "金融法", "金融法治", "财税", "税法",
            "营商环境", "消费者权益", "市场监管", "宏观调控", "新质生产力", "法经", "法治企业", "企业合规", "银行法"
        ),
        "知识产权" to listOf(
            "知识产权", "版权", "著作权", "专利", "商标", "商业秘密", "地理标志", "AIGC"
        ),
        "国际法" to listOf(
            "国际法", "涉外法治", "跨境", "海商", "海洋法", "WTO", "国际商事", "国际投资",
            "国际仲裁", "一带一路", "自贸区", "自贸港", "国际私法", "国际经济法", "国际公法", "粤港澳大湾区"
        ),
        "环境资源法" to listOf(
            "环境法", "环境资源", "生态环境", "生态文明", "长江保护", "黄河保护", "环境保护",
            "环保", "双碳", "碳排放", "气候变化", "能源法", "自然资源", "矿产资源", "水利", "绿色法治"
        ),
        "社会法" to listOf(
            "劳动法", "劳动关系", "新就业形态", "社会保障", "社会法", "工会",
            "未成年人保护", "妇女权益", "老年人权益", "卫生法", "医事法", "医疗法", "教育法", "体育法"
        ),
        "法理法史" to listOf(
            "法理", "法史", "法律史", "法律文化", "法治文化", "红色法治", "法哲学",
            "习近平法治思想", "自主法学知识体系", "法学教育", "法治人才", "法学方法论", "法社会学", "中华优秀传统法律文化"
        )
    )

    fun normalizeTag(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty() || s.equals("null", ignoreCase = true)) return null
        if (s in STANDARD_DISCIPLINES) return s
        return when {
            Regex("宪法|行政法|监察|公法|立法|人权|司法行政").containsMatchIn(s) -> "宪法行政法"
            Regex("民商|民法|商法|公司|破产|合同|物权|侵权|婚姻").containsMatchIn(s) -> "民商法"
            Regex("刑法|刑事|犯罪|监狱").containsMatchIn(s) -> "刑法"
            Regex("诉讼|仲裁|证据|司法|检察|审判|调解|枫桥").containsMatchIn(s) -> "诉讼法"
            Regex("数字|数据|人工智能|AI|科技法|网络|信息法|算法").containsMatchIn(s) -> "数字法"
            Regex("经济法|金融|财税|税法|竞争|反垄断|法经|营商").containsMatchIn(s) -> "经济法"
            Regex("知识产权|版权|著作权|专利|商标").containsMatchIn(s) -> "知识产权"
            Regex("国际|涉外|海商|海洋|WTO").containsMatchIn(s) -> "国际法"
            Regex("环境|生态|资源|水利|能源|双碳|长江|黄河").containsMatchIn(s) -> "环境资源法"
            Regex("社会法|劳动|社保|医事|卫生|教育法|体育法|未成年").containsMatchIn(s) -> "社会法"
            Regex("法理|法史|法律史|法哲学|法律文化|法治文化|法学教育|比较法").containsMatchIn(s) -> "法理法史"
            Regex("综合|法学").containsMatchIn(s) -> "法学综合"
            else -> null
        }
    }

    fun parseTagList(raw: String): List<String> = raw
        .split(",", "、", "，", ";", "；", "/")
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        .distinct()

    private fun containsKeyword(haystackLower: String, kw: String): Boolean {
        val kwLower = kw.lowercase()
        if (kwLower.all { it in 'a'..'z' }) {
            return Regex("(?<![a-z0-9])${Regex.escape(kwLower)}(?![a-z0-9])").containsMatchIn(haystackLower)
        }
        return haystackLower.contains(kwLower)
    }

    /**
     * 综合标题、主办方、正文/要求及候选标签（AI 或历史值）计算最准确的 1~3 个标准法学学科标签。
     */
    fun classify(
        title: String,
        organizer: String = "",
        requirements: String = "",
        fullText: String = "",
        candidateTags: List<String> = emptyList(),
        maxTags: Int = 3
    ): List<String> {
        val headLower = "$title\n$organizer".lowercase()
        val bodyLower = "$requirements\n$fullText".lowercase()

        val scores = LinkedHashMap<String, Int>()
        for ((discipline, keywords) in RULES) {
            var score = 0
            for (kw in keywords) {
                if (containsKeyword(headLower, kw)) score += 5
                else if (containsKeyword(bodyLower, kw)) score += 1
            }
            if (score > 0) scores[discipline] = score
        }

        val ranked = scores.entries
            .sortedByDescending { it.value }
            .map { it.key }

        val normalizedCandidates = candidateTags.mapNotNull { normalizeTag(it) }.distinct()
        val topScore = scores.values.maxOrNull() ?: 0

        // 1) 标题或主办方有明确学科信号（score >= 5）时，以文本加权识别为主，彻底杜绝 AI 抄模板把行政法标成民商法
        if (topScore >= 5) {
            val result = mutableListOf<String>()
            // 保留前 2~3 个分值显著的学科（标题/主办方命中或正文命中 >=2 个独立关键词）
            for (d in ranked) {
                val sc = scores[d] ?: 0
                if (result.isEmpty() || sc >= 2) {
                    result.add(d)
                }
                if (result.size >= maxTags) break
            }
            // 若 AI 额外给出了正文也支持的细分标签（绝不盲信无证据的民商法/法学综合），补充进去
            for (c in normalizedCandidates) {
                if (result.size >= maxTags) break
                if (c != "法学综合" && c !in result && (scores[c] ?: 0) > 0) {
                    result.add(c)
                }
            }
            return result.take(maxTags)
        }

        // 2) 仅正文有命中信号时，优先正文命中学科
        if (ranked.isNotEmpty()) {
            return ranked.take(maxTags)
        }

        // 3) 文本未命中具体部门法：仅采信非“民商法”的合法 AI 细分标签，避免 LLM 抄模板产生假民商法
        val safeCandidates = normalizedCandidates.filter { it != "民商法" }
        return if (safeCandidates.isNotEmpty()) safeCandidates.take(maxTags) else listOf("法学综合")
    }

    fun classifyAsCsv(
        title: String,
        organizer: String = "",
        requirements: String = "",
        fullText: String = "",
        candidateTagsCsv: String = "",
        maxTags: Int = 3
    ): String = classify(
        title = title,
        organizer = organizer,
        requirements = requirements,
        fullText = fullText,
        candidateTags = parseTagList(candidateTagsCsv),
        maxTags = maxTags
    ).joinToString(",")
}
