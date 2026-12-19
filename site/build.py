"""构建 Obelisk GitHub Pages 和当前版本的 GitHub Release 说明。"""

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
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
PUBLIC = 'https://meiyongai.github.io/Obelisk/'
LANGUAGES = {'zh-CN': '简体中文', 'zh-TW': '繁體中文（台灣）', 'zh-HK': '繁體中文（香港）',
             'en': 'English', 'ja': '日本語', 'ko': '한국어'}
PREFIX = {tag: '' if tag == 'zh-CN' else tag + '/' for tag in LANGUAGES}
NAV = ('', 'screenshots/', 'changelog/', 'docs/')
DOCS = {
    'docs/': (ROOT / 'docs/快速开始.md', 'quick-start.md'),
    'docs/battle/': (ROOT / 'docs/战斗配置入门.md', 'battle.md'),
    'docs/configs/': (ROOT / 'docs/配置库.md', 'configs.md'),
    'docs/staff/': (ROOT / 'docs/永久区杖法通用.md', 'staff.md'),
    'docs/skill/': (ROOT / 'docs/AI配置助手.md', 'ai-guide.md'),
    'docs/format/': (SKILL / 'references/format.md', 'format.md'),
}
SHOTS = ('battle-start.webp', 'battle.webp', 'spell.webp', 'rule-canvas-zh.png', 'binding.webp', 'report.webp',
         'battle-history.webp', 'character.webp', 'equipment.webp', 'charm.webp', 'market.webp', 'theme.webp', 'backup.webp')
SCREENSHOTS = frozenset((*SHOTS, 'staff-library.png'))
PROFILES = {ROOT / 'docs/configs' / f'{slug}.obelisk.json': f'{slug}.obelisk.json' for slug in (
    'jpx-1h', 'jpx-1h-tower', 'jpx-2h', 'jpx-staff', 'jpx-2h-mace', 'isekai-2h-grindfest',
)}
DOWNLOADS = {
    **PROFILES,
    SKILL: 'obelisk-battle-config.zip',
    SKILL / 'assets/starter.obelisk.json': 'starter.obelisk.json',
    SKILL / 'assets/arena.obelisk.json': 'arena.obelisk.json',
    SKILL / 'references/actions.json': 'actions.json',
    ROOT / 'docs/永久区杖法通用.obelisk.json': '永久区杖法通用.obelisk.json',
    ROOT / 'docs/永久区杖法进阶.obelisk.json': '永久区杖法进阶.obelisk.json',
}
BUNDLE = ('SKILL.md', 'agents/openai.yaml', 'assets/starter.obelisk.json', 'assets/arena.obelisk.json',
          'references/format.md', 'references/actions.json', 'scripts/check.py', 'scripts/messages.json')


def publish_asset(source: Path, root: Path, output: Path) -> str:
    """复制静态资源并按内容生成浏览器缓存版本。

    Args:
        source (Path): 待发布的图片、样式或脚本。
        root (Path): 源文件所在的 site 或 docs 目录。
        output (Path): 本次站点构建目录。
    Returns:
        str: 站点根目录下带有内容摘要的资源相对地址。
    Callers:
        build.py:build、render_article。
    """
    name = source.relative_to(root).as_posix()
    data = source.read_bytes()
    destination = output / name
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(data)
    return f'{name}?v={hashlib.sha256(data).hexdigest()[:12]}'


