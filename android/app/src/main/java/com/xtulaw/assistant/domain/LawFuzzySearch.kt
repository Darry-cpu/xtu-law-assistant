package com.xtulaw.assistant.domain

/**
 * 面向中国法学学科体系的模糊与语义扩展检索引擎：
 * 1. 支持法学部门法上下位词与同义词自动扩展（例如搜索「民商法」，可自动检索出破产、公司、合同、
 *    侵权、物权、担保、股权、仲裁、民法典、数据财产权、营商环境等广义民商法讲座与征文）；
 * 2. 支持常见法学简称（如「民诉」「刑诉」「行诉」「知产」「数法」「涉外」「国安」）；
 * 3. 支持多关键词空格拆分、大小写无关，以及缺字/跳字子序列模糊匹配。
 */
object LawFuzzySearch {

    private data class DisciplineCluster(
        val canonical: String,
        val aliases: List<String>,
        val concepts: List<String>
    )

    private val CLUSTERS = listOf(
        DisciplineCluster(
            canonical = "民商法",
            aliases = listOf("民商法", "民商", "民商事", "私法"),
            concepts = listOf(
                "民法", "商法", "民法典", "破产", "公司法", "公司", "合同", "债法", "债权",
                "物权", "担保", "侵权", "人格权", "婚姻", "家庭", "家事", "继承", "股权",
                "股东", "证券", "期货", "保险", "票据", "信托", "海商", "商事", "仲裁",
                "营商环境", "违约", "意思表示", "代理", "善意取得", "抵押", "质押", "保证",
                "借贷", "房产", "不动产", "数据财产权", "数据的法律性质", "数据法", "企业重整",
                "执行", "执前", "调解", "买卖", "租赁", "合伙", "独资", "商业秘密", "财产权"
            )
        ),
        DisciplineCluster(
            canonical = "民法",
            aliases = listOf("民法", "民法学", "民事", "民法典"),
            concepts = listOf(
                "民商法", "合同", "物权", "侵权", "人格权", "婚姻", "家庭", "家事", "继承",
                "担保", "债法", "债权", "意思表示", "违约", "代理", "善意取得", "隐私",
                "个人信息", "数据财产权", "数据的法律性质", "不动产", "民间借贷", "诉讼时效"
            )
        ),
        DisciplineCluster(
            canonical = "商法",
            aliases = listOf("商法", "商法学", "商事"),
            concepts = listOf(
                "民商法", "公司", "破产", "破产审判", "破产法", "股权", "股东", "证券",
                "保险", "票据", "信托", "海商", "商事仲裁", "仲裁", "企业", "营商环境",
                "重整", "清算", "合规", "商事调解", "资本市场", "并购"
            )
        ),
        DisciplineCluster(
            canonical = "刑法",
            aliases = listOf("刑法", "刑法学", "刑事", "犯罪学"),
            concepts = listOf(
                "犯罪", "刑罚", "量刑", "刑事", "正当防卫", "共同犯罪", "故意", "过失",
                "诈骗", "电信诈骗", "帮信", "贪污", "受贿", "职务犯罪", "经济犯罪",
                "网络犯罪", "轻罪", "死刑", "认罪认罚", "国家安全", "总体国家安全观",
                "刑事合规", "企业合规", "恐怖主义", "走私", "洗钱", "刑法修正案", "罪名"
            )
        ),
        DisciplineCluster(
            canonical = "诉讼法",
            aliases = listOf("诉讼法", "诉讼", "程序法", "民诉", "刑诉", "行诉", "司法制度"),
            concepts = listOf(
                "民事诉讼", "刑事诉讼", "行政诉讼", "证据", "证明", "执行", "执前",
                "破产审判", "审判", "裁判", "司法", "法院", "法官", "检察", "公益诉讼",
                "仲裁", "调解", "枫桥", "再审", "上诉", "管辖", "既判力", "案外人",
                "认罪认罚", "司法理念", "诉源治理", "抓前端", "治未病", "司法应用"
            )
        ),
        DisciplineCluster(
            canonical = "宪法行政法",
            aliases = listOf("宪法行政法", "宪法", "行政法", "公法", "宪行"),
            concepts = listOf(
                "合宪性", "备案审查", "基本权利", "人权", "立法", "法治政府", "依法行政",
                "行政处罚", "行政许可", "行政复议", "行政诉讼", "国家赔偿", "监察",
                "纪检", "政务", "国家治理", "社会治理", "基层治理", "国家安全",
                "总体国家安全观", "枫桥经验", "公权力", "规范性文件"
            )
        ),
        DisciplineCluster(
            canonical = "经济法",
            aliases = listOf("经济法", "经法", "财税法", "金融法", "竞争法"),
            concepts = listOf(
                "反垄断", "反不正当竞争", "平台经济", "数字经济", "经济高质量发展",
                "金融", "银行", "证券", "财税", "税法", "消费者", "市场监管", "价格",
                "宏观调控", "营商环境", "法经", "法律和经济", "破产", "国企", "央企",
                "信用风险", "民营经济"
            )
        ),
        DisciplineCluster(
            canonical = "知识产权",
            aliases = listOf("知识产权", "知产", "IP", "知识产权法"),
            concepts = listOf(
                "版权", "著作权", "专利", "商标", "商业秘密", "地理标志", "反不正当竞争",
                "AIGC", "数据", "数据法", "算法", "开源", "标准必要专利", "技术合同",
                "文化创意", "数字版权"
            )
        ),
        DisciplineCluster(
            canonical = "数字法",
            aliases = listOf("数字法", "数字法学", "数法", "网络法", "人工智能法", "AI法", "数据法"),
            concepts = listOf(
                "人工智能", "AI", "大模型", "生成式", "数据", "数据法", "数据要素",
                "数据治理", "数据产权", "算法", "网络", "互联网", "电子商务", "区块链",
                "个人信息", "隐私", "平台", "数字经济", "数智", "法律科技", "智慧司法",
                "跨境数据", "人工智能司法"
            )
        ),
        DisciplineCluster(
            canonical = "国际法",
            aliases = listOf("国际法", "涉外", "涉外法治", "国际公法", "国际私法", "国际经济法"),
            concepts = listOf(
                "涉外", "跨境", "国际商事", "国际仲裁", "仲裁", "WTO", "条约", "海商",
                "海洋法", "非洲法", "一带一路", "外商投资", "出口管制", "制裁", "反制裁",
                "域外适用", "国际司法协助", "重器", "全球治理", "国际经贸"
            )
        ),
        DisciplineCluster(
            canonical = "法理法史",
            aliases = listOf("法理法史", "法理学", "法理", "法史", "法律史", "法哲学"),
            concepts = listOf(
                "习近平法治思想", "自主法学知识体系", "法学方法论", "法律解释", "法律论证",
                "传统法律文化", "中华法系", "法律文化", "法社会学", "法治现代化",
                "司法理念", "语言权力", "隐形语言", "学术生涯", "智库", "论文写作", "枫桥经验"
            )
        ),
        DisciplineCluster(
            canonical = "环境资源法",
            aliases = listOf("环境法", "环境资源法", "环资法", "生态法"),
            concepts = listOf(
                "环境", "生态", "环保", "双碳", "碳排放", "气候", "能源", "绿色",
                "自然资源", "长江", "黄河", "污染", "环境公益诉讼"
            )
        ),
        DisciplineCluster(
            canonical = "劳动法",
            aliases = listOf("劳动法", "劳动与社会保障法", "社保法", "劳动社会法"),
            concepts = listOf(
                "劳动", "劳资", "用工", "新就业形态", "平台用工", "骑手", "社保",
                "社会保障", "工伤", "竞业限制", "劳动仲裁", "解雇", "裁员", "薪酬"
            )
        )
    )

