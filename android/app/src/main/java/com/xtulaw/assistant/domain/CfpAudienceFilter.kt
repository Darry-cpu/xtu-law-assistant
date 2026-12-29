package com.xtulaw.assistant.domain

/**
 * 法学征文「目标受众」双层判定与过滤引擎（与云端 src/parsers/cfp-yuanbao.ts 规则 100% 同步）：
 * - 只保留满足以下任一条件的征文：
 *   1) 明确包含在读硕士研究生 / 硕博研究生 / 研究生 / 在校学生；
 *   2) 不限参与对象 / 面向全社会法学研究者与实务人员；
 *   3) 正文未写明身份限制（默认归为「待确认」并保留，避免误杀）。
 * - 严格剔除：仅限博士生、仅限高校教师/副高以上职称/处级以上职务、仅限实务界、仅限本科生专场，以及明显非征文噪声。
 */
object CfpAudienceFilter {

    const val GRADUATE = "研究生可投"
    const val STUDENT = "在校学生"
    const val OPEN = "不限对象"
    const val UNCONFIRMED = "待确认"

    private val VALID_LABELS = setOf(GRADUATE, STUDENT, OPEN, UNCONFIRMED)

    data class AudienceEvaluation(
        val eligible: Boolean,
        val targetAudience: String,
        val excludeKind: String? = null,
        val excludeReason: String = "",
        val matchedEvidence: String = ""
    )

    private val NOISE_TITLE_RE = Regex(
        "(?:获奖名单|获奖公示|评审结果|入围名单|喜报|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告|论文刊目|杂志介绍|投稿要求[、,，]?论文格式是什么|征文颁奖|专题培训|大讲堂第)"
    )

    private val NOISE_SEO_DOMAIN_RE = Regex(
        "(?:xueshuzixun\\.com|istpei\\.com|uuqikan\\.com|lunwencheng\\.com)",
        RegexOption.IGNORE_CASE
    )

    private val NOISE_CONTENT_RE = Regex(
        "(?:非征文通知|本文为新闻报道|该页面为个人简介|未提供会议[、,，]期刊或比赛的具体征文信息|学术讲座[，,]无明确投稿要求|评选出获奖论文|举行了[^。\\n]{0,40}征文颁奖|本次会议为研讨会[，,]无明确征文要求|文章来源《[^》]+》\\d{4}年第\\d+期|注释及参考文献已略|一般项目阶段性成果|征稿体裁为小说[^。\\n]{0,15}散文[^。\\n]{0,15}诗歌|面向[^。\\n]{0,18}相关单位征集[^。\\n]{0,18}(?:活动方案|论坛方案)|报送材料为选题汇总表（盖章)"
    )

    private val NON_CFP_RECAP_REQ_RE = Regex(
        "(?:无明确(?:字数|格式|投稿|征文)|原文未明确提及(?:字数|格式|投稿)|投稿要求未在原文中明确|文章投稿要求未在原文中明确)"
    )

    private val CFP_TITLE_SIGNAL_RE = Regex("(?:征文|征稿|约稿|选题|论文大赛|征集|投稿)")

    private val EXPLICIT_REJECT_MASTER_RE = Regex(
        "(?:不接受|不含|不包括|谢绝|暂不受理)(?:在读)?(?:硕士|研究生|学生)(?:独作|独立投稿|申报|投稿|参评|参加)?|硕士(?:研究生|生)?(?:不得|不可|不能)(?:申报|投稿|参评|参加)"
    )

    private val MASTER_OR_GRAD_INCLUDE_RE = Regex(
        "(?:在读硕士|硕士研究生|硕士生|硕博(?:研究生|生|论坛|征文|学术)?|本硕博|研究生组|研究生论坛|法学研究生|硕士[、,，/与和及]博士|博士[、,，/与和及]硕士|硕士及以上|硕士以上|(?<!博士)研究生)"
    )