def render_article(source: Path, base: str, output: Path, routes: dict[Path, str],
                   root: str, prefix: str) -> tuple[str, str]:
    """将仓库 Markdown 中的本地链接映射到站点页面或指定下载文件。

    Args:
        source (Path): 原文绝对路径。
        base (str): 当前页面到本语言首页的相对前缀。
        output (Path): 当前构建的临时目录。
        routes (dict[Path, str]): 本语言各 Markdown 文件的站点路径。
        root (str): 到站点共用图片的相对前缀。
        prefix (str): 当前语言相对于站点根目录的路径。
    Returns:
        tuple[str, str]: 正文 HTML 和按标题生成的目录。
    Callers:
        build.py:build。
    """
    md = Markdown(extensions=['tables', 'fenced_code', 'toc'],
                  extension_configs={'toc': {'slugify': slugify_unicode, 'toc_depth': '2-3'}})
    body = ET.fromstring('<article>' + md.convert(source.read_text(encoding='utf-8')) + '</article>')
    for link in body.iter('a'):
        href = link.attrib['href']
        if href.startswith(PUBLIC):
            name = href.removeprefix(f'{PUBLIC}{prefix}downloads/')
            if name not in DOWNLOADS.values():
                raise ValueError(f'{source} 的下载地址与当前语言或文件清单不符：{href}')
        elif href.startswith(('https://', '#')):
            continue
        else:
            target = (source.parent / href).resolve()
            if target not in DOWNLOADS:
                link.set('href', base + routes[target])
                continue
            name = DOWNLOADS[target]
        link.set('href', base + 'downloads/' + name)
        link.set('download', name)
        link.set('class', 'download')
    for image in body.iter('img'):
        target = (source.parent / image.attrib['src']).resolve()
        if target.parent != ROOT / 'docs/images' / prefix or target.name not in SCREENSHOTS:
            raise ValueError(f'{source} 未使用本语言的正式截图：{target}')
        image.set('src', root + publish_asset(target, ROOT / 'docs', output))
        image.set('loading', 'lazy')
    return ET.tostring(body, encoding='unicode', method='html'), md.toc


def publish_downloads(downloads: Path, directory: Path, t: dict, lang: str) -> None:
    """生成本语言的配置和离线 Skill，并用包内工具检查所有下载配置。

    Args:
        downloads (Path): 当前语言的下载目录。
        directory (Path): 当前语言的文档目录。
        t (dict): 页面文案和配置显示文本。
        lang (str): 客户端语言标签。
    Returns:
        None: 写入配置、动作表和压缩包。
    Callers:
        build.py:build。
    """
    downloads.mkdir(parents=True)
    bundle = {name: (SKILL / name).read_bytes() for name in BUNDLE}
    messages = json.loads(bundle['scripts/messages.json'])
    for file, name in DOWNLOADS.items():
        if file == SKILL:
            continue
        data = file.read_bytes()
        if lang != 'zh-CN' and name.endswith('.obelisk.json'):
            sample = json.loads(data)
            sample['program']['name'] = t['examples'][name]
            if file in PROFILES:
                for block in sample['program']['blocks']:
                    if block['reason']:
                        block['reason'] = t['profileWait'][block['reason']]
            if name == 'arena.obelisk.json':
                for block, reason in zip((b for b in sample['program']['blocks'] if b['reason']), t['wait'], strict=True):
                    block['reason'] = reason
            data = (json.dumps(sample, ensure_ascii=False, indent=2) + '\n').encode()
            if 'assets/' + name in bundle:
                bundle['assets/' + name] = data
        (downloads / name).write_bytes(data)
    if lang != 'zh-CN':
        for destination in ('SKILL.md', 'references/format.md', 'agents/openai.yaml', 'scripts/messages.json'):
            filename = Path(destination).name
            text = (directory / filename).read_text(encoding='utf-8')
            if filename == 'format.md':
                text = text.replace('../../skills/obelisk-battle-config/references/', '')
                text = text.replace('../../skills/obelisk-battle-config/assets/', '../assets/')
            elif filename == 'SKILL.md':
                text = text.replace('../../skills/obelisk-battle-config/', '')
                text = text.replace('](format.md)', '](references/format.md)')
            bundle[destination] = text.encode()
    translated = json.loads(bundle['scripts/messages.json'])
    if translated.keys() != messages.keys():
        raise ValueError(f'{lang} 的检查提示不完整：{translated.keys() ^ messages.keys()}')
    for key, message in messages.items():
        if sorted(re.findall(r'{[^}]+}', message)) != sorted(re.findall(r'{[^}]+}', translated[key])):
            raise ValueError(f'{lang} 的检查提示 {key} 参数不一致')
    with ZipFile(downloads / DOWNLOADS[SKILL], 'w', ZIP_DEFLATED) as archive:
        for name, data in bundle.items():
            archive.writestr(f'{SKILL.name}/{name}', data)
    with TemporaryDirectory() as temp:
        with ZipFile(downloads / DOWNLOADS[SKILL]) as archive:
            archive.extractall(temp)
        check = Path(temp) / SKILL.name / 'scripts/check.py'
        subprocess.run([sys.executable, check, *sorted(downloads.glob('*.obelisk.json'))], check=True)


