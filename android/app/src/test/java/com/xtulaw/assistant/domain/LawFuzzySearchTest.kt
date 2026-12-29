package com.xtulaw.assistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LawFuzzySearchTest {

    @Test
    fun searchingMinShangFaMatchesBroadCivilAndCommercialLectures() {
        // 破产法、商事仲裁、数据财产权均属于广义民商法
        assertTrue(
            LawFuzzySearch.matchScore(
                "民商法",
                "破产法修法的逻辑与路径",
                "邹海林",
                "韶风法学名家讲坛"
            ) > 0
        )
        assertTrue(
            LawFuzzySearch.matchScore(
                "民商法",
                "以高质量破产审判工作 促进经济高质量发展",
                "尹小立"
            ) > 0
        )
        assertTrue(
            LawFuzzySearch.matchScore(
                "民商法",
                "数据的法律性质与数据法的体系",
                "齐爱民"
            ) > 0
        )
        assertTrue(
            LawFuzzySearch.matchScore(
                "民商法",
                "Ai与仲裁：仲裁参与者的责任界定",
                "Maud Piers"
            ) > 0
        )
        // 无关纯学术生涯规划不应误匹配民商法
        assertEquals(
            0,
            LawFuzzySearch.matchScore(
                "民商法",
                "学术生涯规划——从博士生到成熟学者",
                "王太平"
            )
        )
    }

    @Test
    fun fuzzySubsequenceAndEnglishAbbreviationsWork() {
        // 简称与英文互通
        assertTrue(LawFuzzySearch.matchScore("AI", "人工智能司法应用中的隐形语言权力") > 0)
        assertTrue(LawFuzzySearch.matchScore("知产", "第十五届全国大学生版权征文活动") > 0)
        assertTrue(LawFuzzySearch.matchScore("刑法", "总体国家安全观与智库文章写作") > 0)
        // 跳字模糊子序列（含前文出现同名干扰字时仍能从真正位置命中）
        assertTrue(LawFuzzySearch.matchScore("破产路径", "破产法修法的逻辑与路径") > 0)
        assertTrue(
            LawFuzzySearch.matchScore(
                "破产路径",
                "破题思考：关于新时代中国特色社会主义法学体系建设与企业破产法修法的逻辑与路径"
            ) > 0
        )
        // 1 字手误容错
        assertTrue(LawFuzzySearch.matchScore("数据发", "数据的法律性质与数据法的体系") > 0)
        // 学科扩展提示包含 AI / IP 简称
        assertEquals("数字法", LawFuzzySearch.expandedDisciplineLabel("AI"))
        assertEquals("知识产权", LawFuzzySearch.expandedDisciplineLabel("IP"))
    }
}
