# -*- coding: utf-8 -*-
"""按模板版式生成技术岗简历 DOCX：深蓝标题栏 + 基本信息表格 + 分节蓝条。"""
from docx import Document
from docx.shared import Pt, Cm, RGBColor, Emu
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.oxml.ns import qn
from docx.oxml import OxmlElement

BLUE = RGBColor(0x1F, 0x3E, 0x7A)      # 模板深蓝
GRAY = RGBColor(0x59, 0x59, 0x59)

def set_font(run, size=10.5, bold=False, color=None, name='微软雅黑'):
    run.font.name = name
    run._element.rPr.rFonts.set(qn('w:eastAsia'), name)
    run.font.size = Pt(size)
    run.font.bold = bold
    if color is not None:
        run.font.color.rgb = color

def shade(cell_or_p, hex_color):
    """给单元格或段落加底纹色块"""
    el = cell_or_p._tc if hasattr(cell_or_p, '_tc') else cell_or_p._p.get_or_add_pPr()
    shd = OxmlElement('w:shd')
    shd.set(qn('w:val'), 'clear'); shd.set(qn('w:fill'), hex_color)
    (cell_or_p._tc.get_or_add_tcPr() if hasattr(cell_or_p, '_tc') else el).append(shd)

def bar(doc, text):
    """蓝色小节标题条，如「项目经历」"""
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(10)
    p.paragraph_format.space_after = Pt(6)
    r = p.add_run('  ' + text)
    set_font(r, 12, True, RGBColor(0xFF, 0xFF, 0xFF))
    shade(p, '1F3E7A')
    return p

def line(doc, text_runs, space_after=4, indent=None):
    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(space_after)
    if indent:
        p.paragraph_format.left_indent = Cm(indent)
    for t, kw in text_runs:
        r = p.add_run(t)
        set_font(r, **kw)
    return p

doc = Document()
sec = doc.sections[0]
sec.page_width, sec.page_height = Cm(21), Cm(29.7)
sec.top_margin = sec.bottom_margin = Cm(1.6)
sec.left_margin = sec.right_margin = Cm(1.8)

# ===== 顶部大标题 =====
tp = doc.add_paragraph(); tp.paragraph_format.space_after = Pt(2)
r = tp.add_run('个人简历'); set_font(r, 26, True, BLUE)
r2 = tp.add_run('　｜　Personal Resume'); set_font(r2, 12, False, GRAY)
sp = doc.add_paragraph(); sp.paragraph_format.space_after = Pt(8)
sr = sp.add_run('目标职位：Java 后端开发工程师'); set_font(sr, 11, True)
# 标题下粗分隔线（用段落底边框模拟）
ppr = sp._p.get_or_add_pPr()
pbdr = OxmlElement('w:pBdr'); bottom = OxmlElement('w:bottom')
bottom.set(qn('w:val'), 'single'); bottom.set(qn('w:sz'), '18'); bottom.set(qn('w:color'), '1F3E7A')
pbdr.append(bottom); ppr.append(pbdr)

# ===== 基本信息 =====
bar(doc, '基本信息')
info = [
    ('姓　　名', '【姓名】', '出生年月', '【YYYY.MM】'),
    ('电　　话', '【手机号】', '邮　　箱', '【邮箱】'),
    ('毕业院校', '【学校】', '学　　历', '本科'),
    ('专　　业', '【专业】', '住　　址', '【城市】'),
]
tbl = doc.add_table(rows=len(info), cols=4)
tbl.alignment = WD_TABLE_ALIGNMENT.CENTER
for i, row in enumerate(info):
    for j, txt in enumerate(row):
        c = tbl.cell(i, j)
        c.paragraphs[0].paragraph_format.space_after = Pt(2)
        r = c.paragraphs[0].add_run(txt)
        set_font(r, 10.5, j % 2 == 0, BLUE if j % 2 == 0 else None)
        if j % 2 == 0:
            shade(c, 'EDF1F8')

# ===== 教育背景 =====
bar(doc, '教育背景')
line(doc, [('【20XX.09 - 20XX.06】', dict(bold=True)),
           ('　　　【学校名称】', dict()),
           ('　　　【专业】 · 本科', dict())], space_after=2)
line(doc, [('主修课程：', dict(bold=True)),
           ('数据结构、计算机网络、操作系统、数据库原理、Java 程序设计等', dict())], space_after=6)

