#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
字体子集化脚本：把鸿蒙黑体(display)与思源宋体(ui)裁切为轻量 .ttf。

用法：
    python scripts/subset_fonts.py

前提：
    - 已安装 fonttools：pip install fonttools
    - 项目根目录 fonts_raw/ 下有原始字体 zip：
        * 鸿蒙黑体2.040_猫啃网.zip  (内含 HarmonyOS_Sans_SC.ttf)
        * 思源宋体(行高修正版2.001)_猫啃网.zip  (内含 SourceHanSerifCN-Medium#1.otf)

输出：
    app/src/main/res/font/harmony_sans_display.ttf   -> 大标题/状态词/按钮
    app/src/main/res/font/source_han_serif_ui.ttf    -> 正文/标签/设置项

字符集策略：
    - display 字体：标题/状态词/按钮文案的汉字 + 完整 ASCII + 常用标点
    - ui 字体：扫描 ui/ 与 strings.xml 的全部去重汉字 + ASCII + 常用中文标点
"""

import os
import re
import sys
import zipfile
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES_FONT = os.path.join(ROOT, "app", "src", "main", "res", "font")
UI_DIR = os.path.join(ROOT, "app", "src", "main", "java")
STRINGS_XML = os.path.join(ROOT, "app", "src", "main", "res", "values", "strings.xml")
FONTS_RAW = os.path.join(ROOT, "fonts_raw")

# 完整 ASCII 可打印字符 + 基本控制空格
ASCII_ALL = "".join(chr(i) for i in range(32, 127))

# 常用中文标点（确保中英混排不割裂）
CN_PUNCT = "，。·：；！？、（）—…「」『』《》“”‘’【】～…—・"

# 通用标点（ASCII 内已含一部分，这里补全角与特殊）
EXTRA_PUNCT = "·×÷℃％‰①②③④⑤⑥⑦⑧⑨⑩→←↑↓✓✕✅❌"

# display 字体固定字符集（标题/状态词/主按钮，防止这些核心文案缺字）
DISPLAY_EXTRA_HAN = (
    "校园网认证在线待断开失败中已终端正在获取内网立即登录修改设置账号密码学号"
    "运营商后缀留空不启用自动认证开启连接恢复关闭检测监听成功错误凭证停止重试"
    "免定位围栏默认推荐关闭保存加密落盘导入导出配置迁移网关地址端口登录接口路径"
    "回调前缀高级折叠展开显示隐藏复制清空诊断日志暂无拉箭头返回主题外观浅色深色"
    "跟随系统权限引导后台保活优化自启动运行授权安装下载提醒模式自动模式推荐回退临时锁全无感体验中心"
    "屏蔽系统弹窗等待准备就绪南京艺术学院"
    "浙江传媒学院浙传深澜协议区域留空自动探测恢复学校默认找不到动态识别代拨"
    "协议探测适配其他学校捕获请求查看报告重新手动网址加载跳转外网离线确认明文诊断预览指纹厂商草稿脱敏"
)

def collect_ui_chars():
    """扫描 ui/ 目录与 strings.xml，收集所有硬编码文案的字符。"""
    chars = set()
    # 扫描 Java/Kotlin 源文件（ui 包及其组件都在 java 目录下）
    for dirpath, _, filenames in os.walk(UI_DIR):
        for fn in filenames:
            if fn.endswith(".kt") or fn.endswith(".java"):
                path = os.path.join(dirpath, fn)
                with open(path, "r", encoding="utf-8") as f:
                    chars.update(f.read())
    # strings.xml
    if os.path.exists(STRINGS_XML):
        with open(STRINGS_XML, "r", encoding="utf-8") as f:
            chars.update(f.read())
    return chars

def extract_han_and_ascii(text_iterable):
    """从字符集合中提取：所有汉字 + ASCII 字母数字。"""
    han = set()
    ascii_chars = set()
    for ch in text_iterable:
        o = ord(ch)
        if 0x4E00 <= o <= 0x9FFF:  # CJK 统一汉字
            han.add(ch)
        elif o < 128:
            ascii_chars.add(ch)
    return han, ascii_chars

def run_pyftsubset(in_path, out_path, unicodes):
    """调用 pyftsubset 生成子集。"""
    from fontTools import subset
    options = subset.Options()
    options.flavor = None
    options.layout_features = ["*"]  # 保留全部 GSUB/GPOS（连字、标点定位）
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6]
    options.notdef_outline = True
    options.recommended_glyphs = True
    options.glyph_names = False
    options.symbol_cmap = True
    options.legacy_cmap = True
    font = subset.load_font(in_path, options)
    subsetter = subset.Subsetter(options=options)
    subsetter.populate(unicodes=unicodes)
    subsetter.subset(font)
    font.save(out_path)

def main():
    print("=== 静连 App 字体子集化 ===")

    if not os.path.isdir(FONTS_RAW):
        print("[错误] 找不到 fonts_raw/ 目录：", FONTS_RAW)
        sys.exit(1)

    # 1. 定位并解压原始字体
    harmony_zip = os.path.join(FONTS_RAW, "鸿蒙黑体2.040_猫啃网.zip")
    serif_zip = os.path.join(FONTS_RAW, "思源宋体(行高修正版2.001)_猫啃网.zip")
    if not os.path.exists(harmony_zip):
        print("[错误] 缺少鸿蒙黑体 zip：", harmony_zip)
        sys.exit(1)
    if not os.path.exists(serif_zip):
        print("[错误] 缺少思源宋体 zip：", serif_zip)
        sys.exit(1)

    tmp = tempfile.mkdtemp(prefix="subset_fonts_")
    harmony_ttf = None
    serif_otf = None

    print("[1/4] 解压原始字体...")
    with zipfile.ZipFile(harmony_zip) as z:
        for n in z.namelist():
            if n.endswith("HarmonyOS_Sans_SC.ttf"):
                data = z.read(n)
                harmony_ttf = os.path.join(tmp, "harmony.ttf")
                with open(harmony_ttf, "wb") as f:
                    f.write(data)
                break
    with zipfile.ZipFile(serif_zip) as z:
        for n in z.namelist():
            if "SourceHanSerifCN-Medium" in n and n.lower().endswith(".otf"):
                data = z.read(n)
                serif_otf = os.path.join(tmp, "serif.otf")
                with open(serif_otf, "wb") as f:
                    f.write(data)
                break

    if not harmony_ttf or not serif_otf:
        print("[错误] 未能从 zip 中定位字体文件")
        sys.exit(1)

    # 2. 收集字符集
    print("[2/4] 收集界面文案字符集...")
    ui_chars = collect_ui_chars()
    han, ascii_used = extract_han_and_ascii(ui_chars)

    # display 字体：核心汉字 + ASCII + 标点
    display_han = set(DISPLAY_EXTRA_HAN) | han
    display_unicodes = (
        set(ord(c) for c in display_han) |
        set(ord(c) for c in ASCII_ALL) |
        set(ord(c) for c in CN_PUNCT) |
        set(ord(c) for c in EXTRA_PUNCT)
    )

    # ui 字体：全部界面汉字 + ASCII + 标点
    ui_unicodes = (
        set(ord(c) for c in han) |
        set(ord(c) for c in ASCII_ALL) |
        set(ord(c) for c in CN_PUNCT) |
        set(ord(c) for c in EXTRA_PUNCT)
    )

    print(f"    display 汉字 {len(display_han)} 个，总计 {len(display_unicodes)} 码点")
    print(f"    ui 汉字 {len(han)} 个，总计 {len(ui_unicodes)} 码点")

    # 3. 子集化
    print("[3/4] 生成子集字体...")
    os.makedirs(RES_FONT, exist_ok=True)
    display_out = os.path.join(RES_FONT, "harmony_sans_display.ttf")
    ui_out = os.path.join(RES_FONT, "source_han_serif_ui.ttf")

    run_pyftsubset(harmony_ttf, display_out, display_unicodes)
    run_pyftsubset(serif_otf, ui_out, ui_unicodes)

    # 4. 报告
    print("[4/4] 完成。输出：")
    for p in (display_out, ui_out):
        size = os.path.getsize(p)
        print(f"    {os.path.relpath(p, ROOT)}  {size/1024:.1f} KB")

    print("\n提示：fonts_raw/ 已加入 .gitignore，不会被打包进 APK。")
    print("以后修改文案后，重新运行本脚本即可刷新子集。")

if __name__ == "__main__":
    main()