def latest_release(source: Path) -> tuple[str, str, str]:
    """读取更新日志首个版本，核对标题、安装包与标签，并分离下载行和发布正文。

    Args:
        source (Path): 当前语言的 Markdown 更新日志。
    Returns:
        tuple[str, str, str]: 版本号、正式 APK 地址和本版 Markdown 正文。
    Callers:
        build.py:build。
    """
    sections = re.split(r'^## +', source.read_text(encoding='utf-8'), maxsplit=2, flags=re.MULTILINE)
    if len(sections) < 2:
        raise ValueError(f'{source} 缺少版本标题')
    title, _, entry = sections[1].partition('\n')
    version = title.split(' ', 1)[0]
    number = r'(?:0|[1-9][0-9]{0,2})'
    if not re.fullmatch(rf'{number}\.{number}\.{number}', version):
        raise ValueError(f'{source} 的首个版本号无效：{version}')
    links, _, notes = entry.strip().partition('\n')
    apk = f'{REPO}/releases/download/v{version}/Obelisk-{version}.apk'
    if f']({apk})' not in links or f']({REPO}/releases/tag/v{version})' not in links:
        raise ValueError(f'{source} 的下载链接或标签与 {version} 不一致')
    if not notes.strip():
        raise ValueError(f'{source} 缺少 {version} 的更新说明')
    return version, apk, notes.strip()