    private val STUDENT_INCLUDE_RE = Regex(
        "(?:在校学生|在校大学生|高校在校生|本硕博在校生|全国高校学生|高校学生|法学院校学生|法科学生|在校法学生|全国大学生(?:版权|法学|法治)?征文)"
    )

    private val OPEN_AUDIENCE_RE = Regex(
        "(?:不限对象|不限身份|不限职称|不限学历|身份不限|对象不限|面向全社会|面向社会各界|社会各界(?:人士)?|法学理论界[和与及]实务界|理论界[和与及]实务界|理论[与和]实务界|学界[和与及]实务界|法学研究者[和与及]实务人员|广大法学(?:法律)?工作者|高校师生[、,，与和及](?:法律)?实务|面向海内外(?:专家)?学者|欢迎广大(?:作者|学者|师生|研究者)|国内外(?:专家)?学者|产学研)"
    )

    private val PHD_ONLY_RE = Regex(
        "(?:(?:仅限|限|只面向|专面向|面向(?:全国|海内外|高校|各大高校)?|征稿对象[：:]\\s*|参会对象[：:]\\s*|参赛对象[：:]\\s*)(?:在读)?博士(?:研究生|生|候选人|后)(?:[、,，与和及](?:在读)?博士后)?|(?:在读)?博士(?:研究生|生)(?:学术)?(?:论坛|专场|研讨会|征文|工作坊|沙龙))"
    )

    private val FACULTY_OR_TITLE_ONLY_RE = Regex(
        "(?:(?:须|需|应|要求)?具有(?:副高|高级|正高|副高级|正高级|中级以上)(?:及以上|以上)?(?:专业技术)?职称|(?:副高|高级|正高)(?:及以上|以上)职称|(?:处级|厅级|局级)(?:及以上|以上)(?:行政)?职务|(?:仅限|只面向|限于|仅接受|只接受|面向(?:全国|全省|全校|各)?)(?:高校|法学院校?)?(?:在职)?(?:专任)?教师(?![、,，/与和及]?(?:学生|研究生|硕士))|(?:仅限|限于|仅接受|只接受)(?:具有)?(?:博士学位|副教授|教授|讲师及以上|副高以上|科研人员|教职工))"
    )

    private val PRACTITIONER_ONLY_RE = Regex(
        "(?:(?:仅限|只面向|限于|面向(?:全国|全省|全市|全区|系统内?|本市|本省|本院|全体)?)(?:广大)?(?:执业)?(?:律师|法官|检察官|仲裁员|公证员|司法行政(?:人员|干警)|法院干警|检察干警|政法干警|实务(?:界|人员|工作者)|法律实务人员|企业法务|公司法务|合规官)|(?:执业律师|法官|检察官|仲裁员)(?:专场|征文活动|实务论坛|论文评选)|要求具有丰富的?(?:仲裁|审判|检察|律师|执业|实务)[^。\\n]{0,12}经验)"
    )

    private val UNDERGRAD_ONLY_RE = Regex(
        "(?:(?:仅限|只面向|限于|面向(?:全国|全省|全校|高校|各高校|本院)?)(?:在校)?本科生(?![、,，/与和及]?(?:硕士|研究生|硕博))|本科生(?:专场|学术论坛|征文|论文大赛|学术年会|研讨会))"
    )

    fun normalizeLabel(raw: String?): String? {
        val s = raw.orEmpty().trim()
        if (s in VALID_LABELS) return s
        return when {
            Regex("研究生|硕士|硕博").containsMatchIn(s) -> GRADUATE
            Regex("在校生|在校学生|大学生").containsMatchIn(s) -> STUDENT
            Regex("不限|全社会|开放").containsMatchIn(s) -> OPEN
            Regex("待确认|未知").containsMatchIn(s) -> UNCONFIRMED
            else -> null
        }
    }

