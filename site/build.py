"""构建 Obelisk GitHub Pages，站内地址均相对于当前页面。"""

import hashlib
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from pathlib import Path
from xml.etree import ElementTree as ET
from zipfile import ZIP_DEFLATED, ZipFile

from jinja2 import Environment, FileSystemLoader, StrictUndefined
from markdown import Markdown
from markdown.extensions.toc import slugify_unicode

SITE = Path(__file__).resolve().parent
ROOT = SITE.parent
OUTPUT = ROOT / 'build/pages'
SKILL = ROOT / 'skills/obelisk-battle-config'
REPO = 'https://github.com/MeiYongAI/Obelisk'
NAV = {'': '主页', 'screenshots/': '功能截图', 'changelog/': '更新日志', 'docs/': '文档'}
DOCS = {
    'docs/': ('快速开始', ROOT / 'docs/快速开始.md'),
    'docs/battle/': ('创建战斗配置', ROOT / 'docs/战斗配置入门.md'),
    'docs/staff/': ('永久区杖法示例', ROOT / 'docs/永久区杖法通用.md'),
    'docs/skill/': ('AI 配置助手', ROOT / 'docs/AI配置助手.md'),
    'docs/format/': ('配置文件格式', SKILL / 'references/format.md'),
}
SHOTS = [
    ('battle.webp', '战斗全景', '查看轮次、出手间隔和敌人状态，手动操作或启动本轮自动战斗。'),
    ('spell.webp', '法术选择', '按类别查看法术、魔力消耗和剩余冷却回合。'),
    ('rule-canvas-zh.png', '节点画布', '将生命阈值连到喝药动作，单独启用或停用规则。'),
    ('binding.webp', '自动匹配', '按人格和装备套装，为不同场景指定战斗配置。'),
    ('report.webp', '战斗结算', '查看本场的耗时、回合数、造成伤害和收支。'),
    ('character.webp', '角色概况', '切换套装，分配属性点，检查战斗配置的绑定情况。'),
    ('equipment.webp', '装备升级', '核对改装需要的材料、库存和费用。'),
    ('charm.webp', '装备护符', '选择护符和护符袋，核对占用点数与所需材料。'),
    ('market.webp', '市场订单', '在同一页对照买卖挂单的数量、价格和总额。'),
    ('theme.webp', '主题设置', '自选主题色、浅色或深色模式，以及导航栏样式。'),
]
DOWNLOADS = {
    SKILL: 'obelisk-battle-config.zip',
    SKILL / 'assets/starter.obelisk.json': 'starter.obelisk.json',
    SKILL / 'assets/arena.obelisk.json': 'arena.obelisk.json',
    SKILL / 'references/actions.json': 'actions.json',
    ROOT / 'docs/永久区杖法通用.obelisk.json': '永久区杖法通用.obelisk.json',
    ROOT / 'docs/永久区杖法进阶.obelisk.json': '永久区杖法进阶.obelisk.json',
}
BUNDLE = ('SKILL.md', 'agents/openai.yaml', 'assets/starter.obelisk.json', 'assets/arena.obelisk.json',
          'references/format.md', 'references/actions.json', 'scripts/check.py')


def publish_image(source: Path, output: Path) -> str:
    """复制文档图片并按内容生成浏览器缓存版本。

    Args:
        source (Path): docs/images 内的原图。
        output (Path): 本次站点构建目录。
    Returns:
        str: 站点根目录下带有内容摘要的图片相对地址。
    Callers:
        build.py:build、render_article。
    """
    name = source.relative_to(ROOT / 'docs/images').as_posix()
    data = source.read_bytes()
    destination = output / 'images' / name
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(data)
    return f'images/{name}?v={hashlib.sha256(data).hexdigest()[:12]}'


