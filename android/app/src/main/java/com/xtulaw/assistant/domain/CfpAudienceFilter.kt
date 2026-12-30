package com.xtulaw.assistant.domain

import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.TrackStatus
import java.net.URL

/**
 * 法学征文五重严格过滤与跨源语义去重引擎（与云端 src/parsers/cfp-yuanbao.ts 规则 100% 同步）：
 * 1. 地域硬约束：仅限中国大陆、中国香港、中国澳门发布，严格排除台湾地区及所有其他国家和地区；
 * 2. 纯法学学科硬约束：必须是专门的法学征文，严格排除管理学、经济学、历史学、哲学等泛人文社科；
 * 3. 非征文噪声过滤：剔除获奖公示、会议已召开新闻综述、期刊要目、文艺副刊、SEO 中介与百科页；
 * 4. 开放范围与受众硬约束：剔除外校校内/转发通道、地方律协内部专场及仅限博士/高级职称/实务/本科生；
 * 5. 跨源语义去重：剥离公文包装壳 + 主办方别名归一（如武仲=武汉仲裁委员会）+ 邮箱/Bigram Jaccard 去重。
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

    // --- 地域硬约束（仅限中国大陆、中国香港、中国澳门） ---
    private val ALLOWED_CN_HK_MO_HOST_RE = Regex("\\.(?:cn|hk|mo)$", RegexOption.IGNORE_CASE)

    private val NON_CN_HK_MO_TLD_RE = Regex(
        "\\.(?:tw|in|uk|us|au|ca|sg|jp|kr|de|fr|nl|ch|eu|my|nz|ru|za|br|it|es|se|no|fi|dk|be|at|ie|il|ph|vn|th|id|pk|bd|ng|ke|ae|mx|ar|cl|pl|cz|hu|gr|pt|tr|ua|kz|ro|bg|hr|rs|si|sk|lt|lv|ee)$",
        RegexOption.IGNORE_CASE
    )

    private val OVERSEAS_KNOWN_DOMAIN_RE = Regex(
        "(?:researcher\\.tw|lawbhoomi\\.com|livelaw\\.in|barandbench\\.com|advocatecouncilofindia\\.org|thelawcademy\\.in|scconline\\.com|lawctopus\\.com|legalbites\\.in|ejiltalk\\.org|opiniojuris\\.org|verfassungsblog\\.de|iconnectblog\\.com|academicpositions\\.com|h-net\\.org|upenn\\.edu|ox\\.ac\\.uk|cam\\.ac\\.uk|ucl\\.ac\\.uk|harvard\\.edu|yale\\.edu|stanford\\.edu|nus\\.edu\\.sg|smu\\.edu\\.sg)",
        RegexOption.IGNORE_CASE
    )

    private val CN_HK_MO_ANCHOR_RE = Regex(
        "(?:中国|中華|北京|上海|天津|重庆|河北|山西|辽宁|吉林|黑龙江|江苏|浙江|安徽|福建|江西|山东|河南|湖北|湖南|广东|海南|四川|贵州|云南|陕西|甘肃|青海|内蒙古|广西|西藏|宁夏|新疆|深圳|广州|杭州|南京|武汉|成都|西安|长沙|湘潭|苏州|厦门|大连|青岛|香港|澳門|澳门|粤港澳|大湾区|横琴|法学会|人民法院|人民检察院|司法部|最高法|最高检|全国人大|Hong\\s*Kong|HKU|CUHK|CityU|PolyU|HKBU|Macau|Macao|University\\s+of\\s+Macau|Peking\\s+University|Tsinghua|Renmin\\s+University|Fudan|Wuhan\\s+University|CUPL|ECUPL|SWUPL|ZUEL|NWUPL)",
        RegexOption.IGNORE_CASE
    )

    private val TAIWAN_PUBLISHER_RE = Regex(
        "(?:台湾(?:省|地区)?(?:大学|高校|法学|研讨会|征稿|研討會|徵稿)|台灣|臺灣|臺北|台北(?:大學|大学|市)|臺中|台中(?:市)|臺南|台南(?:市)|高雄(?:市|大學)|新竹|國立(?:臺灣|台灣|政治|成功|中正|清華|陽明交通|中央|中興|中山)大學|東吳大學|輔仁大學|世新大學|銘傳大學|中央研究院|中研院|成大至善|新台幣|NT\\$|\\bTWD\\b)",
        RegexOption.IGNORE_CASE
    )

    private val OVERSEAS_CURRENCY_RE = Regex(
        "(?:₹|Rs\\.\\s*\\d|\\bINR\\b|\\bUSD\\b|\\bGBP\\b|\\bEUR\\b|\\bAUD\\b|\\bCAD\\b|\\bSGD\\b|\\bJPY\\b|\\bKRW\\b|£\\s*\\d|€\\s*\\d)"
    )

    private val OVERSEAS_PUBLISHER_RE = Regex(
        "(?:\\b(?:NLU|DNLU|NLSIU|NALSAR|NUJS|Jabalpur|Delhi|Mumbai|Bengaluru|Kolkata|Advocate\\s+Council\\s+of\\s+India|India|Indian|UCL|Oxford|Cambridge|Harvard|Yale|Stanford|Columbia\\s+Law|NYU\\s+Law|London|New\\s+York|Washington\\s+D\\.?C\\.?|Tokyo|Seoul|Singapore|NUS\\s+Law|SMU\\s+Law|Melbourne|Sydney|Toronto|Geneva|Leiden|Heidelberg|Munich|Frankfurt|FernUniversit[aä]t|Max\\s+Planck|United\\s+Kingdom|United\\s+States|Germany|France|Japan|Korea|Australia|Canada)\\b|印度|新加坡国立大学|伦敦大学学院|牛津大学|剑桥大学|哈佛大学|耶鲁大学|斯坦福大学|东京大学|首尔大学|德国哈根大学|美国法学会|英国法学会|欧洲法学会)",
        RegexOption.IGNORE_CASE
    )

    private val FORWARDED_FOREIGN_TITLE_RE = Regex(
        "(?:英国|美国|德国|法国|日本|韩国|印度|新加坡|澳大利亚|加拿大|瑞士|荷兰|意大利|西班牙|俄罗斯|欧洲|北美|台湾|台灣)[^，。；\\s]{0,16}(?:大学|大學|学院|學院|法学院|法学会|法學會|研讨会|研討會|年会|年會|论坛|論壇|期刊)"
    )

    private val BILATERAL_CN_FOREIGN_RE = Regex(
        "(?:中德|中美|中日|中英|中法|中欧|中俄|中新|中韩|中外|中国[^，。]{0,8}[与和及])"
    )

    private val HAS_CJK_RE = Regex("[\\u4e00-\\u9fff]")

    // --- 噪声过滤 ---
    private val NOISE_TITLE_RE = Regex(
        "(?:获奖名单|获奖公示|评审结果|入围名单|喜报|优秀论文(?:的)?(?:通报|公示|名单|评选结果)|收稿方向有哪些|金点子|为民办实事|民意征集|立法意见|普法工作建议|中标公告|招标公告|论文刊目|杂志介绍|投稿要求[、,，]?论文格式是什么|征文颁奖|专题培训|大讲堂第|要目$|总目录$|文艺副刊|优秀文章分享|研讨会综述|会议综述|在[^，。；\\s]{2,14}(?:召开|举办|举行|闭幕|开幕|召開|舉辦|舉行|閉幕|開幕)|承办[^，。；\\s]{2,24}(?:学术年会|研讨会|论坛)|^徵稿曆$|打開[｢「]徵稿曆)"
    )

    private val NOISE_SEO_DOMAIN_RE = Regex(
        "(?:xueshu\\.com\\.cn|xueshuzixun\\.com|istpei\\.com|uuqikan\\.com|lunwencheng\\.com|mlunwen\\.com|yueqikan\\.com|baike\\.baidu\\.com|58qikan\\.com|fabiao\\.com\\.cn|qikan\\.com\\.cn)",
        RegexOption.IGNORE_CASE
    )

    private val NOISE_CONTENT_RE = Regex(
        "(?:非征文通知|本文为新闻报道|该页面为个人简介|未提供会议[、,，]期刊或比赛的具体征文信息|学术讲座[，,]无明确投稿要求|评选出获奖论文|举行了[^。\\n]{0,40}征文颁奖|会议为优秀论文作者代表颁奖|在年会征文中获奖|本次会议为研讨会[，,]无明确征文要求|文章来源《[^》]+》\\d{4}年第\\d+期|注释及参考文献已略|一般项目阶段性成果|征稿体裁为小说[^。\\n]{0,15}散文[^。\\n]{0,15}诗歌|面向[^。\\n]{0,18}相关单位征集[^。\\n]{0,18}(?:活动方案|论坛方案)|报送材料为选题汇总表（盖章|申报主体为企业[、,，]机构或法务部门)"
    )

    private val NON_CFP_RECAP_REQ_RE = Regex(
        "(?:正文未写明具体字数|无明确(?:字数|格式|投稿|征文)|原文未明确提及(?:字数|格式|投稿)|投稿要求未在原文中明确|文章投稿要求未在原文中明确|投稿要求未在摘要中明确说明|可能接受学术论文投稿|设置[^。\\n]{0,24}(?:主旨报告|专家论坛|学生论坛|专题交流)[^。\\n]{0,24}环节|会议旨在推动[^。\\n]{0,40}高质量发展)"
    )

    private val EMAIL_EXTRACT_RE = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")

    private val CFP_TITLE_SIGNAL_RE = Regex("(?:征文|征稿|约稿|选题|论文大赛|征集|投稿|Call\\s+for\\s+Papers)", RegexOption.IGNORE_CASE)

    // --- 纯法学学科硬约束（严格排除管理学、经济学、历史学等泛人文社科） ---
    private val STRICT_LAW_SIGNAL_RE = Regex(
        "(?:法学|法律|法治|法规|法典|法制|司法|立法|执法|普法|宪法|行政法|民法|商法|民商法|民商事|刑法|刑事|犯罪学|诉讼法|民事诉讼|刑事诉讼|行政诉讼|证据法|仲裁法|仲裁|调解|检察|法院|法官|律师|公证|监狱法|刑罚|反垄断|反不正当竞争|知识产权|版权|著作权|专利法|商标法|数据法|网络法|科技法|环境法|环境资源法|劳动法|税法|财税法|海商法|国际法|国际私法|国际经济法|涉外法治|法理|法史|法哲学|法律文化|纪检监察学|人权|政法|法学院|法学学部|法学会|法律评论|法商研究|枫桥经验|法经|禁毒法|审判|破产法|公司法|合同法|侵权责任|物权|人格权|担保法|婚姻家庭法|证券法|金融法|保险法|海洋法|军事法|卫生法|体育法|教育法|法律硕士|法硕|法律适用|法律服务|法务|\\bLaw\\b|\\bLegal\\b|\\bJurisprudence\\b)",
        RegexOption.IGNORE_CASE
    )

    private val TITLE_CORE_LAW_RE = Regex(
        "(?:法学|法律|法治|法规|法典|法制|司法|立法|执法|普法|宪法|行政法|民法|商法|民商|刑法|刑事|犯罪|诉讼|证据法|仲裁|检察|法院|法官|律师|监狱法|刑罚|反垄断|知识产权|版权|著作权|专利法|商标法|数据法|网络法|科技法|环境资源法|劳动法|税法|海商法|国际法|涉外法治|法理|法史|政法|法经|禁毒|枫桥经验|法商|审判|破产法|公司法|合同法|侵权|物权|人权|\\bLaw\\b|\\bLegal\\b|\\bJurisprudence\\b)",
        RegexOption.IGNORE_CASE
    )

    private val PAN_HUMANITIES_TITLE_RE = Regex(
        "(?:人文社科|人文社会科学|哲学社会科学|社科综合|社文杯|社科杯|社会科学(?:版|辑刊|论坛|征稿|重点选题|杂志|学报)?|地方志|技术哲学|哲学大会|历史学|中国史|世界史|近代史|现代史|古代史|党史|考古|文博|管理世界|经营与管理|工商管理|企业管理|管理学|管理科学|公共管理|行政管理|财务管理|会计学?|审计学?|经济学|新结构经济学|宏观经济|微观经济|产业经济|农业经济|农业制度|能源金融|气候金融|金融AI|金融学|经济数学|优选法|统筹法|数字出版|新闻传播|国际关系|国际政治|地缘政治|亚太国家与区域|文学|中文系|语言学|翻译学|艺术学|教育学|心理学|社会学|人类学|民族学|图书情报|档案学|人工智能\\+产业)",
        RegexOption.IGNORE_CASE
    )

    private val NON_LAW_ORGANIZER_RE = Regex(
        "(?:经济管理学院|管理学院|商学院|光华管理学院|经济学院|金融学院|新结构经济学|历史学院|历史系|文学院|中文系|哲学系|哲学院|新闻学院|传播学院|国际关系学院|南洋研究院|公共管理学院|社会学院|教育学院|心理学院|《管理世界》|经营与管理|地方志工作办公室|地方志学会|社会科学(?:杂志|编辑部|院)|藏学研究中心|科技日报|音像与数字出版协会|优选法统筹法|数智金融联合实验室|国际技术哲学学会|技术哲学)",
        RegexOption.IGNORE_CASE
    )

    private val LAW_ORGANIZER_RE = Regex(
        "(?:法学院|法学学部|法学会|政法|司法|法院|检察|仲裁|法律|法治|版权|律师|监狱|警官学院|公安大学|人权研究中心|法学研究所)"
    )

    private val PAN_HUMANITIES_CONTENT_RE = Regex(
        "(?:综合性人文社会科学(?:学术)?期刊|大型综合性社会科学期刊|哲学社会科学综合性期刊|全国中文系研究生|近代史青年学者|经济管理类(?:学术)?期刊|金融AI创新项目|提交项目申报书及证明材料)"
    )

    // --- 开放范围硬约束（排除仅限他校校内、外校转发通知、以及未面向高校的地方律协内部专场） ---
    private val XTU_OR_HUNAN_RE = Regex("(?:湘潭大学|湘大|湖南省法学会|湖南(?:省)?高校)")

    private val OTHER_SCHOOL_FORWARD_RE = Regex(
        "^[^，。；\\s]{2,14}(?:大学|学院|高校|团委|研究生院|法学院|党委学工部|学生处)关于(?:组织|开展|推荐|做好)[^，。]{0,14}(?:参加|参与|申报|报送)"
    )

    private val CAMPUS_ONLY_RE = Regex(
        "(?:(?:仅限|只面向|限于|面向)(?:本校|全校|我校|本院|我院|全院)(?:全体|全日制)?(?:在读|在校)?(?:学生|研究生|师生|同学|硕士|博士|本科生)|(?:本校|全校|我校|本院|我院)(?:全体|全日制)?(?:在校|在读)(?:学生|研究生|师生|同学)|校内(?:征文|初赛|选拔赛|预赛|评选)|(?:仅限|只面向|限于)(?!全国|各|高校|院校|海内外|国内外)[\\u4e00-\\u9fff]{2,10}(?:大学|学院)(?:法学院)?(?:全体|全日制)?(?:在读|在校)?(?:学生|研究生|师生|硕士|本科生))"
    )

    private val NATIONWIDE_OPEN_SCOPE_RE = Regex(
        "(?:面向全国|全国(?:范围|各地|各高校|高校)|海内外|社会各界|公开征稿|不限校内外|各兄弟院校)"
    )

    private val LOCAL_BAR_ASSOC_RE = Regex(
        "(?:(?:省|市|区|县)律师协会|律协|刑诉专委|民商专委|民事专委|刑事专委|行政专委|律师工作委员会)"
    )

    private val ACADEMIC_CO_ORG_RE = Regex(
        "(?:法学会|法学院|法学学部|政法大学|政法学院|法学研究所|仲裁委员会)"
    )

    private val ACADEMIC_OR_STUDENT_WELCOME_RE = Regex(
        "(?:高校|法学院校?|研究生|硕士|在校(?:学生|大学生)|理论界|法学学者|科研院所|社会各界|全国法学|高校师生)"
    )

    private val ORG_ALIAS_MAP = listOf(
        Regex("武汉仲裁委员会|武汉国际仲裁中心|武仲") to "武汉仲裁委员会",
        Regex("北京仲裁委员会|北仲") to "北京仲裁委员会",
        Regex("中国国际经济贸易仲裁委员会|贸仲") to "中国国际经济贸易仲裁委员会",
        Regex("上海仲裁委员会|上仲") to "上海仲裁委员会",
        Regex("广州仲裁委员会|广仲") to "广州仲裁委员会",
        Regex("深圳国际仲裁院|深国仲") to "深圳国际仲裁院"
    )

    private val OFFICIAL_DOMAIN_RE = Regex(
        "\\.(?:gov\\.cn|edu\\.cn|org\\.cn|ac\\.cn|edu\\.hk|edu\\.mo)$|chinalaw\\.org\\.cn|whac\\.org\\.cn",
        RegexOption.IGNORE_CASE
    )
    private val NEWS_PORTAL_DOMAIN_RE = Regex(
        "(?:sohu\\.com|sina\\.com|sina\\.cn|toutiao\\.com|163\\.com|qq\\.com|cjn\\.cn|chinanews\\.com\\.cn)",
        RegexOption.IGNORE_CASE
    )

    // --- 目标受众硬约束 ---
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
        "(?:(?:仅限|限|只面向|专面向|面向(?:全国(?:各)?(?:高校)?|海内外|高校|各大高校)?|征稿对象[：:]\\s*|参会对象[：:]\\s*|参赛对象[：:]\\s*)(?:在读)?博士(?:研究生|生|候选人|后)(?:[、,，与和及](?:在读)?博士后)?|(?:在读)?博士(?:研究生|生)(?:学术)?(?:论坛|专场|研讨会|年会|征文|工作坊|沙龙))"
    )

    private val FACULTY_OR_TITLE_ONLY_RE = Regex(
        "(?:(?:须|需|应|要求)?具有(?:副高|高级|正高|副高级|正高级|中级以上)(?:及以上|以上)?(?:专业技术)?职称|(?:副高|高级|正高)(?:及以上|以上)职称|(?:处级|厅级|局级)(?:及以上|以上)(?:行政)?职务|(?:仅限|只面向|限于|仅接受|只接受|面向(?:全国|全省|全校|各)?)(?:高校|法学院校?)?(?:在职)?(?:专任)?教师(?![、,，/与和及]?(?:学生|研究生|硕士))|(?:仅限|限于|仅接受|只接受)(?:具有)?(?:博士学位|副教授|教授|讲师及以上|副高以上|科研人员|教职工))"
    )

    private val PRACTITIONER_ONLY_RE = Regex(
        "(?:(?:仅限|只面向|限于|面向(?:全国|全省|全市|全区|系统内?|本市|本省|本院|全体)?)(?:广大)?(?:执业)?(?:律师|法官|检察官|仲裁员|公证员|司法行政(?:人员|干警)|法院干警|检察干警|政法干警|实务(?:界|人员|工作者)|法律实务人员|企业法务|公司法务|合规官)|(?:执业律师|法官|检察官|仲裁员)(?:专场|征文活动|实务论坛|论文评选)|要求具有丰富的?(?:仲裁|审判|检察|律师|执业|实务)[^。\\n]{0,12}经验)"
    )

    private val UNDERGRAD_ONLY_RE = Regex(
        "(?:(?:仅限|只面向|限于|面向(?:全国(?:各)?(?:高校)?|全省|全校|高校|各高校|本院)?)(?:在校)?本科生(?![、,，/与和及]?(?:硕士|研究生|硕博))|本科生(?:专场|学术论坛|征文|论文大赛|学术年会|研讨会))"
    )

    private fun extractHostname(rawUrl: String): String {
        if (rawUrl.isBlank()) return ""
        return runCatching { URL(rawUrl.trim()).host.lowercase() }.getOrDefault("")
    }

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

    fun sanitizeEmail(raw: String?): String {
        val s = raw.orEmpty().trim()
        if (s.isEmpty() || s.equals("null", ignoreCase = true)) return ""
        return EMAIL_EXTRACT_RE.find(s)?.value.orEmpty()
    }

    fun sanitizeDisplayText(raw: String?): String = raw.orEmpty()
        .replace(Regex("\\*{1,3}|__|#{1,6}\\s*"), "")
        .replace(Regex("\\s*[（(]\\d{4}-\\d{2}(?:-\\d{2})?[）)]?$"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun sanitizeRequirements(raw: String?): String {
        val clean = sanitizeDisplayText(raw)
        if (clean.length <= 6 && Regex("^(?:投稿要求|征文要求|征稿要求|无|暂无)[:：]?$").matches(clean)) return ""
        if (Regex("^100字以内字数/引注/邮件命名要求$").matches(clean)) return ""
        return clean
    }

    fun evaluate(
        title: String,
        organizer: String = "",
        requirements: String = "",
        fullText: String = "",
        sourceUrl: String = "",
        deadline: String? = null,
        email: String = "",
        llmAudience: String? = null
    ): AudienceEvaluation {
        val cleanTitle = title.trim()
        val cleanOrg = organizer.trim()
        val cleanReq = requirements.trim()
        val cleanFull = fullText.trim()
        val cleanUrl = sourceUrl.trim()
        val hostname = extractHostname(cleanUrl)
        val titleAndOrg = listOf(cleanTitle, cleanOrg).filter { it.isNotEmpty() }.joinToString("\n")
        val combined = listOf(cleanTitle, cleanOrg, cleanReq, cleanFull).filter { it.isNotEmpty() }.joinToString("\n")

        // 1. 地域硬约束（仅限中国大陆、中国香港、中国澳门）
        val isAllowedRegionalDomain = ALLOWED_CN_HK_MO_HOST_RE.containsMatchIn(hostname)
        val hasCnHkMoAnchor = isAllowedRegionalDomain || CN_HK_MO_ANCHOR_RE.containsMatchIn(titleAndOrg)

        if (NON_CN_HK_MO_TLD_RE.containsMatchIn(hostname)) {
            return AudienceEvaluation(false, UNCONFIRMED, "region", "非中国大陆及港澳地区站点发布（境外/台湾域名）", hostname)
        }
        OVERSEAS_KNOWN_DOMAIN_RE.find(cleanUrl)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "region", "境外或台湾地区征文网站发布", it.value)
        }
        if (!isAllowedRegionalDomain) {
            TAIWAN_PUBLISHER_RE.find(combined)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "region", "非中国大陆及港澳地区（台湾地区发布）", it.value)
            }
        }
        if (!BILATERAL_CN_FOREIGN_RE.containsMatchIn(cleanTitle)) {
            FORWARDED_FOREIGN_TITLE_RE.find(cleanTitle)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "region", "境外/台湾高校或机构发布的征文（国内网站转发）", it.value)
            }
        }
        if (!hasCnHkMoAnchor) {
            OVERSEAS_CURRENCY_RE.find(combined)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "region", "非中国大陆及港澳地区（境外币种/境外机构发布）", it.value)
            }
            if (!HAS_CJK_RE.containsMatchIn(cleanTitle)) {
                return AudienceEvaluation(false, UNCONFIRMED, "region", "境外外文征文（非中国大陆/香港/澳门机构发布）", cleanTitle.take(60))
            }
            OVERSEAS_PUBLISHER_RE.find(titleAndOrg)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "region", "境外高校或国际组织独立发布（非中国大陆/港澳主办）", it.value)
            }
        }

        // 2. 非征文噪声过滤
        NOISE_TITLE_RE.find(cleanTitle)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "noise", "非正在征稿的学术征文（获奖/会议新闻/要目/文艺副刊）", it.value)
        }
        NOISE_SEO_DOMAIN_RE.find(cleanUrl)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "noise", "第三方期刊导航/中介或百科页面而非征稿启事", it.value)
        }
        NOISE_CONTENT_RE.find(combined)?.let {
            return AudienceEvaluation(false, UNCONFIRMED, "noise", "非个人学术论文征文（新闻/颁奖/企业案例/机构方案或非法律文学稿）", it.value)
        }
        if (deadline.isNullOrBlank() && sanitizeEmail(email).isEmpty()) {
            NON_CFP_RECAP_REQ_RE.find(cleanReq)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "noise", "会议新闻回顾或已发表文章（无截稿日与投稿方式）", it.value)
            }
        }

        // 3. 纯法学学科硬约束（严格排除管理学、经济学、历史学、哲学等泛人文社科）
        val titleHasCoreLaw = TITLE_CORE_LAW_RE.containsMatchIn(cleanTitle)
        val orgIsLaw = LAW_ORGANIZER_RE.containsMatchIn(cleanOrg)

        if (!titleHasCoreLaw) {
            PAN_HUMANITIES_CONTENT_RE.find(combined)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "discipline", "泛人文社科或非纯法学综合类征文/期刊", it.value)
            }
            PAN_HUMANITIES_TITLE_RE.find(cleanTitle)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "discipline", "非纯法学征文（管理学/经济学/历史学/哲学等泛人文社科）", it.value)
            }
            if (!orgIsLaw) {
                NON_LAW_ORGANIZER_RE.find(cleanOrg)?.let {
                    return AudienceEvaluation(false, UNCONFIRMED, "discipline", "主办方为非纯法学院系/机构（管理/经济/历史/国关/泛社科）", it.value)
                }
            }
        }
        val lawSignalScope = listOf(cleanTitle, cleanOrg, cleanReq).filter { it.isNotEmpty() }.joinToString("\n")
        if (!STRICT_LAW_SIGNAL_RE.containsMatchIn(lawSignalScope)) {
            return AudienceEvaluation(false, UNCONFIRMED, "discipline", "缺少明确法学/法律学科要素（非纯法学征文）", cleanTitle.take(40))
        }

        // 3.5 开放范围硬约束：排除外校校内封闭征文、外校转发通知与地方律协内部专场
        val isXtuOrHunan = XTU_OR_HUNAN_RE.containsMatchIn(combined)
        val isNationwideOpen = NATIONWIDE_OPEN_SCOPE_RE.containsMatchIn(combined)
        if (!isXtuOrHunan) {
            OTHER_SCHOOL_FORWARD_RE.find(cleanTitle)?.let {
                return AudienceEvaluation(false, UNCONFIRMED, "scope", "外校校内转发通知（应保留主办方原版，排除他校校内通道）", it.value)
            }
            if (!isNationwideOpen) {
                CAMPUS_ONLY_RE.find(combined)?.let {
                    return AudienceEvaluation(false, UNCONFIRMED, "scope", "仅限他校校内师生参加（非面向全国高校开放）", it.value)
                }
            }
        }
        LOCAL_BAR_ASSOC_RE.find(titleAndOrg)?.let {
            if (!ACADEMIC_CO_ORG_RE.containsMatchIn(cleanOrg) && !ACADEMIC_OR_STUDENT_WELCOME_RE.containsMatchIn(combined)) {
                return AudienceEvaluation(false, UNCONFIRMED, "audience", "地方律师协会/律师专委会内部征文（面向执业律师，未向高校研究生开放）", it.value)
            }
        }

        // 4. 目标受众硬约束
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

    // --- 跨源语义去重引擎 ---
    private fun normalizeUrl(url: String): String {
        val clean = url.trim()
        if (clean.isEmpty()) return ""
        return runCatching {
            val u = URL(clean)
            val query = u.query.orEmpty().split('&')
                .filter { it.isNotBlank() && !it.startsWith("utm_") && !it.startsWith("spm=") && !it.startsWith("from=") }
                .joinToString("&")
            val base = "${u.protocol.lowercase()}://${u.host.lowercase()}${if (u.port > 0) ":${u.port}" else ""}${u.path.orEmpty().trimEnd('/')}"
            if (query.isNotEmpty()) "$base?$query" else base
        }.getOrDefault(clean.substringBefore('#').trimEnd('/'))
    }

    private fun normalizeTitleKey(title: String): String = title
        .replace(Regex("^(?:转发|转|通知|公告|重磅)\\s*[:：\\-—]?\\s*"), "")
        .replace(Regex("[【】\\[\\]（）()《》“”\"'·\\s,，.。:：\\-—]"), "")
        .lowercase()

    fun extractCanonicalEventKey(title: String): String {
        val stripped = title.trim()
            .replace(Regex("\\s*[（(]\\d{4}-\\d{2}(?:-\\d{2})?[）)]?$"), "")
            .replace(Regex("^(?:转发|转|通知|公告|重磅|倒计时\\d+天|【[^】]{1,14}】)\\s*[:：\\-—]?\\s*"), "")
            .replace(Regex("^[^，。]{0,24}?关于(?:开展|举办|召开|组织参加|组织开展|征集|公开征集|启动)\\s*"), "")
            .replace(Regex("(?:的?(?:征文|征稿|投稿)?(?:预通知|活动通知|征集通知|通知|启事|公告|指南|征文活动|活动))+$"), "")
            .replace(Regex("(?:征文|征稿|投稿)$"), "")
            .replace(Regex("[【】\\[\\]（）()《》“”\"'·\\s,，.。:：\\-—]"), "")
            .lowercase()
        return stripped.ifEmpty { normalizeTitleKey(title) }
    }

    fun normalizeOrganizerCore(organizer: String, title: String = ""): List<String> {
        var merged = "${organizer.trim()} ${title.trim()}"
            .replace('（', '(')
            .replace('）', ')')
            .replace(Regex("\\([^)]*\\)"), " ")
        for ((re, canonical) in ORG_ALIAS_MAP) {
            merged = merged.replace(re, " $canonical ")
        }
        val tokens = organizer
            .replace('（', '(')
            .replace('）', ')')
            .replace(Regex("\\([^)]*\\)"), "")
            .split(Regex("[、,，/；;\\s]+"))
            .map { it.replace(Regex("(?:指导|主办|承办|协办|编辑部|编委会)$"), "").trim().lowercase() }
            .filter { it.length >= 3 }
        val canonicalHits = ORG_ALIAS_MAP.mapNotNull { (_, canonical) ->
            if (merged.contains(canonical)) canonical.lowercase() else null
        }
        return (canonicalHits + tokens).distinct()
    }

    fun bigramJaccard(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val setA = HashSet<String>(a.length)
        val setB = HashSet<String>(b.length)
        for (i in 0 until a.length - 1) setA.add(a.substring(i, i + 2))
        for (i in 0 until b.length - 1) setB.add(b.substring(i, i + 2))
        var inter = 0
        for (g in setA) if (g in setB) inter++
        val union = setA.size + setB.size - inter
        return if (union == 0) 0.0 else inter.toDouble() / union.toDouble()
    }

    fun areDuplicate(a: CachedCfpEntity, b: CachedCfpEntity): String? {
        val urlA = normalizeUrl(a.sourceUrl)
        val urlB = normalizeUrl(b.sourceUrl)
        if (urlA.isNotEmpty() && urlA == urlB) return "相同原文链接"

        val keyA = extractCanonicalEventKey(a.title)
        val keyB = extractCanonicalEventKey(b.title)
        if (keyA.isNotEmpty() && keyB.isNotEmpty()) {
            if (keyA == keyB) return "相同核心活动名"
            val (shorter, longer) = if (keyA.length <= keyB.length) keyA to keyB else keyB to keyA
            if (shorter.length >= 8 && longer.contains(shorter)) return "同活动转发/变体标题"
            if (shorter.length >= 8 && bigramJaccard(keyA, keyB) >= 0.66) return "高相似征文标题"
        }

        val emailA = sanitizeEmail(a.email).lowercase()
        val emailB = sanitizeEmail(b.email).lowercase()
        if (emailA.isNotEmpty() && emailA == emailB) {
            if (a.deadline.isNullOrBlank() || b.deadline.isNullOrBlank() || a.deadline == b.deadline) {
                return "相同投稿邮箱"
            }
        }

        if (!a.deadline.isNullOrBlank() && a.deadline == b.deadline) {
            val orgsA = normalizeOrganizerCore(a.organizer, a.title)
            val orgsB = normalizeOrganizerCore(b.organizer, b.title)
            if (orgsA.any { it in orgsB }) {
                return "同主办方且同截稿日"
            }
        }
        return null
    }

    fun qualityScore(item: CachedCfpEntity, isProtected: Boolean = false): Int {
        var score = if (isProtected) 1000 else 0
        val host = extractHostname(item.sourceUrl)
        if (OFFICIAL_DOMAIN_RE.containsMatchIn(host)) score += 30
        else if (host.isNotEmpty() && !NEWS_PORTAL_DOMAIN_RE.containsMatchIn(host)) score += 10
        if (!item.deadline.isNullOrBlank() && item.deadline.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) score += 20
        if (sanitizeEmail(item.email).isNotEmpty()) score += 15
        if (item.targetAudience.isNotBlank() && item.targetAudience != UNCONFIRMED) score += 12
        if (item.organizer.trim().length >= 4) score += 8
        if (item.requirements.trim().length >= 40) score += 6
        if (!Regex("^关于(?:开展|组织)").containsMatchIn(item.title)) score += 4
        return score
    }

    private fun mergePair(winner: CachedCfpEntity, loser: CachedCfpEntity): CachedCfpEntity = winner.copy(
        organizer = winner.organizer.ifBlank { loser.organizer },
        deadline = winner.deadline?.takeIf { it.isNotBlank() } ?: loser.deadline,
        email = sanitizeEmail(winner.email).ifBlank { sanitizeEmail(loser.email) },
        requirements = if (winner.requirements.length >= loser.requirements.length) winner.requirements else loser.requirements,
        targetAudience = if (winner.targetAudience.isNotBlank() && winner.targetAudience != UNCONFIRMED) {
            winner.targetAudience
        } else {
            loser.targetAudience.ifBlank { winner.targetAudience }
        }
    )

    fun dedupeEntities(items: List<CachedCfpEntity>): List<CachedCfpEntity> {
        val ranked = items.sortedByDescending { qualityScore(it) }
        val kept = mutableListOf<CachedCfpEntity>()
        for (item in ranked) {
            val dupIdx = kept.indexOfFirst { areDuplicate(it, item) != null }
            if (dupIdx >= 0) {
                kept[dupIdx] = mergePair(kept[dupIdx], item)
            } else {
                kept.add(item.copy(email = sanitizeEmail(item.email)))
            }
        }
        return kept
    }

    /**
     * 在 Room 中查找需要清理的重复远端征文 ID：
     * 优先保留用户手动录入 / 已追踪条目（绝不误删），其余按官方来源与字段完整度择优保留一条。
     */
    fun findDuplicateIdsToPrune(items: List<CfpWithState>): List<String> {
        val ranked = items.sortedByDescending {
            val isProtected = it.cfp.isManualWechat || it.trackStatus != TrackStatus.NONE
            qualityScore(it.cfp, isProtected)
        }
        val kept = mutableListOf<CfpWithState>()
        val toPrune = mutableListOf<String>()
        for (item in ranked) {
            val isProtected = item.cfp.isManualWechat || item.trackStatus != TrackStatus.NONE
            val dup = kept.any { areDuplicate(it.cfp, item.cfp) != null }
            if (dup && !isProtected) {
                toPrune.add(item.cfp.id)
            } else {
                kept.add(item)
            }
        }
        return toPrune
    }
}