def build(output: Path, *, approve_screenshots: bool = False) -> tuple[str, str]:
    """检查样例，生成站点、离线 Skill 和独立的发布说明。

    Args:
        output (Path): 保存站点文件的空目录。
        approve_screenshots (bool): 仅在人工核对后指定，构建成功时更新正式截图摘要。
    Returns:
        tuple[str, str]: GitHub Release 的标签和 Markdown 正文，不写入公开站点目录。
    Callers:
        build.py 命令行入口，本地预览及 GitHub Actions。
    """
    config = ROOT / 'app/src/main/res/xml/locales_config.xml'
    supported = {node.attrib['{http://schemas.android.com/apk/res/android}name'] for node in ET.parse(config).getroot()}
    catalogs = {path.stem for path in (SITE / 'locales').glob('*.json')}
    if catalogs != supported:
        raise ValueError(f'语言资源与客户端不一致：{catalogs ^ supported}')
    if set(LANGUAGES) != supported:
        raise ValueError(f'客户端与文档的语言不一致：{supported ^ set(LANGUAGES)}')
    images_root = ROOT / 'docs/images'
    expected = {prefix + name for prefix in PREFIX.values() for name in SCREENSHOTS}
    actual = {file.relative_to(images_root).as_posix() for file in images_root.rglob('*')
              if file.is_file() and file.suffix.lower() in {'.png', '.webp', '.jpeg', '.jpg', '.gif', '.avif'}}
    if actual != expected:
        raise ValueError(f'正式截图缺失：{sorted(expected - actual)}；未登记的图片：{sorted(actual - expected)}')
    assets = {name: publish_asset(SITE / 'assets' / name, SITE, output)
              for name in ('obelisk.svg', 'site.css', 'site.js')}
    env = Environment(loader=FileSystemLoader(SITE / 'templates'), autoescape=True, undefined=StrictUndefined)
    changelog = ROOT / 'CHANGELOG.md'
    version, apk, notes = latest_release(changelog)
    tag = f'v{version}'
    anchors = {}
    env.globals.update(repo=REPO, apk=apk, assets=assets, languages=LANGUAGES, prefixes=PREFIX)
    for lang, prefix in PREFIX.items():
        t = json.loads((SITE / 'locales' / f'{lang}.json').read_text(encoding='utf-8'))
        directory = ROOT / 'docs' / prefix
        readme = ROOT / (f'README.{lang}.md' if prefix else 'README.md')
        for index in [readme, directory / 'README.md']:
            if not index.is_file():
                raise FileNotFoundError(index)
        previews = re.findall(r'<img\b[^>]*\bsrc="docs/images/([^"]+)"', readme.read_text(encoding='utf-8'))
        if not previews or not set(previews) <= {prefix + name for name in SCREENSHOTS}:
            raise ValueError(f'{readme} 请使用本语言的正式截图：{previews}')
        changes = directory / 'CHANGELOG.md' if prefix else changelog
        if prefix and latest_release(changes)[0] != version:
            raise ValueError(f'{lang} 的更新日志首个版本应为 {version}')
        publish_downloads(output / prefix / 'downloads', directory, t, lang)
        nav = dict(zip(NAV, t['nav'], strict=True))
        docs = {route: (label, directory / filename if prefix else source)
                for (route, (source, filename)), label in zip(DOCS.items(), t['chapters'], strict=True)}
        routes = {file: route for route, (_, file) in docs.items()}
        shots = [(name, *caption) for name, caption in zip(SHOTS, t['shots'], strict=True)]
        images = {name: publish_asset(images_root / prefix / name, ROOT / 'docs', output)
                  for name in SHOTS}
        pages = {'': (t['tagline'], None), 'screenshots/': (nav['screenshots/'], None),
                 'changelog/': (nav['changelog/'], changes), **docs}
        for route, (title, source) in pages.items():
            base = '../' * route.count('/') or './'
            root = '../' * (prefix + route).count('/') or './'
            section = 'docs/' if route in DOCS else route
            template = env.get_template('article.html' if source else 'gallery.html' if route else 'home.html')
            body, toc = render_article(source, base, output, routes, root, prefix) if source else ('', '')
            if route == 'changelog/':
                anchor = re.search(r'<h2 id="([^"]+)"', body)
                if not anchor:
                    raise ValueError(f'{changes} 未生成版本标题锚点')
                anchors[lang] = anchor[1]
            html = template.render(title=title, route=route, base=base, section=section, body=body, toc=toc,
                                   lang=lang, t=t, root=root, nav=nav, docs=docs, images=images, shots=shots)
            destination = output / prefix / route / 'index.html'
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_text(html, encoding='utf-8')
    release = env.get_template('release.md.j2').render(
        tag=tag, changes=notes, public=PUBLIC, project=REPO.removeprefix('https://github.com/'), anchors=anchors)
    manifest = SITE / 'screenshots.json'
    digests = {name: hashlib.sha256((output / 'images' / name).read_bytes()).hexdigest() for name in sorted(expected)}
    if approve_screenshots:
        manifest.write_text(json.dumps({'reviewedFor': tag, 'sha256': digests}, indent=2) + '\n', encoding='utf-8', newline='\n')
    else:
        approved = json.loads(manifest.read_text(encoding='utf-8'))['sha256']
        changed = sorted(name for name in approved.keys() | digests.keys() if approved.get(name) != digests.get(name))
        if changed:
            raise ValueError(f'截图与审核记录不符：{changed}。请核对截图来源，参阅 site/README.md。')
    return tag, release


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--approve-screenshots', action='store_true', help='人工核对全部正式截图后更新 SHA-256 清单')
    args = parser.parse_args()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=OUTPUT.parent) as temp:
        staging = Path(temp)
        tag, release = build(staging, approve_screenshots=args.approve_screenshots)
        if OUTPUT.exists():
            if OUTPUT.resolve() != OUTPUT or not (OUTPUT / 'index.html').is_file():
                raise ValueError(f'请先核实输出目录 {OUTPUT}')
            # 只替换由本脚本维护的文件，保留本机额外文件。
            shutil.copytree(staging, OUTPUT, dirs_exist_ok=True)
        else:
            staging.rename(OUTPUT)
    notes_path = OUTPUT.parent / f'release-{tag}.md'
    notes_path.write_text(release + '\n', encoding='utf-8', newline='\n')
    print(f'Pages: {OUTPUT}')
    print(f'Release: {tag} / {notes_path}')