    fun evaluate(
        title: String,
        organizer: String = "",
        requirements: String = "",
        fullText: String = "",
        sourceUrl: String = "",
        deadline: String? = null,
        llmAudience: String? = null
    ): AudienceEvaluation {
        val cleanTitle = title.trim()
        val cleanOrg = organizer.trim()
        val cleanReq = requirements.trim()
        val cleanFull = fullText.trim()
        val combined = listOf(cleanTitle, cleanReq, cleanFull).filter { it.isNotEmpty() }.joinToString("\n")

        NOISE_TITLE_RE.find(cleanTitle)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "noise", "非正在征稿的学术征文（获奖/旧闻/介绍页）", it.value)
        }
        NOISE_SEO_DOMAIN_RE.find(sourceUrl.trim())?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "noise", "第三方期刊导航/中介页面而非征稿启事", it.value)
        }
        NOISE_CONTENT_RE.find(combined)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "noise", "非个人学术论文征文（新闻/个人简介/机构方案或非法律文学稿）", it.value)
        }
        if (deadline.isNullOrBlank() && !CFP_TITLE_SIGNAL_RE.containsMatchIn(cleanTitle)) {
            NON_CFP_RECAP_REQ_RE.find(cleanReq)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "noise", "会议新闻回顾或已发表文章（无征稿/投稿信息）", it.value)
            }
        }

        EXPLICIT_REJECT_MASTER_RE.find(combined)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "audience", "明确排除在读硕士/研究生投稿", it.value)
        }

        val hasMasterInclude = MASTER_OR_GRAD_INCLUDE_RE.containsMatchIn(combined) || cleanOrg.contains("研究生院")
        val hasStudentInclude = STUDENT_INCLUDE_RE.containsMatchIn(combined)
        val hasOpenInclude = OPEN_AUDIENCE_RE.containsMatchIn(combined)

        if (!hasMasterInclude) {
            if (!hasOpenInclude) {
                PHD_ONLY_RE.find(combined)?.let {
                    return AudienceEvaluation(false, UNCONFIRMED, "audience", "仅限博士生/博士后专场", it.value)
                }
                FACULTY_OR_TITLE_ONLY_RE.find(combined)?.let {
                    return AudienceEvaluation(false, UNCONFIRMED, "audience", "仅限高校教师或高级职称/领导职务", it.value)
                }
                UNDERGRAD_ONLY_RE.find(combined)?.let {
                    return AudienceEvaluation(false, UNCONFIRMED, "audience", "仅限本科生专场", it.value)
                }
            }
            if (!hasOpenInclude && !hasStudentInclude) {
                PRACTITIONER_ONLY_RE.find(combined)?.let {
                    return AudienceEvaluation(false, UNCONFIRMED, "audience", "仅限实务界人员（律师/法官/检察官/仲裁员等）", it.value)
                }
            }
        }

        val label = when {
            hasMasterInclude -> GRADUATE
            hasStudentInclude -> STUDENT
            hasOpenInclude -> OPEN
            else -> normalizeLabel(llmAudience) ?: UNCONFIRMED
        }
        return AudienceEvaluation(eligible = true, targetAudience = label)
    }

    /**
     * 用于用户手动微信录入：仅推断受众标签，不硬性拒绝用户自行粘贴保存的征文
     */
    fun inferLabelForManual(
        title: String,
        organizer: String = "",
        text: String = "",
        llmAudience: String? = null
    ): String {
        val combined = listOf(title, text).filter { it.isNotBlank() }.joinToString("\n")
        return when {
            MASTER_OR_GRAD_INCLUDE_RE.containsMatchIn(combined) || organizer.contains("研究生院") -> GRADUATE
            STUDENT_INCLUDE_RE.containsMatchIn(combined) -> STUDENT
            OPEN_AUDIENCE_RE.containsMatchIn(combined) -> OPEN
            else -> normalizeLabel(llmAudience) ?: UNCONFIRMED
        }
    }
}
