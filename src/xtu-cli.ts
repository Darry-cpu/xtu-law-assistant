import dns from 'node:dns';
import net from 'node:net';
import { copyFileSync, existsSync, mkdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import YAML from 'yaml';
import { syncXtuLawLectures, type XtuLawConfig } from './adapters/xtu-law.ts';
import {
  syncXtuDocumentChannel,
  type DocumentChannelConfig,
  type DocumentsPayload,
} from './adapters/xtu-notices-rules.ts';
import { syncDailyCorePapers } from './adapters/pkulaw-papers.ts';
import type { VisionConfig } from './parsers/poster-vision.ts';
import {
  dryRunLawCfps,
  syncLawCfps,
  type CfpPipelineConfig,
  type CfpQuerySpec,
} from './parsers/cfp-yuanbao.ts';

// 解决 Node.js 24 在海外 GitHub Actions 访问国内高校官网时默认 250ms Happy Eyeballs 触发 ETIMEDOUT 的问题
dns.setDefaultResultOrder('ipv4first');
if (typeof net.setDefaultAutoSelectFamilyAttemptTimeout === 'function') {
  net.setDefaultAutoSelectFamilyAttemptTimeout(5000);
}

function loadYaml<T>(path: string): T {
  return YAML.parse(readFileSync(path, 'utf-8')) as T;
}

async function runLectures(): Promise<void> {
  const cfg = loadYaml<{
    school: XtuLawConfig;
    vision: {
      default_base_url: string;
      default_model: string;
      max_posters_per_run: number;
      cache_file: string;
    };
    output: { lectures_file: string };
  }>('config/xtu-law.yaml');

  const visionConfig: VisionConfig = {
    base_url: process.env.VISION_BASE_URL || process.env.LLM_BASE_URL || cfg.vision.default_base_url,
    api_key: process.env.VISION_API_KEY || process.env.LLM_API_KEY || '',
    model: process.env.VISION_MODEL || cfg.vision.default_model,
    max_posters_per_run: cfg.vision.max_posters_per_run,
    cache_file: cfg.vision.cache_file,
  };

  console.log('[xtu-cli] 开始同步湘潭大学法学学部学术讲座...');
  const payload = await syncXtuLawLectures(cfg.school, visionConfig, cfg.output.lectures_file);
  console.log(`[xtu-cli] 完成：共 ${payload.items.length} 条讲座，写入 ${cfg.output.lectures_file}`);
  console.log('[xtu-cli] 前 5 条预览：');
  for (const item of payload.items.slice(0, 5)) {
    console.log(
      `  - [${item.publish_date}] ${item.series ? `(${item.series}) ` : ''}${item.speaker ? `${item.speaker}：` : ''}${item.title} | 时间:${item.event_time || '见海报'} | 海报:${item.poster_url ? '有' : '无'}`
    );
  }
}

async function runCfps(isDryRun = false): Promise<void> {
  const cfg = loadYaml<{
    yuanbao: {
      default_endpoint: string;
      freshness: string;
      max_results_per_query: number;
      fetch_detail_max_chars: number;
      request_delay_ms: number;
    };
    llm: {
      default_base_url: string;
      default_model: string;
      default_vision_model?: string;
      audit_cache_file?: string;
    };
    retention: { expired_grace_days: number; max_items: number };
    queries: CfpQuerySpec[];
    output: { cfps_file: string };
  }>('config/cfp-queries.yaml');

  const pipelineConfig: CfpPipelineConfig = {
    endpoint: process.env.YUANBAO_API_URL || cfg.yuanbao.default_endpoint,
    yuanbao_api_key: process.env.YUANBAO_API_KEY || process.env.TENCENTCLOUD_WSA_APIKEY || '',
    freshness: cfg.yuanbao.freshness,
    max_results_per_query: cfg.yuanbao.max_results_per_query,
    fetch_detail_max_chars: cfg.yuanbao.fetch_detail_max_chars,
    request_delay_ms: cfg.yuanbao.request_delay_ms,
    llm_base_url: process.env.LLM_BASE_URL || process.env.VISION_BASE_URL || cfg.llm.default_base_url,
    llm_api_key: process.env.LLM_API_KEY || process.env.VISION_API_KEY || '',
    llm_model: process.env.LLM_MODEL || cfg.llm.default_model,
    vision_base_url: process.env.VISION_BASE_URL || process.env.LLM_BASE_URL || cfg.llm.default_base_url,
    vision_api_key: process.env.VISION_API_KEY || process.env.LLM_API_KEY || '',
    vision_model: process.env.VISION_MODEL || cfg.llm.default_vision_model || 'glm-4v-flash',
    audit_cache_file: cfg.llm.audit_cache_file || 'data/cfp-audit-cache.json',
    expired_grace_days: cfg.retention.expired_grace_days,
    max_items: cfg.retention.max_items,
    queries: cfg.queries,
  };

  if (isDryRun) {
    console.log(`[xtu-cli] 启动法学征文干跑审计（配置查询数：${cfg.queries.length} 组，不覆盖 ${cfg.output.cfps_file}）...`);
    const report = await dryRunLawCfps(pipelineConfig, cfg.output.cfps_file);
    console.log('================ 法学征文过滤干跑对比报告 ================');
    console.log(`运行模式      : ${report.mode === 'live_yuanbao_dry_run' ? '元宝实时搜索干跑' : '现有快照受众规则干跑审计'}`);
    console.log(`配置查询总数  : ${report.query_count} 组/轮（每日 2 轮约 ${report.query_count * 2 * 30} 次/月，免费额度 2000 次/月）`);
    console.log(`过滤前总条数  : ${report.before_count}`);
    console.log(`过滤后保留数  : ${report.after_count}`);
    console.log(
      `累计剔除条数  : ${report.dropped_total}（地域 ${report.dropped_by_region} + 非纯法学 ${report.dropped_by_discipline} + 校内/局部限投 ${report.dropped_by_scope} + 受众排除 ${report.dropped_by_audience} + 语义去重 ${report.dropped_by_duplicate} + 非征文噪声 ${report.dropped_by_noise}）`
    );
    console.log(
      `保留受众分布  : 研究生可投=${report.audience_breakdown['研究生可投']} | 在校学生=${report.audience_breakdown['在校学生']} | 不限对象=${report.audience_breakdown['不限对象']} | 待确认=${report.audience_breakdown['待确认']}`
    );
    const kindLabel: Record<string, string> = {
      region: '地域排除',
      discipline: '非纯法学排除',
      scope: '校内/局部限投',
      audience: '受众排除',
      duplicate: '语义去重',
      noise: '非征文噪声',
    };
    console.log('--- 剔除样本明细 ---');
    report.dropped_samples.forEach((s, idx) => {
      console.log(
        `  ${String(idx + 1).padStart(2, '0')}. [${kindLabel[s.exclude_kind] || s.exclude_kind}] 《${s.title}》 (${s.organizer || '未知主办'})`
      );
      console.log(`      原因: ${s.exclude_reason} | 命中证据: "${s.matched_evidence}"`);
    });
    console.log('--- 保留样本预览（前 10 条） ---');
    report.kept_items.slice(0, 10).forEach((item, idx) => {
      console.log(
        `  ${String(idx + 1).padStart(2, '0')}. [${item.target_audience || '待确认'}] [${item.category}] ${item.title} (${item.deadline || '截稿待定'})`
      );
    });
    return;
  }

  console.log('[xtu-cli] 开始同步法学征文信息...');
  const payload = await syncLawCfps(pipelineConfig, cfg.output.cfps_file);
  console.log(`[xtu-cli] 完成：共 ${payload.items.length} 条征文，写入 ${cfg.output.cfps_file}`);
}

async function runNotices(): Promise<void> {
  const cfg = loadYaml<{
    school: {
      base_url: string;
      fallback_base_url?: string;
      request_delay_ms: number;
      timeout_ms: number;
      user_agent: string;
    };
    notices: { list_url: string; max_pages: number; output_file: string };
  }>('config/xtu-notices-rules.yaml');

  const channelCfg: DocumentChannelConfig = {
    ...cfg.school,
    list_url: cfg.notices.list_url,
    max_pages: cfg.notices.max_pages,
  };

  console.log(`[xtu-cli] 开始增量同步湘大法学学部「通知公告」（前 ${channelCfg.max_pages} 页）...`);
  const payload = await syncXtuDocumentChannel({
    channel: 'notice',
    config: channelCfg,
    outputPath: cfg.notices.output_file,
  });
  console.log(`[xtu-cli] 完成：共 ${payload.items.length} 条通知公告，写入 ${cfg.notices.output_file}`);
  for (const item of payload.items.slice(0, 5)) {
    console.log(
      `  - ${item.is_pinned ? '[置顶] ' : ''}[${item.publish_date}] [${item.tags.join('/')}] ${item.title} | 附件:${item.attachments.length}`
    );
  }
}

async function runRules(forceFull = false): Promise<void> {
  const cfg = loadYaml<{
    school: {
      base_url: string;
      fallback_base_url?: string;
      request_delay_ms: number;
      timeout_ms: number;
      user_agent: string;
    };
    rules: {
      list_url: string;
      full_max_pages: number;
      incremental_max_pages: number;
      min_full_count: number;
      output_file: string;
    };
  }>('config/xtu-notices-rules.yaml');

  const existingCount = existsSync(cfg.rules.output_file)
    ? ((JSON.parse(readFileSync(cfg.rules.output_file, 'utf-8')) as DocumentsPayload).items?.length ?? 0)
    : 0;
  const needFull = forceFull || existingCount < cfg.rules.min_full_count;
  const maxPages = needFull ? cfg.rules.full_max_pages : cfg.rules.incremental_max_pages;

  const channelCfg: DocumentChannelConfig = {
    ...cfg.school,
    list_url: cfg.rules.list_url,
    max_pages: maxPages,
  };

  console.log(
    `[xtu-cli] 开始同步湘大法学学部「规章制度」（${needFull ? `首次/全量模式，最多 ${maxPages} 页` : `增量模式，检查第 1 页`}）...`
  );
  const payload = await syncXtuDocumentChannel({
    channel: 'rule',
    config: channelCfg,
    outputPath: cfg.rules.output_file,
    skipExistingDetails: !forceFull,
  });
  const withAtt = payload.items.filter((i) => i.attachments.length > 0);
  console.log(
    `[xtu-cli] 完成：共 ${payload.items.length} 条规章制度（含附件 ${withAtt.length} 条），写入 ${cfg.rules.output_file}`
  );
  for (const item of payload.items.slice(0, 5)) {
    console.log(
      `  - ${item.is_pinned ? '[置顶] ' : ''}[${item.publish_date}] [${item.tags.join('/')}] ${item.title} | 附件:${item.attachments.length}`
    );
  }
}

async function runPapers(isDryRun = false): Promise<void> {
  console.log(`[xtu-cli] 开始同步「每日核心法学论文」${isDryRun ? '（干跑模式，不落盘）' : ''}...`);
  const res = await syncDailyCorePapers({ dryRun: isDryRun });
  if (res.skipped) {
    console.log(`[xtu-cli] 已优雅跳过核心论文同步（原因：${res.reason}）`);
    return;
  }
  console.log(
    `[xtu-cli] 完成：${res.push_date} 新增精选 ${res.selected.length} 篇（近 30 天归档共 ${res.payload.items.length} 篇 / ${res.payload.total_days} 天）`
  );
  for (const item of res.selected.slice(0, 5)) {
    console.log(
      `  - [${item.publish_year}${item.issue ? ` ${item.issue}` : ''}] [${item.journal}] [${item.discipline_tags.join('/')}] ${item.title}（${item.authors.join('、') || '佚名'}）`
    );
  }
}

function prepareAssets(): void {
  const assetsDir = join('android', 'app', 'src', 'main', 'assets', 'data');
  mkdirSync(assetsDir, { recursive: true });
  for (const name of ['lectures.json', 'cfps.json', 'notices.json', 'rules.json', 'daily-papers.json']) {
    const src = join('data', name);
    const dst = join(assetsDir, name);
    if (existsSync(src)) {
      copyFileSync(src, dst);
      console.log(`[xtu-cli] 已预置离线数据 -> ${dst}`);
    } else {
      console.warn(`[xtu-cli] 缺少 ${src}，跳过复制`);
    }
  }
  const journalsSrc = join('config', 'core-journals.json');
  const journalsDst = join(assetsDir, 'core-journals.json');
  if (existsSync(journalsSrc)) {
    copyFileSync(journalsSrc, journalsDst);
    console.log(`[xtu-cli] 已预置核心期刊白名单 -> ${journalsDst}`);
  }
}

async function main(): Promise<void> {
  const cmd = process.argv[2] || 'sync';
  const hasDryRunFlag = process.argv.includes('--dry-run');
  const hasFullFlag = process.argv.includes('--full');
  if (cmd === 'lectures') {
    await runLectures();
  } else if (cmd === 'cfps') {
    await runCfps(hasDryRunFlag);
  } else if (cmd === 'cfps:dry-run') {
    await runCfps(true);
  } else if (cmd === 'notices') {
    await runNotices();
  } else if (cmd === 'rules') {
    await runRules(hasFullFlag);
  } else if (cmd === 'docs') {
    await runNotices();
    await runRules(hasFullFlag);
  } else if (cmd === 'papers') {
    await runPapers(hasDryRunFlag);
  } else if (cmd === 'prepare-assets') {
    prepareAssets();
  } else if (cmd === 'sync') {
    await runLectures();
    await runNotices();
    await runRules(hasFullFlag);
    await runCfps();
    await runPapers(hasDryRunFlag);
    prepareAssets();
  } else {
    console.error(`未知命令: ${cmd}（支持 lectures | notices | rules | docs | cfps | cfps:dry-run | papers | sync | prepare-assets）`);
    process.exit(1);
  }
}

main().catch((err) => {
  console.error('[xtu-cli] 执行失败:', err);
  process.exit(1);
});