# ===== 专业技能 =====
bar(doc, '专业技能')
skills = [
    'Java 基础扎实，熟悉集合、并发、JVM 内存模型与常见设计模式；编码规范良好，注释与命名自解释',
    'Spring 生态：Spring Boot / Spring MVC / MyBatis-Plus，理解 IoC/AOP 与自动装配机制',
    '微服务：Spring Cloud Gateway、Nacos 注册与配置中心、OpenFeign 服务间调用与身份透传',
    'MySQL：索引设计与执行计划分析、事务隔离级别、条件更新防并发的乐观锁写法',
    'Redis：缓存一致性（TTL/版本号失效/空值防穿透/定时预热）、Set 挡板、Lua 原子操作',
    '安全认证：JWT(RS256) 签发与网关统一验签、接口级 RBAC 准入控制、越权防护',
    '其他：阿里云 OSS 对象存储、Knife4j 接口文档、Git；有 LLM API 集成与大模型 Prompt 约束实践经验',
]
for s in skills:
    line(doc, [('· ', dict(bold=True, color=BLUE)), (s, dict())], space_after=3)

# ===== 项目经历 =====
bar(doc, '项目经历')
line(doc, [('校园商圈电商平台（微服务）', dict(bold=True, size=11)),
           ('　20XX.XX - 至今　|　独立后端开发', dict(color=GRAY))], space_after=2)
line(doc, [('技术栈：', dict(bold=True)),
           ('Spring Boot 3 / Spring Cloud Gateway / Nacos / OpenFeign / MyBatis-Plus / MySQL / Redis / JWT(RS256) / 阿里云 OSS / DeepSeek API', dict())], space_after=3)
line(doc, [('项目简介：', dict(bold=True)),
           ('B2B2C 本地生活电商平台，含商家端与顾客小程序端，按业务域拆分为用户、店铺、商品、购物车、交易、支付、优惠券 7 个微服务与统一网关，独立完成架构搭建与核心链路开发。', dict())], space_after=4)
points = [
    ('双身份认证体系', '网关全局过滤器统一完成 RSA 验签与 Redis 会话校验，JWT claim 区分商家/顾客身份并经请求头透传下游；自定义 @RequireIdentity 注解实现方法级准入控制，两套自增 ID 体系严格隔离，杜绝跨身份越权访问。'),
    ('优惠券高并发防超发', '以"条件 UPDATE（stock>0）+ 领取记录唯一索引 + 本地事务回滚"作为正确性底座，Redis Set 作已领标记挡板拦截重复请求（命中时零 SQL 开销）；券模板/持券快照双表模型，面额门槛在领取瞬间固化，商家改模板不影响已发券。'),
    ('券全生命周期状态机', '领取→下单原子锁券（WHERE status 前置条件防双花）→支付回调幂等核销→取消退回；抵扣金额由服务端计算并固化进订单账单，前端仅展示不参与算价。'),
    ('结算试算链路', '确认订单页按购物项实时试算"一店一单"虚拟结算单（不落库、可反复刷新），支撑可用券判定与"再买 X 元可用"凑单提示；金额与商品构成全部服务端读库计算，杜绝前端篡改价格骗券。'),
    ('缓存一致性实践', '热点数据 TTL 缓存 + 版本号 key 批量失效（O(1) 使不可枚举的分页缓存集体过期）+ 空值缓存防穿透 + 定时任务凌晨预热；写路径同步失效，规避不一致窗口。'),
    ('AI 经营分析', '聚合订单多维指标（销售额/客单价/履约积压/券核销率），以受约束 Prompt（禁止编造数字、缺失维度显式声明）接入 DeepSeek，输出经营报告并支持多轮追问；上下文仅传聚合数据，不向第三方泄露订单明细与用户隐私。'),
    ('工程规范与踩坑治理', '统一响应契约与 Jackson 全局序列化（Long→字符串防 JS 精度截断、时间格式归一）；图片全链路"库存 objectName、出口拼 URL"换桶不清缓存；排查并修复身份误标导致的静默降级、MyBatis Map 结果集反射歧义等一批线上疑难问题。'),
]
for i, (t, d) in enumerate(points, 1):
    line(doc, [(f'{i}. {t}：', dict(bold=True)), (d, dict())], space_after=3)

# ===== 荣誉证书（可选）=====
bar(doc, '荣誉与证书')
line(doc, [('· 【奖学金/竞赛等，没有可删除本栏】　　· 【CET-4/6、计算机证书等】', dict())], space_after=2)

out = r'E:\workspace\business_assistant\.dsh-deliverables\个人简历-Java后端.docx'
doc.save(out)
print('SAVED', out)
