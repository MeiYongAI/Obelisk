"""在指定的 Android 模拟器上构建并采集文档图片，原图和待审核文件按批次分开保存。"""

import argparse
import re
import subprocess
from pathlib import Path
from uuid import uuid4

from PIL import Image

from build import ROOT, SHOTS, SKILL

PACKAGE = 'com.mitahv.mobile'
REMOTE = f'/sdcard/Android/data/{PACKAGE}/files'
PROGRAMS = {
    'basic': ROOT / 'docs/永久区杖法通用.obelisk.json',
    'advanced': ROOT / 'docs/永久区杖法进阶.obelisk.json',
    'starter': SKILL / 'assets/starter.obelisk.json',
    'arena': SKILL / 'assets/arena.obelisk.json',
}
SCENES = {
    'PageNavigationTest#captureGuidePages': {
        'market': 'market.webp', 'binding': 'binding.webp', 'backup': 'backup.webp',
        'canvas': 'rule-canvas-zh.png', 'library': 'staff-library.png',
    },
    'PageNavigationTest#overviewLayout': {'main': 'character.webp'},
    'PageNavigationTest#chineseArmoryEditors': {'zh-upgrade': 'equipment.webp', 'zh-charm': 'charm.webp'},
    'PageNavigationTest#battleCheckRequiresConfirmation': {'battle-start': 'battle-start.webp'},
    'PageNavigationTest#nativeBattleReportAndHistory': {
        'battle-report': 'report.webp', 'battle-history': 'battle-history.webp',
    },
    'PageNavigationTest#themeLayout': {'modes': 'theme.webp'},
    'BattleProgramScreenTest#battleFieldKeepsCommandsAndUsesLocalizedGameArt': {
        'field': 'battle.webp', 'magic': 'spell.webp',
    },
}


def capture(serial: str) -> Path:
    """安装本地调试包，只从本次通过的仪器测试读取图片。

    Args:
        serial (str): 已启动的 Android SDK 模拟器序列号。
    Returns:
        Path: 本批次的待审核图片目录。测试失败或图片尺寸不符时终止。
    Callers:
        capture.py 的命令行入口。
    """
    if not re.fullmatch(r'emulator-\d+', serial):
        raise ValueError('请明确指定 SDK 模拟器，例如 emulator-5554')
    adb = ['adb', '-s', serial]
    if subprocess.check_output([*adb, 'shell', 'getprop', 'ro.kernel.qemu']).strip() != b'1':
        raise ValueError(f'{serial} 未确认是模拟器')
    frames = {frame: name for scene in SCENES.values() for frame, name in scene.items()}
    if set(frames.values()) != set(SHOTS) | {'staff-library.png'}:
        raise ValueError('截图清单与站点不一致，请核对 SCENES 和 SHOTS')
    subprocess.run([ROOT / 'gradlew.bat', ':app:assembleDebug', ':app:assembleDebugAndroidTest'], cwd=ROOT, check=True)
    apk = ROOT / 'app/build/outputs/apk'
    for package in ('debug/app-debug.apk', 'androidTest/debug/app-debug-androidTest.apk'):
        subprocess.run([*adb, 'install', '-r', '-t', apk / package], check=True)

    prefix = 'docs' + uuid4().hex[:12]
    batch = ROOT / 'build' / prefix
    batch.mkdir()
    print(f'采集目录 {batch}', flush=True)
    subprocess.run([*adb, 'shell', 'mkdir', '-p', REMOTE], check=True)
    for key, path in PROGRAMS.items():
        subprocess.run([*adb, 'push', path, f'{REMOTE}/{prefix}-{key}.json'], check=True)
    classes = ','.join(f'{PACKAGE}.{case}' for case in SCENES)
    result = subprocess.run([*adb, 'shell', 'am', 'instrument', '-w', '-e', 'capture', prefix, '-e', 'class',
                             classes, f'{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner'],
                            stdout=subprocess.PIPE, encoding='utf-8', check=True)
    (batch / 'run.log').write_text(result.stdout, encoding='utf-8')
    print(result.stdout)
    if f'OK ({len(SCENES)} tests)' not in result.stdout.splitlines():
        raise RuntimeError(f'截图测试未全部通过，详见 {batch / "run.log"}')
    images = batch / 'images'
    images.mkdir()
    for frame, name in frames.items():
        original = batch / f'{frame}.png'
        subprocess.run([*adb, 'pull', f'{REMOTE}/{prefix}-{frame}.png', original], check=True)
        with Image.open(original) as image:
            if image.size != (1080, 2400):
                raise ValueError(f'{frame} 分辨率为 {image.size}，请使用 1080 × 2400 竖屏模拟器')
            scaled = image.convert('RGB').resize((864, 1920), Image.Resampling.LANCZOS)
            if name.endswith('.webp'):
                scaled.save(images / name, lossless=True, method=6)
            else:
                scaled.save(images / name, optimize=True)
    return images


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('serial', help='专用测试模拟器的序列号，例如 emulator-5554')
    print(f'请检查本批次图片后再更新 docs/images 目录。图片保存在 {capture(parser.parse_args().serial)}')