    /**
     * 常用热门学科快捷提示标签（用于搜索框下方一键点选）
     */
    val quickDisciplineQueries = listOf("民商法", "刑法", "诉讼法", "数字法", "知识产权", "涉外法治", "宪法行政法")

    /**
     * 返回匹配分数（0 = 不匹配；分数越高越相关）：
     * - 100+：精确子串命中
     * - 60+：法学语义/上下位概念词命中（如搜「民商法」命中含「破产法」「仲裁」「数据法」的讲座）
     * - 30+：模糊子序列命中（允许跳字/简写，如「破产路径」命中「破产法修法的逻辑与路径」）
     */
    fun matchScore(rawQuery: String, vararg fields: String): Int {
        val query = normalize(rawQuery)
        if (query.isEmpty()) return 1

        val haystack = normalize(fields.joinToString(" "))
        if (haystack.isEmpty()) return 0

        val tokens = query.split(Regex("[\\s,，、/+]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 1

        var totalScore = 0
        for (token in tokens) {
            val tokenScore = scoreSingleToken(token, haystack)
            if (tokenScore == 0) return 0 // 多关键词按 AND 语义，所有词均需匹配（含语义扩展与模糊容错）
            totalScore += tokenScore
        }
        return totalScore
    }

    /**
     * 判断某个搜索词是否触发了法学学科语义扩展（用于 UI 给用户温和提示）
     */
    fun expandedDisciplineLabel(rawQuery: String): String? {
        val q = normalize(rawQuery)
        if (q.isEmpty()) return null
        val tokens = q.split(Regex("[\\s,，、/+]+")).filter { it.isNotEmpty() }
        if (tokens.any { it == "ai" || it == "人工智能" }) return "数字法"
        if (tokens.any { it == "ip" }) return "知识产权"
        val hit = CLUSTERS.firstOrNull { cluster ->
            cluster.aliases.any { alias ->
                val normAlias = normalize(alias)
                tokens.any { tok -> tok == normAlias || (tok.length >= 2 && (normAlias.contains(tok) || tok.contains(normAlias))) }
            }
        }
        return hit?.canonical
    }

    private fun scoreSingleToken(token: String, haystack: String): Int {
        // 1. 精确字面命中（最高优先级）
        if (haystack.contains(token)) return 100

        // 2. 法学学科知识图谱扩展命中（支持广义上下位词与同义简称）
        val expandedTerms = expandLegalTerms(token)
        var semanticHits = 0
        for (term in expandedTerms) {
            if (term.isNotEmpty() && haystack.contains(term)) {
                semanticHits++
            }
        }
        if (semanticHits > 0) {
            return (58 + semanticHits * 6).coerceAtMost(92)
        }

        // 3. 模糊子序列匹配（长度 >= 2 时支持跳字/缩写，如「破产路径」「民商仲裁」「齐民」）
        if (token.length >= 2 && isFuzzySubsequence(token, haystack)) {
            return 35
        }

        // 4. 容错 1 字（针对 3 字及以上中文手误，如搜「数据发」命中「数据法」）
        if (token.length >= 3 && hasOneCharTypoMatch(token, haystack)) {
            return 28
        }

        return 0
    }

    private fun expandLegalTerms(token: String): Set<String> {
        val result = linkedSetOf<String>()
        for (cluster in CLUSTERS) {
            val normAliases = cluster.aliases.map(::normalize)
            val normConcepts = cluster.concepts.map(::normalize)
            val aliasMatched = normAliases.any { a -> a == token || (token.length >= 2 && (a.contains(token) || token.contains(a))) }
            if (aliasMatched) {
                result.addAll(normAliases)
                result.addAll(normConcepts)
            }
        }
        // 常见中英文互通简写
        when (token) {
            "ai" -> result.addAll(listOf("人工智能", "大模型", "生成式", "算法", "数智"))
            "人工智能" -> result.addAll(listOf("ai", "aigc", "大模型", "算法", "数字法"))
            "ip" -> result.addAll(listOf("知识产权", "版权", "著作权", "专利", "商标"))
        }
        return result
    }

    private fun isFuzzySubsequence(needle: String, haystack: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        val maxSpan = needle.length * 6 + 4
        val firstChar = needle[0]
        // 从 haystack 中每一个首字符候选位置尝试匹配，避免早期巧合字符拉大跨度导致误漏
        for (startIdx in haystack.indices) {
            if (haystack[startIdx] != firstChar) continue
            var ni = 1
            var hi = startIdx + 1
            while (ni < needle.length && hi < haystack.length && (hi - startIdx) <= maxSpan) {
                if (haystack[hi] == needle[ni]) {
                    ni++
                }
                hi++
            }
            if (ni == needle.length) {
                return true
            }
        }
        return false
    }

    private fun hasOneCharTypoMatch(token: String, haystack: String): Boolean {
        val len = token.length
        if (haystack.length < len) return false
        for (start in 0..(haystack.length - len)) {
            var diff = 0
            for (i in 0 until len) {
                if (haystack[start + i] != token[i]) {
                    diff++
                    if (diff > 1) break
                }
            }
            if (diff == 1) return true
        }
        return false
    }

    private fun normalize(text: String): String = text
        .lowercase()
        .replace('（', '(')
        .replace('）', ')')
        .replace('：', ':')
        .replace(Regex("[\\u3000\\t\\r\\n]+"), " ")
        .trim()
}