def render_article(source: Path, base: str, output: Path) -> tuple[str, str]:
    """将仓库 Markdown 中的本地链接映射到站点页面或指定下载文件。

    Args:
        source (Path): 原文绝对路径。
        base (str): 当前页面到站点根目录的相对前缀。
        output (Path): 当前构建的临时目录。
    Returns:
        tuple[str, str]: 正文 HTML 和按标题生成的目录。
    Callers:
        build.py:build。
    """
    md = Markdown(extensions=['tables', 'fenced_code', 'toc'],
                  extension_configs={'toc': {'slugify': slugify_unicode, 'toc_depth': '2-3'}})
    body = ET.fromstring('<article>' + md.convert(source.read_text(encoding='utf-8')) + '</article>')
    routes = {file: route for route, (_, file) in DOCS.items()}
    for link in body.iter('a'):
        href = link.attrib['href']
        if href.startswith(('https://', '#')):
            continue
        target = (source.parent / href).resolve()
        if target in DOWNLOADS:
            link.set('href', base + 'downloads/' + DOWNLOADS[target])
            link.set('download', DOWNLOADS[target])
            link.set('class', 'download')
        else:
            link.set('href', base + routes[target])
    for image in body.iter('img'):
        target = (source.parent / image.attrib['src']).resolve()
        image.set('src', base + publish_image(target, output))
        image.set('loading', 'lazy')
    return ET.tostring(body, encoding='unicode', method='html'), md.toc


def build(output: Path) -> None:
    """检查样例并生成站点及可解压使用的 Skill，发布清单不包含其他项目文件。

    Args:
        output (Path): 保存站点文件的空目录。
    Returns:
        None: 输出写入指定目录。
    Callers:
        build.py 命令行入口，本地预览及 GitHub Actions。
    """
    examples = [file for file in DOWNLOADS if file.name.endswith('.obelisk.json')]
    subprocess.run([sys.executable, SKILL / 'scripts/check.py', *examples], check=True)
    for name in ('assets', 'images', 'downloads'):
        (output / name).mkdir(parents=True)
    for name in ('obelisk.svg', 'site.css', 'site.js'):
        shutil.copyfile(SITE / 'assets' / name, output / 'assets' / name)
    images = {name: publish_image(ROOT / 'docs/images' / name, output) for name, _, _ in SHOTS}
    for file, name in DOWNLOADS.items():
        if file != SKILL:
            shutil.copyfile(file, output / 'downloads' / name)
    with ZipFile(output / 'downloads' / DOWNLOADS[SKILL], 'w', ZIP_DEFLATED) as archive:
        for filename in BUNDLE:
            archive.write(SKILL / filename, f'{SKILL.name}/{filename}')

    env = Environment(loader=FileSystemLoader(SITE / 'templates'), autoescape=True, undefined=StrictUndefined)
    changelog = ROOT / 'CHANGELOG.md'
    apk = re.search(r'\((' + re.escape(REPO) + r'/releases/download/v[0-9.]+/Obelisk-[0-9.]+\.apk)\)',
                    changelog.read_text(encoding='utf-8'))
    if not apk:
        raise ValueError('请在 CHANGELOG.md 中提供正式版 APK 的下载链接')
    env.globals.update(repo=REPO, apk=apk[1], nav=NAV, docs=DOCS, shots=SHOTS, images=images)
    pages = {'': ('HentaiVerse 安卓客户端', None), 'screenshots/': ('功能截图', None),
             'changelog/': ('更新日志', changelog), **DOCS}
    for route, (title, source) in pages.items():
        base = '../' * route.count('/') if route else './'
        section = 'docs/' if route in DOCS else route
        template = env.get_template('article.html' if source else 'gallery.html' if route else 'home.html')
        body, toc = render_article(source, base, output) if source else ('', '')
        html = template.render(title=title, route=route, base=base, section=section, body=body, toc=toc)
        destination = output / route / 'index.html'
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(html, encoding='utf-8')


if __name__ == '__main__':
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=OUTPUT.parent) as temp:
        staging = Path(temp)
        build(staging)
        if OUTPUT.exists():
            if OUTPUT.resolve() != OUTPUT or not (OUTPUT / 'index.html').is_file():
                raise ValueError(f'请先核实输出目录 {OUTPUT}')
            # 只替换由本脚本维护的文件，保留本机额外文件。
            shutil.copytree(staging, OUTPUT, dirs_exist_ok=True)
        else:
            staging.rename(OUTPUT)
    print(f'Pages: {OUTPUT}')
